package im.zhaojun.zfile.module.favorite.model.request;

import im.zhaojun.zfile.core.model.request.PageQueryRequest;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.Set;

/**
 * @author zhaojun
 */
@EqualsAndHashCode(callSuper = true)
@Data
@Schema(description = "文件收藏列表分页请求")
public class FavoriteListRequest extends PageQueryRequest {

    /**
     * 存储源 key，传值时仅查询对应存储源的收藏，空表示全部。
     */
    @Schema(title = "存储源 key")
    private String storageKey;

    /**
     * 关键字，对文件名与文件完整路径做模糊匹配，空表示不筛选。
     */
    @Schema(title = "关键字", description = "对文件名与文件路径做模糊匹配")
    private String keyword;

    /**
     * 文件类型筛选，空表示不限文件与文件夹。
     */
    @Schema(title = "文件类型", description = "FILE / FOLDER，为空表示不限")
    private FileTypeEnum fileType;

    /**
     * 允许排序的数据库列，其他值回退为 create_time。
     * 「所属存储源」列按 storage_id 排序，storageName 是查询后回填的展示字段，不在本表中。
     */
    private static final Set<String> SORTABLE_COLUMNS =
            Set.of("create_time", "file_name", "file_path", "file_type", "storage_id");

    public void handleDefaultValue() {
        normalizePagination();
        if (getOrderBy() == null || !SORTABLE_COLUMNS.contains(getOrderBy())) {
            setOrderBy("create_time");
        }
        if (!"asc".equals(getOrderDirection())) {
            setOrderDirection("desc");
        }
    }

    @Override
    protected Set<String> getAllowedOrderFields() {
        return SORTABLE_COLUMNS;
    }

    @Override
    protected String getDefaultOrderBy() {
        return "create_time";
    }

}