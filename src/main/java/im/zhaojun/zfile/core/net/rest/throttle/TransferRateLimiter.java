package im.zhaojun.zfile.core.net.rest.throttle;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.function.Supplier;

/**
 * 代理传输限速。存储源服务为原型 Bean，与静态工具类一样通过 {@code SpringUtil.getBean} 获取本接口。
 *
 * @author zhaojun
 */
public interface TransferRateLimiter {

    /**
     * 解析当前请求生效的限速值。
     *
     * @param   configuredLimit
     *          读取配置的限速值（KB/s），仅在当前请求可以限速时调用
     * @return  大于 0 的限速值；不限速时返回 null
     */
    Integer resolveLimit(Supplier<Integer> configuredLimit);

    /**
     * 按限速包装输入流。
     *
     * @param   inputStream
     *          原始输入流
     * @param   limitKb
     *          {@link #resolveLimit} 返回的限速值（KB/s）
     * @return  限速后的输入流
     */
    InputStream limit(InputStream inputStream, int limitKb);

    /**
     * 按限速包装输出流。
     *
     * @param   outputStream
     *          原始输出流
     * @param   limitKb
     *          {@link #resolveLimit} 返回的限速值（KB/s）
     * @return  限速后的输出流
     */
    OutputStream limit(OutputStream outputStream, int limitKb);

    /**
     * 解析当前请求生效的多线程下载/断点续传开关：具备对应授权时使用配置值，否则回落到存储源默认值。
     *
     * @param   configured
     *          存储源保存的开关值
     * @param   defaultValue
     *          未授权时的默认开关值
     * @return  当前请求生效的开关值
     */
    default boolean resolveEnableRange(boolean configured, boolean defaultValue) {
        return defaultValue;
    }

}