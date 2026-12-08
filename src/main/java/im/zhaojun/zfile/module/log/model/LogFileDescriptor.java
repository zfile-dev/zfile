package im.zhaojun.zfile.module.log.model;

import lombok.Data;

/**
 * 日志文件描述信息
 *
 * @author zhaojun
 */
@Data
public class LogFileDescriptor {

    /**
     * 文件标识（用于 API 传参）
     */
    private String fileKey;

    /**
     * 文件名
     */
    private String fileName;

    /**
     * 文件大小（字节）
     */
    private Long sizeBytes;

    /**
     * 最后修改时间
     */
    private Long lastModified;

}