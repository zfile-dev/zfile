package im.zhaojun.zfile.module.mcp.tool;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import im.zhaojun.zfile.module.link.model.request.QueryShortLinkLogRequest;
import im.zhaojun.zfile.module.link.service.ShortLinkService;
import im.zhaojun.zfile.module.mcp.McpToolDefinition;
import im.zhaojun.zfile.module.mcp.McpToolResult;
import im.zhaojun.zfile.module.mcp.extension.McpToolContributor;
import im.zhaojun.zfile.module.share.model.request.ShareLinkListRequest;
import im.zhaojun.zfile.module.share.model.result.ShareLinkResult;
import im.zhaojun.zfile.module.share.service.ShareLinkService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.ObjectNode;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static im.zhaojun.zfile.module.mcp.McpInput.input;
import static im.zhaojun.zfile.module.mcp.McpInput.requireInt;
import static im.zhaojun.zfile.module.mcp.McpInput.requireString;
import static im.zhaojun.zfile.module.mcp.McpScope.ADMIN_READ;
import static im.zhaojun.zfile.module.mcp.McpScope.ADMIN_WRITE;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.destructiveWriteTool;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.ok;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.pageResult;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.readTool;

/**
 * 后台分享链接与短链分页管理、删除工具。
 */
@Component
@RequiredArgsConstructor
class McpLinkAdminTools implements McpToolContributor {

    private static final int MAX_LIMIT = 200;

    private final ShareLinkService shareLinkService;

    private final ShortLinkService shortLinkService;

    private final McpRequestBinding requestBinding;

    @Override
    public List<McpToolDefinition> tools() {
        return List.of(
                readTool("share_list", "分页查看管理员全部分享列表及分享提取码",
                        ADMIN_READ, input()
                                .string("keyword", "按分享 key 或路径模糊搜索")
                                .string("storageKey", "按存储源别名筛选")
                                .string("status", "按分享状态筛选")
                                .integer("userId", "按创建者用户 ID 筛选", 1, Integer.MAX_VALUE)
                                .integer("page", "页码，从 1 开始", 1, Integer.MAX_VALUE)
                                .integer("limit", "每页条数，上限 200", 1, MAX_LIMIT),
                        this::listShares),
                destructiveWriteTool("share_delete", "删除指定分享链接",
                        ADMIN_WRITE, input()
                                .nonBlankString("shareKey", "分享 key")
                                .required("shareKey"),
                        this::deleteShare),
                readTool("shortlink_list", "分页查看管理员全部短链列表",
                        ADMIN_READ, input()
                                .string("keyword", "按短链 key 或路径模糊搜索")
                                .string("storageId", "按存储源 ID 筛选")
                                .integer("userId", "按创建者用户 ID 筛选", 1, Integer.MAX_VALUE)
                                .integer("page", "页码，从 1 开始", 1, Integer.MAX_VALUE)
                                .integer("limit", "每页条数，上限 200", 1, MAX_LIMIT),
                        this::listShortLinks),
                destructiveWriteTool("shortlink_delete", "删除指定短链记录",
                        ADMIN_WRITE, input()
                                .integer("id", "短链记录 ID", 1, Integer.MAX_VALUE)
                                .required("id"),
                        this::deleteShortLink));
    }

    private McpToolResult listShares(ObjectNode arguments) {
        ShareLinkListRequest request = requestBinding.validated(arguments, ShareLinkListRequest.class);
        Page<ShareLinkResult> page = shareLinkService.getAdminShareList(request, MAX_LIMIT);
        ObjectNode result = pageResult(page);
        Set<String> exemptPaths = new HashSet<>();
        for (int i = 0; i < page.getRecords().size(); i++) {
            exemptPaths.add("/items/" + i + "/password");
        }
        return new McpToolResult(result, exemptPaths);
    }

    private Object deleteShare(ObjectNode arguments) {
        shareLinkService.deleteBatchByShareKeys(List.of(requireString(arguments, "shareKey")));
        return ok();
    }

    private Object listShortLinks(ObjectNode arguments) {
        QueryShortLinkLogRequest request = requestBinding.validated(arguments, QueryShortLinkLogRequest.class);
        return pageResult(shortLinkService.getAdminShortLinkList(request));
    }

    private Object deleteShortLink(ObjectNode arguments) {
        shortLinkService.removeById(requireInt(arguments, "id"));
        return ok();
    }

}