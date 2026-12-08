package im.zhaojun.zfile.module.storage.service.base;

import tools.jackson.databind.JsonNode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.constant.StorageConfigConstant;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.model.bo.RefreshTokenCacheBO;
import im.zhaojun.zfile.module.storage.model.dto.RefreshTokenInfoDTO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.oauth2.service.IOAuth2Service;
import im.zhaojun.zfile.module.storage.service.StorageSourceConfigService;
import org.slf4j.LoggerFactory;

import java.util.Arrays;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * 需要刷新 Token 服务的存储源
 *
 * @author zhaojun
 */
public interface RefreshTokenService extends BaseFileService {

    /**
     * 刷新存储源 AccessToken 并写入令牌缓存；由 {@link #ensureFreshTokenInfo} 在缓存缺失或过期时按需调用。
     */
    void refreshAccessToken();

    /**
     * 获取令牌缓存，缺失或过期时刷新。同一存储源的刷新操作串行执行。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   storageSimpleInfo
     *          存储源简要信息（仅用于日志）
     *
     * @return  未过期的刷新令牌信息
     */
    default RefreshTokenCacheBO.RefreshTokenInfo ensureFreshTokenInfo(Integer storageId, String storageSimpleInfo) {
        RefreshTokenCacheBO.RefreshTokenInfo refreshTokenInfo = RefreshTokenCacheBO.getRefreshTokenInfo(storageId);

        if (refreshTokenInfo == null || refreshTokenInfo.isExpired()) {
            // 双重检查锁定，确保同一 storageId 同时只有一个线程在刷新 AccessToken
            synchronized (("storage-refresh-" + storageId).intern()) {
                // 双重检查，再次从缓存读取，确认是否其他线程已刷新过
                refreshTokenInfo = RefreshTokenCacheBO.getRefreshTokenInfo(storageId);
                if (refreshTokenInfo == null || refreshTokenInfo.isExpired()) {
                    LoggerFactory.getLogger(RefreshTokenService.class).info("{} AccessToken 未获取或已过期, 尝试刷新.", storageSimpleInfo);
                    refreshAccessToken();
                    refreshTokenInfo = RefreshTokenCacheBO.getRefreshTokenInfo(storageId);
                }
            }
        }

        if (refreshTokenInfo == null) {
            throw new SystemException("存储源 " + storageId + " AccessToken 刷新失败: 未找到刷新令牌信息.");
        }

        return refreshTokenInfo;
    }

    /**
     * 执行一次令牌刷新并写入令牌缓存。刷新失败时令牌缓存记为失败，失败原因显示在管理端存储源列表的 Token 状态中；
     * 原异常是 BizException 时保留其错误码和状态码补充存储源信息后抛出，否则抛出以原异常为 cause 的 SystemException，
     * 两者的信息都包含原异常信息。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   refresh
     *          向服务商获取新令牌，失败时抛出异常
     */
    default void refreshTokenCache(Integer storageId, Supplier<RefreshTokenInfoDTO> refresh) {
        RefreshTokenInfoDTO tokenInfo;
        try {
            tokenInfo = refresh.get();
        } catch (Exception e) {
            RefreshTokenCacheBO.putRefreshTokenInfo(storageId,
                    RefreshTokenCacheBO.RefreshTokenInfo.fail("AccessToken 刷新失败: " + e.getMessage()));
            String message = "存储源 " + storageId + " 刷新令牌失败: " + e.getMessage();
            if (e instanceof BizException bizException) {
                throw new BizException(bizException, message);
            }
            throw new SystemException(message, e);
        }
        RefreshTokenCacheBO.putRefreshTokenInfo(storageId, RefreshTokenCacheBO.RefreshTokenInfo.success(tokenInfo));
    }

    /**
     * 用存储源配置中保存的刷新令牌向服务商换取新令牌，写回存储源配置并写入令牌缓存。
     * <p>
     * 令牌响应缺少 access_token 时刷新失败；未返回 refresh_token 时沿用当前刷新令牌；未返回 expires_in 时
     * 按 {@code defaultExpiresIn} 计算到期时间，{@code defaultExpiresIn} 为 null 时刷新失败。刷新失败时不写存储源配置。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   configService
     *          存储源配置服务，读取当前刷新令牌并保存新令牌
     *
     * @param   defaultExpiresIn
     *          服务商公布的访问令牌默认有效期（秒），服务商未公布时传 null
     *
     * @param   tokenRequest
     *          服务商令牌请求：入参为当前刷新令牌，返回含 access_token、refresh_token、expires_in 字段的 JSON 对象；
     *          请求失败或服务商返回错误时抛出异常
     */
    default void refreshOAuth2Token(Integer storageId, StorageSourceConfigService configService,
                                    Integer defaultExpiresIn, Function<String, JsonNode> tokenRequest) {
        refreshTokenCache(storageId, () -> {
            StorageSourceConfig refreshTokenConfig = configService.findByStorageIdAndName(storageId, StorageConfigConstant.REFRESH_TOKEN_KEY);
            String currentRefreshToken = refreshTokenConfig.getValue();
            RefreshTokenInfoDTO tokenInfo = toRefreshedToken(storageId, tokenRequest.apply(currentRefreshToken),
                    currentRefreshToken, defaultExpiresIn);

            StorageSourceConfig accessTokenConfig = configService.findByStorageIdAndName(storageId, StorageConfigConstant.ACCESS_TOKEN_KEY);
            StorageSourceConfig expiredAtConfig = configService.findByStorageIdAndName(storageId, StorageConfigConstant.REFRESH_TOKEN_EXPIRED_AT_KEY);
            accessTokenConfig.setValue(tokenInfo.getAccessToken());
            refreshTokenConfig.setValue(tokenInfo.getRefreshToken());
            expiredAtConfig.setValue(String.valueOf(tokenInfo.getExpiredAt()));
            configService.updateBatch(storageId, Arrays.asList(accessTokenConfig, refreshTokenConfig, expiredAtConfig));
            return tokenInfo;
        });
    }

    /**
     * 初始化存储源时写入令牌缓存：连接探测模式下使用表单令牌写入临时缓存；未记录到期时间时立即刷新令牌；
     * 否则直接缓存已保存的令牌。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   accessToken
     *          已保存的访问令牌
     *
     * @param   refreshToken
     *          已保存的刷新令牌
     *
     * @param   refreshTokenExpiredAt
     *          已保存的令牌到期时间戳（秒），为 null 时立即刷新
     */
    default void initTokenCache(Integer storageId, String accessToken, String refreshToken, Integer refreshTokenExpiredAt) {
        if (StorageContextFlag.CONNECTION_PROBE.isActive()) {
            setupProbeTokenCache(storageId, accessToken, refreshToken);
            return;
        }
        if (refreshTokenExpiredAt == null) {
            refreshAccessToken();
        } else {
            RefreshTokenInfoDTO tokenInfoDTO = RefreshTokenInfoDTO.success(accessToken, refreshToken, refreshTokenExpiredAt);
            RefreshTokenCacheBO.putRefreshTokenInfo(storageId, RefreshTokenCacheBO.RefreshTokenInfo.success(tokenInfoDTO));
        }
    }

    /**
     * 连接探测模式下, 用表单现有 accessToken 写一个远期有效的令牌缓存.
     *
     * @param   storageId
     *          临时存储源 ID
     *
     * @param   accessToken
     *          表单填写的访问令牌
     *
     * @param   refreshToken
     *          表单填写的刷新令牌
     */
    default void setupProbeTokenCache(Integer storageId, String accessToken, String refreshToken) {
        int probeExpiredAt = (int) (System.currentTimeMillis() / 1000L + 3600);
        RefreshTokenInfoDTO tokenInfoDTO = RefreshTokenInfoDTO.success(accessToken, refreshToken, probeExpiredAt);
        RefreshTokenCacheBO.putRefreshTokenInfo(storageId, RefreshTokenCacheBO.RefreshTokenInfo.success(tokenInfoDTO));
    }

    /**
     * 该存储源能否在保存前用表单参数初始化并探测连接。返回 false 时，连接测试、目录浏览等临时连接操作提示保存后再验证。
     *
     * @return  是否支持连接探测
     */
    default boolean supportsConnectionProbe() {
        return true;
    }

    private RefreshTokenInfoDTO toRefreshedToken(Integer storageId, JsonNode response, String currentRefreshToken,
                                                 Integer defaultExpiresIn) {
        String accessToken = response.path(IOAuth2Service.ACCESS_TOKEN_FIELD_NAME).asText(null);
        if (StringUtils.isEmpty(accessToken)) {
            throw new SystemException("存储源 " + storageId + " 刷新令牌失败, 获取到令牌为空.");
        }

        String refreshToken = response.path(IOAuth2Service.REFRESH_TOKEN_FIELD_NAME).asText(null);
        if (StringUtils.isEmpty(refreshToken)) {
            refreshToken = currentRefreshToken;
        }

        JsonNode expiresInNode = response.path(IOAuth2Service.EXPIRES_IN_FIELD_NAME);
        Integer expiresIn = defaultExpiresIn;
        if (!expiresInNode.isMissingNode() && !expiresInNode.isNull()) {
            expiresIn = expiresInNode.asInt();
        }
        if (expiresIn == null) {
            throw new SystemException("存储源 " + storageId + " 刷新令牌失败, 令牌响应未返回 expires_in, 无法确定访问令牌到期时间.");
        }
        return RefreshTokenInfoDTO.success(accessToken, refreshToken, (int) (System.currentTimeMillis() / 1000) + expiresIn);
    }

}