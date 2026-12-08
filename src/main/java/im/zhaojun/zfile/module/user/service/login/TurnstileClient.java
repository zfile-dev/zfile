package im.zhaojun.zfile.module.user.service.login;

/**
 * Turnstile 远程校验客户端。
 *
 * @author zhaojun
 */
public interface TurnstileClient {

    /**
     * 调用 Cloudflare Turnstile siteverify 接口。
     *
     * @param   secretKey
     *          Turnstile Secret Key
     * @param   turnstileToken
     *          前端提交的 Turnstile Token
     * @param   clientIp
     *          客户端 IP
     * @return  Turnstile 原始响应体
     */
    String verify(String secretKey, String turnstileToken, String clientIp);

}