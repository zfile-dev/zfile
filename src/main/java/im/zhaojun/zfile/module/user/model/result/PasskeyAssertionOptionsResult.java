package im.zhaojun.zfile.module.user.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * Passkey 认证选项结果
 * 对应 WebAuthn PublicKeyCredentialRequestOptions
 *
 * @author zhaojun
 */
@Data
@Schema(description = "Passkey 认证选项")
public class PasskeyAssertionOptionsResult {

    @Schema(title = "Challenge", description = "Base64URL 编码的随机字节数组")
    private String challenge;

    @Schema(title = "RP ID", description = "依赖方标识符（域名）")
    private String rpId;

    @Schema(title = "超时时间", description = "毫秒")
    private Long timeout;

    @Schema(title = "用户验证要求", example = "preferred")
    private String userVerification;

    @Schema(title = "允许的凭证列表")
    private List<AllowCredential> allowCredentials;

    @Data
    @Schema(description = "允许的凭证")
    public static class AllowCredential {

        @Schema(title = "凭证 ID", description = "Base64URL 编码")
        private String id;

        @Schema(title = "类型", example = "public-key")
        private String type;

        @Schema(title = "传输方式", description = "如 [\"usb\", \"nfc\", \"ble\", \"internal\"]")
        private List<String> transports;

    }

}