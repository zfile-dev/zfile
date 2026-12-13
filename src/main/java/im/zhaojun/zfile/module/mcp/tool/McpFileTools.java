package im.zhaojun.zfile.module.mcp.tool;

import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.link.model.request.BatchGenerateLinkRequest;
import im.zhaojun.zfile.module.link.service.FileLinkCreationService;
import im.zhaojun.zfile.module.mcp.McpInput;
import im.zhaojun.zfile.module.mcp.McpProtocolHandler.InvalidArguments;
import im.zhaojun.zfile.module.mcp.McpToolDefinition;
import im.zhaojun.zfile.module.mcp.McpToolResult;
import im.zhaojun.zfile.module.mcp.extension.McpToolContributor;
import im.zhaojun.zfile.module.share.model.request.CreateShareLinkRequest;
import im.zhaojun.zfile.module.share.service.ShareCreationService;
import im.zhaojun.zfile.module.share.util.ShareLinkFormatUtils;
import im.zhaojun.zfile.module.storage.convert.StorageSourceConvert;
import im.zhaojun.zfile.module.storage.model.enums.UploadConflictStrategyEnum;
import im.zhaojun.zfile.module.storage.model.request.operator.BatchDeleteRequest;
import im.zhaojun.zfile.module.storage.model.request.operator.BatchMoveOrCopyFileRequest;
import im.zhaojun.zfile.module.storage.model.request.operator.NewFolderRequest;
import im.zhaojun.zfile.module.storage.model.request.operator.RenameFileRequest;
import im.zhaojun.zfile.module.storage.model.request.operator.RenameFolderRequest;
import im.zhaojun.zfile.module.storage.model.request.operator.UploadFileRequest;
import im.zhaojun.zfile.module.storage.model.result.operator.BatchOperatorResult;
import im.zhaojun.zfile.module.storage.service.FileOperatorService;
import im.zhaojun.zfile.module.storage.service.FileTextService;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.service.query.FileQueryAppService;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseItemAppRequest;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseListAppRequest;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseSceneTypeEnum;
import im.zhaojun.zfile.module.storage.service.upload.UploadConflictStrategyContext;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.ObjectNode;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Date;
import java.util.List;
import java.util.Set;

import static im.zhaojun.zfile.module.mcp.McpInput.input;
import static im.zhaojun.zfile.module.mcp.McpInput.optionalInt;
import static im.zhaojun.zfile.module.mcp.McpInput.optionalString;
import static im.zhaojun.zfile.module.mcp.McpInput.rejectUnexpectedFields;
import static im.zhaojun.zfile.module.mcp.McpInput.requireString;
import static im.zhaojun.zfile.module.mcp.McpInput.titled;
import static im.zhaojun.zfile.module.mcp.McpScope.FILE_READ;
import static im.zhaojun.zfile.module.mcp.McpScope.FILE_WRITE;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.destructiveWriteTool;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.ok;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.pageResult;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.readTool;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.writeTool;

/**
 * 前台文件浏览、文本读写、目录操作、分享及链接生成工具。
 */
@Component
@RequiredArgsConstructor
class McpFileTools implements McpToolContributor {

    private static final String BATCH_OUTCOME = "。返回 successCount、failCount、partialFailure 和逐项结果 items，全部失败时 isError 为 true";

    private static final McpInput DELETE_ITEM_INPUT = titled("deleteItem")
            .nonBlankString("path", "条目所在父目录路径")
            .nonBlankString("name", "文件或目录名称")
            .choice("type", "条目类型（大写 FILE 或 FOLDER）", "FILE", "FOLDER")
            .string("password", "删除文件时所在目录的访问密码")
            .string("parentPathPassword", "删除目录时父目录的访问密码")
            .string("sourceFolderPassword", "删除目录时该目录自身的访问密码")
            .required("path", "name", "type");

    private static final McpInput SHARE_ENTRY_INPUT = titled("shareEntry")
            .nonBlankString("name", "要分享的文件或目录名称")
            .choice("type", "条目类型（大写 FILE 或 FOLDER）", "FILE", "FOLDER")
            .required("name", "type");

    private static final McpInput SHARE_PERMISSION_INPUT = titled("sharePermission")
            .bool("preview", "是否允许预览")
            .bool("download", "是否允许下载")
            .bool("batchDownload", "是否允许批量下载")
            .bool("packageDownload", "是否允许打包下载")
            .required("preview", "download", "batchDownload", "packageDownload");

    private static final McpInput MOVE_OR_COPY_INPUT = input()
            .choice("type", "批量条目类型（同一请求只能全部为 file 或全部为 folder）", "file", "folder")
            .nonBlankString("storageKey", "存储源别名")
            .string("path", "源目录路径")
            .string("targetPath", "目标目录路径")
            .choice("conflictStrategy", "目标同名时默认失败，overwrite 允许覆盖", "fail", "overwrite")
            .stringArray("nameList", "源名称列表，与 targetNameList 按索引一一对应")
            .stringArray("targetNameList", "目标名称列表，长度必须与 nameList 一致")
            .string("srcPathPassword", "源目录访问密码")
            .string("sourceFolderPassword", "单个源文件夹自身的访问密码")
            .stringArray("sourceFolderPasswordList", "多个源文件夹各自的访问密码列表")
            .string("targetPathPassword", "目标目录访问密码")
            .required("type", "storageKey", "path", "targetPath", "nameList", "targetNameList");

    private final FileQueryAppService fileQueryAppService;

    private final StorageSourceService storageSourceService;

    private final StorageSourceConvert storageSourceConvert;

    private final FileOperatorService fileOperatorService;

    private final FileTextService fileTextService;

    private final FileLinkCreationService fileLinkCreationService;

    private final ShareCreationService shareCreationService;

    private final SystemConfigService systemConfigService;

    private final McpRequestBinding requestBinding;

    @Override
    public List<McpToolDefinition> tools() {
        return List.of(
                readTool("file_list", "列出可用存储源（省略 storageKey）或按 offset/limit 分页浏览目录",
                        FILE_READ, storagePathInput()
                                .integer("offset", "偏移量，默认 0", 0, Integer.MAX_VALUE)
                                .integer("limit", "返回条数，默认 200，上限 500", 1, 500),
                        this::listFiles),
                readTool("file_info", "读取指定文件的元信息与访问地址",
                        FILE_READ, storagePathInput().required("storageKey", "path"),
                        this::getFileInfo),
                readTool("file_read_text", "读取 UTF-8 文本文件（startLine 从 1 开始；文件超过 maxBytes 时返回错误）",
                        FILE_READ, storagePathInput()
                                .integer("maxBytes", "允许读取的最大字节数，默认 262144，上限 1048576", 1, FileTextService.MAX_BYTES)
                                .integer("startLine", "起始行号（从 1 开始），默认 1", 1, Integer.MAX_VALUE)
                                .integer("maxLines", "最多返回行数", 1, Integer.MAX_VALUE)
                                .required("storageKey", "path"),
                        this::readTextFile),
                destructiveWriteTool("file_write_text", "在指定目录写入 UTF-8 文本文件，默认同名失败，conflictStrategy=overwrite 时覆盖原文件",
                        FILE_WRITE, storagePathInput()
                                .nonBlankString("name", "文件名")
                                .string("text", "UTF-8 文本内容，最大 1 MB")
                                .choice("conflictStrategy", "同名冲突策略，默认 fail", "fail", "overwrite", "rename")
                                .required("storageKey", "name", "text"),
                        this::writeTextFile),
                writeTool("file_mkdir", "在指定目录创建新文件夹",
                        FILE_WRITE, storagePathInput()
                                .nonBlankString("name", "新目录名称")
                                .required("storageKey", "name"),
                        this::createDirectory),
                destructiveWriteTool("file_rename", "重命名文件或目录，默认同名失败",
                        FILE_WRITE, storagePathInput()
                                .choice("type", "重命名目标类型", "file", "folder")
                                .nonBlankString("name", "原名称")
                                .nonBlankString("newName", "新名称")
                                .choice("conflictStrategy", "目标同名时默认失败，overwrite 允许覆盖", "fail", "overwrite")
                                .string("parentPathPassword", "重命名目录时的父目录密码")
                                .string("sourceFolderPassword", "重命名目录时的源目录自身密码")
                                .required("storageKey", "type", "name", "newName"),
                        this::renameEntry),
                destructiveWriteTool("file_move", "在同一存储源内批量移动文件或目录，默认同名失败" + BATCH_OUTCOME,
                        FILE_WRITE, MOVE_OR_COPY_INPUT, arguments -> moveOrCopy(arguments, "move")),
                destructiveWriteTool("file_copy", "在同一存储源内批量复制文件或目录，默认同名失败" + BATCH_OUTCOME,
                        FILE_WRITE, MOVE_OR_COPY_INPUT, arguments -> moveOrCopy(arguments, "copy")),
                destructiveWriteTool("file_delete", "批量删除指定存储源中的文件或目录" + BATCH_OUTCOME,
                        FILE_WRITE, input()
                                .nonBlankString("storageKey", "存储源别名")
                                .objectArray("deleteItems", "要删除的条目列表", DELETE_ITEM_INPUT)
                                .required("storageKey", "deleteItems"),
                        this::deleteEntries),
                writeTool("file_share_create", "为指定路径下的文件或目录创建分享链接并返回访问地址与提取码",
                        FILE_WRITE, input()
                                .nonBlankString("storageKey", "存储源别名")
                                .nonBlankString("sharePath", "分享条目所在的父目录路径")
                                .objectArray("shareEntries", "分享条目列表", SHARE_ENTRY_INPUT)
                                .choice("shareType", "分享类型", "FILE", "FOLDER", "MULTIPLE")
                                .string("shareKey", "可选：自定义分享 key")
                                .string("password", "可选：自定义提取码")
                                .string("expireDate", "可选：ISO 8601 过期时间，如 2026-12-31T23:59:59+08:00，省略时区按 UTC+08:00")
                                .object("permission", "可选：分享权限配置", SHARE_PERMISSION_INPUT)
                                .bool("ignoreFolderPassword", "可选：是否忽略分享范围内的目录密码")
                                .required("storageKey", "sharePath", "shareEntries", "shareType"),
                        this::createShare),
                writeTool("file_link_create", "批量生成路径直链（无独立有效期，不传 expireTime 和 customKey）或短链",
                        FILE_WRITE, input()
                                .choice("type", "链接类型：direct 路径直链，short 短链", "direct", "short")
                                .nonBlankString("storageKey", "存储源别名")
                                .stringArray("paths", "文件路径列表")
                                .longInt("expireTime", "仅短链必填，使用 zfile_config_get 的 link 分组中 linkExpireTimes 的 seconds，-1 表示永久", -1L, Long.MAX_VALUE)
                                .string("customKey", "可选：自定义短链 key（仅单路径短链支持）")
                                .required("type", "storageKey", "paths"),
                        this::createLinks));
    }

    private static McpInput storagePathInput() {
        return input()
                .nonBlankString("storageKey", "存储源别名")
                .string("path", "目录或文件路径，默认 /")
                .string("password", "目录访问密码（有密码保护时传入）");
    }

    private Object listFiles(ObjectNode arguments) throws Exception {
        int offset = optionalInt(arguments, "offset", 0);
        int limit = optionalInt(arguments, "limit", 200);
        List<?> items;
        if (!arguments.has("storageKey")) {
            rejectUnexpectedFields(arguments, "offset", "limit");
            items = storageSourceConvert.entityToResultList(
                    storageSourceService.findAllEnableOrderByOrderNum(ZFileAuthUtil.getCurrentUserId()));
        } else {
            String path = optionalString(arguments, "path", "/");
            FileUtils.checkPathSecurity(path);
            items = fileQueryAppService.list(BrowseListAppRequest.builder()
                    .sceneType(BrowseSceneTypeEnum.NORMAL)
                    .storageKey(requireString(arguments, "storageKey"))
                    .path(path)
                    .folderPassword(optionalString(arguments, "password", null))
                    .rewriteFileUrl(true)
                    .build()).getFiles();
        }
        int start = Math.min(offset, items.size());
        int end = start + Math.min(limit, items.size() - start);
        return pageResult(items.subList(start, end), items.size(), end < items.size());
    }

    private Object getFileInfo(ObjectNode arguments) throws Exception {
        String path = requireString(arguments, "path");
        FileUtils.checkPathSecurity(path);
        return fileQueryAppService.getItem(BrowseItemAppRequest.builder()
                .sceneType(BrowseSceneTypeEnum.NORMAL)
                .storageKey(requireString(arguments, "storageKey"))
                .path(path)
                .folderPassword(optionalString(arguments, "password", null))
                .verifyParentFolderPassword(true)
                .rewriteFileUrl(true)
                .build()).getFileItem();
    }

    private Object readTextFile(ObjectNode arguments) throws Exception {
        return fileTextService.read(
                requireString(arguments, "storageKey"),
                requireString(arguments, "path"),
                optionalString(arguments, "password", null),
                optionalInt(arguments, "maxBytes", 256 * 1024),
                optionalInt(arguments, "startLine", 1),
                optionalInt(arguments, "maxLines", Integer.MAX_VALUE));
    }

    private Object writeTextFile(ObjectNode arguments) throws Exception {
        ObjectNode uploadNode = arguments.deepCopy().without(List.of("text", "conflictStrategy"));
        UploadFileRequest request = requestBinding.validated(uploadNode, UploadFileRequest.class);
        request.setConflictStrategy(switch (optionalString(arguments, "conflictStrategy", "fail")) {
            case "overwrite" -> UploadConflictStrategyEnum.OVERWRITE;
            case "rename" -> UploadConflictStrategyEnum.RENAME;
            default -> UploadConflictStrategyEnum.FAIL_ON_EXIST;
        });
        return fileTextService.write(request, arguments.get("text").stringValue());
    }

    private Object createDirectory(ObjectNode arguments) {
        fileOperatorService.mkdir(requestBinding.validated(arguments, NewFolderRequest.class));
        return ok();
    }

    private Object renameEntry(ObjectNode arguments) {
        ObjectNode fields = arguments.deepCopy().without(List.of("type", "conflictStrategy"));
        try (var ignored = targetConflictScope(arguments)) {
            if ("folder".equals(requireString(arguments, "type"))) {
                fileOperatorService.renameFolder(requestBinding.validated(fields, RenameFolderRequest.class));
            } else {
                fileOperatorService.rename(requestBinding.validated(fields, RenameFileRequest.class));
            }
        }
        return ok();
    }

    private Object moveOrCopy(ObjectNode arguments, String action) {
        ObjectNode payload = arguments.deepCopy().without(List.of("type", "conflictStrategy"));
        BatchMoveOrCopyFileRequest request = requestBinding.validated(payload, BatchMoveOrCopyFileRequest.class);
        try (var ignored = targetConflictScope(arguments)) {
            return batchResult(fileOperatorService.moveFile(request, action, requireString(arguments, "type")));
        }
    }

    private static UploadConflictStrategyContext.Scope targetConflictScope(ObjectNode arguments) {
        return UploadConflictStrategyContext.use("overwrite".equals(optionalString(arguments, "conflictStrategy", "fail"))
                ? UploadConflictStrategyEnum.OVERWRITE : UploadConflictStrategyEnum.FAIL_ON_EXIST);
    }

    private Object deleteEntries(ObjectNode arguments) {
        return batchResult(fileOperatorService.deleteFile(requestBinding.validated(arguments, BatchDeleteRequest.class)));
    }

    private static McpToolResult batchResult(List<BatchOperatorResult> items) {
        long successes = items.stream().filter(BatchOperatorResult::isSuccess).count();
        long failures = items.size() - successes;
        ObjectNode result = JsonUtil.createObject().put("successCount", successes).put("failCount", failures)
                .put("partialFailure", successes > 0 && failures > 0);
        result.set("items", JsonUtil.toJsonNode(items));
        return new McpToolResult(result, Set.of(), successes == 0);
    }

    private McpToolResult createShare(ObjectNode arguments) {
        CreateShareLinkRequest request = requestBinding.validated(arguments.deepCopy().without("expireDate"), CreateShareLinkRequest.class);
        if (arguments.has("expireDate")) {
            request.setExpireDate(parseExpiry(requireString(arguments, "expireDate")));
        }
        var created = shareCreationService.createShareLink(request);
        ObjectNode result = JsonUtil.createObject()
                .put("shareKey", created.getShareKey())
                .put("url", ShareLinkFormatUtils.buildShareUrl(systemConfigService.getRealFrontDomain(), created.getShareKey()))
                .put("password", request.getPassword());
        return new McpToolResult(result, Set.of("/password"));
    }

    private static Date parseExpiry(String value) {
        try {
            var parsed = DateTimeFormatter.ISO_DATE_TIME.parseBest(value.replace(' ', 'T'),
                    OffsetDateTime::from, LocalDateTime::from);
            return Date.from(parsed instanceof OffsetDateTime offset ? offset.toInstant()
                    : ((LocalDateTime) parsed).toInstant(ZoneOffset.ofHours(8)));
        } catch (DateTimeParseException e) {
            throw new InvalidArguments("expireDate 格式无效，请使用 ISO 8601 日期时间", e);
        }
    }

    private Object createLinks(ObjectNode arguments) {
        boolean direct = "direct".equals(requireString(arguments, "type"));
        ObjectNode payload = arguments.deepCopy().without("type");
        if (direct) {
            rejectUnexpectedFields(arguments, "type", "storageKey", "paths");
            // 共用的 REST 请求对象要求有效期非空，路径直链本身没有过期时间。
            payload.put("expireTime", -1L);
        } else if (!payload.has("expireTime") || payload.get("expireTime").longValue() == 0) {
            throw new InvalidArguments("短链必须指定有效的 expireTime（正整数秒数或 -1）");
        }
        BatchGenerateLinkRequest request = requestBinding.validated(payload, BatchGenerateLinkRequest.class);
        return direct ? fileLinkCreationService.generatorPathLink(request)
                : fileLinkCreationService.generatorShortLink(request);
    }

}