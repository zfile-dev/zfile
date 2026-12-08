package im.zhaojun.zfile.module.storage.driver;

import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;

import java.time.Instant;
import java.util.List;

/** 浏览驱动返回源存储元数据，由 ZFile 为当前读者设置展示路径和下载链接。 */
public interface StorageBrowser {

    /** foldersOnly 为 true 时只返回子目录，条目名称相对传入的目录。 */
    List<Entry> list(StoragePath directory, boolean foldersOnly) throws Exception;

    /** 文件或目录不存在时返回 null。 */
    Entry stat(StoragePath path) throws Exception;

    /**
     * name 用于定位条目；displayName 可含导出扩展名。resourceId 是可选的源存储 ID，
     * 快捷方式可指向目标 ID。大小和修改时间允许由源存储省略。
     */
    record Entry(String name, FileTypeEnum type, Long size, Instant modifiedAt, String displayName, String resourceId) {

        public Entry(String name, FileTypeEnum type, Long size, Instant modifiedAt) {
            this(name, type, size, modifiedAt, null, null);
        }

    }

}