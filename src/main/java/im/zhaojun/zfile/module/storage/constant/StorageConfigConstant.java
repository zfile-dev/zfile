package im.zhaojun.zfile.module.storage.constant;

/**
 * 存储源设置字段常量.
 *
 * @author zhaojun
 */
public class StorageConfigConstant {

    public static final String ACCESS_TOKEN_KEY = "accessToken";

    public static final String REFRESH_TOKEN_KEY = "refreshToken";

    public static final String REFRESH_TOKEN_EXPIRED_AT_KEY = "refreshTokenExpiredAt";

    /**
     * 网络出站代理引用字段 key. 存储源(OneDrive / GoogleDrive / 115 等)在 storage_source_config 中
     * 以单行 name=proxyId 引用代理池记录 network_proxy.id; 删除代理时按此 key 反查引用关系。
     */
    public static final String PROXY_ID_KEY = "proxyId";

    /**
     * OAuth token 回显占位符. 管理端编辑回显时, accessToken / refreshToken 以此占位替代明文下发,
     * 避免敏感 token 暴露到前端; 编辑保存若未重新授权, 后端以库中现值为准, 占位不会被写库.
     */
    public static final String MASKED_TOKEN_PLACEHOLDER = "******";

}