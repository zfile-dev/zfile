package im.zhaojun.zfile.module.config.constant;

/**
 * 系统设置字段常量.
 *
 * @author zhaojun
 */
public class SystemConfigConstant {

    public static final String MCP_ENABLED = "mcpEnabled";

    public static final String MCP_SCOPES = "mcpScopes";

    /**
     * AES 密钥的持久化配置键，修改后已保存的 AES 密钥将无法读取。
     */
    public static final String AES_HEX_KEY = "rsaHexKey";

    public static final String LOGIN_PASSWORD_RSA_PUBLIC_KEY = "loginPasswordRsaPublicKey";

    public static final String LOGIN_PASSWORD_RSA_PRIVATE_KEY = "loginPasswordRsaPrivateKey";

}