package im.zhaojun.zfile.module.user.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Passkey 注册选项结果
 * 对应 WebAuthn PublicKeyCredentialCreationOptions
 *
 * @author zhaojun
 */
@Data
@Schema(description = "Passkey 注册选项")
public class PasskeyCredentialCreationOptionsResult {

    @Schema(title = "Challenge", description = "Base64URL 编码的随机字节数组")
    private String challenge;

    @Schema(title = "RP ID", description = "依赖方标识符（域名）")
    private String rpId;

    @Schema(title = "RP 名称", description = "依赖方显示名称")
    private String rpName;

    @Schema(title = "用户 ID", description = "Base64URL 编码的用户标识符")
    private String userId;

    @Schema(title = "用户名")
    private String userName;

    @Schema(title = "用户显示名称")
    private String userDisplayName;

    @Schema(title = "超时时间", description = "毫秒")
    private Long timeout;

    @Schema(title = "支持的公钥算法")
    private List<PubKeyCredParam> pubKeyCredParams;

    @Schema(title = "排除的凭证", description = "已注册的凭证列表")
    private List<CredentialDescriptor> excludeCredentials;

    @Schema(title = "认证器选择条件")
    private AuthenticatorSelection authenticatorSelection;

    @Schema(title = "证明类型")
    private String attestation;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "公钥凭证参数")
    public static class PubKeyCredParam {

        @Schema(title = "类型", example = "public-key")
        private String type;

        @Schema(title = "算法 ID", description = "COSE 算法标识符", example = "-7")
        private Long alg;

    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "凭证描述符")
    public static class CredentialDescriptor {

        @Schema(title = "凭证 ID", description = "Base64URL 编码")
        private String id;

        @Schema(title = "类型", example = "public-key")
        private String type;

    }

    @Data
    @Schema(description = "认证器选择条件")
    public static class AuthenticatorSelection {

        @Schema(title = "Resident Key 要求", example = "preferred")
        private String residentKey;

        @Schema(title = "用户验证要求", example = "preferred")
        private String userVerification;

    }

}