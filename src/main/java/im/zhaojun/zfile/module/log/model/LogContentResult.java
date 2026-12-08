package im.zhaojun.zfile.module.log.model;

import lombok.Data;

import java.util.List;

/**
 * 日志内容读取结果
 *
 * @author zhaojun
 */
@Data
public class LogContentResult {

    /**
     * 文件标识
     */
    private String fileKey;

    /**
     * 本次读取起始字节偏移
     */
    private Long fromOffset;

    /**
     * 下一页游标（字节偏移）
     */
    private Long nextOffset;

    /**
     * 日志行内容
     */
    private List<String> lines;

    /**
     * 是否还有更多内容
     */
    private Boolean hasMore;

}