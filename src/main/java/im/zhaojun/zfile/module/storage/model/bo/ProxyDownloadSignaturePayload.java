package im.zhaojun.zfile.module.storage.model.bo;

import lombok.Data;
import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;

/**
 * 代理下载签名载荷。
 *
 * @author zhaojun
 */
@Data
@RegisterReflectionForBinding
public class ProxyDownloadSignaturePayload {

    /**
     * 载荷版本。
     */
    private Integer version;

    /**
     * 存储源 ID。
     */
    private Integer storageId;

    /**
     * 文件路径。
     */
    private String filePath;

    private Integer userId;

    /**
     * 过期时间戳（毫秒）。
     */
    private Long expireAt;

    /**
     * 是否校验过期时间。
     */
    private Boolean expireRequired;

    /**
     * 代理下载最终限速快照，单位 KB/s。
     * 0 表示不限速。
     */
    private Integer effectiveProxyLimitSpeed;

}