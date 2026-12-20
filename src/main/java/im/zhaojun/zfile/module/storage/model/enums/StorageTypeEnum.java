package im.zhaojun.zfile.module.storage.model.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.baomidou.mybatisplus.annotation.IEnum;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;

/**
 * 存储源类型枚举
 *
 * @author zhaojun
 */
@JsonFormat(shape = JsonFormat.Shape.OBJECT)
@Getter
public enum StorageTypeEnum implements IEnum {

    /**
     * 当前系统支持的所有存储源类型
     */
    LOCAL("local", "本地存储"),
    ALIYUN("aliyun", "阿里云 OSS"),
    WEBDAV("webdav", "WebDAV"),
    TENCENT("tencent", "腾讯云 COS"),
    UPYUN("upyun", "又拍云 USS"),
    FTP("ftp", "FTP"),
    SFTP("sftp", "SFTP"),
    SMB("smb", "SMB"),
    HUAWEI("huawei", "华为云 OBS"),
    MINIO("minio", "MINIO"),
    S3("s3", "S3通用协议"),
    ONE_DRIVE("onedrive", "OneDrive"),
    ONE_DRIVE_CHINA("onedrive-china", "OneDrive 世纪互联"),
    SHAREPOINT_DRIVE("sharepoint", "SharePoint"),
    SHAREPOINT_DRIVE_CHINA("sharepoint-china", "SharePoint 世纪互联"),
    GOOGLE_DRIVE("google-drive", "Google Drive"),
    QINIU("qiniu", "七牛云 KODO"),
    DOGE_CLOUD("doge-cloud", "多吉云"),
    RAIN_CLOUD("rain-cloud", "雨云"),
    OPEN115("open115", "115"),
    CLOUD_DRIVE2("clouddrive2", "CloudDrive2"),
    BAIDU_NETDISK("baidu-netdisk", "百度网盘");

    @Schema(title = "存储源类型枚举 Key", example = "aliyun")
    @EnumValue
    private final String key;

    @Schema(title = "存储源类型枚举描述", example = "阿里云 OSS")
    private final String description;

    StorageTypeEnum(String key, String description) {
        this.key = key;
        this.description = description;
    }

    @JsonIgnore
    public String getValue() {
        return key;
    }

    /**
     * 是否通过 OAuth 授权、以访问令牌和刷新令牌连接。
     *
     * @return  OAuth 令牌型存储源返回 true
     */
    @JsonIgnore
    public boolean isOAuthToken() {
        return switch (this) {
            case ONE_DRIVE, ONE_DRIVE_CHINA, SHAREPOINT_DRIVE, SHAREPOINT_DRIVE_CHINA, GOOGLE_DRIVE, BAIDU_NETDISK, OPEN115 ->
                    true;
            default -> false;
        };
    }

    /**
     * 上传是否只能经服务端中转，这类存储源不提供关闭代理上传的选项。
     *
     * @return  必须代理上传时返回 true
     */
    @JsonIgnore
    public boolean isProxyUploadMandatory() {
        return this == CLOUD_DRIVE2 || this == GOOGLE_DRIVE || this == BAIDU_NETDISK || this == OPEN115;
    }

    /**
     * 下载是否只能经服务端中转，这类存储源不提供关闭代理下载的选项。
     *
     * @return  必须代理下载时返回 true
     */
    @JsonIgnore
    public boolean isProxyDownloadMandatory() {
        return this == GOOGLE_DRIVE || this == BAIDU_NETDISK;
    }

}