package im.zhaojun.zfile.module.storage.model.bo;

import lombok.Data;

/**
 * redirect 重定向签名载荷。
 *
 * @author zhaojun
 */
@Data
public class FileRedirectSignPayload {

    /**
     * 载荷版本。
     */
    private Integer version;

    /**
     * 存储源 key。
     */
    private String storageKey;

    /**
     * 文件路径。
     */
    private String filePath;

    private Integer userId;

    /**
     * 代理下载最终限速快照，单位 KB/s。
     * 0 表示不限速。
     */
    private Integer effectiveProxyLimitSpeed;

}