package im.zhaojun.zfile.module.user.service.login.verify.impl;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.service.UserCommandService;
import im.zhaojun.zfile.module.user.util.PasswordVerifyUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;


@Slf4j
@Service
@RequiredArgsConstructor
public class PasswordVerifyService {

    private final UserCommandService userCommandService;

    /**
     * 校验用户密码，旧格式哈希在校验通过后升级为当前格式。账号是否禁用在密码正确之后才判断，
     * 不知道密码的请求只会得到统一的登录失败，无法据此探测账号状态。
     *
     * @param   dbUser
     *          登录标识对应的用户
     * @param   requestPassword
     *          请求中的明文密码
     */
    public void verify(User dbUser, String requestPassword) {
        String dbPassword = dbUser.getPassword();
        String dbSalt = dbUser.getSalt();

        if (!PasswordVerifyUtils.verify(dbPassword, dbSalt, requestPassword)) {
            if (log.isDebugEnabled()) {
                log.debug("登录验证失败, 密码错误, 用户名: {}", dbUser.getUsername());
            }
            throw new BizException(ErrorCode.BIZ_LOGIN_ERROR);
        }

        if (!User.isEnabled(dbUser)) {
            throw new BizException(ErrorCode.BIZ_USER_DISABLED);
        }

        if (PasswordVerifyUtils.needsRehash(dbPassword)) {
            userCommandService.upgradePasswordHash(dbUser.getId(), dbPassword, PasswordVerifyUtils.hash(requestPassword));
        }
    }

}