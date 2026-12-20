package im.zhaojun.zfile.module.storage.model.dto;

import cn.hutool.core.convert.Convert;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.annotation.JsonSerialize;
import im.zhaojun.zfile.core.config.jackson.JSONStringDeserializer;
import im.zhaojun.zfile.core.config.jackson.JSONStringSerializer;
import im.zhaojun.zfile.module.storage.constant.StorageConfigConstant;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 所有存储源的全部参数
 *
 * @author zhaojun
 */
@Data
@Schema(description = "存储源所有拓展参数")
public class StorageSourceAllParamDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(title = "Endpoint 接入点", example = "oss-cn-beijing.aliyuncs.com")
    private String endPoint;

    @Schema(title = "Endpoint 接入点协议", example = "http")
    private String endPointScheme;

    @Schema(title = "路径风格", example = "path-style")
    private String pathStyle;

    @Schema(title = "是否是私有空间", example = "true")
    private Boolean isPrivate;

    @Schema(title = "代理下载生成签名链接", example = "true")
    private boolean proxyPrivate;

    @Schema(title = "accessKey", example = "YOUR_ACCESS_KEY")
    private String accessKey;

    @Schema(title = "secretKey", example = "YOUR_SECRET_KEY")
    private String secretKey;

    @Schema(title = "appKey", example = "YOUR_APP_KEY")
    private String appKey;

    @Schema(title = "bucket 名称", example = "zfile-test")
    private String bucketName;

    @Schema(title = "原 bucket 名称", example = "zfile-test")
    private String originBucketName;

    @Schema(title = "域名或 IP", example = "127.0.0.1")
    private String host;

    @Schema(title = "端口", example = "8080")
    private String port;

    @Schema(title = "访问令牌", example = "YOUR_ACCESS_TOKEN")
    private String accessToken;

    @Schema(title = "刷新令牌", example = "YOUR_REFRESH_TOKEN")
    private String refreshToken;

    @Schema(title = "刷新令牌到期时间(秒)", example = "1752994685")
    private Integer refreshTokenExpiredAt;

    @Schema(title = "接口请求频率限制", example = "1.5")
    private Double qps;

    @Schema(title = "secretId", example = "YOUR_SECRET_ID")
    private String secretId;

    @Schema(title = "文件路径", example = "/root/")
    private String filePath;

    @Schema(title = "用户名", example = "admin")
    private String username;

    @Schema(title = "密码", example = "YOUR_PASSWORD")
    private String password;

    @Schema(title = "密钥", example = "YOUR_PRIVATE_KEY")
    private String privateKey;

    @Schema(title = "密钥 passphrase", example = "YOUR_PASSPHRASE")
    private String passphrase;

    /**
     * 用包装类型：请求省略时按参数默认值开启校验，而不是被当作 false。
     */
    @Schema(title = "SFTP 校验主机密钥", example = "true")
    private Boolean verifyHostKey;

    @Schema(title = "SFTP 主机密钥", example = "[192.168.1.10]:22 ssh-ed25519 SHA256:XGs8bEdJ5GKQwlTIjsXAyxw0lAODXiJ4PmQJ1Cq8BsY")
    private String hostKey;

    @Schema(title = "SMB 共享名", example = "public")
    private String shareName;

    @Schema(title = "SMB 认证方式", example = "password", allowableValues = {"password", "guest", "anonymous"})
    private String authType;

    @Schema(title = "SMB 域或工作组", example = "WORKGROUP")
    private String authDomain;

    @Schema(title = "SMB 要求签名", example = "false")
    private boolean requireSigning;

    @Schema(title = "SMB 要求加密", example = "false")
    private boolean requireEncryption;

    @Schema(title = "域名", example = "http://zfile-test.oss-cn-beijing.aliyuncs.com")
    private String domain;

    @Schema(title = "基路径", example = "/root/")
    private String basePath;

    @Schema(title = "token", example = "YOUR_TOKEN")
    private String token;

    @Schema(title = "私有空间下载签名有效期(秒)", example = "1800")
    private Integer tokenTime;

    @Schema(title = "代理下载签名有效期(秒)", example = "1800")
    private Integer proxyTokenTime;

    @Schema(title = "siteId", example = "ltzx124yu54z")
    private String siteId;

    @Schema(title = "listId", example = "nbmyuoya12sz")
    private String listId;

    @Schema(title = "下载反代域名", example = "http://zfile-oroxy.zfile.vip")
    private String proxyDomain;

    @Schema(title = "clientId", example = "YOUR_CLIENT_ID")
    private String clientId;

    @Schema(title = "clientSecret", example = "YOUR_CLIENT_SECRET")
    private String clientSecret;

    @Schema(title = "回调地址", example = "https://zfile.jun6.net/onedrive/callback")
    private String redirectUri;

    @Schema(title = "区域", example = "cn-beijing")
    private String region;

    @Schema(title = "url", example = "url 链接")
    private String url;

    @Schema(title = "编码格式", example = "UTF-8")
    private String encoding;

    @Schema(title = "单连接限速", example = "1024", description ="可限制单连接的下载速度, 单位为 KB/s. (多线程下载, 则为每个线程最大速度)")
    private Integer limitSpeed;

    @Schema(title = "存储源默认代理下载限速", example = "1024", description = "单位 KB/s，null 或小于等于 0 表示不限速；用户显式配置可覆盖并高于此值，多线程下载按单线程限速")
    private Integer proxyLimitSpeed;

    @Schema(title = "存储源默认代理上传限速", example = "1024", description = "单位 KB/s，null 或小于等于 0 表示不限速；用户显式配置可覆盖并高于此值")
    private Integer proxyUploadLimitSpeed;

    @Schema(title = "允许多线程下载", example = "true")
    private boolean enableRange;

    @Schema(title = "Google 共享云端硬盘 ID", description = "留空则访问个人「我的云端硬盘」", example = "0AGrY0xF1D7PEUk9PV2")
    private String driveId;

    @Schema(title = "显示 Google Drive 与我共享内容", example = "false")
    private boolean enableSharedWithMe;

    @Schema(title = "启用 aws-chunked 分块编码", description = "省略时使用对应存储源类型的默认值")
    private Boolean chunkedEncodingEnabled;

    @Schema(title = "启用代理上传", example = "true")
    private boolean enableProxyUpload;

    @Schema(title = "启用代理下载", example = "true")
    private boolean enableProxyDownload;

    @Schema(title = "下载重定向模式", example = "true")
    private boolean redirectMode;

    @Schema(title = "CloudDrive2 对外下载地址", example = "https://drive.example.com")
    private String cloudDrive2PublicUrl;

    @Schema(title = "FTP 模式", example = "passive")
    private String ftpMode;

    @Schema(title = "FTP 连接协议", example = "ftpsExplicit", allowableValues = {"ftp", "ftpsExplicit", "ftpsImplicit"})
    private String ftpProtocol = "ftp";

    @Schema(title = "WebDAV 文件复制回退级别", example = "serverSide")
    private String copyFallbackLevel;

    @Schema(title = "最大连接数", example = "8")
    private Integer maxConnections;

    @Schema(title = "下载链接强制下载", example = "true")
    private boolean proxyLinkForceDownload;

    @Schema(title = "S3 跨域配置", example = "[]")
    @JsonSerialize(using = JSONStringSerializer.class)
    @JsonDeserialize(using = JSONStringDeserializer.class)
    private String corsConfigList;

    // ========== RestClient 相关配置 ==========
    // 网络代理字段, 对应 RestClientParam 的 proxyId(引用代理池 network_proxy.id)
    @Schema(title = "网络代理 ID", example = "1")
    private Integer proxyId;

    @Schema(title = "连接超时(秒)", example = "5")
    private Integer connectTimeoutSecond;

    @Schema(title = "读取超时(秒)", example = "20")
    private Integer readTimeoutSecond;

    /**
     * 用存储源已保存的配置覆盖访问令牌、刷新令牌和令牌到期时间，其余参数保持表单值。
     *
     * @param   savedConfigList
     *          存储源已保存的参数配置
     */
    public void applySavedTokens(List<StorageSourceConfig> savedConfigList) {
        for (StorageSourceConfig config : savedConfigList) {
            String value = config.getValue();
            switch (config.getName()) {
                case StorageConfigConstant.ACCESS_TOKEN_KEY -> accessToken = value;
                case StorageConfigConstant.REFRESH_TOKEN_KEY -> refreshToken = value;
                case StorageConfigConstant.REFRESH_TOKEN_EXPIRED_AT_KEY ->
                        refreshTokenExpiredAt = value == null ? null : Convert.toInt(value);
                default -> {
                }
            }
        }
    }

}