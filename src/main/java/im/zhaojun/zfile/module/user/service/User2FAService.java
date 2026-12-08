package im.zhaojun.zfile.module.user.service;

import dev.samstevens.totp.code.CodeVerifier;
import dev.samstevens.totp.qr.QrData;
import dev.samstevens.totp.qr.QrDataFactory;
import dev.samstevens.totp.secret.SecretGenerator;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.RequestHolder;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import im.zhaojun.zfile.module.user.mapper.User2FAMapper;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.entity.User2FA;
import im.zhaojun.zfile.module.user.model.result.LoginTwoFactorAuthenticatorResult;
import im.zhaojun.zfile.module.user.model.result.TwoFAStatusResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;

/**
 * 用户双因素认证 Service
 *
 * @author zhaojun
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class User2FAService {

    private final User2FAMapper user2FAMapper;

    private final UserMapper userMapper;

    private final SecretGenerator secretGenerator;

    private final QrDataFactory qrDataFactory;

    private final CodeVerifier verifier;

    private final AuditLogService auditLogService;

    /**
     * 根据用户 ID 获取 2FA 配置
     *
     * @param   userId
     *          用户 ID
     *
     * @return  2FA 配置
     */
    public User2FA getByUserId(Integer userId) {
        return user2FAMapper.findByUserId(userId);
    }

    /**
     * 获取用户 2FA 状态
     *
     * @param   userId
     *          用户 ID
     *
     * @return  是否已配置及是否已启用
     */
    public TwoFAStatusResult getStatus(Integer userId) {
        User2FA user2FA = getByUserId(userId);
        TwoFAStatusResult result = new TwoFAStatusResult();
        result.setConfigured(user2FA != null);
        result.setEnabled(user2FA != null && BooleanUtils.isTrue(user2FA.getEnabled()));
        return result;
    }

    /**
     * 检查用户是否启用了 2FA
     *
     * @param   userId
     *          用户 ID
     *
     * @return  是否启用
     */
    public boolean isEnabled(Integer userId) {
        User2FA user2FA = getByUserId(userId);
        return user2FA != null && BooleanUtils.isTrue(user2FA.getEnabled());
    }

    /**
     * 生成 2FA 配置（二维码和密钥）
     *
     * @param   userId
     *          用户 ID
     *
     * @return  2FA 配置结果
     */
    public LoginTwoFactorAuthenticatorResult setupDevice(Integer userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.BIZ_USER_NOT_EXIST);
        }

        // 生成 2FA 密钥
        String secret = secretGenerator.generate();

        // 生成二维码 URI：issuer 优先取请求 Host，冒号会破坏 otpauth label 格式时回退默认值
        String host = RequestHolder.getRequestHostName();
        String issuer = (StringUtils.isNotBlank(host) && !host.contains(":")) ? host : "ZFile";
        QrData data = qrDataFactory.newBuilder()
                .label(issuer + ":" + user.getUsername())
                .secret(secret)
                .issuer(issuer)
                .build();

        return new LoginTwoFactorAuthenticatorResult(data.getUri(), secret);
    }

    /**
     * 验证并绑定 2FA
     *
     * @param   userId
     *          用户 ID
     *
     * @param   secret
     *          2FA 密钥
     *
     * @param   code
     *          验证码
     */
    @Transactional(rollbackFor = Exception.class)
    public void deviceVerify(Integer userId, String secret, String code) {
        checkCode(secret, code);

        User2FA user2FA = getByUserId(userId);
        Boolean oldEnabled = user2FA == null ? null : user2FA.getEnabled();
        if (user2FA == null) {
            user2FA = new User2FA();
            user2FA.setUserId(userId);
            user2FA.setCreatedAt(new Date());
        }
        user2FA.setSecret(secret);
        user2FA.setEnabled(true);
        user2FA.setUpdatedAt(new Date());

        if (user2FA.getId() == null) {
            user2FAMapper.insert(user2FA);
        } else {
            user2FAMapper.updateById(user2FA);
        }

        User user = userMapper.selectById(userId);
        log.info("用户 {} 绑定 2FA 成功", user != null ? user.getUsername() : userId);
        auditLogService.success(AuditLogActionEnum.USER_2FA_BIND, "USER", userId,
                user != null ? user.getUsername() : null, "绑定 2FA",
                AuditValueFormatter.buildChangeDetail("enabled", oldEnabled, true));
    }

    /**
     * 切换 2FA 启用状态（保留密钥）
     *
     * @param   userId
     *          用户 ID
     *
     * @param   enabled
     *          是否启用
     */
    @Transactional(rollbackFor = Exception.class)
    public void toggleEnabled(Integer userId, boolean enabled) {
        User2FA user2FA = getByUserId(userId);
        if (user2FA == null) {
            throw new BizException(ErrorCode.BIZ_2FA_NOT_CONFIGURED);
        }
        Boolean oldEnabled = user2FA.getEnabled();
        user2FA.setEnabled(enabled);
        user2FA.setUpdatedAt(new Date());
        user2FAMapper.updateById(user2FA);

        User user = userMapper.selectById(userId);
        log.info("用户 {} {} 2FA", user != null ? user.getUsername() : userId, enabled ? "启用" : "暂时禁用");
        auditLogService.success(AuditLogActionEnum.USER_2FA_UPDATE, "USER", userId,
                user != null ? user.getUsername() : null, enabled ? "启用 2FA" : "暂时禁用 2FA",
                AuditValueFormatter.buildChangeDetail("enabled", oldEnabled, enabled));
    }

    /**
     * 删除 2FA 配置
     *
     * @param   userId
     *          用户 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void disable(Integer userId) {
        user2FAMapper.deleteByUserId(userId);

        User user = userMapper.selectById(userId);
        log.info("用户 {} 删除 2FA 配置", user != null ? user.getUsername() : userId);
        auditLogService.success(AuditLogActionEnum.USER_2FA_DELETE, "USER", userId,
                user != null ? user.getUsername() : null, "删除 2FA 配置");
    }

    /**
     * 验证 2FA 验证码
     *
     * @param   secret
     *          2FA 密钥
     *
     * @param   code
     *          验证码，未填写时按验证失败处理（TOTP 库遇到 null 会抛出空指针）
     */
    public void checkCode(String secret, String code) {
        if (StringUtils.isBlank(code) || !verifier.isValidCode(secret, code)) {
            throw new BizException(ErrorCode.BIZ_2FA_CODE_ERROR);
        }
    }

}