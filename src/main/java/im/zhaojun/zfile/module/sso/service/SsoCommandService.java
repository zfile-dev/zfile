package im.zhaojun.zfile.module.sso.service;

import cn.hutool.crypto.SecureUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import im.zhaojun.zfile.module.sso.mapper.SsoConfigMapper;
import im.zhaojun.zfile.module.sso.mapper.UserSsoBindingMapper;
import im.zhaojun.zfile.module.sso.model.entity.SsoConfig;
import im.zhaojun.zfile.module.sso.model.enums.SsoProtocolType;
import im.zhaojun.zfile.module.sso.model.request.PatchSsoConfigRequest;
import im.zhaojun.zfile.module.user.service.login.LoginPolicy;
import im.zhaojun.zfile.module.user.service.login.UserLoginPolicyService;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * SSO 配置命令服务，负责写入与缓存失效。
 *
 * @author zhaojun
 */
@Service
@RequiredArgsConstructor
@CacheConfig(cacheNames = SsoQueryService.SSO_CONFIG_CACHE_KEY)
public class SsoCommandService {

    private final UserLoginPolicyService loginPolicies;

    private final SsoConfigMapper ssoConfigMapper;

    private final AuditLogService auditLogService;

    private final UserSsoBindingMapper userSsoBindingMapper;

    /**
     * 保存或更新 SSO 服务商配置。
     *
     * @param   ssoConfig
     *          SSO 服务商配置
     * @return  保存后的配置
     */
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(allEntries = true)
    public SsoConfig saveOrUpdate(SsoConfig ssoConfig) {
        SsoConfig current = ssoConfig.getId() == null ? null : ssoConfigMapper.selectById(ssoConfig.getId());
        return persistConfig(ssoConfig, current);
    }

    /**
     * 在事务内局部更新已有 SSO 服务商配置，避免事务外读快照导致的并发旧值回写。
     *
     * @param   id
     *          SSO 配置 ID
     * @param   patch
     *          仅包含本次提交字段的补丁
     * @return  更新后的配置
     */
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(allEntries = true)
    public SsoConfig patch(Integer id, PatchSsoConfigRequest patch) {
        SsoConfig current = ssoConfigMapper.selectById(id);
        if (current == null) {
            throw new BizException(ErrorCode.BIZ_NOT_FOUND);
        }
        SsoConfig updated = copyOf(current);
        applyPatch(updated, patch);
        validateRequiredFields(updated);
        return persistConfig(updated, current);
    }

    static String directorySource(SsoConfig config) {
        String tenant = config.getProtocolType() == SsoProtocolType.DINGTALK
                ? config.getClientId() : config.getWeworkCorpId() + ":" + config.getWeworkAgentId();
        return SecureUtil.sha256(config.getProtocolType() + ":" + tenant);
    }

    private SsoConfig persistConfig(SsoConfig ssoConfig, SsoConfig current) {
        if (ssoConfig.getProtocolType() == SsoProtocolType.WEWORK
                && !StringUtils.hasText(ssoConfig.getWeworkCorpSecret()) && current != null) {
            ssoConfig.setWeworkCorpSecret(current.getWeworkCorpSecret());
        }
        normalizeAndValidate(ssoConfig);
        boolean providerIsDuplicate = checkDuplicateProvider(ssoConfig.getId(), ssoConfig.getProvider());
        if (providerIsDuplicate) {
            throw new BizException(ErrorCode.BIZ_SSO_PROVIDER_EXIST);
        }

        boolean isCreate = ssoConfig.getId() == null;
        if (ssoConfig.getDefaultLoginPolicy() == null) {
            ssoConfig.setDefaultLoginPolicy(current == null ? LoginPolicy.INHERIT : current.getDefaultLoginPolicy());
        }
        if (current == null || !Objects.equals(current.getDefaultLoginPolicy(), ssoConfig.getDefaultLoginPolicy())) {
            loginPolicies.validate(ssoConfig.getDefaultLoginPolicy(), true);
        }
        if (!isCreate) {
            rejectIdentityKeyChanges(ssoConfig, current);
            if (current != null) {
                ssoConfig.setOrderNum(current.getOrderNum());
            }
        }
        if (isCreate) {
            ssoConfig.setOrderNum(ssoConfigMapper.selectNextOrderNum());
            ssoConfigMapper.insert(ssoConfig);
        } else {
            ssoConfigMapper.updateById(ssoConfig);
            if (current != null && Boolean.TRUE.equals(current.getEnabled())
                    && (!Boolean.TRUE.equals(ssoConfig.getEnabled()) || !Boolean.TRUE.equals(ssoConfig.getIdentityConfigConfirmed()))) {
                loginPolicies.restrictProvider(current.getId());
            }
            if (current != null && (current.getProtocolType() == SsoProtocolType.DINGTALK
                    || current.getProtocolType() == SsoProtocolType.WEWORK)
                    && !directorySource(current).equals(directorySource(ssoConfig))) {
                ssoConfigMapper.resetDirectorySchedule(ssoConfig.getId());
            }
        }
        auditLogService.success(AuditLogActionEnum.SSO_CONFIG_SAVE, "SSO", ssoConfig.getId(),
                ssoConfig.getProvider(), (isCreate ? "新增" : "更新") + " SSO 服务商配置",
                buildAuditDetail(current, ssoConfig));
        return ssoConfig;
    }

    private static SsoConfig copyOf(SsoConfig source) {
        SsoConfig copy = new SsoConfig();
        copy.setId(source.getId());
        copy.setDefaultLoginPolicy(source.getDefaultLoginPolicy());
        copy.setProvider(source.getProvider());
        copy.setName(source.getName());
        copy.setIcon(source.getIcon());
        copy.setClientId(source.getClientId());
        copy.setClientSecret(source.getClientSecret());
        copy.setWeworkCorpId(source.getWeworkCorpId());
        copy.setWeworkAgentId(source.getWeworkAgentId());
        copy.setWeworkCorpSecret(source.getWeworkCorpSecret());
        copy.setAuthUrl(source.getAuthUrl());
        copy.setTokenUrl(source.getTokenUrl());
        copy.setUserInfoUrl(source.getUserInfoUrl());
        copy.setScope(source.getScope());
        copy.setProtocolType(source.getProtocolType());
        copy.setIssuer(source.getIssuer());
        copy.setDiscoveryUrl(source.getDiscoveryUrl());
        copy.setJwksUrl(source.getJwksUrl());
        copy.setSubjectField(source.getSubjectField());
        copy.setDisplayNameField(source.getDisplayNameField());
        copy.setUsernameField(source.getUsernameField());
        copy.setEmailField(source.getEmailField());
        copy.setUnboundPolicy(source.getUnboundPolicy());
        copy.setIdentityConfigConfirmed(source.getIdentityConfigConfirmed());
        copy.setEnabled(source.getEnabled());
        copy.setOrderNum(source.getOrderNum());
        return copy;
    }

    private static void applyPatch(SsoConfig target, PatchSsoConfigRequest patch) {
        if (patch.getDefaultLoginPolicy() != null) {
            target.setDefaultLoginPolicy(patch.getDefaultLoginPolicy());
        }
        if (patch.getProvider() != null) {
            target.setProvider(patch.getProvider());
        }
        if (patch.getName() != null) {
            target.setName(patch.getName());
        }
        if (patch.getIcon() != null) {
            target.setIcon(patch.getIcon());
        }
        if (patch.getClientId() != null) {
            target.setClientId(patch.getClientId());
        }
        if (patch.getClientSecret() != null) {
            target.setClientSecret(patch.getClientSecret());
        }
        if (patch.getWeworkCorpId() != null) {
            target.setWeworkCorpId(patch.getWeworkCorpId());
        }
        if (patch.getWeworkAgentId() != null) {
            target.setWeworkAgentId(patch.getWeworkAgentId());
        }
        if (patch.getWeworkCorpSecret() != null) {
            target.setWeworkCorpSecret(patch.getWeworkCorpSecret());
        }
        if (patch.getAuthUrl() != null) {
            target.setAuthUrl(patch.getAuthUrl());
        }
        if (patch.getTokenUrl() != null) {
            target.setTokenUrl(patch.getTokenUrl());
        }
        if (patch.getUserInfoUrl() != null) {
            target.setUserInfoUrl(patch.getUserInfoUrl());
        }
        if (patch.getScope() != null) {
            target.setScope(patch.getScope());
        }
        if (patch.getProtocolType() != null) {
            target.setProtocolType(patch.getProtocolType());
        }
        if (patch.getIssuer() != null) {
            target.setIssuer(patch.getIssuer());
        }
        if (patch.getDiscoveryUrl() != null) {
            target.setDiscoveryUrl(patch.getDiscoveryUrl());
        }
        if (patch.getJwksUrl() != null) {
            target.setJwksUrl(patch.getJwksUrl());
        }
        if (patch.getSubjectField() != null) {
            target.setSubjectField(patch.getSubjectField());
        }
        if (patch.getDisplayNameField() != null) {
            target.setDisplayNameField(patch.getDisplayNameField());
        }
        if (patch.getUsernameField() != null) {
            target.setUsernameField(patch.getUsernameField());
        }
        if (patch.getEmailField() != null) {
            target.setEmailField(patch.getEmailField());
        }
        if (patch.getUnboundPolicy() != null) {
            target.setUnboundPolicy(patch.getUnboundPolicy());
        }
        if (patch.getIdentityConfigConfirmed() != null) {
            target.setIdentityConfigConfirmed(patch.getIdentityConfigConfirmed());
        }
        if (patch.getEnabled() != null) {
            target.setEnabled(patch.getEnabled());
        }
    }

    private static void validateRequiredFields(SsoConfig config) {
        if (!StringUtils.hasText(config.getProvider())) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "OIDC/OAuth2 厂商名不能为空");
        }
        if (!StringUtils.hasText(config.getName())) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "显示名称不能为空");
        }
        if (!StringUtils.hasText(config.getIcon())) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "ICON 不能为空");
        }
        if (config.getProtocolType() == null) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "认证协议不能为空");
        }
        if (config.getUnboundPolicy() == null) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "未绑定账号处理策略不能为空");
        }
        if (config.getIdentityConfigConfirmed() == null) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "请确认外部身份配置");
        }
        if (config.getEnabled() == null) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "启用状态不能为空");
        }
    }

    /**
     * 删除 SSO 服务商配置。
     *
     * @param   id
     *          SSO 配置 ID
     *
     * @throws  BizException
     *          配置不存在时抛出 {@link ErrorCode#BIZ_NOT_FOUND}；仍有用户绑定时抛出 {@link ErrorCode#BIZ_SSO_CONFIG_HAS_BINDINGS}
     */
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(allEntries = true)
    public void deleteProvider(Integer id) {
        SsoConfig ssoConfig = ssoConfigMapper.selectById(id);
        if (ssoConfig == null) {
            throw new BizException(ErrorCode.BIZ_NOT_FOUND);
        }
        if (userSsoBindingMapper.countByConfigId(id) > 0) {
            throw new BizException(ErrorCode.BIZ_SSO_CONFIG_HAS_BINDINGS);
        }
        ssoConfigMapper.deleteDirectoryHistory(id);
        ssoConfigMapper.deleteById(id);
        auditLogService.success(AuditLogActionEnum.SSO_CONFIG_DELETE, "SSO", id,
                ssoConfig.getProvider(), "删除 SSO 服务商配置", buildAuditDetail(ssoConfig, null));
    }

    /**
     * 按指定顺序更新全部 SSO 登录方式。
     *
     * @param   ids
     *          按显示顺序排列的 SSO 配置 ID
     */
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(allEntries = true)
    public void updateOrder(List<Integer> ids) {
        List<SsoConfig> currentConfigs = ssoConfigMapper.findAll();
        List<Integer> currentIds = currentConfigs.stream()
                .map(SsoConfig::getId)
                .toList();
        Set<Integer> requestedIds = new HashSet<>(ids);
        if (requestedIds.size() != ids.size()
                || currentIds.size() != ids.size()
                || !requestedIds.equals(new HashSet<>(currentIds))) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST);
        }
        Map<Integer, Integer> oldOrderMap = new java.util.HashMap<>();
        currentConfigs.forEach(config -> oldOrderMap.put(config.getId(), config.getOrderNum()));
        List<Map<String, Object>> changes = new ArrayList<>();
        for (int orderNum = 0; orderNum < ids.size(); orderNum++) {
            if (ssoConfigMapper.updateOrderNum(ids.get(orderNum), orderNum) != 1) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST);
            }
            AuditValueFormatter.addChange(changes, "sso[" + ids.get(orderNum) + "].orderNum",
                    oldOrderMap.get(ids.get(orderNum)), orderNum);
        }
        auditLogService.success(AuditLogActionEnum.SSO_CONFIG_SORT, "SSO", null,
                null, "调整 SSO 登录方式排序", AuditValueFormatter.buildChangeDetail(changes));
    }

    private Map<String, Object> buildAuditDetail(SsoConfig oldConfig, SsoConfig newConfig) {
        List<Map<String, Object>> changes = new ArrayList<>();
        addConfigChange(changes, "provider", oldConfig, newConfig, SsoConfig::getProvider);
        addConfigChange(changes, "name", oldConfig, newConfig, SsoConfig::getName);
        addConfigChange(changes, "icon", oldConfig, newConfig, SsoConfig::getIcon);
        addConfigChange(changes, "clientId", oldConfig, newConfig, SsoConfig::getClientId);
        addConfigChange(changes, "clientSecret", oldConfig, newConfig, SsoConfig::getClientSecret);
        addConfigChange(changes, "weworkCorpId", oldConfig, newConfig, SsoConfig::getWeworkCorpId);
        addConfigChange(changes, "weworkAgentId", oldConfig, newConfig, SsoConfig::getWeworkAgentId);
        addConfigChange(changes, "weworkCorpSecret", oldConfig, newConfig,
                config -> config == null || config.getWeworkCorpSecret() == null
                        ? null : "[已设置]");
        addConfigChange(changes, "authUrl", oldConfig, newConfig, SsoConfig::getAuthUrl);
        addConfigChange(changes, "tokenUrl", oldConfig, newConfig, SsoConfig::getTokenUrl);
        addConfigChange(changes, "userInfoUrl", oldConfig, newConfig, SsoConfig::getUserInfoUrl);
        addConfigChange(changes, "scope", oldConfig, newConfig, SsoConfig::getScope);
        addConfigChange(changes, "protocolType", oldConfig, newConfig, SsoConfig::getProtocolType);
        addConfigChange(changes, "issuer", oldConfig, newConfig, SsoConfig::getIssuer);
        addConfigChange(changes, "discoveryUrl", oldConfig, newConfig, SsoConfig::getDiscoveryUrl);
        addConfigChange(changes, "jwksUrl", oldConfig, newConfig, SsoConfig::getJwksUrl);
        addConfigChange(changes, "subjectField", oldConfig, newConfig, SsoConfig::getSubjectField);
        addConfigChange(changes, "displayNameField", oldConfig, newConfig, SsoConfig::getDisplayNameField);
        addConfigChange(changes, "usernameField", oldConfig, newConfig, SsoConfig::getUsernameField);
        addConfigChange(changes, "emailField", oldConfig, newConfig, SsoConfig::getEmailField);
        addConfigChange(changes, "defaultLoginPolicy", oldConfig, newConfig, SsoConfig::getDefaultLoginPolicy);
        addConfigChange(changes, "unboundPolicy", oldConfig, newConfig, SsoConfig::getUnboundPolicy);
        addConfigChange(changes, "identityConfigConfirmed", oldConfig, newConfig,
                SsoConfig::getIdentityConfigConfirmed);
        addConfigChange(changes, "enabled", oldConfig, newConfig, SsoConfig::getEnabled);
        return AuditValueFormatter.buildChangeDetail(changes);
    }

    private <T> void addConfigChange(List<Map<String, Object>> changes, String fieldName,
                                     SsoConfig oldConfig, SsoConfig newConfig,
                                     java.util.function.Function<SsoConfig, T> getter) {
        AuditValueFormatter.addChange(changes, fieldName,
                oldConfig == null ? null : getter.apply(oldConfig),
                newConfig == null ? null : getter.apply(newConfig));
    }

    /**
     * 检查 provider 是否重复。
     *
     * @param   ignoreId
     *          需要忽略的配置 ID
     * @param   provider
     *          SSO 服务商简称
     * @return  true 表示重复
     */
    public boolean checkDuplicateProvider(Integer ignoreId, String provider) {
        return ssoConfigMapper.countByProvider(provider, ignoreId) > 0;
    }

    private void normalizeAndValidate(SsoConfig config) {
        validateProfileFields(config);
        if (config.getProtocolType() == SsoProtocolType.WEWORK) {
            if (!StringUtils.hasText(config.getWeworkCorpId())
                    || !StringUtils.hasText(config.getWeworkAgentId())
                    || !StringUtils.hasText(config.getWeworkCorpSecret())) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST,
                        "企业微信必须配置企业 ID、应用 ID 和应用密钥");
            }
            // sso_config 的 client_id/client_secret 等通用列有 NOT NULL 约束，企业微信不使用这些列，写入空字符串；凭据存放在 wework_* 字段。
            config.setClientId("");
            config.setClientSecret("");
            config.setAuthUrl(WeComIdentityService.AUTHORIZE_URL);
            config.setTokenUrl("");
            config.setUserInfoUrl("");
            config.setIssuer(null);
            config.setDiscoveryUrl(null);
            config.setJwksUrl(null);
            config.setSubjectField(null);
            config.setScope("");
        } else if (config.getProtocolType() == SsoProtocolType.DINGTALK) {
            if (!StringUtils.hasText(config.getClientId()) || !StringUtils.hasText(config.getClientSecret())) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "钉钉必须配置 Client ID 和 Client Secret");
            }
            config.setAuthUrl(DingTalkIdentityService.AUTHORIZE_URL);
            config.setTokenUrl(DingTalkIdentityService.TOKEN_URL);
            config.setUserInfoUrl(DingTalkIdentityService.USER_INFO_URL);
            config.setScope(DingTalkIdentityService.SCOPE);
            config.setSubjectField(null);
            config.setIssuer(null);
            config.setDiscoveryUrl(null);
            config.setJwksUrl(null);
        } else if (config.getProtocolType() == SsoProtocolType.OIDC) {
            if (!StringUtils.hasText(config.getClientId()) || !StringUtils.hasText(config.getClientSecret())
                    || !StringUtils.hasText(config.getAuthUrl()) || !StringUtils.hasText(config.getTokenUrl())) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "OIDC 必须配置客户端和端点");
            }
            if (!StringUtils.hasText(config.getIssuer()) || !StringUtils.hasText(config.getJwksUrl())
                    || !StringUtils.hasText(config.getScope())) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "OIDC 必须配置 Issuer 和 JWK Set 地址");
            }
            boolean hasOpenIdScope = java.util.Arrays.stream(config.getScope().trim().split("\\s+"))
                    .anyMatch("openid"::equals);
            if (!hasOpenIdScope) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "OIDC Scope 必须包含 openid");
            }
            config.setSubjectField(null);
        } else {
            if (!StringUtils.hasText(config.getClientId()) || !StringUtils.hasText(config.getClientSecret())
                    || !StringUtils.hasText(config.getAuthUrl()) || !StringUtils.hasText(config.getTokenUrl())
                    || !StringUtils.hasText(config.getUserInfoUrl())) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "OAuth2 必须配置客户端和端点");
            }
            validateOAuth2SubjectField(config.getSubjectField());
            config.setIssuer(null);
            config.setDiscoveryUrl(null);
            config.setJwksUrl(null);
        }
    }

    private void validateProfileFields(SsoConfig config) {
        if (!StringUtils.hasText(config.getDisplayNameField())
                || !StringUtils.hasText(config.getUsernameField())
                || !StringUtils.hasText(config.getEmailField())) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST,
                    "外部资料映射必须填写显示名称、外部用户名和邮箱字段");
        }
    }

    private void validateOAuth2SubjectField(String subjectField) {
        if (!StringUtils.hasText(subjectField)) {
            throw new BizException(ErrorCode.BIZ_SSO_SUBJECT_FIELD_INVALID);
        }
        String normalized = subjectField.trim().replace("$.", "");
        int lastDot = normalized.lastIndexOf('.');
        String fieldName = (lastDot >= 0 ? normalized.substring(lastDot + 1) : normalized).toLowerCase();
        if (java.util.Set.of("email", "login", "username", "preferred_username", "nickname", "name")
                .contains(fieldName)) {
            throw new BizException(ErrorCode.BIZ_SSO_SUBJECT_FIELD_INVALID);
        }
    }

    private void rejectIdentityKeyChanges(SsoConfig updated, SsoConfig current) {
        if (userSsoBindingMapper.countByConfigId(updated.getId()) == 0) {
            return;
        }
        if (current == null) {
            return;
        }
        boolean changed = current.getProtocolType() != updated.getProtocolType()
                || (current.getProtocolType() == SsoProtocolType.WEWORK
                    && !Objects.equals(current.getWeworkCorpId(), updated.getWeworkCorpId()))
                || !Objects.equals(current.getIssuer(), updated.getIssuer())
                || !Objects.equals(current.getClientId(), updated.getClientId())
                || !Objects.equals(current.getSubjectField(), updated.getSubjectField());
        if (changed) {
            throw new BizException(ErrorCode.BIZ_SSO_IDENTITY_CONFIG_LOCKED);
        }
    }

}