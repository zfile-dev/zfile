package im.zhaojun.zfile.module.favorite.model.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "用户文件收藏")
@TableName(value = "file_favorite")
public class FileFavorite implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(title = "收藏 ID")
    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    @Schema(title = "用户 ID")
    @TableField(value = "user_id")
    private Integer userId;

    @Schema(title = "存储源 ID")
    @TableField(value = "storage_id")
    private Integer storageId;

    @Schema(title = "文件完整路径")
    @TableField(value = "file_path")
    private String filePath;

    /**
     * filePath 的 MD5。MySQL 和 PostgreSQL 用它建立唯一索引，SQLite 的唯一索引使用 filePath。
     */
    @Schema(title = "文件路径 md5")
    @TableField(value = "path_hash")
    private String pathHash;

    @Schema(title = "文件名")
    @TableField(value = "file_name")
    private String fileName;

    @Schema(title = "文件类型", description = "FILE / FOLDER")
    @TableField(value = "file_type")
    private FileTypeEnum fileType;

    @Schema(title = "收藏时间")
    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private Date createTime;

}