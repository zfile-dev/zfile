package im.zhaojun.zfile.module.mcp.tool;

import im.zhaojun.zfile.module.mcp.McpInput;
import im.zhaojun.zfile.module.mcp.McpProtocolHandler.InvalidArguments;
import im.zhaojun.zfile.module.mcp.McpToolDefinition;
import im.zhaojun.zfile.module.mcp.extension.McpToolContributor;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.request.PatchAdminProfileRequest;
import im.zhaojun.zfile.module.user.model.request.PatchUserRequest;
import im.zhaojun.zfile.module.user.model.request.QueryUserRequest;
import im.zhaojun.zfile.module.user.model.request.SaveUserRequest;
import im.zhaojun.zfile.module.user.service.UserCommandService;
import im.zhaojun.zfile.module.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;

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

    private static final McpInput USER_STORAGE_GRANT_INPUT = titled("userStorageGrant")
            .integer("storageSourceId", "存储源 ID", 1, Integer.MAX_VALUE)
            .string("rootPath", "该用户在此存储源的根目录路径")
            .bool("enable", "是否允许访问该存储源")
            .integer("proxyLimitSpeed", "代理下载限速（KB/s），0 表示不限", 0, Integer.MAX_VALUE)
            .integer("proxyUploadLimitSpeed", "代理上传限速（KB/s），0 表示不限", 0, Integer.MAX_VALUE)
            .stringArray("permissions", "授予该存储源的操作权限列表")
            .required("storageSourceId");

    private static final McpInput ADMIN_PROFILE_FIELDS = titled("adminProfileFields")
            .string("nickname", "管理员昵称")
            .stringArray("defaultPermissions", "新增存储源时的默认权限列表")
            .objectArray("userStorageSourceList", "管理员存储源授权列表（省略保留原授权，空数组清空）", USER_STORAGE_GRANT_INPUT)
            .string("adminLoginRedirect", "管理员登录后默认跳转路径")
            .requireNonEmpty();

    private static final McpInput NORMAL_USER_FIELDS = titled("normalUserFields")
            .nonBlankString("username", "用户名（新建时必填）")
            .string("nickname", "用户昵称")
            .string("email", "邮箱地址")
            .bool("emailVerified", "邮箱是否已验证")
            .string("password", "设置或重置普通用户密码")
            .bool("enable", "是否启用该用户")
            .stringArray("defaultPermissions", "新增存储源时的默认权限列表")
            .objectArray("userStorageSourceList", "存储源授权列表（更新时省略保留原授权，空数组清空）", USER_STORAGE_GRANT_INPUT)
            .requireNonEmpty();

    private final UserService userService;

    private final UserCommandService userCommandService;

    private final McpRequestBinding requestBinding;

    @Override
    public List<McpToolDefinition> tools() {
        McpInput userIdInput = input()
                .integer("id", "用户 ID", 1, Integer.MAX_VALUE)
                .required("id");
        return List.of(
                readTool("user_list", "按关键字、启用状态与排序条件查询用户列表",
                        ADMIN_READ, input()
                                .string("keyword", "按用户名、昵称或邮箱模糊搜索")
                                .bool("enable", "按启用状态筛选")
                                .string("sortField", "排序字段")
                                .bool("sortAsc", "是否升序排序"),
                        arguments -> userService.listUserDetail(
                                requestBinding.validated(arguments, QueryUserRequest.class))),
                readTool("user_get", "查询指定用户的详细信息与存储源授权",
                        ADMIN_READ, userIdInput,
                        arguments -> userService.getUserDetailById(requireInt(arguments, "id"))),
                writeTool("user_save",
                        "创建普通用户或局部更新用户。更新内置管理员（id=1）仅允许修改 nickname、defaultPermissions、userStorageSourceList、adminLoginRedirect",
                        ADMIN_WRITE, input()
                                .integer("id", "可选：更新已有用户时传入用户 ID，省略表示新建普通用户", 1, Integer.MAX_VALUE)
                                .anyOfObject("fields", "要写入的用户字段，内置管理员（id=1）仅接受安全资料字段",
                                        List.of(NORMAL_USER_FIELDS, ADMIN_PROFILE_FIELDS))
                                .required("fields"),
                        this::saveUser),
                writeTool("user_toggle", "启用或停用普通用户（内置管理员不可禁用）",
                        ADMIN_WRITE, input()
                                .integer("id", "用户 ID", 1, Integer.MAX_VALUE)
                                .bool("enable", "true 为启用，false 为停用")
                                .required("id", "enable"),
                        this::toggleUser),
                destructiveWriteTool("user_delete", "删除普通用户（内置管理员与匿名用户不可删除）",
                        ADMIN_WRITE, userIdInput, this::deleteUser));
    }

    private Object saveUser(ObjectNode arguments) {
        ObjectNode fields = requireObject(arguments, "fields");
        Integer id = arguments.has("id") ? requireInt(arguments, "id") : null;
        if (UserConstant.ADMIN_ID.equals(id)) {
            ADMIN_PROFILE_FIELDS.validate(fields, "fields");
            PatchAdminProfileRequest patch = requestBinding.validated(fields, PatchAdminProfileRequest.class, "fields");
            userCommandService.patchAdminProfile(patch);
            return idResult(id);
        }
        NORMAL_USER_FIELDS.validate(fields, "fields");
        if (id != null) {
            PatchUserRequest patch = requestBinding.validated(fields, PatchUserRequest.class, "fields");
            return idResult(userService.patchUser(id, patch).getId());
        }
        SaveUserRequest createRequest = requestBinding.validated(fields, SaveUserRequest.class, "fields");
        if (createRequest.getUsername() == null || createRequest.getUsername().isBlank()) {
            throw new InvalidArguments("缺少参数 fields.username");
        }
        return idResult(userService.saveOrUpdate(createRequest).getId());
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