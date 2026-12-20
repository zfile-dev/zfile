package im.zhaojun.zfile.module.sso.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.sso.model.credential.SsoCallbackCredential;
import im.zhaojun.zfile.module.sso.model.credential.SsoCredentialPurpose;
import im.zhaojun.zfile.module.sso.model.credential.SsoLoginCredential;
import im.zhaojun.zfile.module.sso.model.entity.SsoConfig;
import im.zhaojun.zfile.module.sso.model.entity.UserSsoBinding;
import im.zhaojun.zfile.module.sso.model.enums.SsoExchangeAction;
import im.zhaojun.zfile.module.sso.model.identity.ExternalIdentity;
import im.zhaojun.zfile.module.sso.model.request.SsoBindingConfirmRequest;
import im.zhaojun.zfile.module.sso.model.request.SsoPasskeyBindingConfirmRequest;
import im.zhaojun.zfile.module.sso.model.request.SsoSecondFactorRequest;
import im.zhaojun.zfile.module.sso.model.response.SsoExchangeResponse;
import im.zhaojun.zfile.module.sso.util.SsoEmailMaskUtils;
import im.zhaojun.zfile.module.user.constant.LoginType;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.entity.User2FA;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.request.UserLoginRequest;
import im.zhaojun.zfile.module.user.model.result.LoginResult;
import im.zhaojun.zfile.module.user.model.result.PasskeyAssertionOptionsResult;
import im.zhaojun.zfile.module.user.service.ExternalAccountPolicy;
import im.zhaojun.zfile.module.user.service.User2FAService;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import im.zhaojun.zfile.module.user.service.login.LoginParameterEnricher;
import im.zhaojun.zfile.module.user.service.login.LoginPolicy;
import im.zhaojun.zfile.module.user.service.login.LoginSecurityStateService;
import im.zhaojun.zfile.module.user.service.login.LoginService;
import im.zhaojun.zfile.module.user.service.login.PasskeyLoginService;
import im.zhaojun.zfile.module.user.service.login.PasswordTransferCryptoService;
import im.zhaojun.zfile.module.user.service.login.SessionLoginSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Objects;

/**
 * SSO 登录码兑换、首次绑定和本地 2FA 编排服务。
 */
@Service
@RequiredArgsConstructor
public class SsoLoginFlowService {

    private static final long CALLBACK_CODE_TIMEOUT_SECONDS = 60;

    private static final long PENDING_CREDENTIAL_TIMEOUT_SECONDS = 300;

    private final SsoOneTimeCredentialService credentialService;

    private final SsoQueryService ssoQueryService;

    private final UserSsoBindingService userSsoBindingService;

    private final UserQueryService userQueryService;

    private final User2FAService user2FAService;

    private final LoginService loginService;

    private final PasskeyLoginService passkeyLoginService;

    private final LoginSecurityStateService loginSecurityStateService;

    private final PasswordTransferCryptoService passwordTransferCryptoService;

    private final SessionLoginSupport sessionLoginSupport;

    private final AuditLogService auditLogService;

    private final ExternalAccountPolicy externalAccountPolicy;

    private final SystemConfigService systemConfigService;

    /**
     * 创建已绑定身份的回调中转码。
     *
     * @param   userId
     *          用户 ID
     * @param   ssoConfigId
     *          SSO 配置 ID
     * @param   bindingId
     *          绑定 ID
     * @return  中转码
     */
    public String createLoginCallbackCode(Integer userId, Integer ssoConfigId, Integer bindingId) {
        return createCallbackCode(SsoExchangeAction.LOGIN_SUCCESS,
                new SsoLoginCredential(userId, ssoConfigId, bindingId));
    }

    /**
     * 创建未绑定身份的回调中转码。
     *
     * @param   identity
     *          已验证外部身份
     * @return  中转码
     */
    public String createBindingRequiredCallbackCode(ExternalIdentity identity) {
        return createCallbackCode(SsoExchangeAction.BIND_REQUIRED, identity);
    }

    /**
     * 创建主动绑定成功的回调中转码。
     *
     * @param   provider
     *          服务商标识
     * @return  中转码
     */
    public String createBindingSuccessCallbackCode(String provider) {
        return createCallbackCode(SsoExchangeAction.BIND_SUCCESS, provider);
    }

    /**
     * 兑换 SSO 回调中转码。
     *
     * @param   code
     *          一次性中转码
     * @return  下一步动作
     */
    public SsoExchangeResponse exchange(String code) {
        SsoCallbackCredential callback = credentialService.consume(
                code, SsoCredentialPurpose.CALLBACK, SsoCallbackCredential.class);
        if (callback == null) {
            throw new BizException(ErrorCode.BIZ_SSO_AUTH_TRANSACTION_INVALID);
        }
        return switch (callback.action()) {
            case LOGIN_SUCCESS -> exchangeLogin((SsoLoginCredential) callback.payload());
            case BIND_REQUIRED -> exchangeBindingRequired((ExternalIdentity) callback.payload());
            case BIND_SUCCESS -> bindingSuccess(String.valueOf(callback.payload()));
            case SECOND_FACTOR_REQUIRED -> throw new BizException(ErrorCode.BIZ_SSO_AUTH_TRANSACTION_INVALID);
        };
    }

    /**
     * 认证本地账号并确认首次绑定。
     *
     * @param   request
     *          绑定确认请求
     * @return  登录结果动作
     */
    public SsoExchangeResponse confirmBinding(SsoBindingConfirmRequest request) {
        requirePendingBinding(request.getBindingToken());

        UserLoginRequest loginRequest = request.getLoginRequest();
        loginRequest.setPassword(passwordTransferCryptoService.decryptIfEncrypted(loginRequest.getPassword()));
        User user = loginService.authenticate(loginRequest);
        validateBindableUser(user);

        return completeBinding(request.getBindingToken(), user, loginRequest.getSessionExpireMinutes());
    }

    /**
     * 创建首次 SSO 登录绑定已有账号所需的 Passkey 认证选项。
     *
     * @param   bindingToken
     *          待绑定凭证
     * @return  Passkey 认证选项
     */
    public PasskeyAssertionOptionsResult startPasskeyBinding(String bindingToken) {
        requirePendingBinding(bindingToken);
        return passkeyLoginService.startAssertionUserless();
    }

    /**
     * 使用 Passkey 认证本地账号并确认首次绑定。
     *
     * @param   request
     *          Passkey 绑定确认请求
     * @return  登录结果动作
     */
    public SsoExchangeResponse confirmPasskeyBinding(SsoPasskeyBindingConfirmRequest request) {
        requirePendingBinding(request.getBindingToken());
        User user = passkeyLoginService.authenticateAssertion(request.getPasskeyRequest()).user();
        validateBindableUser(user);
        return completeBinding(request.getBindingToken(), user,
                request.getPasskeyRequest().getSessionExpireMinutes());
    }

    private SsoExchangeResponse completeBinding(String bindingToken, User user, Integer sessionExpireMinutes) {
        ExternalIdentity identity = credentialService.consume(bindingToken,
                SsoCredentialPurpose.PENDING_BIND, ExternalIdentity.class);
        if (identity == null) {
            throw new BizException(ErrorCode.BIZ_SSO_BINDING_TOKEN_INVALID);
        }

        UserSsoBinding binding = userSsoBindingService.bind(user.getId(), identity, "FIRST_LOGIN");
        LoginResult loginResult = createSsoSession(user, binding.getSsoConfigId(), binding.getId(),
                sessionExpireMinutes);
        return loginSuccess(loginResult);
    }

    /**
     * 完成 SSO 登录的本地双因素认证。
     *
     * @param   request
     *          双因素认证请求
     * @return  登录结果动作
     */
    public SsoExchangeResponse verifySecondFactor(SsoSecondFactorRequest request) {
        SsoLoginCredential credential = credentialService.get(request.getSecondFactorToken(),
                SsoCredentialPurpose.SECOND_FACTOR, SsoLoginCredential.class);
        if (credential == null) {
            throw new BizException(ErrorCode.BIZ_SSO_SECOND_FACTOR_TOKEN_INVALID);
        }
        User user = userQueryService.getById(credential.userId());
        validateLoginUser(user);
        LoginPolicy.require(user, LoginPolicy.provider(credential.ssoConfigId()));
        userSsoBindingService.requireActiveBinding(
                credential.bindingId(), credential.userId(), credential.ssoConfigId());
        User2FA user2FA = requiredSecondFactor(user.getId());
        if (user2FA == null) {
            throw new BizException(ErrorCode.BIZ_SSO_SECOND_FACTOR_TOKEN_INVALID);
        }
        loginSecurityStateService.checkLoginAllowed();
        try {
            user2FAService.checkCode(user2FA.getSecret(), request.getCode());
            loginSecurityStateService.onLoginSuccess();
        } catch (BizException e) {
            loginSecurityStateService.onLoginFailure();
            throw e;
        }
        credential = credentialService.consume(request.getSecondFactorToken(),
                SsoCredentialPurpose.SECOND_FACTOR, SsoLoginCredential.class);
        if (credential == null) {
            throw new BizException(ErrorCode.BIZ_SSO_SECOND_FACTOR_TOKEN_INVALID);
        }
        return loginSuccess(createSsoSession(user, credential.ssoConfigId(), credential.bindingId(), null));
    }

    /**
     * 用户本次 SSO 登录须校验的双因素认证配置，与密码登录相同：全局双因素认证开关开启且用户已启用时才要求校验。
     *
     * @param   userId
     *          用户 ID
     * @return  须校验的双因素认证配置，无须校验时为 null
     */
    private User2FA requiredSecondFactor(Integer userId) {
        if (!Boolean.TRUE.equals(systemConfigService.getSystemConfig().getTwoFactorEnable())) {
            return null;
        }
        User2FA user2FA = user2FAService.getByUserId(userId);
        return user2FA != null && Boolean.TRUE.equals(user2FA.getEnabled()) ? user2FA : null;
    }

    private SsoExchangeResponse exchangeLogin(SsoLoginCredential credential) {
        User user = userQueryService.getById(credential.userId());
        validateLoginUser(user);
        LoginPolicy.require(user, LoginPolicy.provider(credential.ssoConfigId()));
        userSsoBindingService.requireActiveBinding(
                credential.bindingId(), credential.userId(), credential.ssoConfigId());
        if (requiredSecondFactor(user.getId()) != null) {
            String secondFactorToken = credentialService.create(SsoCredentialPurpose.SECOND_FACTOR,
                    credential, PENDING_CREDENTIAL_TIMEOUT_SECONDS);
            SsoExchangeResponse response = new SsoExchangeResponse();
            response.setAction(SsoExchangeAction.SECOND_FACTOR_REQUIRED);
            response.setSecondFactorToken(secondFactorToken);
            return response;
        }
        return loginSuccess(createSsoSession(user, credential.ssoConfigId(), credential.bindingId(), null));
    }

    private SsoExchangeResponse exchangeBindingRequired(ExternalIdentity identity) {
        SsoConfig config = ssoQueryService.getProvider(identity.provider());
        if (config == null || !Objects.equals(config.getId(), identity.ssoConfigId())) {
            throw new BizException(ErrorCode.BIZ_SSO_BINDING_TOKEN_INVALID);
        }
        if (!Boolean.TRUE.equals(config.getEnabled()) || !Boolean.TRUE.equals(config.getIdentityConfigConfirmed())) {
            throw new BizException(ErrorCode.BIZ_SSO_PROVIDER_DISABLED);
        }
        String bindingToken = credentialService.create(SsoCredentialPurpose.PENDING_BIND,
                identity, PENDING_CREDENTIAL_TIMEOUT_SECONDS);
        SsoExchangeResponse response = new SsoExchangeResponse();
        response.setAction(SsoExchangeAction.BIND_REQUIRED);
        response.setBindingToken(bindingToken);
        response.setPasswordEnabled(!Boolean.FALSE.equals(systemConfigService.getSystemConfig().getPasswordLoginEnable()));
        response.setPasskeyEnabled(passkeyLoginService.isPasskeyEnabled());
        response.setProvider(new SsoExchangeResponse.ProviderSummary(
                config.getId(), config.getProvider(), config.getName(), config.getIcon()));
        response.setExternalAccount(new SsoExchangeResponse.ExternalAccountSummary(
                identity.displayName(), identity.externalUsername(), SsoEmailMaskUtils.maskEmail(identity.externalEmail())));
        return response;
    }

    private SsoExchangeResponse bindingSuccess(String provider) {
        SsoExchangeResponse response = new SsoExchangeResponse();
        response.setAction(SsoExchangeAction.BIND_SUCCESS);
        SsoConfig config = ssoQueryService.getProvider(provider);
        if (config != null) {
            response.setProvider(new SsoExchangeResponse.ProviderSummary(
                    config.getId(), config.getProvider(), config.getName(), config.getIcon()));
        }
        return response;
    }

    private LoginResult createSsoSession(User user, Integer ssoConfigId, Integer bindingId,
                                         Integer sessionExpireMinutes) {
        if (externalAccountPolicy.isExternallyManaged(user.getId())) {
            throw new BizException(ErrorCode.BIZ_SSO_IDENTITY_INVALID);
        }
        LoginResult loginResult = sessionLoginSupport.createLoginSession(
                user.getId(), sessionExpireMinutes, LoginType.SSO,
                Map.of(LoginParameterEnricher.EXTRA_SSO_PROVIDER_ID, ssoConfigId,
                        LoginParameterEnricher.EXTRA_SSO_BINDING_ID, bindingId));
        userSsoBindingService.markLogin(bindingId);
        auditLogService.success(AuditLogActionEnum.LOGIN_SUCCESS, "USER", user.getId(), user.getUsername(),
                "用户通过 SSO 登录成功", Map.of("method", "SSO", "ssoConfigId", ssoConfigId,
                        "bindingId", bindingId));
        return loginResult;
    }

    private SsoExchangeResponse loginSuccess(LoginResult loginResult) {
        SsoExchangeResponse response = new SsoExchangeResponse();
        response.setAction(SsoExchangeAction.LOGIN_SUCCESS);
        response.setLoginResult(loginResult);
        return response;
    }

    private String createCallbackCode(SsoExchangeAction action, Object payload) {
        return credentialService.create(SsoCredentialPurpose.CALLBACK,
                new SsoCallbackCredential(action, payload), CALLBACK_CODE_TIMEOUT_SECONDS);
    }

    private void validateLoginUser(User user) {
        if (!User.isEnabled(user)) {
            throw new BizException(ErrorCode.BIZ_USER_DISABLED);
        }
    }

    private void validateBindableUser(User user) {
        validateLoginUser(user);
        if (Objects.equals(user.getId(), UserConstant.NEW_USER_TEMPLATE_ID)
                || Objects.equals(user.getId(), UserConstant.ANONYMOUS_ID)) {
            throw new BizException(ErrorCode.BIZ_LOGIN_ERROR);
        }
    }

    private ExternalIdentity requirePendingBinding(String bindingToken) {
        ExternalIdentity identity = credentialService.get(bindingToken,
                SsoCredentialPurpose.PENDING_BIND, ExternalIdentity.class);
        if (identity == null) {
            throw new BizException(ErrorCode.BIZ_SSO_BINDING_TOKEN_INVALID);
        }
        return identity;
    }

}