package im.zhaojun.zfile.module.mcp.tool;

import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.mcp.McpInput;
import im.zhaojun.zfile.module.mcp.McpProtocolHandler.InvalidArguments;
import im.zhaojun.zfile.module.mcp.McpToolDefinition;
import im.zhaojun.zfile.module.mcp.extension.McpToolContributor;
import im.zhaojun.zfile.module.permission.model.request.SavePermissionTemplateRequest;
import im.zhaojun.zfile.module.permission.service.PermissionCatalogService;
import im.zhaojun.zfile.module.permission.service.PermissionTemplateService;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.request.BatchUserPermissionRequest;
import im.zhaojun.zfile.module.user.model.request.SaveStorageUserPermissionRequest;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.HashSet;
import java.util.List;

import static im.zhaojun.zfile.module.mcp.McpInput.input;
import static im.zhaojun.zfile.module.mcp.McpInput.requireInt;
import static im.zhaojun.zfile.module.mcp.McpScope.ADMIN_READ;
import static im.zhaojun.zfile.module.mcp.McpScope.ADMIN_WRITE;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.*;

@Component
@RequiredArgsConstructor
class McpPermissionTools implements McpToolContributor {

    private static final McpInput STORAGE_GRANT = input()
            .integer("userId", "普通用户 ID", UserConstant.ANONYMOUS_ID + 1, Integer.MAX_VALUE)
            .nonBlankString("rootPath", "明确指定授权根目录，/ 表示整个存储源")
            .bool("enable", "是否允许访问")
            .stringArray("permissions", "完整操作权限列表，空数组清空权限")
            .integer("proxyLimitSpeed", "代理下载限速，KB/s。null 继承，0 不限速", 0, Integer.MAX_VALUE)
            .integer("proxyUploadLimitSpeed", "代理上传限速，KB/s。null 继承，0 不限速", 0, Integer.MAX_VALUE)
            .allowNull("proxyLimitSpeed", "proxyUploadLimitSpeed")
            .required("userId", "rootPath", "enable", "permissions", "proxyLimitSpeed", "proxyUploadLimitSpeed");

    private final PermissionCatalogService catalog;

    private final PermissionTemplateService templates;

    private final UserStorageSourceService grants;

    private final McpRequestBinding binding;

    @Override
    public List<McpToolDefinition> tools() {
        return List.of(
                readTool("permission_list", "分组列出当前可用的操作权限、权限标识 value 及其依赖 requires",
                        ADMIN_READ, input(), args -> catalog.listSimpleGrouped()),
                readTool("permission_template_list", "列出权限快捷模板及各模板的权限标识",
                        ADMIN_READ, input(), args -> templates.list()),
                destructiveWriteTool("permission_template_save", "创建或整组替换权限模板，不会修改已授予用户的权限",
                        ADMIN_WRITE, input()
                                .integer("id", "编辑时指定模板 ID，省略则新建", 1, Integer.MAX_VALUE)
                                .nonBlankString("name", "模板名称")
                                .stringArray("permissions", "完整权限列表，取自 zfile_permission_list，空数组表示无权限")
                                .required("name", "permissions")
                                .validateBranch(args -> validatePermissions(args.get("permissions"))),
                        args -> idResult(templates.save(binding.validated(args, SavePermissionTemplateRequest.class)))),
                destructiveWriteTool("permission_template_delete", "删除指定权限模板，保留已授予用户的权限",
                        ADMIN_WRITE, input().integer("id", "模板 ID", 1, Integer.MAX_VALUE).required("id"),
                        args -> {
                            templates.delete(requireInt(args, "id"));
                            return ok();
                        }),
                readTool("storage_permissions_get", "按存储源查看用户授权和代理限速能力。无授权记录的用户按默认权限回显",
                        ADMIN_READ, McpToolFactory.window(input().integer("storageId", null, 1, Integer.MAX_VALUE)
                                .required("storageId"), List.of("userId", "username", "nickname", "builtin", "rootPath",
                                "enable", "proxyLimitSpeed", "proxyUploadLimitSpeed", "permissions")),
                        args -> {
                            var detail = grants.getStoragePermissionDetail(requireInt(args, "storageId"));
                            var rows = detail.getUserPermissionList();
                            var result = (ObjectNode) JsonUtil.toJsonNode(detail);
                            result.remove("userPermissionList");
                            result.set("storageId", result.remove("storageSourceId"));
                            result.setAll(McpToolFactory.windowResult(args, rows == null ? List.of() : rows));
                            return result;
                        }),
                destructiveWriteTool("storage_permissions_save", "为指定存储源新增或替换列出的普通用户完整授权，保留未列出的用户。仅更新操作权限请用 zfile_user_permissions_batch",
                        ADMIN_WRITE, input()
                                .integer("storageId", null, 1, Integer.MAX_VALUE)
                                .objectArray("userPermissionList", "每名用户一条完整授权，不支持配置限速的方向传 null", STORAGE_GRANT)
                                .required("storageId", "userPermissionList")
                                .validateBranch(args -> {
                                    if (args.get("userPermissionList").isEmpty()) {
                                        throw new InvalidArguments("请至少指定一名用户");
                                    }
                                    validateGrantRows(args.get("userPermissionList"), "userId");
                                }),
                        args -> {
                            var payload = args.deepCopy();
                            payload.set("storageSourceId", payload.remove("storageId"));
                            grants.saveOrdinaryUserPermissions(binding.validated(payload, SaveStorageUserPermissionRequest.class));
                            return ok();
                        }),
                destructiveWriteTool("user_permissions_batch", "批量调整普通用户已有的存储源授权，保留根目录与限速。缺少任一授权记录时整批拒绝",
                        ADMIN_WRITE, input()
                                .integerArray("userIds", "普通用户 ID 列表，不能为空")
                                .integerArray("storageIds", "存储源 ID 列表，每个用户都将调整所有指定存储源")
                                .choice("operation", "增加、移除或完全替换操作权限", "ADD", "REMOVE", "REPLACE")
                                .stringArray("permissions", "与 templateId 二选一。REPLACE 时空数组会清空操作权限")
                                .integer("templateId", "与 permissions 二选一，应用此模板的权限列表", 1, Integer.MAX_VALUE)
                                .bool("enableAccess", "true 同时开启存储源访问，false 保持原状态。REMOVE 只能传 false")
                                .required("userIds", "storageIds", "operation", "enableAccess")
                                .validateBranch(McpPermissionTools::validateBatch),
                        this::changePermissions));
    }

    static void validateGrantRows(JsonNode rows, String id) {
        var ids = new HashSet<Integer>();
        for (var row : rows) {
            if (!ids.add(row.get(id).intValue())) {
                throw new InvalidArguments("授权列表中存在重复的 " + id + "：" + row.get(id).intValue());
            }
            validatePermissions(row.get("permissions"));
        }
    }

    static void validatePermissions(JsonNode values) {
        for (var permission : values) {
            if (!PermissionCatalogService.ACTIVE_PERMISSIONS.contains(permission.stringValue())) {
                throw new InvalidArguments("包含未知或已废弃的操作权限，请查看 zfile_permission_list");
            }
        }
    }

    private static void validateBatch(ObjectNode args) {
        if (args.has("permissions") == args.has("templateId")) {
            throw new InvalidArguments("必须且只能指定 permissions 或 templateId 之一");
        }
        var users = args.get("userIds");
        var stores = args.get("storageIds");
        if (users.isEmpty() || users.valueStream().anyMatch(id -> id.intValue() <= UserConstant.ANONYMOUS_ID)
                || stores.isEmpty() || stores.valueStream().anyMatch(id -> id.intValue() <= 0)) {
            throw new InvalidArguments("请指定有效的普通用户和存储源 ID");
        }
        String operation = args.get("operation").stringValue();
        if ("REMOVE".equals(operation) && args.get("enableAccess").booleanValue()) {
            throw new InvalidArguments("移除权限时不能同时启用访问");
        }
        if (args.has("permissions")) {
            if (!"REPLACE".equals(operation) && args.get("permissions").isEmpty()) {
                throw new InvalidArguments("仅 REPLACE 允许传空权限列表");
            }
            validatePermissions(args.get("permissions"));
        }
    }

    private Object changePermissions(ObjectNode args) {
        if (args.has("templateId")) {
            var template = templates.requireTemplate(requireInt(args, "templateId"));
            args = args.deepCopy().without("templateId");
            args.set("permissions", JsonUtil.toJsonNode(template.getPermissions()));
        }
        grants.batchChangePermissions(binding.validated(args, BatchUserPermissionRequest.class));
        return ok();
    }

}