package im.zhaojun.zfile.module.user.service.login;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.event.SystemConfigUpdatedEvent;
import im.zhaojun.zfile.module.config.mapper.SystemConfigMapper;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigLoader;
import im.zhaojun.zfile.module.mail.service.MailConfigService;
import im.zhaojun.zfile.module.sso.mapper.SsoConfigMapper;
import im.zhaojun.zfile.module.sso.mapper.UserSsoBindingMapper;
import im.zhaojun.zfile.module.sso.model.entity.SsoConfig;
import im.zhaojun.zfile.module.user.constant.LoginType;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.mapper.UserPasskeyMapper;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class UserLoginPolicyService {

    private final UserMapper users;

    private final UserPasskeyMapper passkeys;

    private final SsoConfigMapper providers;

    private final UserSsoBindingMapper bindings;

    private final SystemConfigLoader settings;

    private final SystemConfigMapper configMapper;

    private final MailConfigService mail;

    private final ApplicationEventPublisher events;

    public void validate(String policy, boolean template) {
        Set<Integer> ids = LoginPolicy.validate(policy, template);
        if (!ids.isEmpty() && providers.selectByIds(ids).size() != ids.size()) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "所选单点登录应用不存在");
        }
    }

    public String defaultFor(int id) {
        SsoConfig config = providers.selectById(id);
        if (!active(config)) {
            throw new BizException(ErrorCode.BIZ_SSO_IDENTITY_INVALID);
        }
        validate(config.getDefaultLoginPolicy(), true);
        return LoginPolicy.resolve(config.getDefaultLoginPolicy(), id);
    }

    public void requirePassword(User user) {
        LoginPolicy.require(user, LoginType.PASSWORD);
        requireEnabled("passwordLoginEnable");
    }

    private void requireEnabled(String key) {
        var setting = configMapper.findByName(key);
        if (setting == null || !Boolean.parseBoolean(setting.getValue())) {
            throw new BizException(ErrorCode.BIZ_LOGIN_METHOD_FORBIDDEN);
        }
    }

    public void checkSession(int userId, String method, Integer providerId) {
        User user = users.selectById(userId);
        if (!User.isEnabled(user) || UserConstant.VIRTUAL_USER_IDS.contains(userId)) {
            throw new BizException(ErrorCode.BIZ_LOGIN_ERROR);
        }
        if (LoginType.SSO.equals(method)) {
            if (providerId == null) {
                throw new BizException(ErrorCode.BIZ_SSO_IDENTITY_INVALID);
            }
            LoginPolicy.require(user, LoginPolicy.provider(providerId));
            SsoConfig config = providers.selectById(providerId);
            if (!active(config) || bindings.findByUserIdAndConfigId(userId, providerId) == null) {
                throw new BizException(ErrorCode.BIZ_SSO_IDENTITY_INVALID);
            }
            return;
        }
        LoginPolicy.require(user, method);
        switch (method) {
            case LoginType.PASSWORD -> requireEnabled("passwordLoginEnable");
            case LoginType.PASSKEY -> requireEnabled("passkeyEnable");
            case LoginType.EMAIL -> requireEnabled("emailLoginEnabled");
        }
    }

    private boolean active(SsoConfig config) {
        return config != null && Boolean.TRUE.equals(config.getEnabled())
                && Boolean.TRUE.equals(config.getIdentityConfigConfirmed());
    }

    public void requireAccess(int userId) {
        if (!hasAccess(users.selectById(userId), settings.loadSystemConfig())) {
            throw new BizException(UserConstant.ADMIN_ID.equals(userId) ? ErrorCode.BIZ_CONFLICT :
                    ErrorCode.BIZ_SSO_BINDING_LAST_CREDENTIAL, "请先为账号保留至少一种可用的登录方式");
        }
    }

    private boolean hasAccess(User user, SystemConfigDTO config) {
        if (!User.isEnabled(user)) {
            return false;
        }
        var methods = LoginPolicy.available(user, config, passkeys.countByUserId(user.getId()),
                bindings.listProvidersByUserIds(List.of(user.getId())));
        return methods.stream().anyMatch(method -> !LoginType.EMAIL.equals(method)
                || Boolean.TRUE.equals(mail.getConfigResult().getConfigured()));
    }

    public void changed(int userId, String policy) {
        if (UserConstant.ADMIN_ID.equals(userId)) {
            requireAccess(userId);
        }
        events.publishEvent(new Restriction(userId, policy, null));
    }

    public void emailUnbound(int userId) {
        requireAccess(userId);
        events.publishEvent(new Restriction(userId, null, LoginType.EMAIL));
    }

    public void restrictProvider(int id) {
        requireAccess(UserConstant.ADMIN_ID);
        events.publishEvent(new Restriction(null, null, LoginPolicy.provider(id)));
    }

    @EventListener
    public void onSettings(SystemConfigUpdatedEvent event) {
        for (var change : event.getChanges()) {
            String method = switch (change.newSystemConfig().getName()) {
                case "passwordLoginEnable" -> LoginType.PASSWORD;
                case "passkeyEnable" -> LoginType.PASSKEY;
                case "emailLoginEnabled" -> LoginType.EMAIL;
                default -> null;
            };
            if (method != null && "false".equals(change.newSystemConfig().getValue())) {
                requireAccess(UserConstant.ADMIN_ID);
                events.publishEvent(new Restriction(null, null, method));
            }
        }
    }

    public record Restriction(Integer userId, String policy, String disabled) {
    }

}