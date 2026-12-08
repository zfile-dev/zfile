package im.zhaojun.zfile.module.storage.model.result;

import im.zhaojun.zfile.module.storage.model.bo.RefreshTokenCacheBO;
import im.zhaojun.zfile.module.storage.model.dto.RefreshTokenInfoDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.Date;

/**
 * 存储源令牌刷新状态，只包含状态信息，不包含令牌本身。
 *
 * @author zhaojun
 */
@Data
@Schema(description = "存储源令牌刷新状态")
public class StorageTokenStatusResult {

    @Schema(title = "最近一次刷新是否成功")
    private boolean success;

    @Schema(title = "刷新失败原因")
    private String msg;

    @Schema(title = "最近一次刷新时间")
    private Date lastRefreshTime;

    @Schema(title = "令牌过期时间，刷新失败或服务端未返回有效期时为空")
    private Date expiredAt;

    /**
     * 从令牌刷新缓存构建状态，过期时间由秒级时间戳转换。
     *
     * @param   refreshTokenInfo
     *          令牌刷新缓存
     *
     * @return  令牌刷新状态
     */
    public static StorageTokenStatusResult from(RefreshTokenCacheBO.RefreshTokenInfo refreshTokenInfo) {
        StorageTokenStatusResult result = new StorageTokenStatusResult();
        result.setSuccess(refreshTokenInfo.isSuccess());
        result.setMsg(refreshTokenInfo.getMsg());
        result.setLastRefreshTime(refreshTokenInfo.getLastRefreshTime());
        RefreshTokenInfoDTO data = refreshTokenInfo.getData();
        if (data != null && data.getExpiredAt() != null) {
            result.setExpiredAt(new Date(data.getExpiredAt() * 1000L));
        }
        return result;
    }

}