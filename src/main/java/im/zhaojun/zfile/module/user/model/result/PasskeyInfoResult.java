package im.zhaojun.zfile.module.user.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.Date;

/**
 * Passkey 信息结果（脱敏）
 *
 * @author zhaojun
 */
@Data
@Schema(description = "Passkey 信息")
public class PasskeyInfoResult {

    @Schema(title = "凭证 ID", description = "Base64URL 编码")
    private String credentialId;

    @Schema(title = "设备名称")
    private String deviceName;

    @Schema(title = "创建时间")
    private Date createdAt;

    @Schema(title = "最后使用时间")
    private Date lastUsedAt;

}