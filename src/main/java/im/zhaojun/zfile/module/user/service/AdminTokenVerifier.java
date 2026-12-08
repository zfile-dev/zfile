package im.zhaojun.zfile.module.user.service;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.convert.Convert;
import org.springframework.stereotype.Service;

/**
 * 长连接（日志 WebSocket、监控 SSE）的管理员身份校验。
 *
 * <p>长连接建立后不再经过 Sa-Token 的请求拦截器，每次校验都按令牌重新读取登录态，并按登录用户重新查询管理员身份，
 * 使登出或撤销管理员后的下一次校验即失败。
 *
 * @author zhaojun
 */
@Service
public class AdminTokenVerifier {

    private final UserService userService;

    public AdminTokenVerifier(UserService userService) {
        this.userService = userService;
    }

    /**
     * 按令牌校验登录态和管理员身份。
     *
     * @param   token
     *          登录令牌
     *
     * @return  校验结果；令牌无效或已登出时 {@link Result#loginId()} 为 null，且不查询管理员身份
     */
    public Result verifyToken(String token) {
        return verifyLoginId(StpUtil.getLoginIdByToken(token));
    }

    /**
     * 按当前请求的登录态校验管理员身份，供握手请求未携带令牌时使用。
     *
     * @return  校验结果；当前请求未登录时 {@link Result#loginId()} 为 null，且不查询管理员身份
     */
    public Result verifyCurrentLogin() {
        return verifyLoginId(StpUtil.isLogin() ? StpUtil.getLoginId() : null);
    }

    private Result verifyLoginId(Object loginId) {
        if (loginId == null) {
            return new Result(null, false);
        }
        return new Result(loginId, userService.isAdmin(Convert.toInt(loginId)));
    }

    /**
     * 管理员校验结果。
     *
     * @param   loginId
     *          登录用户 ID，未登录时为 null
     *
     * @param   admin
     *          是否为管理员，未登录时为 false
     */
    public record Result(Object loginId, boolean admin) {

        public boolean loggedIn() {
            return loginId != null;
        }

    }

}