package im.zhaojun.zfile.module.storage.model.result;

import lombok.Data;

/**
 * 百度网盘设备码授权 - 轮询换取令牌状态结果.
 *
 * @author zhaojun
 */
@Data
public class BaiduNetdiskTokenStatusResult {

    /**
     * 状态: success / waiting / error
     */
    private String status;

    private String msg;

    private String accessToken;

    private String refreshToken;

    /**
     * 访问令牌过期时间戳(秒)
     */
    private Integer expiredAt;

    public static BaiduNetdiskTokenStatusResult error(String msg) {
        BaiduNetdiskTokenStatusResult result = new BaiduNetdiskTokenStatusResult();
        result.setStatus("error");
        result.setMsg(msg);
        return result;
    }

    public static BaiduNetdiskTokenStatusResult waiting() {
        BaiduNetdiskTokenStatusResult result = new BaiduNetdiskTokenStatusResult();
        result.setStatus("waiting");
        return result;
    }

    public static BaiduNetdiskTokenStatusResult success(String accessToken, String refreshToken, Integer expiredAt) {
        BaiduNetdiskTokenStatusResult result = new BaiduNetdiskTokenStatusResult();
        result.setStatus("success");
        result.setAccessToken(accessToken);
        result.setRefreshToken(refreshToken);
        result.setExpiredAt(expiredAt);
        return result;
    }

}