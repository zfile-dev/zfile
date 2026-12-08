package im.zhaojun.zfile.module.user.service.login.verify.impl;

import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.model.entity.User2FA;
import im.zhaojun.zfile.module.user.service.User2FAService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class TwoFactorAuthLoginVerifyService {

    private final User2FAService user2FAService;

    private final SystemConfigService systemConfigService;

    /**
     * 校验已启用的用户双因素认证。
     *
     * @param   userId
     *          登录用户 ID
     * @param   twoFactorCode
     *          请求中的双因素验证码
     */
    public void verify(Integer userId, String twoFactorCode) {
        SystemConfigDTO systemConfig = systemConfigService.getSystemConfig();
        if (!BooleanUtils.isTrue(systemConfig.getTwoFactorEnable())) {
            return;
        }

        User2FA user2FA = user2FAService.getByUserId(userId);
        if (user2FA == null || !BooleanUtils.isTrue(user2FA.getEnabled())) {
            return;
        }

        user2FAService.checkCode(user2FA.getSecret(), twoFactorCode);
    }

}