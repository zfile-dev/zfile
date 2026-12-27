package im.zhaojun.zfile.module.storage.model.dto;

import com.baomidou.mybatisplus.annotation.TableField;
import im.zhaojun.zfile.module.storage.model.enums.GalleryModeEnum;
import im.zhaojun.zfile.module.storage.model.enums.SearchModeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "存储源基本参数")
public class StorageSourceDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(title = "ID, 新增无需填写", example = "1")
    private Integer id;

    @Schema(title = "存储源名称", example = "阿里云 OSS 存储")
    private String name;

    @Schema(title = "存储源别名", example = "存储源别名，用于 URL 中展示, 如 http://ip:port/{存储源别名}")
    private String key;

    @Schema(title = "前台挂载路径，留空使用原存储源入口", example = "/影视/电影")
    private String mountPath;

    @Schema(title = "存储源备注", example = "这是一个备注信息, 用于管理员区分不同的存储源, 此字段仅管理员可见")
    private String remark;

    @Schema(title = "存储源类型", example = "ftp")
    private StorageTypeEnum type;

    @Schema(title = "是否启用", example = "true")
    private boolean enable;

    @Schema(title = "是否开启搜索", example = "true")
    private boolean searchEnable;

    @TableField(value = "`search_mode`")
    @Schema(title = "搜索模式", example = "SEARCH_CACHE", description ="仅从缓存中搜索或直接全量搜索")
    private SearchModeEnum searchMode;

    @Schema(title = "排序值", example = "1")
    private Integer orderNum;

    @Schema(title = "存储源拓展属性")
    private StorageSourceAllParamDTO storageSourceAllParam;

    @Schema(title = "画廊自动切换模式", example = "DIRECTORY_RATIO")
    private GalleryModeEnum galleryMode;

    @Schema(title = "自动进入画廊的图片占比阈值", example = "70")
    private Integer galleryAutoRatio;

    @Schema(title = "自动进入画廊的最少图片数量", example = "3")
    private Integer galleryAutoMinImageCount;

    @Schema(title = "读取 readme.md", example = "true", description = "当前目录未匹配目录文档规则时，在底部显示 readme.md 的内容，文件名忽略大小写")
    private Boolean compatibilityReadme;

}