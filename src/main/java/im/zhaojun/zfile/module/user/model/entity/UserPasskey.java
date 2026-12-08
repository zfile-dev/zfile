package im.zhaojun.zfile.module.user.model.entity;

import com.baomidou.mybatisplus.annotation.*;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.apache.ibatis.type.ByteArrayTypeHandler;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * 用户 Passkey 凭证实体类
 *
 * @author zhaojun
 */
@Data
@TableName(value = "user_passkey", autoResultMap = true)
@Schema(description = "用户 Passkey 凭证")
public class UserPasskey implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    @Schema(title = "主键 ID")
    private Integer id;

    @TableField(value = "user_id")
    @Schema(title = "用户 ID")
    private Integer userId;

    @TableField(value = "credential_id")
    @Schema(title = "凭证 ID（Base64 编码）")
    private String credentialId;

    // BLOB 列默认由 BlobTypeHandler 通过 ResultSet#getBlob 读取，SQLite JDBC 不支持该方法，因此指定按 getBytes/setBytes 读写的处理器。
    @TableField(value = "public_key_cose", typeHandler = ByteArrayTypeHandler.class)
    @Schema(title = "公钥（COSE 格式）")
    private byte[] publicKeyCose;

    @TableField(value = "sign_count")
    @Schema(title = "签名计数器")
    private Long signCount;

    @TableField(value = "aaguid")
    @Schema(title = "认证器 GUID")
    private String aaguid;

    @TableField(value = "device_name")
    @Schema(title = "设备名称")
    private String deviceName;

    @TableField(value = "transports")
    @Schema(title = "传输方式（逗号分隔）")
    private String transports;

    @TableField(value = "created_at")
    @Schema(title = "创建时间")
    private Date createdAt;

    @TableField(value = "last_used_at")
    @Schema(title = "最后使用时间")
    private Date lastUsedAt;

}