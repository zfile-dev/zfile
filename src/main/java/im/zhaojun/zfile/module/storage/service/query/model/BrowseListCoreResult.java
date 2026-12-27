package im.zhaojun.zfile.module.storage.service.query.model;

import im.zhaojun.zfile.module.storage.model.result.DirectoryCacheInfoResult;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Collections;
import java.util.List;

/**
 * 文件列表应用服务结果。
 *
 * @author zhaojun
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BrowseListCoreResult {

    private Integer storageId;

    private String storageKey;

    private String path;

    private List<FileItemResult> files;

    /** 经过访问规则和类型筛选后、分页前的可见条目总数。 */
    private int total;

    /**
     * 当前目录密码路径表达式
     */
    private String passwordPattern;

    private boolean deferredUrls;

    private Integer operatorUserId;

    /**
     * 目录缓存状态，不展示时为 null
     */
    private DirectoryCacheInfoResult cacheInfo;

    /**
     * 返回空结果。
     *
     * @param   storageKey
     *          存储源 key
     *
     * @param   path
     *          当前路径
     *
     * @return  空结果
     */
    public static BrowseListCoreResult empty(String storageKey, String path) {
        return BrowseListCoreResult.builder()
                .storageKey(storageKey)
                .path(path)
                .files(Collections.emptyList())
                .build();
    }

}