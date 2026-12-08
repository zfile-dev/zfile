package im.zhaojun.zfile.module.storage.model.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 权限分组枚举
 *
 * @author zhaojun
 */
@Getter
@AllArgsConstructor
public enum PermissionCategory {

    FILE_WRITE("文件管理", 1),
    FILE_EDIT("在线编辑", 2),
    BATCH_OPS("下载操作", 3),
    LINK_SHARE("链接与分享", 4),
    SECURITY("特殊权限", 5),
    ;

    /**
     * 分组标签
     */
    private final String label;

    /**
     * 排序序号
     */
    private final int order;

}