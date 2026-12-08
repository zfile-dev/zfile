package im.zhaojun.zfile.module.storage.service.query.model;

import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 浏览场景解析结果。
 *
 * @author zhaojun
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BrowseSceneResolved {

    private BrowseSceneTypeEnum sceneType;

    private String storageKey;

    private Integer storageId;

    private AbstractBaseFileService<?> fileService;

    private Integer operatorUserId;

    private BrowseScope scope;

    private String shareItem;

}