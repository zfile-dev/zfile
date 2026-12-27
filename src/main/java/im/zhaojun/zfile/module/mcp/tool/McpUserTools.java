package im.zhaojun.zfile.module.mcp.tool;

import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.mcp.McpInput;
import im.zhaojun.zfile.module.mcp.McpProtocolHandler.InvalidArguments;
import im.zhaojun.zfile.module.mcp.McpToolDefinition;
import im.zhaojun.zfile.module.mcp.extension.McpToolContributor;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.request.BatchLoginPolicyRequest;
import im.zhaojun.zfile.module.user.model.request.CopyUserRequest;
import im.zhaojun.zfile.module.user.model.request.PatchAdminProfileRequest;
import im.zhaojun.zfile.module.user.model.request.PatchUserRequest;
import im.zhaojun.zfile.module.user.model.request.QueryUserRequest;
import im.zhaojun.zfile.module.user.model.request.SaveUserRequest;
import im.zhaojun.zfile.module.user.service.UserCommandService;
import im.zhaojun.zfile.module.user.service.UserService;
import im.zhaojun.zfile.module.storage.service.StorageSourceCapabilityService;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static im.zhaojun.zfile.module.mcp.McpInput.input;
import static im.zhaojun.zfile.module.mcp.McpInput.requireInt;
import static im.zhaojun.zfile.module.mcp.McpInput.requireObject;
import static im.zhaojun.zfile.module.mcp.McpInput.titled;
import static im.zhaojun.zfile.module.mcp.McpScope.ADMIN_READ;
import static im.zhaojun.zfile.module.mcp.McpScope.ADMIN_WRITE;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.destructiveWriteTool;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.idResult;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.ok;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.readTool;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.writeTool;

/**
 * 用户查询、创建、局部更新、启停与删除工具。
 */
@Component
@RequiredArgsConstructor
class McpUserTools implements McpToolContributor {

    private static final String LOGIN_POLICY = "inherit 表示继承，或以英文逗号分隔 password、email、passkey、sso:应用ID，不可重复";

    private static final McpInput USER_STORAGE_GRANT_INPUT = titled("userStorageGrant")
            .integer("storageId", null, 1, Integer.MAX_VALUE)
            .nonBlankString("rootPath", "授权根目录，/ 表示允许访问整个存储源")
            .bool("enable", "是否允许访问该存储源")
            .integer("proxyLimitSpeed", "代理下载限速（KB/s），0 表示不限，能力未知时传 null 保留现值", 0, Integer.MAX_VALUE)
            .integer("proxyUploadLimitSpeed", "代理上传限速（KB/s），0 表示不限，能力未知时传 null 保留现值", 0, Integer.MAX_VALUE)
            .stringArray("permissions", "授予该存储源的操作权限列表")
            .allowNull("proxyLimitSpeed", "proxyUploadLimitSpeed")
            .required("storageId", "rootPath", "enable", "permissions", "proxyLimitSpeed", "proxyUploadLimitSpeed");

    private static final McpInput ADMIN_PROFILE_FIELDS = titled("adminProfileFields")
            .string("nickname", "管理员昵称")
            .stringArray("defaultPermissions", "新增存储源时的默认权限列表")
            .objectArray("userStorageSourceList", "管理员存储源授权列表（默认合并列出的完整授权，空数组仅在 replace 模式清空）", USER_STORAGE_GRANT_INPUT)
            .string("adminLoginRedirect", "管理员登录后默认跳转路径")
            .requireNonEmpty();

    private static final McpInput NORMAL_USER_FIELDS = titled("normalUserFields")
            .nonBlankString("username", "用户名（新建时必填）")
            .string("nickname", null)
            .string("email", null)
            .bool("emailVerified", "邮箱是否已验证")
            .string("password", "设置或重置普通用户密码。新增时跟随系统且全站开启密码登录，或自定义方式包含 password 时必填")
            .nonBlankString("loginPolicy", LOGIN_POLICY)
            .bool("enable", null)
            .stringArray("defaultPermissions", "新增存储源时的默认权限列表")
            .objectArray("userStorageSourceList", "存储源授权列表（更新时默认合并列出的完整授权，空数组仅在 replace 模式清空）", USER_STORAGE_GRANT_INPUT)
            .requireNonEmpty();

    private final UserService userService;

    private final UserCommandService userCommandService;

    private final McpRequestBinding requestBinding;

    private final StorageSourceService storages;

    private final StorageSourceCapabilityService capabilities;

    @Override
    public List<McpToolDefinition> tools() {
        McpInput userIdInput = input()
                .integer("id", "用户 ID", 1, Integer.MAX_VALUE)
                .required("id");
        return List.of(
                readTool("user_list", "按关键字、启用状态与排序条件查询用户列表",
                        ADMIN_READ, McpToolFactory.window(input()
                                .string("keyword", "用户名、昵称或邮箱")
                                .bool("enable", null)
                                .choice("orderBy", "默认 id", "id", "username", "enable", "createTime")
                                .choice("orderDirection", "默认 asc", "asc", "desc"),
                                List.of("id", "username", "nickname", "email", "enable", "createTime", "loginPolicy",
                                        "userStorageSourceList", "defaultPermissions", "twoFaEnabled", "ldapManaged",
                                        "emailVerified", "passkeyCount", "ssoBindingCount", "ssoProviders")),
                        args -> {
                            var query = new QueryUserRequest();
                            query.setKeyword(args.path("keyword").stringValue(null));
                            if (args.has("enable")) {
                                query.setEnable(args.get("enable").booleanValue());
                            }
                            query.setSortField(args.path("orderBy").stringValue("id"));
                            query.setSortAsc("asc".equals(args.path("orderDirection").stringValue("asc")));
                            var result = McpToolFactory.windowResult(args, userService.listUserDetail(query));
                            result.get("items").forEach(row -> normalizeGrantIds((ObjectNode) row));
                            return result;
                        }),
                readTool("user_get", "查询指定用户的详细信息与存储源授权",
                        ADMIN_READ, userIdInput,
                        args -> normalizeGrantIds((ObjectNode) JsonUtil.toJsonNode(userService.getUserDetailById(requireInt(args, "id"))))),
                destructiveWriteTool("user_save",
                        "创建普通用户或局部更新用户。更新内置管理员（id=1）仅允许修改 nickname、defaultPermissions、userStorageSourceList、adminLoginRedirect",
                        ADMIN_WRITE, input()
                                .integer("id", "可选：更新已有用户时传入用户 ID，省略表示新建普通用户", 1, Integer.MAX_VALUE)
                                .choice("grantMode", "更新授权时默认 merge，replace 将移除未列出的全部授权", "merge", "replace")
                                .anyOfObject("fields", "要写入的用户字段，内置管理员（id=1）仅接受安全资料字段",
                                        List.of(NORMAL_USER_FIELDS, ADMIN_PROFILE_FIELDS))
                                .required("fields")
                                .validateBranch(McpUserTools::validateUserFields),
                        this::saveUser),
                destructiveWriteTool("user_copy", "复制普通用户、登录策略、存储源授权与规则。省略新密码时沿用源用户凭据，不复制邮箱或 MCP 密钥",
                        ADMIN_WRITE, input()
                                .integer("fromId", "普通用户 ID", 3, Integer.MAX_VALUE)
                                .nonBlankString("toUsername", null)
                                .nonBlankString("toNickname", null)
                                .string("toPassword", "可选的新密码，留空时沿用源用户凭据")
                                .required("fromId", "toUsername", "toNickname"),
                        args -> idResult(userService.copy(requestBinding.validated(args, CopyUserRequest.class)))),
                destructiveWriteTool("user_login_policy_batch", "统一设置一个或多个本地普通用户的登录方式，限制登录可能使已有会话失效",
                        ADMIN_WRITE, input()
                                .integerArray("userIds", "普通用户 ID 列表，不能为空")
                                .nonBlankString("loginPolicy", LOGIN_POLICY)
                                .required("userIds", "loginPolicy"),
                        args -> {
                            var request = requestBinding.validated(args, BatchLoginPolicyRequest.class);
                            userCommandService.updateLoginPolicies(request.userIds(), request.loginPolicy());
                            return ok();
                        }),
                writeTool("user_toggle", "启用或停用普通用户（内置管理员不可禁用）",
                        ADMIN_WRITE, input()
                                .integer("id", "用户 ID", 1, Integer.MAX_VALUE)
                                .bool("enable", "true 为启用，false 为停用")
                                .required("id", "enable"),
                        this::toggleUser),
                destructiveWriteTool("user_delete", "删除普通用户（内置管理员与匿名用户不可删除）",
                        ADMIN_WRITE, userIdInput, this::deleteUser));
    }

    private static ObjectNode normalizeGrantIds(ObjectNode user) {
        for (var grant : user.path("userStorageSourceList")) {
            if (grant instanceof ObjectNode row && row.has("storageSourceId")) {
                row.set("storageId", row.remove("storageSourceId"));
            }
        }
        return user;
    }

    private static void validateUserFields(ObjectNode arguments) {
        ObjectNode fields = requireObject(arguments, "fields");
        Integer id = arguments.has("id") ? requireInt(arguments, "id") : null;
        if (arguments.has("grantMode") && (id == null || !fields.has("userStorageSourceList"))) {
            throw new InvalidArguments("grantMode 只能用于更新已有用户的存储源授权");
        }
        boolean admin = UserConstant.ADMIN_ID.equals(id);
        (admin ? ADMIN_PROFILE_FIELDS : NORMAL_USER_FIELDS).validate(fields, "fields");
        if (id == null && !fields.has("username")) {
            throw InvalidArguments.missing(List.of("fields.username"));
        }
        McpPermissionTools.validatePermissions(fields.path("defaultPermissions"));
        McpPermissionTools.validateGrantRows(fields.path("userStorageSourceList"), "storageId");
    }

    private Object saveUser(ObjectNode arguments) {
        ObjectNode fields = requireObject(arguments, "fields").deepCopy();
        Integer id = arguments.has("id") ? requireInt(arguments, "id") : null;
        var warnings = new ArrayList<String>();
        for (var row : fields.path("userStorageSourceList")) {
            var grant = (ObjectNode) row;
            int storageId = grant.remove("storageId").intValue();
            grant.put("storageSourceId", storageId);
            if (storages.findById(storageId) == null) {
                throw new InvalidArguments("存储源不存在：" + storageId);
            }
            boolean download = row.hasNonNull("proxyLimitSpeed");
            boolean upload = row.hasNonNull("proxyUploadLimitSpeed");
            var limits = capabilities.proxyLimits(storageId);
            limits.requireSupported(download, upload);
            if (id != null && (limits.download() == null || limits.upload() == null)) {
                String direction = limits.download() != null ? "上传" : limits.upload() != null ? "下载" : "上传和下载";
                warnings.add("存储源 " + storageId + " 无法确认" + direction + "限速能力，已保留该方向原有限速");
            }
        }
        boolean replace = "replace".equals(arguments.path("grantMode").stringValue(""));
        if (UserConstant.ADMIN_ID.equals(id)) {
            PatchAdminProfileRequest patch = requestBinding.validated(fields, PatchAdminProfileRequest.class, "fields");
            patch.setReplaceStoragePermissions(replace);
            userCommandService.patchAdminProfile(patch);
        } else if (id != null) {
            PatchUserRequest patch = requestBinding.validated(fields, PatchUserRequest.class, "fields");
            patch.setReplaceStoragePermissions(replace);
            userService.patchUser(id, patch);
        } else {
            SaveUserRequest request = requestBinding.validated(fields, SaveUserRequest.class, "fields");
            return idResult(userService.saveOrUpdate(request).getId());
        }
        return warnings.isEmpty() ? idResult(id) : Map.of("id", id, "warnings", warnings);
    }

    private Object toggleUser(ObjectNode arguments) {
        userCommandService.updateUserEnable(requireInt(arguments, "id"), arguments.get("enable").booleanValue());
        return ok();
    }

    private Object deleteUser(ObjectNode arguments) {
        userCommandService.deleteById(requireInt(arguments, "id"));
        return ok();
    }

}