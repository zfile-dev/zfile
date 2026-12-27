package im.zhaojun.zfile.module.mcp.tool;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import im.zhaojun.zfile.module.link.cache.LinkRateLimiterCache;
import im.zhaojun.zfile.module.link.model.request.BatchDeleteRequest;
import im.zhaojun.zfile.module.link.model.request.QueryShortLinkLogRequest;
import im.zhaojun.zfile.module.link.service.ShortLinkService;
import im.zhaojun.zfile.module.mcp.McpProtocolHandler.InvalidArguments;
import im.zhaojun.zfile.module.mcp.McpToolDefinition;
import im.zhaojun.zfile.module.mcp.McpToolResult;
import im.zhaojun.zfile.module.mcp.extension.McpToolContributor;
import im.zhaojun.zfile.module.share.model.request.BatchDeleteShareRequest;
import im.zhaojun.zfile.module.share.model.request.BatchUpdateSharePermissionRequest;
import im.zhaojun.zfile.module.share.model.request.ShareLinkListRequest;
import im.zhaojun.zfile.module.share.model.result.ShareLinkResult;
import im.zhaojun.zfile.module.share.service.ShareLinkService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.ObjectNode;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static im.zhaojun.zfile.module.mcp.McpInput.input;
import static im.zhaojun.zfile.module.mcp.McpInput.requireString;
import static im.zhaojun.zfile.module.mcp.McpScope.ADMIN_READ;
import static im.zhaojun.zfile.module.mcp.McpScope.ADMIN_WRITE;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.destructiveWriteTool;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.ok;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.pageResult;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.readTool;

/**
 * 后台分享与短链管理。
 */
@Component
@RequiredArgsConstructor
class McpLinkAdminTools implements McpToolContributor {

    static final List<String> SHARE_FIELDS = List.of("shareKey", "needPassword", "expired", "expireDate",
            "storageKey", "storageName", "sharePath", "shareEntries", "shareType", "createDate", "accessCount",
            "downloadCount", "userId", "username", "nickname", "ignoreFolderPassword", "permission");

    static final List<String> SHORT_FIELDS = List.of("id", "storageName", "storageType", "storageKey", "shortKey",
            "url", "createDate", "expireDate", "expired", "userId", "username", "nickname", "shortLink");

    private static final int MAX_LIMIT = 200;

    private final ShareLinkService shareLinkService;

    private final ShortLinkService shortLinkService;

    private final McpRequestBinding requestBinding;

    private final LinkRateLimiterCache limits;

    @Override
    public List<McpToolDefinition> tools() {
        return List.of(
                readTool("link_limit_info", "读取直链和短链当前单 IP 请求计数及到期信息",
                        ADMIN_READ, input(), args -> limits.getCacheInfo()),
                readTool("share_list", "分页查看管理员全部分享列表及分享提取码",
                        ADMIN_READ, input()
                                .choiceArray("fields", null, SHARE_FIELDS)
                                .string("keyword", "按分享 key 或路径模糊搜索")
                                .string("storageKey", null)
                                .choice("status", "按分享状态筛选", "all", "active", "expired")
                                .nonBlankString("createDateStart", "创建起始日期，yyyy-MM-dd")
                                .nonBlankString("createDateEnd", "创建结束日期，yyyy-MM-dd")
                                .choice("ignoreFolderPassword", "按是否忽略目录密码筛选", "all", "yes", "no")
                                .integer("userId", "按创建者用户 ID 筛选", 1, Integer.MAX_VALUE)
                                .nonBlankString("userKeyword", "创建者用户名、昵称或邮箱，与 userId 互斥")
                                .integer("page", "页码，从 1 开始", 1, Integer.MAX_VALUE)
                                .integer("limit", "每页条数，上限 200", 1, MAX_LIMIT),
                        this::listShares),
                destructiveWriteTool("share_delete", "批量删除指定分享，保留源文件",
                        ADMIN_WRITE, input().stringArray("shareKeys", "非空分享 key 列表").required("shareKeys"),
                        args -> {
                            var request = requestBinding.validated(args, BatchDeleteShareRequest.class);
                            shareLinkService.deleteBatchByShareKeys(request.getShareKeys());
                            return ok();
                        }),
                destructiveWriteTool("share_clear_expired", "删除全站所有已过期分享，返回删除数量",
                        ADMIN_WRITE, input(), args -> Map.of("deletedCount", shareLinkService.deleteExpiredLinks())),
                destructiveWriteTool("share_permission_update", "替换一个或多个分享的权限。任一分享不存在或超出创建者当前权限时整批拒绝",
                        ADMIN_WRITE, input()
                                .stringArray("shareKeys", "一个或多个分享 key")
                                .object("permission", "完整的分享权限", McpFileTools.SHARE_PERMISSION_INPUT)
                                .required("shareKeys", "permission"),
                        this::updateSharePermission),
                destructiveWriteTool("share_ignore_folder_password_update", "切换单个分享是否忽略目录密码，启用后访问者无需输入目录密码",
                        ADMIN_WRITE, input()
                                .nonBlankString("shareKey", "分享 key")
                                .bool("ignoreFolderPassword", "是否忽略目录密码")
                                .required("shareKey", "ignoreFolderPassword"),
                        args -> {
                            shareLinkService.updateIgnoreFolderPassword(requireString(args, "shareKey"),
                                    args.get("ignoreFolderPassword").booleanValue());
                            return ok();
                        }),
                readTool("shortlink_list", "分页查看管理员全部短链列表",
                        ADMIN_READ, input()
                                .choiceArray("fields", null, SHORT_FIELDS)
                                .string("keyword", "按短链 key 或路径模糊搜索")
                                .integer("storageId", null, 1, Integer.MAX_VALUE)
                                .stringArray("searchDate", "创建日期范围，一个或两个 yyyy-MM-dd 字符串")
                                .integer("userId", "按创建者用户 ID 筛选", 1, Integer.MAX_VALUE)
                                .nonBlankString("userKeyword", "创建者用户名、昵称或邮箱，与 userId 互斥")
                                .integer("page", "页码，从 1 开始", 1, Integer.MAX_VALUE)
                                .integer("limit", "每页条数，上限 200", 1, MAX_LIMIT),
                        this::listShortLinks),
                destructiveWriteTool("shortlink_delete", "按记录 ID 批量删除指定短链",
                        ADMIN_WRITE, input().integerArray("ids", "非空短链 ID 列表").required("ids"),
                        args -> {
                            var request = requestBinding.validated(args, BatchDeleteRequest.class);
                            if (request.getIds().stream().anyMatch(id -> id < 1)) {
                                throw new InvalidArguments("短链 ID 必须为正整数");
                            }
                            shortLinkService.removeBatchByIds(request.getIds());
                            return ok();
                        }),
                destructiveWriteTool("shortlink_clear_expired", "删除全站所有已过期短链，返回删除数量",
                        ADMIN_WRITE, input(), args -> Map.of("deletedCount", shortLinkService.deleteExpireLink())));
    }

    private McpToolResult listShares(ObjectNode arguments) {
        ShareLinkListRequest request = requestBinding.validated(arguments.deepCopy().without("fields"), ShareLinkListRequest.class);
        Page<ShareLinkResult> page = shareLinkService.getAdminShareList(request, MAX_LIMIT);
        ObjectNode result = McpToolFactory.projectPage(arguments, pageResult(page));
        Set<String> exemptPaths = new HashSet<>();
        for (int i = 0; i < page.getRecords().size(); i++) {
            exemptPaths.add("/items/" + i + "/password");
        }
        return new McpToolResult(result, exemptPaths);
    }

    private Object updateSharePermission(ObjectNode arguments) {
        var request = requestBinding.validated(arguments, BatchUpdateSharePermissionRequest.class);
        int count = shareLinkService.batchUpdatePermission(request.getShareKeys(), request.getPermission());
        return Map.of("updatedCount", count);
    }

    private Object listShortLinks(ObjectNode arguments) {
        var input = arguments.deepCopy().without("fields");
        if (input.has("storageId")) {
            input.put("storageId", Integer.toString(input.get("storageId").intValue()));
        }
        QueryShortLinkLogRequest request = requestBinding.validated(input, QueryShortLinkLogRequest.class);
        return McpToolFactory.projectPage(arguments, pageResult(shortLinkService.getAdminShortLinkList(request)));
    }

}