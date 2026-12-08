package im.zhaojun.zfile.module.storage.model.result.operator;

import lombok.Builder;
import lombok.Data;

/**
 * 新建文件结果.
 *
 * @author zhaojun
 */
@Data
@Builder
public class NewFileResult {

    /**
     * 文件名称
     */
    private String name;

    /**
     * 文件所在路径
     */
    private String path;

    /**
     * 文件完整路径
     */
    private String fullPath;

    /**
     * 文件大小
     */
    private Long size;

    /**
     * 创建时间
     */
    private String time;

}