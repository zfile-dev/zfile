package im.zhaojun.zfile.module.storage.model.result;

import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 文件信息结果类
 *
 * @author zhaojun
 */
@Data
@Schema(title="文件列表信息结果类")
public class FileItemResult implements Serializable {

    @Schema(title = "文件名", example = "a.mp4")
    private String name;

    @Schema(title = "展示文件名，为空时使用 name", example = "a.docx")
    private String displayName;

    @Schema(title = "时间", example = "2020-01-01 15:22")
    private Date time;

    @Schema(title = "大小", example = "1024")
    private Long size;

    @Schema(title = "类型", example = "file")
    private FileTypeEnum type;

    @Schema(title = "所在路径", example = "/home/")
    private String path;

    @Schema(title = "下载地址", example = "http://www.example.com/a.mp4")
    private String url;

    @Schema(title = "单次附件下载地址", description = "由 ZFile 返回附件内容的专用链接；普通预览和直链使用 url")
    private String downloadUrl;

    @Schema(title = "是否为密码保护文件夹（进入需密码，仅文件夹有值）", example = "false")
    private Boolean passwordProtected;

    @Schema(title = "是否已收藏", description = "仅普通登录用户文件列表有值", example = "true")
    private Boolean favorited;

    @Schema(title = "收藏 ID", description = "仅普通登录用户文件列表有值，未收藏时为 null", example = "12")
    private Integer favoriteId;

    @Schema(title = "缩略图地址", description = "仅可生成缩略图或存储源自带缩略图的文件有值", example = "/api/file/thumbnail/local/a.jpg?v=1024-1700000000000-1.0&sign=...")
    private String thumbnailUrl;

    /**
     * 获取路径和名称的组合, 并移除重复的路径分隔符 /.
     *
     * @return  路径和名称的组合
     */
    @Schema(title = "文件完整路径", example = "/docs/a.mp4")
    public String getFullPath() {
        return StringUtils.concat(path, name);
    }

}