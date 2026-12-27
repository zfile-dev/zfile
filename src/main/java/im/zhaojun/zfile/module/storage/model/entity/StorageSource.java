package im.zhaojun.zfile.module.storage.model.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import im.zhaojun.zfile.module.storage.model.enums.GalleryModeEnum;
import im.zhaojun.zfile.module.storage.model.enums.SearchModeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;

/**
 * 存储源基本属性 entity
 *
 * @author zhaojun
 */
@Data
@Schema(description = "存储源基本属性")
@TableName(value = "storage_source")
public class StorageSource implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    @Schema(title = "ID, 新增无需填写", example = "1")
    private Integer id;


    @TableField(value = "`enable`")
    @Schema(title = "是否启用", example = "true")
    private Boolean enable;


    @TableField(value = "`name`")
    @Schema(title = "存储源名称", example = "阿里云 OSS 存储")
    private String name;


    @TableField(value = "`key`")
    @Schema(title = "存储源别名", example = "存储源别名，用于 URL 中展示, 如 http://ip:port/{存储源别名}")
    private String key;

    @TableField(value = "mount_path", updateStrategy = FieldStrategy.ALWAYS)
    @Schema(title = "前台挂载路径，留空使用原存储源入口", example = "/影视/电影")
    private String mountPath;


    @TableField(value = "`remark`")
    @Schema(title = "存储源备注", example = "这是一个备注信息, 用于管理员区分不同的存储源, 此字段仅管理员可见")
    private String remark;


    @TableField(value = "`type`")
    @Schema(title = "存储源类型")
    private StorageTypeEnum type;


    @TableField(value = "search_enable")
    @Schema(title = "是否开启搜索", example = "true")
    private Boolean searchEnable;


    @TableField(value = "`search_mode`")
    @Schema(title = "搜索模式", example = "SEARCH_CACHE", description ="仅从缓存中搜索或直接全量搜索")
    private SearchModeEnum searchMode;


    @TableField(value = "order_num")
    @Schema(title = "排序值", example = "1")
    private Integer orderNum;


    @TableField(value = "gallery_mode")
    @Schema(title = "画廊自动切换模式", example = "DIRECTORY_RATIO")
    private GalleryModeEnum galleryMode;


    @TableField(value = "gallery_auto_ratio")
    @Schema(title = "自动进入画廊的图片占比阈值", example = "70")
    private Integer galleryAutoRatio;


    @TableField(value = "gallery_auto_min_image_count")
    @Schema(title = "自动进入画廊的最少图片数量", example = "3")
    private Integer galleryAutoMinImageCount;


    @TableField(value = "compatibility_readme")
    @Schema(title = "读取 readme.md", example = "true", description = "当前目录未匹配目录文档规则时，在底部显示 readme.md 的内容，文件名忽略大小写")
    private Boolean compatibilityReadme;

}