package im.zhaojun.zfile.module.user.model.request;

import lombok.Data;

/**
 * 本地 CLI 救援重置管理员请求。
 *
 * @author zhaojun
 */
@Data
public class InternalResetAdminRequest {

    /**
     * 一次性令牌，与数据目录下入口文件内的值比对。
     */
    private String token;

    /**
     * 新管理员用户名。
     */
    private String username;

    /**
     * 新管理员密码（明文，服务端加密落库）。
     */
    private String password;

}