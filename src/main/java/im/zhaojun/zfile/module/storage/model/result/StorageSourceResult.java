package im.zhaojun.zfile.module.storage.model.result;

import com.fasterxml.jackson.annotation.JsonInclude;
import im.zhaojun.zfile.module.storage.model.enums.GalleryModeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;

/**
 * 存储源基本信息结果类
 *
 * @author zhaojun
 */
@Data
@Schema(description = "存储源基本信息响应类")
public class StorageSourceResult implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(title = "存储源 ID，仅管理员可见", example = "1")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Integer id;

    @Schema(title = "存储源名称", example = "阿里云 OSS 存储")
    private String name;

    @Schema(title = "存储源别名", example = "存储源别名，用于 URL 中展示, 如 http://ip:port/{存储源别名}")
    private String key;

    @Schema(title = "前台挂载路径，留空使用原存储源入口", example = "/影视/电影")
    private String mountPath;

    @Schema(title = "存储源类型")
    private StorageTypeEnum type;

    @Schema(title = "是否开启搜索", example = "true")
    private Boolean searchEnable;

    @Schema(title = "画廊自动切换模式", example = "DIRECTORY_RATIO")
    private GalleryModeEnum galleryMode;

    @Schema(title = "自动进入画廊的图片占比阈值", example = "70")
    private Integer galleryAutoRatio;

    @Schema(title = "自动进入画廊的最少图片数量", example = "3")
    private Integer galleryAutoMinImageCount;

}