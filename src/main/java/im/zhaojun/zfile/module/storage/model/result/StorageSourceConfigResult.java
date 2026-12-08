package im.zhaojun.zfile.module.storage.model.result;

import im.zhaojun.zfile.module.readme.model.enums.ReadmeDisplayModeEnum;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.GalleryModeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.Map;

/**
 * 存储源设置响应类
 *
 * @author zhaojun
 */
@Schema(title="存储源设置响应类")
@Data
public class StorageSourceConfigResult {

    @Schema(title = "存储源 ID", example = "1")
    private Integer storageId;

    @Schema(title = "当前目录命中的目录文档规则 ID", example = "1")
    private Integer readmeConfigId;

    @Schema(title = "自动读取的 readme.md 路径，相对于当前用户根目录；规则文档为空")
    private String readmeFilePath;

    @Schema(title="readme 文本内容, 支持 md 语法.")
    private String readmeText;

    @Schema(title = "显示模式", requiredMode = Schema.RequiredMode.REQUIRED, example = "readme 显示模式，支持顶部显示: top, 底部显示:bottom, 弹窗显示: dialog")
    private ReadmeDisplayModeEnum readmeDisplayMode;

    @Schema(title = "画廊自动切换模式", example = "DIRECTORY_RATIO")
    private GalleryModeEnum galleryMode;

    @Schema(title = "自动进入画廊的图片占比阈值", example = "70")
    private Integer galleryAutoRatio;

    @Schema(title = "自动进入画廊的最少图片数量", example = "3")
    private Integer galleryAutoMinImageCount;

    private Map<String, Boolean> permission;

    @Schema(title = "存储源元数据")
    private StorageSourceMetadata metadata;

    private String rootPath;

}