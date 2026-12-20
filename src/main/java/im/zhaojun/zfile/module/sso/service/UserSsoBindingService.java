package im.zhaojun.zfile.module.sso.service;

import cn.dev33.satoken.stp.StpUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.ErrorPageBizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.sso.mapper.UserSsoBindingMapper;
import im.zhaojun.zfile.module.sso.mapper.SsoConfigMapper;
import im.zhaojun.zfile.module.sso.model.entity.UserSsoBinding;
import im.zhaojun.zfile.module.sso.model.enums.SsoProtocolType;
import im.zhaojun.zfile.module.sso.model.identity.ExternalIdentity;
import im.zhaojun.zfile.module.sso.model.response.UserSsoBindingResponse;
import im.zhaojun.zfile.module.sso.util.SsoEmailMaskUtils;
import im.zhaojun.zfile.module.user.mapper.UserPasskeyMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.service.UserLicensePolicy;
import im.zhaojun.zfile.module.user.service.UserRootDirectoryService;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;
import java.util.Objects;

/**
 * 用户 SSO 外部账号绑定服务。
 */
@Service
@RequiredArgsConstructor
public class UserSsoBindingService {

    private final UserSsoBindingMapper userSsoBindingMapper;

    private final UserSsoBindingTransactionService transactionService;

    private final UserQueryService userQueryService;

    private final UserPasskeyMapper userPasskeyMapper;

    private final SsoConfigMapper ssoConfigMapper;

    private final UserRootDirectoryService userRootDirectoryService;

    private final UserLicensePolicy userLicensePolicy;

    /**
     * 按外部身份查找并精确校验绑定。
     *
     * @param   identity
     *          已验证外部身份
     * @return  绑定，不存在时返回 null
     */
    public UserSsoBinding findVerified(ExternalIdentity identity) {
        UserSsoBinding binding = userSsoBindingMapper.findByConfigIdAndSubject(
                identity.ssoConfigId(), identity.subject());
        if (binding != null && (identity.protocolType() == SsoProtocolType.OIDC
                || identity.protocolType() == SsoProtocolType.WEWORK)
                && !Objects.equals(binding.getIssuer(), identity.issuer())) {
            throw new ErrorPageBizException(ErrorCode.BIZ_SSO_IDENTITY_INVALID);
        }
        return binding;
    }

    /**
     * 查询用户绑定详情。
     *
     * @param   userId
     *          用户 ID
     * @return  绑定详情列表
     */
    public List<UserSsoBindingResponse> listByUserId(Integer userId) {
        List<UserSsoBindingResponse> result = userSsoBindingMapper.listDetailsByUserId(userId);
        result.forEach(item -> item.setMaskedEmail(SsoEmailMaskUtils.maskEmail(item.getMaskedEmail())));
        return result;
    }

    /**
     * 创建已有用户绑定。
     *
     * @param   userId
     *          用户 ID
     * @param   identity
     *          已验证外部身份
     * @param   source
     *          绑定来源
     * @return  绑定
     */
    public UserSsoBinding bind(Integer userId, ExternalIdentity identity, String source) {
        return transactionService.bind(userId, identity, source);
    }

    /**
     * JIT 创建用户并绑定，建号事务提交后创建用户目录。目录创建失败不影响本次登录，失败原因记录在日志中。
     *
     * @param   identity
     *          已验证外部身份
     * @return  JIT 创建结果
     */
    public UserSsoBindingTransactionService.JitCreateResult jitCreate(ExternalIdentity identity) {
        userLicensePolicy.checkCanCreateUser();
        UserSsoBindingTransactionService.JitCreateResult result = transactionService.jitCreate(identity);
        userRootDirectoryService.initializeTemplateRootDirectories(result.userId());
        return result;
    }

    /**
     * 外部身份校验通过后更新绑定展示信息，不改最近登录时间；
     * 最近登录时间在登录真正完成时由 {@link #markLogin} 记录，二次验证未通过的登录不计入。
     *
     * @param   binding
     *          绑定
     * @param   identity
     *          当前外部身份展示信息
     */
    public void updateLoginInfo(UserSsoBinding binding, ExternalIdentity identity) {
        Date now = new Date();
        userSsoBindingMapper.updateLoginInfo(binding.getId(), identity.externalUsername(), identity.externalEmail(),
                identity.displayName(), now);
    }

    /**
     * 校验绑定在登录完成前仍然有效。
     *
     * @param   bindingId
     *          绑定 ID
     * @param   userId
     *          用户 ID
     * @param   ssoConfigId
     *          SSO 配置 ID
     * @return  有效绑定
     */
    public UserSsoBinding requireActiveBinding(Integer bindingId, Integer userId, Integer ssoConfigId) {
        UserSsoBinding binding = userSsoBindingMapper.selectById(bindingId);
        var config = ssoConfigMapper.selectById(ssoConfigId);
        if (binding == null || config == null
                || !Objects.equals(binding.getUserId(), userId)
                || !Objects.equals(binding.getSsoConfigId(), ssoConfigId)
                || !Boolean.TRUE.equals(config.getEnabled())
                || !Boolean.TRUE.equals(config.getIdentityConfigConfirmed())) {
            throw new BizException(ErrorCode.BIZ_SSO_BINDING_NOT_FOUND);
        }
        return binding;
    }

    /**
     * 记录绑定最近登录时间。
     *
     * @param   bindingId
     *          绑定 ID
     */
    public void markLogin(Integer bindingId) {
        userSsoBindingMapper.updateLastLoginAt(bindingId, new Date());
    }

    /**
     * 用户解绑自己的外部账号，并撤销该用户全部会话。
     *
     * @param   userId
     *          用户 ID
     * @param   bindingId
     *          绑定 ID
     */
    public void unbind(Integer userId, Integer bindingId) {
        ensureAlternativeCredential(userId, bindingId);
        transactionService.delete(bindingId, userId, false);
        StpUtil.logout(userId);
    }

    /**
     * 管理员强制解绑用户外部账号，并撤销该用户全部会话。
     *
     * @param   userId
     *          用户 ID
     * @param   bindingId
     *          绑定 ID
     */
    public void adminUnbind(Integer userId, Integer bindingId) {
        transactionService.delete(bindingId, userId, true);
        StpUtil.logout(userId);
    }

    private void ensureAlternativeCredential(Integer userId, Integer bindingId) {
        User user = userQueryService.getById(userId);
        boolean hasPassword = user != null && StringUtils.isNotBlank(user.getPassword());
        boolean hasPasskey = userPasskeyMapper.countByUserId(userId) > 0;
        boolean hasOtherSso = userSsoBindingMapper.countEnabledOtherBindings(userId, bindingId) > 0;
        if (!hasPassword && !hasPasskey && !hasOtherSso) {
            throw new BizException(ErrorCode.BIZ_SSO_BINDING_LAST_CREDENTIAL);
        }
    }

}