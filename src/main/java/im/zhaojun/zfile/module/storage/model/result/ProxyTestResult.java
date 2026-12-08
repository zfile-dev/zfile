package im.zhaojun.zfile.module.storage.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "网络代理连通性测试结果")
public class ProxyTestResult {

    @Schema(description = "是否连通(能否经代理到达目标地址)")
    private boolean success;

    @Schema(description = "结果说明")
    private String message;

    @Schema(description = "目标返回的 HTTP 状态码, 连接失败时为空")
    private Integer httpStatus;

    @Schema(description = "耗时(毫秒)")
    private long costMs;

    @Schema(description = "本次测试实际使用的目标地址")
    private String targetUrl;

    /**
     * 构建带目标地址的成功结果(代理连通)。
     *
     * @param   httpStatus
     *          目标返回的 HTTP 状态码
     *
     * @param   costMs
     *          耗时(毫秒)
     *
     * @param   targetUrl
     *          本次测试实际使用的目标地址
     *
     * @return  测试结果
     */
    public static ProxyTestResult ok(int httpStatus, long costMs, String targetUrl) {
        ProxyTestResult result = new ProxyTestResult();
        result.setSuccess(true);
        result.setHttpStatus(httpStatus);
        result.setCostMs(costMs);
        result.setTargetUrl(targetUrl);
        result.setMessage("代理连通, 目标返回 HTTP " + httpStatus);
        return result;
    }

    /**
     * 构建带目标地址的失败结果(代理不通)。
     *
     * @param   message
     *          失败原因
     *
     * @param   costMs
     *          耗时(毫秒)
     *
     * @param   targetUrl
     *          本次测试实际使用的目标地址
     *
     * @return  测试结果
     */
    public static ProxyTestResult fail(String message, long costMs, String targetUrl) {
        ProxyTestResult result = new ProxyTestResult();
        result.setSuccess(false);
        result.setMessage(message);
        result.setCostMs(costMs);
        result.setTargetUrl(targetUrl);
        return result;
    }

}