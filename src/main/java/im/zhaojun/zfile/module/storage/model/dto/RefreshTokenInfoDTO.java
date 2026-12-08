package im.zhaojun.zfile.module.storage.model.dto;

import lombok.Data;

import java.util.Date;

@Data
public class RefreshTokenInfoDTO {

    /**
     * 访问令牌，用于访问受保护的资源
     */
    private String accessToken;

    /**
     * 刷新令牌，用于获取新的访问令牌
     */
    private String refreshToken;

    /**
     * 会话令牌，通常用于 AWS 等云存储服务的临时凭证
     */
    private String sessionToken;

    /**
     * 过期时间戳(单位: 秒)
     */
    private Integer expiredAt;

    public static RefreshTokenInfoDTO success(String accessToken, String refreshToken, String sessionToken, Integer expiredAt) {
        RefreshTokenInfoDTO token = new RefreshTokenInfoDTO();
        token.setAccessToken(accessToken);
        token.setRefreshToken(refreshToken);
        token.setSessionToken(sessionToken);
        token.setExpiredAt(expiredAt);
        return token;
    }

    public static RefreshTokenInfoDTO success(String accessToken, String refreshToken, Integer expiredAt) {
        return success(accessToken, refreshToken, null, expiredAt);
    }

}