package im.zhaojun.zfile.module.mcp.tool;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.link.mapper.ShortLinkMapper;
import im.zhaojun.zfile.module.link.model.request.ShortLinkListRequest;
import im.zhaojun.zfile.module.link.service.ShortLinkService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogSceneEnum;
import im.zhaojun.zfile.module.mcp.McpExecutionContext;
import im.zhaojun.zfile.module.mcp.McpInput;
import im.zhaojun.zfile.module.mcp.McpToolDefinition;
import im.zhaojun.zfile.module.mcp.extension.McpToolContributor;
import im.zhaojun.zfile.module.share.context.ShareAccessContext;
import im.zhaojun.zfile.module.share.model.request.ShareFileListRequest;
import im.zhaojun.zfile.module.share.model.request.ShareLinkListRequest;
import im.zhaojun.zfile.module.share.service.ShareLinkFileService;
import im.zhaojun.zfile.module.share.service.ShareLinkService;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.service.FileContentService;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.ObjectNode;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Objects;

import static im.zhaojun.zfile.module.mcp.McpInput.*;
import static im.zhaojun.zfile.module.mcp.McpScope.FILE_READ;
import static im.zhaojun.zfile.module.mcp.McpScope.FILE_WRITE;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.*;

@Component
@RequiredArgsConstructor
class McpPersonalTools implements McpToolContributor {

    private final McpRequestBinding binding;

    private final ShareLinkService shares;

    private final ShortLinkService links;

    private final ShortLinkMapper shortLinks;

    private final StorageSourceService storages;

    private final ShareLinkFileService files;

    private final FileContentService content;

    private static McpInput listInput() {
        return input().nonBlankString("storageKey", "限定存储源别名")
                .string("keyword", "关键词")
                .choice("status", "有效状态", "all", "active", "expired")
                .string("createDateStart", "创建起始日期，yyyy-MM-dd")
                .string("createDateEnd", "创建结束日期，yyyy-MM-dd")
                .integer("limit", "每页条数", 1, 100)
                .integer("page", "页码", 1, Integer.MAX_VALUE);
    }

    private static McpInput visitor() {
        return input().nonBlankString("shareKey", "收到的分享标识")
                .string("password", "分享提取码").required("shareKey");
    }

    @Override
    public List<McpToolDefinition> tools() {
        return List.of(
                readTool("my_share_list", "查询本人创建的分享，按密钥范围过滤",
                        FILE_READ, listInput(), a -> pageResult(shares.getUserShareList(binding.validated(a, ShareLinkListRequest.class)))),
                readTool("my_shortlink_list", "查询本人创建的短链，按密钥范围过滤",
                        FILE_READ, listInput().choiceArray("fields", null, McpLinkAdminTools.SHORT_FIELDS),
                        a -> projectPage(a, pageResult(links.getUserShortLinkList(
                                binding.validated(a.deepCopy().without("fields"), ShortLinkListRequest.class))))),
                destructiveWriteTool("my_share_delete", "取消本人的指定分享，不删除原文件", FILE_WRITE,
                        input().nonBlankString("shareKey", "本人分享标识").required("shareKey"), this::removeShare),
                destructiveWriteTool("my_shortlink_delete", "删除本人指定的短链记录", FILE_WRITE,
                        input().integer("id", "短链记录 ID", 1, Integer.MAX_VALUE).required("id"), this::removeShortLink),
                readTool("visitor_share_info", "查询收到的分享，提供提取码时同时验证；未提供时加密分享只返回提示",
                        FILE_READ, visitor(), this::shareInfo),
                readTool("visitor_share_files", "按分享根路径浏览文件，遵守提取码、目录密码和分享权限",
                        FILE_READ, window(visitor(), List.of("name", "displayName", "fullPath", "path", "type", "time", "size",
                                "passwordProtected")).string("path", "相对目录，默认 /")
                                .string("folderPassword", "目录访问密码")
                                .choice("orderBy", null, "name", "size", "time")
                                .choice("orderDirection", null, "asc", "desc"), this::listShared),
                readTool("visitor_share_read", "分块读取允许下载的分享文件，返回 Base64。每块重新校验分享和目录权限",
                        FILE_READ, visitor().nonBlankString("path", "分享内文件路径")
                                .string("folderPassword", "目录访问密码")
                                .longInt("offset", "字节偏移", 0, Long.MAX_VALUE)
                                .integer("maxBytes", "默认 64 KiB", 1, FileContentService.MAX_CHUNK_BYTES)
                                .required("path"), this::readShared));
    }

    private Object removeShare(ObjectNode args) {
        String key = requireString(args, "shareKey");
        var link = shares.getByShareKey(key);
        if (link == null || !Objects.equals(link.getUserId(), ZFileAuthUtil.getCurrentUserId())
                || McpExecutionContext.permittedStorageIds() != null && !McpExecutionContext.permitsStorage(storages.findIdByKey(link.getStorageKey()))) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN);
        }
        shares.deleteShareLink(key);
        return ok();
    }

    private Object removeShortLink(ObjectNode args) {
        int id = requireInt(args, "id");
        var link = shortLinks.selectById(id);
        Integer actor = ZFileAuthUtil.getCurrentUserId();
        if (link == null || !Objects.equals(link.getUserId(), actor)
                || !McpExecutionContext.permitsStorage(link.getStorageId())) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN);
        }
        links.removeByUserId(id, actor);
        return ok();
    }

    private Object shareInfo(ObjectNode args) {
        String key = requireString(args, "shareKey");
        if (!args.has("password")) {
            return shares.getShareLinkInfo(key);
        }
        var result = shares.getVerifiedShareInfo(key, requireString(args, "password"));
        if (result == null) {
            throw new BizException(ErrorCode.BIZ_SHARE_PASSWORD_ERROR);
        }
        return result;
    }

    private Object listShared(ObjectNode args) {
        var request = binding.validated(args.deepCopy().without(List.of("fields", "offset", "limit")), ShareFileListRequest.class);
        request.handleDefaultValue();
        var result = files.getShareFileList(request.getShareKey(), request.getPath(), request.getPassword(),
                request.getFolderPassword(), request.getOrderBy(), request.getOrderDirection());
        var response = (ObjectNode) JsonUtil.toJsonNode(result);
        var items = response.remove("fileItemList");
        var page = windowResult(args, items == null ? List.of() : items.valueStream().toList());
        response.setAll(page);
        for (var item : response.path("items")) {
            if (item instanceof ObjectNode file) {
                file.remove("url");
                file.remove("downloadUrl");
                file.remove("thumbnailUrl");
            }
        }
        return response;
    }

    private Object readShared(ObjectNode args) throws Exception {
        String key = requireString(args, "shareKey");
        String path = StringUtils.concat(requireString(args, "path"));
        FileUtils.checkPathSecurity(path);
        var link = shares.getPasswordVerifiedShareLink(key, optionalString(args, "password", null),
                path, AuditLogSceneEnum.FILE_ITEM);
        if (!Boolean.TRUE.equals(link.getAllowDownload())) {
            throw new BizException(ErrorCode.BIZ_SHARE_CONTENT_FORBIDDEN);
        }
        var item = files.getShareFileItem(link, path, optionalString(args, "folderPassword", null));
        if (item == null || item.getType() != FileTypeEnum.FILE || StringUtils.isBlank(item.getUrl())) {
            throw new BizException(ErrorCode.BIZ_SHARE_CONTENT_FORBIDDEN);
        }
        long offset = args.has("offset") ? args.get("offset").longValue() : 0;
        int limit = optionalInt(args, "maxBytes", 65536);
        var buffer = new ByteArrayOutputStream();
        FileContentService.Block block;
        try (var out = Base64.getEncoder().wrap(buffer)) {
            block = ShareAccessContext.withShare(key, link.getSharePath(), link.getUserId(),
                    Boolean.TRUE.equals(link.getIgnoreFolderPassword()),
                    () -> content.readShareBlock(link.getStorageKey(), path, link.getUserId(), offset, limit, out));
        }
        if (offset == 0) {
            shares.incrementDownloadCount(key);
        }
        return JsonUtil.createObject().put("dataBase64", buffer.toString(StandardCharsets.US_ASCII))
                .put("offset", offset).put("bytesRead", block.bytesRead())
                .put("nextOffset", offset + block.bytesRead()).put("eof", block.eof());
    }

}