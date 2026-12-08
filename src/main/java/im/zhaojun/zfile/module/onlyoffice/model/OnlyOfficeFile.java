package im.zhaojun.zfile.module.onlyoffice.model;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@EqualsAndHashCode(of = {"storageKey", "pathAndName"})
public class OnlyOfficeFile {

    private String storageKey;

    /**
     * 完整路径（含用户 rootPath）
     */
    private String pathAndName;

    /**
     * 相对用户根目录的路径（不含用户 rootPath）
     */
    private String originalPath;

    /**
     * 打开文件时的用户根目录路径
     */
    private String basePath;

    /**
     * 打开文件的用户 ID
     */
    private Integer userId;

    /**
     * 生成预览配置时是否允许 OnlyOffice 编辑保存。
     */
    private boolean allowEdit;

    public OnlyOfficeFile(String storageKey, String pathAndName) {
        this.storageKey = storageKey;
        this.pathAndName = pathAndName;
    }

    public OnlyOfficeFile(String storageKey, String pathAndName, String originalPath, String basePath, Integer userId) {
        this.storageKey = storageKey;
        this.pathAndName = pathAndName;
        this.originalPath = originalPath;
        this.basePath = basePath;
        this.userId = userId;
    }

    public OnlyOfficeFile(String storageKey, String pathAndName, String originalPath, String basePath, Integer userId, boolean allowEdit) {
        this.storageKey = storageKey;
        this.pathAndName = pathAndName;
        this.originalPath = originalPath;
        this.basePath = basePath;
        this.userId = userId;
        this.allowEdit = allowEdit;
    }

}