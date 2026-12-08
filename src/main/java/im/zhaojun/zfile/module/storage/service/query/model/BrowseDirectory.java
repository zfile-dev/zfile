package im.zhaojun.zfile.module.storage.service.query.model;

import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.driver.StoragePath;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import lombok.Getter;

/** 一次目录读取的位置。可见路径用于展示，存储源内路径用于缓存和签发该目录内的文件链接。 */
@Getter
public final class BrowseDirectory {

    private final String accessRoot;

    private final String visiblePath;

    private final StoragePath storagePath;

    public BrowseDirectory(String accessRoot, String visiblePath) {
        this.accessRoot = accessRoot;
        this.visiblePath = visiblePath;
        this.storagePath = StoragePath.resolve(accessRoot, visiblePath);
    }

    public String filePath(FileItemResult item) {
        return StringUtils.concat(storagePath.value(), item.getName());
    }

}