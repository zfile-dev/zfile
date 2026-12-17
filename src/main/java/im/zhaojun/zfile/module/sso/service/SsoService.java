package im.zhaojun.zfile.module.sso.service;

import cn.hutool.core.util.BooleanUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import im.zhaojun.zfile.core.config.ZFileProperties;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.ErrorPageBizException;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.sso.model.entity.SsoConfig;
import im.zhaojun.zfile.module.sso.model.entity.UserSsoBinding;
import im.zhaojun.zfile.module.sso.model.credential.SsoTestCredential;
import im.zhaojun.zfile.module.sso.model.credential.SsoCredentialPurpose;
import im.zhaojun.zfile.module.sso.model.enums.SsoAuthorizationIntent;
import im.zhaojun.zfile.module.sso.model.enums.SsoProtocolType;
import im.zhaojun.zfile.module.sso.model.enums.SsoUnboundPolicy;
import im.zhaojun.zfile.module.sso.model.identity.ExternalIdentity;
import im.zhaojun.zfile.module.sso.model.response.SsoTestResult;
import im.zhaojun.zfile.module.sso.model.transaction.SsoAuthorizationTransaction;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.request.PasskeyLoginRequest;
import im.zhaojun.zfile.module.user.model.request.UserLoginRequest;
import im.zhaojun.zfile.module.user.model.result.PasskeyAssertionOptionsResult;
import im.zhaojun.zfile.module.user.service.ExternalAccountPolicy;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import im.zhaojun.zfile.module.user.service.login.LoginService;
import im.zhaojun.zfile.module.user.service.login.PasskeyLoginService;
import im.zhaojun.zfile.module.user.service.login.PasswordTransferCryptoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 单点登录与外部账号绑定编排服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SsoService {

    private static final String REDIRECT_URI = "/sso/{}/login/callback";

    private final SsoQueryService ssoQueryService;

    private final SystemConfigService systemConfigService;

    private final SsoAuthorizationTransactionService authorizationTransactionService;

    private final ExternalIdentityServiceRegistry identityServiceRegistry;

    private final UserSsoBindingService userSsoBindingService;

    private final SsoLoginFlowService loginFlowService;

    private final UserQueryService userQueryService;

    private final LoginService loginService;

    private final PasskeyLoginService passkeyLoginService;

    private final PasswordTransferCryptoService passwordTransferCryptoService;

    private final AuditLogService auditLogService;

    private final SsoOneTimeCredentialService oneTimeCredentialService;

    private final ZFileProperties zFileProperties;

    private final ExternalAccountPolicy externalAccountPolicy;

    /**
     * 创建登录授权事务并返回服务商授权地址。
     *
     * @param   provider
     *          SSO 服务商简称
     * @return  授权地址
     */
    public String startLogin(String provider) {
        SsoConfig config = requireUsableConfig(provider);
        SsoAuthorizationTransaction transaction = authorizationTransactionService.create(
                config, SsoAuthorizationIntent.LOGIN, null);
        return buildAuthRedirectUrl(config, transaction);
    }

    /**
     * 使用已保存的 SSO 配置发起管理员测试登录。
     *
     * @param   configId
     *          SSO 配置 ID
     * @return  授权地址
     */
    public String startTestLogin(Integer configId) {
        SsoConfig config = ssoQueryService.list().stream()
                .filter(item -> Objects.equals(item.getId(), configId))
                .findFirst()
                .orElseThrow(() -> new ErrorPageBizException(ErrorCode.BIZ_NOT_FOUND, "SSO 配置不存在"));
        config = requireUsableConfig(config.getProvider());
        SsoAuthorizationTransaction transaction = authorizationTransactionService.create(
                config, SsoAuthorizationIntent.TEST, null);
        return buildAuthRedirectUrl(config, transaction);
    }

    /**
     * 通过本地账号安全验证后创建主动绑定授权事务。
     *
     * @param   provider
     *          SSO 服务商简称
     * @param   userId
     *          当前用户 ID
     * @param   stepUpRequest
     *          本地账号安全验证信息
     * @return  授权地址
     */
    public String startBinding(String provider, Integer userId, UserLoginRequest stepUpRequest) {
        verifyStepUp(userId, stepUpRequest);
        return startBindingAfterVerification(provider, userId);
    }

    /**
     * 创建当前用户安全验证所需的 Passkey 认证选项。
     *
     * @param   userId
     *          当前用户 ID
     * @return  Passkey 认证选项
     */
    public PasskeyAssertionOptionsResult startPasskeyStepUp(Integer userId) {
        User user = requireStepUpUser(userId);
        return passkeyLoginService.startAssertion(user.getUsername());
    }

    /**
     * 使用 Passkey 验证当前用户后发起外部账号绑定。
     *
     * @param   provider
     *          服务商标识
     * @param   userId
     *          当前用户 ID
     * @param   request
     *          Passkey 认证信息
     * @return  服务商授权地址
     */
    public String startBindingWithPasskey(String provider, Integer userId, PasskeyLoginRequest request) {
        verifyPasskeyStepUp(userId, request);
        return startBindingAfterVerification(provider, userId);
    }

    private String startBindingAfterVerification(String provider, Integer userId) {
        SsoConfig config = requireUsableConfig(provider);
        SsoAuthorizationTransaction transaction = authorizationTransactionService.create(
                config, SsoAuthorizationIntent.BIND, userId);
        return buildAuthRedirectUrl(config, transaction);
    }

    /**
     * 处理 OAuth/OIDC 回调并返回前端中转页地址。
     *
     * @param   provider
     *          SSO 服务商简称
     * @param   code
     *          授权码
     * @param   state
     *          授权事务 state
     * @return  前端中转页地址
     */
    public String callbackHandler(String provider, String code, String state) {
        if (StrUtil.isBlank(code)) {
            throw new ErrorPageBizException(ErrorCode.BIZ_SSO_AUTH_TRANSACTION_INVALID);
        }
        SsoAuthorizationTransaction transaction = authorizationTransactionService.consume(state, provider);
        SsoConfig config = requireUsableConfig(provider);
        if (!Objects.equals(config.getId(), transaction.ssoConfigId())) {
            throw new ErrorPageBizException(ErrorCode.BIZ_SSO_AUTH_TRANSACTION_INVALID);
        }

        try {
            String redirectUri = buildRedirectUri(provider);
            if (transaction.intent() == SsoAuthorizationIntent.TEST) {
                SsoTestResult result = identityServiceRegistry.get(config.getProtocolType())
                        .authenticateDebug(config, transaction, code, redirectUri);
                String testCode = oneTimeCredentialService.create(SsoCredentialPurpose.TEST_RESULT,
                        new SsoTestCredential(result), 120);
                return buildFrontTestRedirectUrl(testCode);
            }
            ExternalIdentity identity = identityServiceRegistry.get(config.getProtocolType())
                    .authenticate(config, transaction, code, redirectUri);
            String callbackCode = transaction.intent() == SsoAuthorizationIntent.BIND
                    ? completeActiveBinding(transaction, identity)
                    : completeLogin(config, identity);
            return buildFrontRedirectUrl(callbackCode);
        } catch (RuntimeException e) {
            String failureMessage = LogSanitizer.sanitizeAuditMessage(
                    e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            // HTTP 异常链可能包含凭证接口的原始响应，日志只保留脱敏后的失败原因。
            log.warn("SSO 回调处理失败, provider: {}, stage: CALLBACK, exception: {}, message: {}",
                    provider, e.getClass().getSimpleName(), failureMessage);
            auditLogService.fail(AuditLogActionEnum.LOGIN_FAIL, "SSO", config.getId(), provider,
                    "SSO 外部身份认证失败",
                    Map.of("method", "SSO", "stage", "CALLBACK",
                            "message", failureMessage));
            throw e;
        }
    }

    /**
     * 兑换管理员测试登录结果。
     *
     * @param   code
     *          一次性测试凭证
     * @return  外部身份及原始接口数据
     */
    public SsoTestResult exchangeTestResult(String code) {
        SsoTestCredential credential = oneTimeCredentialService.consume(
                code, SsoCredentialPurpose.TEST_RESULT, SsoTestCredential.class);
        if (credential == null) {
            throw new BizException(ErrorCode.BIZ_SSO_AUTH_TRANSACTION_INVALID);
        }
        return credential.result();
    }

    /**
     * 完成本地安全验证后解绑自己的外部账号。
     *
     * @param   userId
     *          当前用户 ID
     * @param   bindingId
     *          绑定 ID
     * @param   stepUpRequest
     *          本地账号安全验证信息
     */
    public void unbind(Integer userId, Integer bindingId, UserLoginRequest stepUpRequest) {
        verifyStepUp(userId, stepUpRequest);
        userSsoBindingService.unbind(userId, bindingId);
    }

    /**
     * 使用 Passkey 验证当前用户后解绑外部账号。
     *
     * @param   userId
     *          当前用户 ID
     * @param   bindingId
     *          绑定 ID
     * @param   request
     *          Passkey 认证信息
     */
    public void unbindWithPasskey(Integer userId, Integer bindingId, PasskeyLoginRequest request) {
        verifyPasskeyStepUp(userId, request);
        userSsoBindingService.unbind(userId, bindingId);
    }

    private String completeActiveBinding(SsoAuthorizationTransaction transaction, ExternalIdentity identity) {
        Integer targetUserId = transaction.targetUserId();
        User user = userQueryService.getById(targetUserId);
        if (!User.isEnabled(user)) {
            throw new ErrorPageBizException(ErrorCode.BIZ_USER_DISABLED);
        }
        UserSsoBinding existing = userSsoBindingService.findVerified(identity);
        if (existing != null && !Objects.equals(existing.getUserId(), targetUserId)) {
            throw new ErrorPageBizException(ErrorCode.BIZ_SSO_BINDING_CONFLICT);
        }
        if (existing == null) {
            rejectDemoSiteMutation();
            userSsoBindingService.bind(targetUserId, identity, "USER_ACTIVE");
        }
        return loginFlowService.createBindingSuccessCallbackCode(identity.provider());
    }

    private String completeLogin(SsoConfig config, ExternalIdentity identity) {
        UserSsoBinding binding = userSsoBindingService.findVerified(identity);
        if (binding != null) {
            User user = userQueryService.getById(binding.getUserId());
            if (!User.isEnabled(user)) {
                throw new ErrorPageBizException(ErrorCode.BIZ_USER_DISABLED);
            }
            userSsoBindingService.updateLoginInfo(binding, identity);
            return loginFlowService.createLoginCallbackCode(user.getId(), config.getId(), binding.getId());
        }

        SsoUnboundPolicy policy = config.getUnboundPolicy();
        if (policy == SsoUnboundPolicy.BIND_ONLY) {
            return loginFlowService.createBindingRequiredCallbackCode(identity);
        }
        if (policy == SsoUnboundPolicy.JIT_CREATE) {
            rejectDemoSiteMutation();
            UserSsoBindingTransactionService.JitCreateResult result = userSsoBindingService.jitCreate(identity);
            return loginFlowService.createLoginCallbackCode(
                    result.userId(), config.getId(), result.binding().getId());
        }
        throw new ErrorPageBizException(ErrorCode.BIZ_SSO_UNBOUND_REJECTED);
    }

    private void rejectDemoSiteMutation() {
        if (zFileProperties.isDemoSite()) {
            throw new ErrorPageBizException(ErrorCode.DEMO_SITE_DISABLE_OPERATOR);
        }
    }

    private void verifyStepUp(Integer userId, UserLoginRequest request) {
        User user = requireStepUpUser(userId);
        request.setUsername(user.getUsername());
        request.setPassword(passwordTransferCryptoService.decryptIfEncrypted(request.getPassword()));
        loginService.authenticate(request);
    }

    private void verifyPasskeyStepUp(Integer userId, PasskeyLoginRequest request) {
        requireStepUpUser(userId);
        PasskeyLoginService.PasskeyAuthentication authentication =
                passkeyLoginService.authenticateAssertion(request);
        if (!Objects.equals(authentication.user().getId(), userId)) {
            throw new BizException(ErrorCode.BIZ_PASSKEY_AUTH_FAILED);
        }
    }

    private User requireStepUpUser(Integer userId) {
        externalAccountPolicy.requireLocallyManaged(userId);
        User user = userQueryService.getById(userId);
        if (!User.isEnabled(user)) {
            throw new BizException(ErrorCode.BIZ_USER_DISABLED);
        }
        return user;
    }

    private SsoConfig requireUsableConfig(String provider) {
        SsoConfig config = ssoQueryService.getProvider(provider);
        if (ObjectUtil.isNull(config)) {
            throw new ErrorPageBizException(ErrorCode.BIZ_NOT_FOUND, "供应商: [" + provider + "] 不存在, 请检查配置");
        }
        if (BooleanUtil.isFalse(config.getEnabled())) {
            throw new ErrorPageBizException(ErrorCode.BIZ_SSO_PROVIDER_DISABLED);
        }
        if (!Boolean.TRUE.equals(config.getIdentityConfigConfirmed()) || config.getProtocolType() == null) {
            throw new ErrorPageBizException(ErrorCode.BIZ_SSO_CONFIG_UNCONFIRMED);
        }
        return config;
    }

    private String buildAuthRedirectUrl(SsoConfig config, SsoAuthorizationTransaction transaction) {
        if (config.getProtocolType() == SsoProtocolType.WEWORK) {
            Map<String, String> params = new LinkedHashMap<>();
            params.put("appid", config.getWeworkCorpId());
            params.put("agentid", config.getWeworkAgentId());
            params.put("redirect_uri", buildRedirectUri(config.getProvider()));
            params.put("response_type", "code");
            params.put("state", transaction.state());
            return WeComIdentityService.AUTHORIZE_URL + "?"
                    + RestClientSupport.toQueryParams(params) + "#wechat_redirect";
        }
        Map<String, String> params = new LinkedHashMap<>();
        params.put("response_type", "code");
        params.put("client_id", config.getClientId());
        params.put("redirect_uri", buildRedirectUri(config.getProvider()));
        params.put("state", transaction.state());
        if (config.getProtocolType() == SsoProtocolType.DINGTALK) {
            params.put("scope", DingTalkIdentityService.SCOPE);
            params.put("prompt", "consent");
            return DingTalkIdentityService.AUTHORIZE_URL + "?" + RestClientSupport.toQueryParams(params);
        }
        params.put("scope", config.getScope());
        params.put("code_challenge", authorizationTransactionService.createCodeChallenge(transaction.codeVerifier()));
        params.put("code_challenge_method", "S256");
        if (config.getProtocolType() == SsoProtocolType.OIDC) {
            params.put("nonce", transaction.nonce());
        }
        return config.getAuthUrl() + "?" + RestClientSupport.toQueryParams(params);
    }

    private String buildRedirectUri(String provider) {
        return systemConfigService.getAxiosFromDomainOrSetting() + StrUtil.format(REDIRECT_URI, provider);
    }

    private String buildFrontRedirectUrl(String callbackCode) {
        return StringUtils.concat(resolveFrontBaseUrl(), "/sso") + "?code=" + callbackCode;
    }

    private String buildFrontTestRedirectUrl(String callbackCode) {
        return StringUtils.concat(resolveFrontBaseUrl(), "/admin/sso") + "?testCode=" + callbackCode;
    }

    /**
     * 解析前端页面基础地址：优先使用 frontDomain，未配置时回退到后端地址（前后端同域部署）。
     *
     * @return  前端页面基础地址
     */
    private String resolveFrontBaseUrl() {
        String frontDomain = systemConfigService.getFrontDomain();
        return StringUtils.isBlank(frontDomain) ? systemConfigService.getAxiosFromDomainOrSetting() : frontDomain;
    }

}