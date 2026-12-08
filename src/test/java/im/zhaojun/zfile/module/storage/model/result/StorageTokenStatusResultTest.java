package im.zhaojun.zfile.module.storage.model.result;

import im.zhaojun.zfile.module.storage.model.bo.RefreshTokenCacheBO;
import im.zhaojun.zfile.module.storage.model.dto.RefreshTokenInfoDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link StorageTokenStatusResult} 测试。
 *
 * @author zhaojun
 */
@DisplayName("StorageTokenStatusResult 令牌刷新状态测试")
class StorageTokenStatusResultTest {

    @Test
    @DisplayName("刷新成功时按秒级时间戳换算过期时间")
    void from_success_shouldConvertExpiredAtSeconds() {
        RefreshTokenCacheBO.RefreshTokenInfo info = RefreshTokenCacheBO.RefreshTokenInfo.success(
                RefreshTokenInfoDTO.success("access", "refresh", 1_700_000_000));

        StorageTokenStatusResult result = StorageTokenStatusResult.from(info);

        assertTrue(result.isSuccess());
        assertEquals(info.getLastRefreshTime(), result.getLastRefreshTime());
        assertEquals(new Date(1_700_000_000_000L), result.getExpiredAt());
    }

    @Test
    @DisplayName("刷新成功但服务端未返回有效期时过期时间为空")
    void from_successWithoutExpiredAt_shouldLeaveExpiredAtNull() {
        RefreshTokenCacheBO.RefreshTokenInfo info = RefreshTokenCacheBO.RefreshTokenInfo.success(
                RefreshTokenInfoDTO.success("access", "refresh", null));

        StorageTokenStatusResult result = StorageTokenStatusResult.from(info);

        assertTrue(result.isSuccess());
        assertNull(result.getExpiredAt());
    }

    @Test
    @DisplayName("刷新失败时保留失败原因且过期时间为空")
    void from_fail_shouldKeepMessageWithoutExpiredAt() {
        RefreshTokenCacheBO.RefreshTokenInfo info = RefreshTokenCacheBO.RefreshTokenInfo.fail("invalid_grant");

        StorageTokenStatusResult result = StorageTokenStatusResult.from(info);

        assertFalse(result.isSuccess());
        assertEquals("invalid_grant", result.getMsg());
        assertNull(result.getExpiredAt());
    }

}