package im.zhaojun.zfile.core.exception;

/**
 * 错误页/跳转地址提供者, 由配置模块提供实现, 供全局异常处理器在非 Ajax 请求时重定向到前端错误页.
 *
 * @author zhaojun
 */
public interface ErrorPageUrlProvider {

    /**
     * 获取前端 403 页面地址.
     *
     * @return  前端 403 页面地址
     */
    String getForbiddenUrl();

    /**
     * 获取前端 403 页面地址, 可以指定 code 和 message.
     *
     * @param   code
     *          指定错误码
     *
     * @param   message
     *          指定错误信息
     *
     * @return  前端 403 页面地址
     */
    String getForbiddenUrl(String code, String message);

    /**
     * 获取前端 404 页面地址, 可以指定 code 和 message.
     *
     * @param   code
     *          指定错误码
     *
     * @param   message
     *          指定错误信息
     *
     * @return  前端 404 页面地址
     */
    String getNotFoundUrl(String code, String message);

    /**
     * 获取前端 500 页面地址, 可以指定 code 和 message.
     *
     * @param   code
     *          指定错误码
     *
     * @param   message
     *          指定错误信息
     *
     * @return  前端 500 页面地址
     */
    String getErrorPageUrl(String code, String message);

    /**
     * 获取前端登录页面地址.
     *
     * @return  前端登录页面地址
     */
    String getLoginUrl();

}