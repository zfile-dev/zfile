package im.zhaojun.zfile.module.storage.service.query.model;

import im.zhaojun.zfile.core.util.StringUtils;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 单文件查询应用服务请求。
 *
 * @author zhaojun
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BrowseItemAppRequest {

    private BrowseSceneTypeEnum sceneType;

    private String storageKey;

    private String path;

    private String folderPassword;

    private boolean verifyParentFolderPassword;

    private boolean rewriteFileUrl;

    private String shareKey;

    private String shareBasePath;

    private Integer shareUserId;

    private String shareItem;

    /**
     * 当前分享是否配置为忽略文件夹密码
     */
    private boolean ignoreFolderPassword;

    public void handleDefaultValue() {
        path = StringUtils.concat(path);
    }

}