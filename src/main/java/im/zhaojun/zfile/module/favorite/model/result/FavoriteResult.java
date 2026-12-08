package im.zhaojun.zfile.module.favorite.model.result;

import com.fasterxml.jackson.annotation.JsonFormat;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.Date;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "文件收藏响应")
public class FavoriteResult {

    @Schema(title = "收藏 ID")
    private Integer id;

    @Schema(title = "存储源 ID")
    private Integer storageId;

    @Schema(title = "存储源 key")
    private String storageKey;

    @Schema(title = "存储源名称")
    private String storageName;

    @Schema(title = "用户可见文件路径", description = "不在当前用户授权根路径内时不返回")
    private String fullPath;

    @Schema(title = "文件名")
    private String fileName;

    @Schema(title = "文件类型")
    private FileTypeEnum fileType;

    @Schema(title = "源文件是否仍有效")
    private Boolean valid;

    @Schema(title = "收藏时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date createTime;

}