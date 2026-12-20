package im.zhaojun.zfile.module.user.service.login;

import com.yubico.webauthn.*;
import com.yubico.webauthn.data.*;
import com.yubico.webauthn.exception.AssertionFailedException;
import com.yubico.webauthn.exception.InvalidSignatureCountException;
import tools.jackson.databind.JsonNode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.user.constant.LoginType;
import im.zhaojun.zfile.module.user.mapper.UserPasskeyMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.entity.UserPasskey;
import im.zhaojun.zfile.module.user.model.request.PasskeyLoginRequest;
import im.zhaojun.zfile.module.user.model.result.LoginResult;
import im.zhaojun.zfile.module.user.model.result.PasskeyAssertionOptionsResult;
import im.zhaojun.zfile.module.user.service.PasskeyRelyingPartyService;
import im.zhaojun.zfile.module.user.service.PasswordPolicyService;
import im.zhaojun.zfile.module.user.service.UserAccountIdentifierService;
import im.zhaojun.zfile.module.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;
import im.zhaojun.zfile.module.user.service.ExternalAccountPolicy;

/**
 * Passkey 登录服务
 *
 * @author zhaojun
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PasskeyLoginService {

    /**
     * WebAuthn 认证超时时间（毫秒）：5 分钟
     */
    private static final long WEBAUTHN_TIMEOUT_MS = 5 * 60 * 1000L;

    private final UserPasskeyMapper userPasskeyMapper;

    private final PasskeyRelyingPartyService passkeyRelyingPartyService;

    private final SystemConfigService systemConfigService;

    private final UserService userService;

    private final UserAccountIdentifierService userAccountIdentifierService;

    private final AuditLogService auditLogService;

    private final PasswordPolicyService passwordPolicyService;

    private final SessionLoginSupport sessionLoginSupport;

    private final ExternalAccountPolicy externalAccountPolicy;

    /**
     * 检查 Passkey 登录是否启用，未启用时抛出 {@link ErrorCode#BIZ_PASSKEY_DISABLED}。
     */
    public void checkPasskeyEnabled() {
        if (!isPasskeyEnabled()) {
            throw new BizException(ErrorCode.BIZ_PASSKEY_DISABLED);
        }
    }

    /**
     * 查询 Passkey 登录是否启用；Passkey 的登录、绑定与删除都受该开关控制，配置缺失按未启用处理。
     *
     * @return  是否启用 Passkey 登录
     */
    public boolean isPasskeyEnabled() {
        SystemConfigDTO config = systemConfigService.getSystemConfig();
        return BooleanUtils.isTrue(config.getPasskeyEnable());
    }

    /**
     * 开始 Passkey 认证流程（免用户名 / userless）
     *
     * @return  认证选项
     */
    public PasskeyAssertionOptionsResult startAssertionUserless() {
        checkPasskeyEnabled();
        return buildAndCacheAssertion(null, null);
    }

    /**
     * 登录页按输入的账号开始 Passkey 认证。账号可用于 Passkey 登录时返回包含其凭证的认证选项，
     * 否则返回与 {@link #startAssertionUserless()} 相同的免用户名认证选项。
     *
     * @param   loginIdentifier
     *          用户名或已验证邮箱
     *
     * @return  认证选项
     */
    public PasskeyAssertionOptionsResult startLoginAssertion(String loginIdentifier) {
        checkPasskeyEnabled();
        User user = userAccountIdentifierService.resolveLoginUser(loginIdentifier);
        List<UserPasskey> passkeys = listPasskeysForAssertion(user, loginIdentifier);
        if (passkeys.isEmpty()) {
            return buildAndCacheAssertion(null, null);
        }
        return buildAndCacheAssertion(user.getUsername(), passkeys);
    }

    /**
     * 为指定账号开始 Passkey 认证。账号不可用于 Passkey 登录时统一抛出 {@link ErrorCode#BIZ_PASSKEY_AUTH_FAILED}。
     *
     * @param   username
     *          用户名
     *
     * @return  认证选项
     */
    public PasskeyAssertionOptionsResult startAssertion(String username) {
        checkPasskeyEnabled();
        User user = userService.getByUsername(username);
        List<UserPasskey> passkeys = listPasskeysForAssertion(user, username);
        if (passkeys.isEmpty()) {
            throw new BizException(ErrorCode.BIZ_PASSKEY_AUTH_FAILED);
        }
        return buildAndCacheAssertion(username, passkeys);
    }

    /**
     * 完成 Passkey 认证流程
     *
     * @param   request
     *          认证请求
     *
     * @param   sessionExpireMinutes
     *          会话有效期（分钟）
     *
     * @return  登录结果
     */
    public LoginResult finishAssertion(PasskeyLoginRequest request, Integer sessionExpireMinutes) {
        PasskeyAuthentication authentication = authenticateAssertion(request);
        recordPasskeyLoginSuccess(authentication.user(), authentication.credentialId());
        return loginAndBuildResult(authentication.user(), sessionExpireMinutes);
    }

    /**
     * 验证 Passkey 断言并返回对应用户，不创建登录会话。账号是否禁用在断言验证通过之后才判断，
     * 未持有凭证私钥的请求无法据此探测账号状态。
     *
     * @param   request
     *          认证请求
     * @return  Passkey 验证结果
     */
    public PasskeyAuthentication authenticateAssertion(PasskeyLoginRequest request) {
        checkPasskeyEnabled();

        Optional<AssertionRequest> cachedRequest =
                passkeyRelyingPartyService.getAndRemoveAssertionChallenge(request.getChallenge());
        if (cachedRequest.isEmpty()) {
            recordPasskeyLoginFail(null, null, request, "Passkey Challenge 已过期");
            throw new BizException(ErrorCode.BIZ_PASSKEY_LOGIN_CHALLENGE_EXPIRED);
        }

        String clientIp = ClientIpUtils.getRequiredClientIp();
        String username = null;
        Integer userId = null;
        String credentialId = extractCredentialId(request);

        try {
            RelyingParty rp = passkeyRelyingPartyService.buildRelyingParty();
            VerifiedPasskeyAssertion result = verifyAssertion(rp, cachedRequest.get(), request.getCredentialJson());
            username = result.getUsername();

            if (!result.isSuccess()) {
                throw new BizException(ErrorCode.BIZ_PASSKEY_AUTH_FAILED);
            }

            User user = userService.getByUsername(username);
            if (!User.isEnabled(user)) {
                throw new BizException(ErrorCode.BIZ_USER_DISABLED);
            }
            LoginPolicy.require(user, LoginType.PASSKEY);
            rejectExternallyManaged(user.getId());

            userId = user.getId();
            credentialId = result.getCredentialId();
            long newSignCount = result.getSignatureCount();

            // RelyingParty 验证断言时已按读取到的已存计数拒绝非零且未递增的签名计数；写入时按当前已存计数再判断，
            // 未更新表示验证之后计数已被其他登录推进或凭证已删除，同样拒绝。
            int updatedRows = userPasskeyMapper.updateSignCountAndLastUsedAt(
                    credentialId, userId, newSignCount, new Date());
            if (updatedRows == 0) {
                log.warn("Passkey 签名计数未递增或凭证已删除，拒绝登录，userId: {}, credentialId: {}, signCount: {}, IP: {}",
                        userId, LogSanitizer.maskToken(credentialId), newSignCount, clientIp);
                throw new BizException(ErrorCode.BIZ_PASSKEY_SIGNATURE_ERROR);
            }

            log.info("用户 {} 通过 Passkey 认证成功，userId: {}, credentialId: {}, IP: {}",
                    username, userId, LogSanitizer.maskToken(credentialId), clientIp);

            return new PasskeyAuthentication(user, credentialId);

        } catch (InvalidSignatureCountException e) {
            recordPasskeyLoginFail(null, null, request, "Passkey 签名计数未递增");
            log.warn("Passkey 签名计数未递增，认证器可能被克隆，credentialId: {}, IP: {}, error: {}",
                    LogSanitizer.maskToken(credentialId), clientIp, e.getMessage());
            throw new BizException(ErrorCode.BIZ_PASSKEY_SIGNATURE_ERROR);
        } catch (AssertionFailedException e) {
            if (StringUtils.isNotBlank(credentialId)
                    && userPasskeyMapper.findByCredentialId(credentialId) == null) {
                BizException credentialException = new BizException(ErrorCode.BIZ_PASSKEY_CREDENTIAL_INVALID);
                recordPasskeyLoginFail(null, null, request, credentialException.getMessage());
                log.warn("Passkey 凭证未绑定或已删除，credentialId: {}, IP: {}",
                        LogSanitizer.maskToken(credentialId), clientIp);
                throw credentialException;
            }
            // 签名验证失败时身份尚未确定，userId/username 必为 null（与 challenge 过期分支一致）
            recordPasskeyLoginFail(null, null, request, "Passkey 签名验证失败");
            log.warn("Passkey 认证签名验证失败，IP: {}, error: {}", clientIp, e.getMessage());
            throw new BizException(ErrorCode.BIZ_PASSKEY_SIGNATURE_ERROR);
        } catch (BizException e) {
            recordPasskeyLoginFail(userId, username, request, e.getMessage());
            throw e;
        } catch (Exception e) {
            recordPasskeyLoginFail(userId, username, request, "Passkey 登录异常");
            log.error("Passkey 登录异常，IP: {}", clientIp, e);
            throw new BizException(ErrorCode.BIZ_PASSKEY_LOGIN_FAILED);
        }
    }

    /**
     * 构建并缓存认证请求
     *
     * @param   username
     *          用户名，null 表示 userless 模式
     *
     * @param   passkeys
     *          用户的 Passkey 列表，userless 模式下为 null
     *
     * @return  认证选项结果
     */
    private PasskeyAssertionOptionsResult buildAndCacheAssertion(String username, List<UserPasskey> passkeys) {
        RelyingParty rp = passkeyRelyingPartyService.buildRelyingParty();

        StartAssertionOptions.StartAssertionOptionsBuilder builder = StartAssertionOptions.builder()
                .userVerification(UserVerificationRequirement.PREFERRED)
                .timeout(WEBAUTHN_TIMEOUT_MS);

        if (username != null) {
            builder.username(username);
        }

        AssertionRequest assertionRequest = rp.startAssertion(builder.build());

        passkeyRelyingPartyService.cacheAssertionChallenge(assertionRequest);

        if (username != null) {
            log.debug("用户 {} 开始 Passkey 登录", username);
        } else {
            log.debug("开始 Passkey 登录（免用户名）");
        }

        return convertToResult(assertionRequest, passkeys);
    }

    /**
     * 查询账号可用于 Passkey 认证的凭证。账号不存在、已禁用、由外部目录管理或未绑定 Passkey 时返回空列表，
     * 调用方对这些情况给出相同的响应，客户端无法据此区分账号是否存在、是否禁用及是否绑定 Passkey；
     * 具体原因只写入 debug 日志。
     *
     * @param   user
     *          按标识查到的用户，可为 null
     *
     * @param   identifier
     *          客户端提交的账号标识，仅用于日志
     *
     * @return  可用的 Passkey 列表
     */
    private List<UserPasskey> listPasskeysForAssertion(User user, String identifier) {
        if (user == null) {
            log.debug("账号不存在，不返回 Passkey 凭证，identifier: {}", identifier);
            return List.of();
        }
        if (!User.isEnabled(user)) {
            log.debug("账号已禁用，不返回 Passkey 凭证，userId: {}", user.getId());
            return List.of();
        }
        if (!LoginPolicy.allows(user.getLoginPolicy(), LoginType.PASSKEY)
                || externalAccountPolicy.isExternallyManaged(user.getId())) {
            log.debug("账号由外部目录管理，不返回 Passkey 凭证，userId: {}", user.getId());
            return List.of();
        }
        List<UserPasskey> passkeys = userPasskeyMapper.listByUserId(user.getId());
        if (passkeys.isEmpty()) {
            log.debug("账号未绑定 Passkey，userId: {}", user.getId());
        }
        return passkeys;
    }

    private void rejectExternallyManaged(Integer userId) {
        if (externalAccountPolicy.isExternallyManaged(userId)) {
            throw new BizException(ErrorCode.BIZ_PASSKEY_AUTH_FAILED);
        }
    }

    /**
     * 转换为前端需要的认证选项结果
     *
     * @param   request
     *          认证请求
     *
     * @param   passkeys
     *          用户的 Passkey 列表
     *
     * @return  认证选项结果
     */
    private PasskeyAssertionOptionsResult convertToResult(AssertionRequest request, List<UserPasskey> passkeys) {
        PublicKeyCredentialRequestOptions options = request.getPublicKeyCredentialRequestOptions();

        PasskeyAssertionOptionsResult result = new PasskeyAssertionOptionsResult();
        result.setChallenge(options.getChallenge().getBase64Url());
        result.setRpId(options.getRpId());
        result.setTimeout(options.getTimeout().orElse(WEBAUTHN_TIMEOUT_MS));
        result.setUserVerification(options.getUserVerification()
                .orElse(UserVerificationRequirement.PREFERRED).getValue());

        // 允许的凭证列表：username-first 模式下返回，userless 模式不返回 allowCredentials
        if (passkeys != null && !passkeys.isEmpty()) {
            result.setAllowCredentials(passkeys.stream()
                    .map(this::convertToAllowCredential)
                    .collect(Collectors.toList()));
        }

        return result;
    }

    private VerifiedPasskeyAssertion verifyAssertion(RelyingParty rp, AssertionRequest assertionRequest, String credentialJson)
            throws java.io.IOException, AssertionFailedException {
        PublicKeyCredential<AuthenticatorAssertionResponse, ClientAssertionExtensionOutputs> pkc =
                PublicKeyCredential.parseAssertionResponseJson(credentialJson);
        FinishAssertionOptions finishOptions = FinishAssertionOptions.builder()
                .request(assertionRequest)
                .response(pkc)
                .build();
        AssertionResult result = rp.finishAssertion(finishOptions);
        String credentialId = result.getCredential() == null ? null : result.getCredential().getCredentialId().getBase64Url();
        return new VerifiedPasskeyAssertion(result.isSuccess(), result.getUsername(), credentialId, result.getSignatureCount());
    }

    private LoginResult loginAndBuildResult(User user, Integer sessionExpireMinutes) {
        LoginResult loginResult = sessionLoginSupport.login(user.getId(), sessionExpireMinutes, LoginType.PASSKEY);
        loginResult.setPasswordExpired(passwordPolicyService.isPasswordExpired(user));
        return loginResult;
    }

    private void recordPasskeyLoginSuccess(User user, String credentialId) {
        auditLogService.success(AuditLogActionEnum.LOGIN_SUCCESS, "USER", user.getId(), user.getUsername(),
                "用户 Passkey 登录成功", buildPasskeyLoginAuditDetail(credentialId, null));
    }

    private void recordPasskeyLoginFail(Integer userId, String username, PasskeyLoginRequest request, String message) {
        String credentialId = extractCredentialId(request);
        String resourceName = StringUtils.isNotBlank(username) ? username : buildCredentialResourceName(credentialId);
        auditLogService.fail(AuditLogActionEnum.LOGIN_FAIL, "USER", userId, resourceName,
                "用户 Passkey 登录失败", buildPasskeyLoginAuditDetail(credentialId, message));
    }

    private Map<String, Object> buildPasskeyLoginAuditDetail(String credentialId, String message) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("method", "PASSKEY");
        if (StringUtils.isNotBlank(credentialId)) {
            detail.put("credentialId", LogSanitizer.maskToken(credentialId));
        }
        if (StringUtils.isNotBlank(message)) {
            detail.put("message", LogSanitizer.sanitizeAuditMessage(message));
        }
        return detail;
    }

    private String buildCredentialResourceName(String credentialId) {
        if (StringUtils.isBlank(credentialId)) {
            return null;
        }
        return "credential:" + LogSanitizer.maskToken(credentialId);
    }

    private String extractCredentialId(PasskeyLoginRequest request) {
        try {
            JsonNode node = JsonUtil.parseNode(request.getCredentialJson());
            if (node != null && node.hasNonNull("id")) {
                return node.get("id").asText();
            }
            if (node != null && node.hasNonNull("rawId")) {
                return node.get("rawId").asText();
            }
        } catch (RuntimeException ignored) {
            // 非法 JSON 不记录凭证明文，避免失败审计泄露客户端原始数据。
        }
        return null;
    }

    /**
     * 转换 UserPasskey 为 AllowCredential
     *
     * @param   passkey
     *          用户 Passkey 实体
     *
     * @return  允许的凭证
     */
    private PasskeyAssertionOptionsResult.AllowCredential convertToAllowCredential(UserPasskey passkey) {
        PasskeyAssertionOptionsResult.AllowCredential cred = new PasskeyAssertionOptionsResult.AllowCredential();
        cred.setId(passkey.getCredentialId());
        cred.setType("public-key");
        cred.setTransports(parseTransportsToList(passkey.getTransports()));
        return cred;
    }

    /**
     * 解析传输方式字符串为列表
     *
     * @param   transportsStr
     *          传输方式字符串（逗号分隔）
     *
     * @return  传输方式列表
     */
    private List<String> parseTransportsToList(String transportsStr) {
        if (StringUtils.isBlank(transportsStr)) {
            return Collections.emptyList();
        }
        return Arrays.stream(transportsStr.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
    }

    private record VerifiedPasskeyAssertion(boolean success, String username, String credentialId, long signatureCount) {

        boolean isSuccess() {
            return success;
        }

        String getUsername() {
            return username;
        }

        String getCredentialId() {
            return credentialId;
        }

        long getSignatureCount() {
            return signatureCount;
        }
    }

    /**
     * Passkey 验证通过后的本地身份。
     *
     * @param   user
     *          本地用户
     * @param   credentialId
     *          已验证的凭证 ID
     */
    public record PasskeyAuthentication(User user, String credentialId) {
    }

}