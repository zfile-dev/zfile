package im.zhaojun.zfile.module.storage.service.query.model;

import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 文件列表应用服务请求。
 *
 * @author zhaojun
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BrowseListAppRequest {

    private BrowseSceneTypeEnum sceneType;

    private String storageKey;

    private String path;

    private String folderPassword;

    private String orderBy;

    private String orderDirection;

    private boolean rewriteFileUrl;

    private boolean foldersOnly;

    private Page page;

    public record Page(int offset, int limit, FileTypeEnum fileType) {
    }

    private boolean deferUrls;

    private List<String> urlNames;

    private String shareKey;

    private String shareBasePath;

    private Integer shareUserId;

    private String shareItem;

    /**
     * 当前分享是否配置为忽略文件夹密码
     */
    private boolean ignoreFolderPassword;

    public void handleDefaultValue() {
        if (sceneType != BrowseSceneTypeEnum.WEBDAV) {
            if (StringUtils.isEmpty(orderBy)) {
                orderBy = "name";
            }
            if (StringUtils.isEmpty(orderDirection)) {
                orderDirection = "asc";
            }
        }

        path = StringUtils.concat(path);
    }

}