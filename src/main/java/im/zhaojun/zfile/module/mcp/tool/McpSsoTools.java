package im.zhaojun.zfile.module.mcp.tool;

import im.zhaojun.zfile.module.mcp.McpInput;
import im.zhaojun.zfile.module.mcp.McpToolDefinition;
import im.zhaojun.zfile.module.mcp.extension.McpToolContributor;
import im.zhaojun.zfile.module.sso.model.entity.SsoConfig;
import im.zhaojun.zfile.module.sso.model.request.PatchSsoConfigRequest;
import im.zhaojun.zfile.module.sso.service.OidcDiscoveryService;
import im.zhaojun.zfile.module.sso.service.SsoCommandService;
import im.zhaojun.zfile.module.sso.service.SsoQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;

import static im.zhaojun.zfile.module.mcp.McpInput.input;
import static im.zhaojun.zfile.module.mcp.McpInput.requireInt;
import static im.zhaojun.zfile.module.mcp.McpInput.requireObject;
import static im.zhaojun.zfile.module.mcp.McpInput.requireString;
import static im.zhaojun.zfile.module.mcp.McpScope.ADMIN_READ;
import static im.zhaojun.zfile.module.mcp.McpScope.ADMIN_WRITE;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.destructiveWriteTool;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.idResult;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.ok;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.readTool;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.writeTool;

/**
 * SSO 单点登录服务商配置与 OIDC Discovery 工具。
 */
@Component
@RequiredArgsConstructor
class McpSsoTools implements McpToolContributor {

    private static final McpInput SSO_FIELDS_INPUT = input()
            .nonBlankString("provider", "服务商唯一简称，仅含字母、数字、-、_")
            .nonBlankString("name", "登录页显示名称")
            .nonBlankString("icon", "图标 URL、SVG 或 Base64")
            .string("clientId", "OAuth2/OIDC Client ID")
            .string("clientSecret", "OAuth2/OIDC Client Secret")
            .string("weworkCorpId", "企业微信企业 ID")
            .string("weworkAgentId", "企业微信应用 ID")
            .string("weworkCorpSecret", "企业微信应用密钥")
            .string("authUrl", "授权端点 URL")
            .string("tokenUrl", "Token 端点 URL")
            .string("userInfoUrl", "用户信息端点 URL")
            .string("scope", "授权范围（OIDC 须含 openid）")
            .choice("protocolType", null, "OIDC", "OAUTH2", "WEWORK", "DINGTALK")
            .string("issuer", "OIDC Issuer")
            .string("discoveryUrl", "OIDC Discovery URL")
            .string("jwksUrl", "OIDC JWK Set 地址")
            .string("subjectField", "OAuth2 外部唯一 ID 字段路径")
            .string("displayNameField", "外部显示名称字段路径")
            .string("usernameField", "外部用户名字段路径")
            .string("emailField", "外部邮箱字段路径")
            .choice("unboundPolicy", null, "BIND_ONLY", "JIT_CREATE", "REJECT")
            .nonBlankString("defaultLoginPolicy", "新用户登录策略，inherit 或含 current 的英文逗号分隔列表，可选 password、email、passkey、sso:应用ID")
            .bool("identityConfigConfirmed", "是否已确认外部身份映射配置")
            .bool("enabled", "是否启用该登录方式")
            .requireNonEmpty();

    private final SsoQueryService ssoQueryService;

    private final SsoCommandService ssoCommandService;

    private final OidcDiscoveryService oidcDiscoveryService;

    private final McpRequestBinding requestBinding;

    @Override
    public List<McpToolDefinition> tools() {
        return List.of(
                readTool("sso_list", "读取全部 SSO 服务商配置（敏感密钥已脱敏）",
                        ADMIN_READ, McpToolFactory.window(input(), List.of("id", "provider", "name", "enabled", "protocolType",
                                "issuer", "scope", "defaultLoginPolicy", "unboundPolicy", "orderNum")),
                        args -> McpToolFactory.windowResult(args, ssoQueryService.list())),
                writeTool("sso_save", "创建或局部更新 SSO 服务商配置；传入 id 时省略的属性保留原值",
                        ADMIN_WRITE, input()
                                .integer("id", "可选：编辑已有配置时传入 ID，省略表示新建", 1, Integer.MAX_VALUE)
                                .object("fields", "要写入的 SSO 服务商字段", SSO_FIELDS_INPUT)
                                .required("fields"),
                        this::saveProvider),
                destructiveWriteTool("sso_delete", "删除指定 SSO 服务商配置",
                        ADMIN_WRITE, input()
                                .integer("id", "SSO 配置 ID", 1, Integer.MAX_VALUE)
                                .required("id"),
                        this::deleteProvider),
                writeTool("sso_discover", "从指定 URL 拉取 OIDC Discovery 文档",
                        ADMIN_WRITE, input()
                                .nonBlankString("url", "OIDC Issuer 或 .well-known/openid-configuration 地址")
                                .required("url"),
                        arguments -> oidcDiscoveryService.discover(requireString(arguments, "url"))));
    }

    private Object saveProvider(ObjectNode arguments) {
        ObjectNode fields = requireObject(arguments, "fields");
        if (arguments.has("id")) {
            int id = requireInt(arguments, "id");
            PatchSsoConfigRequest patch = requestBinding.read(fields, PatchSsoConfigRequest.class, "fields");
            return idResult(ssoCommandService.patch(id, patch).getId());
        }
        SsoConfig config = requestBinding.validated(fields, SsoConfig.class, "fields");
        return idResult(ssoCommandService.saveOrUpdate(config).getId());
    }

    private Object deleteProvider(ObjectNode arguments) {
        ssoCommandService.deleteProvider(requireInt(arguments, "id"));
        return ok();
    }

}