package im.zhaojun.zfile.module.storage.model.request.base;

import im.zhaojun.zfile.module.storage.model.enums.GalleryModeEnum;
import im.zhaojun.zfile.module.storage.model.enums.SearchModeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import lombok.Data;

/**
 * 存储源基本属性的局部更新补丁。全部使用包装类型，以区分“未提交（保留原值）”与显式提交的布尔值。
 */
@Data
public class PatchStorageSourceFields {

    private StorageTypeEnum type;

    private String name;

    private String key;

    private String mountPath;

    private String remark;

    private Boolean enable;

    private Boolean searchEnable;

    private SearchModeEnum searchMode;

    private Integer orderNum;

    private GalleryModeEnum galleryMode;

    private Integer galleryAutoRatio;

    private Integer galleryAutoMinImageCount;

    private Boolean compatibilityReadme;

    private Boolean reauthorized;

}