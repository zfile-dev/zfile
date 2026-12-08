package im.zhaojun.zfile.module.onlyoffice.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
@Schema(description = "OnlyOffice 配置连通性测试结果")
public class OnlyOfficeConfigTestResult {

    @Schema(description = "整体是否通过(地址健康, 且在校验密钥时密钥正确)")
    private boolean success;

    @Schema(description = "服务地址是否可达(能否拿到任意 HTTP 响应)")
    private boolean urlReachable;

    @Schema(description = "DocumentServer healthcheck 是否返回 true(全链路健康)")
    private boolean dsHealthy;

    @Schema(description = "CommandService 入站 JWT 是否启用; 未检测或无法确定时为空")
    private Boolean jwtEnabled;

    @Schema(description = "是否对密钥进行了校验(未配置 Secret 时为 false)")
    private boolean secretChecked;

    @Schema(description = "密钥是否有效; 未校验时为空")
    private Boolean secretValid;

    @Schema(description = "DocumentServer 版本号, 校验通过时回填")
    private String version;

    @Schema(description = "结果说明")
    private String message;

    @Schema(description = "处理建议; 无需处理时为空")
    private String suggestion;

    @Schema(description = "耗时(毫秒)")
    private long costMs;

    /**
     * 构建「地址不可达」结果（连接级失败或地址非法）。
     *
     * @param   message
     *          失败原因
     *
     * @param   costMs
     *          耗时(毫秒)
     *
     * @return  测试结果
     */
    public static OnlyOfficeConfigTestResult unreachable(String message, long costMs) {
        OnlyOfficeConfigTestResult result = new OnlyOfficeConfigTestResult();
        result.success = false;
        result.urlReachable = false;
        result.dsHealthy = false;
        result.jwtEnabled = null;
        result.secretChecked = false;
        result.secretValid = null;
        result.message = message;
        result.costMs = costMs;
        return result;
    }

    /**
     * 构建「仅校验地址」结果（未配置 Secret，跳过密钥校验）。
     *
     * @param   dsHealthy
     *          healthcheck 是否返回 true
     *
     * @param   message
     *          结果说明
     *
     * @param   costMs
     *          耗时(毫秒)
     *
     * @return  测试结果
     */
    public static OnlyOfficeConfigTestResult urlOnly(boolean dsHealthy, String message, long costMs) {
        OnlyOfficeConfigTestResult result = new OnlyOfficeConfigTestResult();
        result.urlReachable = true;
        result.dsHealthy = dsHealthy;
        result.jwtEnabled = null;
        result.secretChecked = false;
        result.secretValid = null;
        result.success = dsHealthy;
        result.message = message;
        result.costMs = costMs;
        return result;
    }

    /**
     * 构建「CommandService 未启用入站 JWT」结果。
     *
     * @param   dsHealthy
     *          healthcheck 是否返回 true
     *
     * @param   version
     *          DocumentServer 版本号, 可空
     *
     * @param   message
     *          结果说明
     *
     * @param   costMs
     *          耗时(毫秒)
     *
     * @return  测试结果
     */
    public static OnlyOfficeConfigTestResult jwtDisabled(boolean dsHealthy, String version,
                                                          String message, long costMs) {
        OnlyOfficeConfigTestResult result = new OnlyOfficeConfigTestResult();
        result.urlReachable = true;
        result.dsHealthy = dsHealthy;
        result.jwtEnabled = false;
        result.secretChecked = false;
        result.secretValid = null;
        result.version = version;
        result.success = false;
        result.message = message;
        result.costMs = costMs;
        return result;
    }

    /**
     * 构建「无法确定 CommandService 入站 JWT 状态」结果。
     *
     * @param   dsHealthy
     *          healthcheck 是否返回 true
     *
     * @param   message
     *          失败原因
     *
     * @param   costMs
     *          耗时(毫秒)
     *
     * @return  测试结果
     */
    public static OnlyOfficeConfigTestResult jwtProbeFailed(boolean dsHealthy, String message, long costMs) {
        OnlyOfficeConfigTestResult result = new OnlyOfficeConfigTestResult();
        result.urlReachable = true;
        result.dsHealthy = dsHealthy;
        result.jwtEnabled = null;
        result.secretChecked = false;
        result.secretValid = null;
        result.success = false;
        result.message = message;
        result.costMs = costMs;
        return result;
    }

    /**
     * 构建「地址 + 密钥」结果（已发起密钥校验）。
     *
     * @param   dsHealthy
     *          healthcheck 是否返回 true
     *
     * @param   secretValid
     *          密钥是否有效
     *
     * @param   version
     *          DocumentServer 版本号, 可空
     *
     * @param   message
     *          结果说明
     *
     * @param   costMs
     *          耗时(毫秒)
     *
     * @return  测试结果
     */
    public static OnlyOfficeConfigTestResult withSecret(boolean dsHealthy, boolean secretValid, String version,
                                                        String message, long costMs) {
        OnlyOfficeConfigTestResult result = new OnlyOfficeConfigTestResult();
        result.urlReachable = true;
        result.dsHealthy = dsHealthy;
        result.jwtEnabled = true;
        result.secretChecked = true;
        result.secretValid = secretValid;
        result.version = version;
        result.success = dsHealthy && secretValid;
        result.message = message;
        result.costMs = costMs;
        return result;
    }

    /**
     * 附加处理建议。
     *
     * @param   suggestion
     *          处理建议
     *
     * @return  当前结果
     */
    public OnlyOfficeConfigTestResult withSuggestion(String suggestion) {
        this.suggestion = suggestion;
        return this;
    }

}