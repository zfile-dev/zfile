package im.zhaojun.zfile.module.log.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.core.util.RequestHolder;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.http.HttpHeaders;

import java.io.Serializable;
import java.util.Date;

/**
 * 文件下载日志 entity
 *
 * @author zhaojun
 */
@Data
@Tag(name ="文件下载日志")
@TableName(value = "`download_log`")
@NoArgsConstructor
public class DownloadLog implements Serializable {

    public static final String DOWNLOAD_TYPE_DIRECT_LINK = "directLink";

    public static final String DOWNLOAD_TYPE_SHORT_LINK = "shortLink";

    public static final String DOWNLOAD_TYPE_PROXY = "proxyDownload";

    public static final String DOWNLOAD_TYPE_FILE = "file";

    public static final String DOWNLOAD_TYPE_FILE_BATCH = "fileBatch";

    public static final String DOWNLOAD_TYPE_FILE_PACKAGE = "filePackage";

    public static final String DOWNLOAD_TYPE_SHARE = "share";

    public static final String DOWNLOAD_TYPE_SHARE_BATCH = "shareBatch";

    public static final String DOWNLOAD_TYPE_SHARE_PACKAGE = "sharePackage";

    public static final String DOWNLOAD_TYPE_PREVIEW = "preview";

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    @Schema(title = "ID, 新增无需填写", example = "1")
    private Integer id;


    @TableField(value = "`download_type`")
    @Schema(title="下载类型", example = "directLink", allowableValues = "directLink, shortLink, proxyDownload, file, fileBatch, filePackage, share, shareBatch, sharePackage, preview")
    private String downloadType;


    @TableField(value = "`path`")
    @Schema(title="文件路径")
    private String path;


    @TableField(value = "`storage_key`")
    @Schema(title="存储源 key")
    private String storageKey;


    @TableField(value = "`storage_name`")
    @Schema(title="存储源名称快照", description = "下载时点的存储源名称，存储源改名/删除后仍保留")
    private String storageName;


    @TableField(value = "`create_time`")
    @Schema(title="访问时间")
    private Date createTime;


    @TableField(value = "`ip`")
    @Schema(title="访问 ip")
    private String ip;


    @TableField(value = "short_key")
    @Schema(title = "短链 key", example = "voldd3")
    private String shortKey;


    @TableField(value = "share_key")
    @Schema(title = "分享链接 key")
    private String shareKey;


    @TableField(value = "file_count")
    @Schema(title = "文件数量", description = "批量/打包下载时 > 1")
    private Integer fileCount;


    @TableField(value = "file_list")
    @Schema(title = "文件列表", description = "第一层级文件/文件夹名列表（JSON）")
    private String fileList;


    @TableField(value = "`user_agent`")
    @Schema(title="访问 user_agent")
    private String userAgent;


    @TableField(value = "`referer`")
    @Schema(title="访问 referer")
    private String referer;

    public DownloadLog(String downloadType, String path, String storageKey, String shortKey) {
        this(downloadType, path, storageKey, shortKey, null, 1, null, new Date());
    }

    /**
     * 前端上报下载日志专用构造函数（服务端补全 IP/UserAgent/Referer 等信息）
     *
     * @param   downloadType
     *          下载类型
     *
     * @param   path
     *          文件路径
     *
     * @param   storageKey
     *          存储源 key
     *
     * @param   shortKey
     *          短链 key（可选）
     *
     * @param   shareKey
     *          分享链接 key（可选）
     *
     * @param   fileCount
     *          文件数量（默认 1）
     *
     * @param   fileList
     *          文件列表（JSON）
     *
     * @param   createTime
     *          客户端时间戳转换后的时间（可选）
     */
    public DownloadLog(String downloadType, String path, String storageKey, String shortKey,
                       String shareKey, Integer fileCount, String fileList, Date createTime) {
        this.downloadType = downloadType;
        this.path = path;
        this.storageKey = storageKey;
        this.shortKey = shortKey;
        this.shareKey = shareKey;
        this.fileCount = fileCount == null ? 1 : fileCount;
        this.fileList = fileList;
        this.createTime = createTime == null ? new Date() : createTime;

        HttpServletRequest request = RequestHolder.getRequest();
        if (request != null) {
            this.ip = ClientIpUtils.getClientIp(request);
            this.referer = request.getHeader(HttpHeaders.REFERER);
            this.userAgent = request.getHeader(HttpHeaders.USER_AGENT);
        }
    }

}