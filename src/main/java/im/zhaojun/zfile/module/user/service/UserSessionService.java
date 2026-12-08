package im.zhaojun.zfile.module.user.service;

import cn.dev33.satoken.stp.StpUtil;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Objects;

/**
 * 用户登录会话管理.
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class UserSessionService {

    @Resource
    private SystemConfigService systemConfigService;

    /**
     * 密码修改成功后，按安全配置「修改密码后注销其他会话」注销该用户的登录会话。
     * 当前请求属于该用户时保留当前会话，其余终端须使用新密码重新登录。
     * 须在密码写入提交后、写事务外调用：会话可能存储在数据库中。注销失败时密码已生效，只记录日志，不影响改密结果。
     *
     * @param   userId
     *          已修改密码的用户 ID
     */
    public void logoutAfterPasswordChange(Integer userId) {
        if (!Boolean.TRUE.equals(systemConfigService.getSystemConfig().getPasswordChangeLogoutSessions())) {
            return;
        }
        try {
            String keepToken = currentTokenOf(userId);
            int count = 0;
            for (String tokenValue : StpUtil.getTokenValueListByLoginId(userId)) {
                if (!tokenValue.equals(keepToken)) {
                    StpUtil.logoutByTokenValue(tokenValue);
                    count++;
                }
            }
            log.info("用户 {} 修改密码后注销其他会话 {} 个", userId, count);
        } catch (RuntimeException e) {
            log.error("用户 {} 密码已修改，但注销其他会话失败", userId, e);
        }
    }

    private String currentTokenOf(Integer userId) {
        String tokenValue = StpUtil.getTokenValue();
        if (tokenValue == null) {
            return null;
        }
        Object loginId = StpUtil.getLoginIdByToken(tokenValue);
        return loginId != null && Objects.equals(String.valueOf(userId), String.valueOf(loginId)) ? tokenValue : null;
    }

}