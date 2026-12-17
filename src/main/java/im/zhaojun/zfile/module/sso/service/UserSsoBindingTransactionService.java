package im.zhaojun.zfile.module.sso.service;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.SecureUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.DuplicateKeyUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.sso.mapper.UserSsoBindingMapper;
import im.zhaojun.zfile.module.sso.model.entity.UserSsoBinding;
import im.zhaojun.zfile.module.sso.model.enums.SsoProtocolType;
import im.zhaojun.zfile.module.sso.model.identity.ExternalIdentity;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.service.UserCommandService;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import im.zhaojun.zfile.module.user.service.login.LoginPolicy;
import im.zhaojun.zfile.module.user.service.login.UserLoginPolicyService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 用户 SSO 绑定事务服务。
 */
@Service
@RequiredArgsConstructor
public class UserSsoBindingTransactionService {

    private final UserLoginPolicyService loginPolicies;

    private static final java.util.regex.Pattern DIRECTORY_LOGIN = java.util.regex.Pattern.compile("[\\p{L}\\p{M}\\p{N}._@+-]+");

    private final UserSsoBindingMapper userSsoBindingMapper;

    private final UserQueryService userQueryService;

    private final UserCommandService userCommandService;

    private final AuditLogService auditLogService;

    /**
     * 为已有用户创建外部身份绑定。
     *
     * @param   userId
     *          用户 ID
     * @param   identity
     *          已验证外部身份
     * @param   source
     *          绑定来源
     * @return  创建或幂等命中的绑定
     */
    @Transactional(rollbackFor = Exception.class)
    public UserSsoBinding bind(Integer userId, ExternalIdentity identity, String source) {
        User user = validateBindableUser(userId);
        LoginPolicy.require(user, LoginPolicy.provider(identity.ssoConfigId()));
        UserSsoBinding binding = bindInternal(userId, identity);
        auditLogService.success(AuditLogActionEnum.SSO_BIND, "SSO_BINDING", binding.getId(),
                identity.provider(), "绑定 SSO 外部账号",
                Map.of("userId", userId, "provider", identity.provider(), "source", source,
                        "subjectHash", subjectHash(identity.subject())));
        return binding;
    }

    /**
     * 使用新用户模板创建 JIT 用户并绑定外部身份。
     *
     * @param   identity
     *          已验证外部身份
     * @return  新用户及绑定
     */
    @Transactional(rollbackFor = Exception.class)
    public JitCreateResult jitCreate(ExternalIdentity identity) {
        String username = generateUniqueUsername(identity);
        String nickname = resolveNickname(identity.displayName(), identity.externalUsername(), username);
        String pendingEmail = StringUtils.isBlank(identity.externalEmail()) ? null : identity.externalEmail().trim();
        if (pendingEmail != null && userCommandService.checkDuplicateUsername(null, pendingEmail)) {
            throw new BizException(ErrorCode.BIZ_CONFLICT, "该邮箱已绑定其他 ZFile 账号，请使用绑定已有账号流程。");
        }
        Integer userId = userCommandService.createSsoJitUser(username, nickname, pendingEmail,
                loginPolicies.defaultFor(identity.ssoConfigId()));
        UserSsoBinding binding = bindInternal(userId, identity);
        auditLogService.success(AuditLogActionEnum.SSO_JIT_CREATE, "USER", userId, username,
                "通过可信 SSO 身份源创建用户",
                Map.of("provider", identity.provider(), "subjectHash", subjectHash(identity.subject())));
        return new JitCreateResult(userId, binding);
    }

    /**
     * 删除指定用户的绑定。
     *
     * @param   bindingId
     *          绑定 ID
     * @param   userId
     *          用户 ID
     * @param   adminOperation
     *          是否管理员强制解绑
     * @return  被删除的绑定
     */
    @Transactional(rollbackFor = Exception.class)
    public UserSsoBinding delete(Integer bindingId, Integer userId, boolean adminOperation) {
        UserSsoBinding binding = userSsoBindingMapper.selectById(bindingId);
        if (binding == null || !Objects.equals(binding.getUserId(), userId)) {
            throw new BizException(ErrorCode.BIZ_SSO_BINDING_NOT_FOUND);
        }
        if (userSsoBindingMapper.deleteByIdAndUserId(bindingId, userId) != 1) {
            throw new BizException(ErrorCode.BIZ_SSO_BINDING_NOT_FOUND);
        }
        if (!adminOperation || UserConstant.ADMIN_ID.equals(userId)) {
            loginPolicies.requireAccess(userId);
        }
        auditLogService.success(adminOperation ? AuditLogActionEnum.SSO_ADMIN_UNBIND : AuditLogActionEnum.SSO_UNBIND,
                "SSO_BINDING", bindingId, null, adminOperation ? "管理员强制解绑 SSO 外部账号" : "解绑 SSO 外部账号",
                Map.of("userId", userId, "ssoConfigId", binding.getSsoConfigId(),
                        "subjectHash", subjectHash(binding.getSubject())));
        return binding;
    }

    private User validateBindableUser(Integer userId) {
        if (userId == null || Objects.equals(userId, UserConstant.NEW_USER_TEMPLATE_ID)
                || Objects.equals(userId, UserConstant.ANONYMOUS_ID)) {
            throw new BizException(ErrorCode.BIZ_SSO_BINDING_CONFLICT);
        }
        User user = userQueryService.getById(userId);
        if (!User.isEnabled(user)) {
            throw new BizException(ErrorCode.BIZ_USER_DISABLED);
        }
        return user;
    }

    private UserSsoBinding bindInternal(Integer userId, ExternalIdentity identity) {
        UserSsoBinding externalBinding = userSsoBindingMapper.findByConfigIdAndSubject(
                identity.ssoConfigId(), identity.subject());
        if (externalBinding != null) {
            if (Objects.equals(externalBinding.getUserId(), userId)
                    && issuerMatches(identity, externalBinding)) {
                return externalBinding;
            }
            throw new BizException(ErrorCode.BIZ_SSO_BINDING_CONFLICT);
        }
        UserSsoBinding userProviderBinding = userSsoBindingMapper.findByUserIdAndConfigId(
                userId, identity.ssoConfigId());
        if (userProviderBinding != null) {
            throw new BizException(ErrorCode.BIZ_SSO_BINDING_CONFLICT);
        }

        Date now = new Date();
        UserSsoBinding binding = new UserSsoBinding();
        binding.setUserId(userId);
        binding.setSsoConfigId(identity.ssoConfigId());
        binding.setIssuer(identity.issuer());
        binding.setSubject(identity.subject());
        binding.setExternalUsername(identity.externalUsername());
        binding.setExternalEmail(identity.externalEmail());
        binding.setDisplayName(identity.displayName());
        binding.setCreatedAt(now);
        binding.setUpdatedAt(now);
        try {
            userSsoBindingMapper.insert(binding);
        } catch (RuntimeException e) {
            if (!DuplicateKeyUtils.isDuplicateKey(e)) {
                throw e;
            }
            throw new BizException(ErrorCode.BIZ_SSO_BINDING_CONFLICT, e);
        }
        return binding;
    }

    private boolean issuerMatches(ExternalIdentity identity, UserSsoBinding binding) {
        return (identity.protocolType() != SsoProtocolType.OIDC && identity.protocolType() != SsoProtocolType.WEWORK)
                || Objects.equals(identity.issuer(), binding.getIssuer());
    }

    private String generateUniqueUsername(ExternalIdentity identity) {
        boolean directory = identity.protocolType() == SsoProtocolType.DINGTALK || identity.protocolType() == SsoProtocolType.WEWORK;
        String preferred = directory && validDirectoryUsername(identity.externalUsername())
                ? identity.externalUsername() : normalizeUsername(identity.externalUsername());
        if (StringUtils.isNotBlank(preferred) && !userCommandService.checkDuplicateUsername(null, preferred)) {
            return preferred;
        }
        String providerPart = normalizeUsername(identity.provider());
        if (StringUtils.isBlank(providerPart)) {
            providerPart = "user";
        }
        String prefix = StrUtil.subPre("sso_" + providerPart + "_", 32);
        for (int attempt = 0; attempt < 3; attempt++) {
            String candidate = prefix + randomSuffix();
            if (!userCommandService.checkDuplicateUsername(null, candidate)) {
                return candidate;
            }
        }
        throw new BizException(ErrorCode.SYSTEM_ERROR, "无法生成可用的 SSO 用户名，请稍后重试");
    }

    static boolean validDirectoryUsername(String value) {
        return value != null && value.length() >= 2 && value.length() <= 255 && !"..".equals(value)
                && DIRECTORY_LOGIN.matcher(value).matches();
    }

    static String normalizeUsername(String value) {
        if (StringUtils.isBlank(value)) {
            return null;
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "_");
        return StringUtils.isBlank(normalized) ? null : StrUtil.subPre(normalized, 48);
    }

    private String randomSuffix() {
        return Integer.toString(ThreadLocalRandom.current().nextInt(100000, 1000000));
    }

    private String resolveNickname(String... candidates) {
        for (String value : candidates) {
            if (StringUtils.isNotBlank(value)) {
                return value;
            }
        }
        return "SSO 用户";
    }

    private String subjectHash(String subject) {
        return SecureUtil.sha256(subject);
    }

    /**
     * JIT 创建结果。
     *
     * @param   userId
     *          新用户 ID
     * @param   binding
     *          新绑定
     */
    public record JitCreateResult(Integer userId, UserSsoBinding binding) {
    }

}