package im.zhaojun.zfile.module.user.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * @author zhaojun
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "登录密码传输加密公钥信息")
public class LoginPasswordPublicKeyResult implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(title = "加密算法", example = "RSA-OAEP-256")
    private String algorithm;

    @Schema(title = "Base64 编码的 X.509 公钥")
    private String publicKey;

    @Schema(title = "密文前缀")
    private String encryptPrefix;

    @Schema(title = "公钥指纹")
    private String keyId;

}