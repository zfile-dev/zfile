package im.zhaojun.zfile.module.user.service;

import com.yubico.webauthn.*;
import com.yubico.webauthn.data.*;
import com.yubico.webauthn.exception.RegistrationFailedException;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.user.constant.LoginType;
import im.zhaojun.zfile.module.user.mapper.UserPasskeyMapper;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.entity.UserPasskey;
import im.zhaojun.zfile.module.user.model.request.PasskeyRegisterRequest;
import im.zhaojun.zfile.module.user.model.result.PasskeyCredentialCreationOptionsResult;
import im.zhaojun.zfile.module.user.model.result.PasskeyInfoResult;
import im.zhaojun.zfile.module.user.service.login.LoginPolicy;
import im.zhaojun.zfile.module.user.service.login.PasskeyLoginService;
import im.zhaojun.zfile.module.user.service.login.UserLoginPolicyService;
import jakarta.annotation.Resource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 用户 Passkey 服务
 * 提供 Passkey 绑定、查询、删除等业务逻辑
 *
 * @author zhaojun
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserPasskeyService {

    @Resource
    private UserLoginPolicyService loginPolicies;

    /**
     * 单用户最大绑定 Passkey 数量
     */
    private static final int MAX_PASSKEY_PER_USER = 10;

    private final UserPasskeyMapper userPasskeyMapper;

    private final PasskeyRelyingPartyService passkeyRelyingPartyService;

    private final PasskeyLoginService passkeyLoginService;

    private final UserQueryService userQueryService;

    private final AuditLogService auditLogService;

    private final ExternalAccountPolicy externalAccountPolicy;

    /**
     * 开始 Passkey 注册流程
     * 生成 PublicKeyCredentialCreationOptions 供前端使用
     *
     * @param userId 当前登录用户 ID
     * @return 注册选项
     */
    public PasskeyCredentialCreationOptionsResult startRegistration(Integer userId) {
        passkeyLoginService.checkPasskeyEnabled();
        externalAccountPolicy.requireLocallyManaged(userId);

        User user = userQueryService.getById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.BIZ_USER_NOT_EXIST);
        }
        LoginPolicy.require(user, LoginType.PASSKEY);

        int currentCount = userPasskeyMapper.countByUserId(userId);
        if (currentCount >= MAX_PASSKEY_PER_USER) {
            throw new BizException(ErrorCode.BIZ_PASSKEY_BINDLIMIT_EXCEEDED);
        }

        RelyingParty rp = passkeyRelyingPartyService.buildRelyingParty();

        UserIdentity userIdentity = UserIdentity.builder()
                .name(user.getUsername())
                .displayName(user.getNickname() != null ? user.getNickname() : user.getUsername())
                .id(new ByteArray(userId.toString().getBytes()))
                .build();

        List<UserPasskey> existingPasskeys = userPasskeyMapper.listByUserId(userId);
        Set<PublicKeyCredentialDescriptor> excludeCredentials = existingPasskeys.stream()
                .map(pk -> {
                    try {
                        return PublicKeyCredentialDescriptor.builder()
                                .id(ByteArray.fromBase64Url(pk.getCredentialId()))
                                .type(PublicKeyCredentialType.PUBLIC_KEY)
                                .build();
                    } catch (Exception e) {
                        log.warn("解析凭证 ID 失败: {}", pk.getCredentialId(), e);
                        return null;
                    }
                })
                .filter(desc -> desc != null)
                .collect(Collectors.toSet());

        StartRegistrationOptions startOptions = StartRegistrationOptions.builder()
                .user(userIdentity)
                .authenticatorSelection(AuthenticatorSelectionCriteria.builder()
                        .residentKey(ResidentKeyRequirement.PREFERRED)
                        .userVerification(UserVerificationRequirement.PREFERRED)
                        .build())
                .timeout(300000L) // 5 分钟超时
                .build();

        PublicKeyCredentialCreationOptions options = rp.startRegistration(startOptions);

        passkeyRelyingPartyService.cacheRegistrationChallenge(options);

        log.info("用户 {} 开始 Passkey 注册，Challenge: {}", user.getUsername(), options.getChallenge().getBase64Url());

        return convertToResult(options, excludeCredentials);
    }

    /**
     * 完成 Passkey 注册流程
     * 验证客户端返回的凭证并存储
     *
     * @param userId  当前登录用户 ID
     * @param request 注册请求
     */
    @Transactional(rollbackFor = Exception.class)
    public void finishRegistration(Integer userId, PasskeyRegisterRequest request) {
        passkeyLoginService.checkPasskeyEnabled();
        externalAccountPolicy.requireLocallyManaged(userId);

        User user = userQueryService.getById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.BIZ_USER_NOT_EXIST);
        }
        LoginPolicy.require(user, LoginType.PASSKEY);

        Optional<PublicKeyCredentialCreationOptions> cachedOptions =
                passkeyRelyingPartyService.getAndRemoveRegistrationChallenge(request.getChallenge());
        if (cachedOptions.isEmpty()) {
            throw new BizException(ErrorCode.BIZ_PASSKEY_CHALLENGE_EXPIRED);
        }

        RelyingParty rp = passkeyRelyingPartyService.buildRelyingParty();

        try {
            PublicKeyCredential<AuthenticatorAttestationResponse, ClientRegistrationExtensionOutputs> pkc =
                    PublicKeyCredential.parseRegistrationResponseJson(request.getCredentialJson());

            FinishRegistrationOptions finishOptions = FinishRegistrationOptions.builder()
                    .request(cachedOptions.get())
                    .response(pkc)
                    .build();

            RegistrationResult result = rp.finishRegistration(finishOptions);

            String credentialId = result.getKeyId().getId().getBase64Url();
            UserPasskey existing = userPasskeyMapper.findByCredentialId(credentialId);
            if (existing != null) {
                throw new BizException(ErrorCode.BIZ_PASSKEY_CREDENTIAL_EXIST);
            }

            UserPasskey passkey = new UserPasskey();
            passkey.setUserId(userId);
            passkey.setCredentialId(credentialId);
            passkey.setPublicKeyCose(result.getPublicKeyCose().getBytes());
            passkey.setSignCount(result.getSignatureCount());
            // AAGUID 转为 GUID 格式字符串
            passkey.setAaguid(result.getAaguid().getHex());
            passkey.setDeviceName(truncateDeviceName(request.getDeviceName()));
            // 传输方式转为逗号分隔字符串
            passkey.setTransports(formatTransports(result.getKeyId().getTransports().map(java.util.HashSet::new).orElse(null)));
            passkey.setCreatedAt(new Date());

            userPasskeyMapper.insert(passkey);

            String clientIp = ClientIpUtils.getRequiredClientIp();
            log.info("用户 {} 绑定 Passkey 成功，设备: {}，凭证ID: {}，IP: {}",
                    user.getUsername(), passkey.getDeviceName(), credentialId, clientIp);
            auditLogService.success(AuditLogActionEnum.PASSKEY_BIND, "USER", userId, user.getUsername(),
                    "绑定 Passkey: " + passkey.getDeviceName(),
                    java.util.Map.of("credentialId", LogSanitizer.maskToken(credentialId), "ip", clientIp));

        } catch (BizException e) {
            throw e;
        } catch (RegistrationFailedException e) {
            log.warn("用户 {} Passkey 注册验证失败: {}", user.getUsername(), e.getMessage());
            throw new BizException(ErrorCode.BIZ_PASSKEY_VERIFY_FAILED);
        } catch (Exception e) {
            log.error("用户 {} Passkey 注册异常", user.getUsername(), e);
            throw new BizException(ErrorCode.BIZ_PASSKEY_REGISTER_FAILED);
        }
    }

    /**
     * 获取用户的 Passkey 列表
     *
     * @param userId 用户 ID
     * @return Passkey 列表（脱敏）
     */
    public List<PasskeyInfoResult> listPasskeys(Integer userId) {
        List<UserPasskey> passkeys = userPasskeyMapper.listByUserId(userId);
        return passkeys.stream()
                .map(this::convertToInfoResult)
                .collect(Collectors.toList());
    }

    /**
     * 删除用户的 Passkey
     *
     * @param userId       用户 ID
     * @param credentialId 凭证 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void deletePasskey(Integer userId, String credentialId) {
        passkeyLoginService.checkPasskeyEnabled();

        User user = userQueryService.getById(userId);
        int deleted = userPasskeyMapper.deleteByUserIdAndCredentialId(userId, credentialId);
        if (deleted == 0) {
            throw new BizException(ErrorCode.BIZ_PASSKEY_NOT_FOUND);
        }

        if (UserConstant.ADMIN_ID.equals(userId)) {
            loginPolicies.requireAccess(userId);
        }
        String clientIp = ClientIpUtils.getRequiredClientIp();
        log.info("用户 {} 删除 Passkey，凭证ID: {}，IP: {}",
                user != null ? user.getUsername() : userId, credentialId, clientIp);
        auditLogService.success(AuditLogActionEnum.PASSKEY_DELETE, "USER", userId,
                user != null ? user.getUsername() : null, "删除 Passkey",
                java.util.Map.of("credentialId", LogSanitizer.maskToken(credentialId), "ip", clientIp));
    }


    /**
     * 转换为前端需要的注册选项结果
     */
    private PasskeyCredentialCreationOptionsResult convertToResult(
            PublicKeyCredentialCreationOptions options,
            Set<PublicKeyCredentialDescriptor> excludeCredentials) {

        PasskeyCredentialCreationOptionsResult result = new PasskeyCredentialCreationOptionsResult();
        result.setChallenge(options.getChallenge().getBase64Url());
        result.setRpId(options.getRp().getId());
        result.setRpName(options.getRp().getName());
        result.setUserId(options.getUser().getId().getBase64Url());
        result.setUserName(options.getUser().getName());
        result.setUserDisplayName(options.getUser().getDisplayName());
        result.setTimeout(options.getTimeout().orElse(300000L));

        result.setPubKeyCredParams(options.getPubKeyCredParams().stream()
                .map(param -> new PasskeyCredentialCreationOptionsResult.PubKeyCredParam(
                        param.getType().getId(),
                        param.getAlg().getId()))
                .collect(Collectors.toList()));

        result.setExcludeCredentials(excludeCredentials.stream()
                .map(desc -> new PasskeyCredentialCreationOptionsResult.CredentialDescriptor(
                        desc.getId().getBase64Url(),
                        desc.getType().getId()))
                .collect(Collectors.toList()));

        options.getAuthenticatorSelection().ifPresent(sel -> {
            PasskeyCredentialCreationOptionsResult.AuthenticatorSelection authSel =
                    new PasskeyCredentialCreationOptionsResult.AuthenticatorSelection();
            sel.getResidentKey().ifPresent(rk -> authSel.setResidentKey(rk.getValue()));
            authSel.setUserVerification(sel.getUserVerification().map(uv -> uv.getValue()).orElse("preferred"));
            result.setAuthenticatorSelection(authSel);
        });

        result.setAttestation(options.getAttestation().getValue());

        return result;
    }

    /**
     * 转换为 Passkey 信息结果（脱敏）
     */
    private PasskeyInfoResult convertToInfoResult(UserPasskey passkey) {
        PasskeyInfoResult result = new PasskeyInfoResult();
        result.setCredentialId(passkey.getCredentialId());
        result.setDeviceName(passkey.getDeviceName());
        result.setCreatedAt(passkey.getCreatedAt());
        result.setLastUsedAt(passkey.getLastUsedAt());
        return result;
    }

    /**
     * 截断设备名称（最大 100 字符）
     */
    private String truncateDeviceName(String deviceName) {
        if (deviceName == null) {
            return "未命名设备";
        }
        deviceName = deviceName.trim();
        if (deviceName.isEmpty()) {
            return "未命名设备";
        }
        return deviceName.length() > 100 ? deviceName.substring(0, 100) : deviceName;
    }

    /**
     * 格式化传输方式为逗号分隔字符串
     */
    private String formatTransports(Set<AuthenticatorTransport> transports) {
        if (transports == null || transports.isEmpty()) {
            return null;
        }
        return transports.stream()
                .map(AuthenticatorTransport::getId)
                .collect(Collectors.joining(","));
    }

}