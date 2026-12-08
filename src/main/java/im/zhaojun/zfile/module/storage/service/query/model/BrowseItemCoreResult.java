package im.zhaojun.zfile.module.storage.service.query.model;

import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 单文件查询应用服务结果。
 *
 * @author zhaojun
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BrowseItemCoreResult {

    private Integer storageId;

    private String storageKey;

    private String path;

    private FileItemResult fileItem;

    /**
     * 返回空结果。
     *
     * @param   storageKey
     *          存储源 key
     *
     * @param   path
     *          文件路径
     *
     * @return  空结果
     */
    public static BrowseItemCoreResult empty(String storageKey, String path) {
        return BrowseItemCoreResult.builder()
                .storageKey(storageKey)
                .path(path)
                .build();
    }

}