package im.zhaojun.zfile.module.share.model.request;

import cn.hutool.core.util.StrUtil;
import im.zhaojun.zfile.core.model.request.PaginationRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.springframework.format.annotation.DateTimeFormat;

import java.util.Date;

/**
 * 分享列表分页请求对象, 用户的分享列表与管理员分享管理共用.
 */
@EqualsAndHashCode(callSuper = true)
@Data
@Schema(description = "分享列表分页请求")
public class ShareLinkListRequest extends PaginationRequest {

    /**
     * 关键词，模糊匹配分享 key、分享路径和分享项的原始 JSON（含文件名）.
     */
    @Schema(title = "搜索关键词")
    private String keyword;

    /**
     * 分享状态，支持 all / active / expired.
     */
    @Schema(title = "分享状态", allowableValues = {"all", "active", "expired"})
    private String status;

    /**
     * 存储源 key，传值时仅查询对应存储源的分享记录.
     */
    @Schema(title = "存储源 key")
    private String storageKey;

    /**
     * 所属用户，仅用于管理员列表和导出；用户端始终查询当前登录用户。
     */
    @Schema(title = "所属用户 ID")
    private Integer userId;

    @Schema(title = "用户关键词", description = "仅用于管理员列表和导出，模糊匹配用户名、昵称或邮箱，与用户 ID 互斥")
    private String userKeyword;

    /**
     * 创建时间起始.
     */
    @Schema(title = "创建时间起始", example = "2024-01-01 00:00:00")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date createDateStart;

    /**
     * 创建时间结束.
     */
    @Schema(title = "创建时间结束", example = "2024-01-31 23:59:59")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date createDateEnd;

    /**
     * 是否忽略文件夹密码筛选，支持 all / yes / no.
     */
    @Schema(title = "是否忽略文件夹密码", allowableValues = {"all", "yes", "no"})
    private String ignoreFolderPassword;

    public void handleDefaultValue() {
        handleDefaultValue(DEFAULT_MAX_LIMIT);
    }

    public void handleDefaultValue(int maxLimit) {
        normalizePagination(maxLimit);
        if (StrUtil.isBlank(status)) {
            status = "all";
        }
        if (StrUtil.isBlank(ignoreFolderPassword)) {
            ignoreFolderPassword = "all";
        }
    }

}