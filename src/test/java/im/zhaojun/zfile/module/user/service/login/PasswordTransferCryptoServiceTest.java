package im.zhaojun.zfile.module.user.service.login;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.mapper.SystemConfigMapper;
import im.zhaojun.zfile.module.config.model.entity.SystemConfig;
import im.zhaojun.zfile.module.user.model.result.LoginPasswordPublicKeyResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.crypto.Cipher;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link PasswordTransferCryptoService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PasswordTransferCryptoService 单元测试")
class PasswordTransferCryptoServiceTest {

    @Mock
    private SystemConfigMapper systemConfigMapper;

    @InjectMocks
    private PasswordTransferCryptoService service;

    @Nested
    @DisplayName("getPublicKey")
    class GetPublicKeyTest {

        @Test
        @DisplayName("配置不存在时应生成并保存 RSA 密钥对")
        void getPublicKey_missingConfig_shouldGenerateAndSave() {
            LoginPasswordPublicKeyResult result = service.getPublicKey();

            assertEquals("RSA-OAEP-256", result.getAlgorithm());
            assertEquals(PasswordTransferCryptoService.ENCRYPT_PREFIX, result.getEncryptPrefix());
            assertFalse(result.getPublicKey().isBlank());
            assertFalse(result.getKeyId().isBlank());

            ArgumentCaptor<SystemConfig> captor = ArgumentCaptor.forClass(SystemConfig.class);
            verify(systemConfigMapper, org.mockito.Mockito.times(2)).insert(captor.capture());
            List<String> names = captor.getAllValues().stream().map(SystemConfig::getName).toList();
            assertEquals(List.of("loginPasswordRsaPublicKey", "loginPasswordRsaPrivateKey"), names);
            captor.getAllValues().forEach(config -> assertFalse(config.getValue().isBlank()));
        }

    }

    @Nested
    @DisplayName("decryptIfEncrypted")
    class DecryptIfEncryptedTest {

        @Test
        @DisplayName("未带密文前缀时应原样返回")
        void decryptIfEncrypted_plain_shouldReturnOriginal() {
            assertEquals("plain-password", service.decryptIfEncrypted("plain-password"));
        }

        @Test
        @DisplayName("带密文前缀时应解密为明文")
        void decryptIfEncrypted_cipher_shouldReturnPlain() throws Exception {
            LoginPasswordPublicKeyResult publicKey = service.getPublicKey();
            String encrypted = PasswordTransferCryptoService.ENCRYPT_PREFIX
                    + encrypt(publicKey.getPublicKey(), "new-password");

            String result = service.decryptIfEncrypted(encrypted);

            assertEquals("new-password", result);
        }

        @Test
        @DisplayName("密文格式错误时应抛出参数异常")
        void decryptIfEncrypted_invalidCipher_shouldThrow() {
            when(systemConfigMapper.findByName(eq("loginPasswordRsaPublicKey"))).thenReturn(config("loginPasswordRsaPublicKey", "public"));
            when(systemConfigMapper.findByName(eq("loginPasswordRsaPrivateKey"))).thenReturn(config("loginPasswordRsaPrivateKey", "private"));

            BizException exception = assertThrows(BizException.class,
                    () -> service.decryptIfEncrypted(PasswordTransferCryptoService.ENCRYPT_PREFIX + "bad"));

            assertEquals(ErrorCode.BIZ_PASSWORD_DECRYPT_FAILED.getCode(), exception.getCode());
        }

    }

    private SystemConfig config(String name, String value) {
        SystemConfig config = new SystemConfig();
        config.setName(name);
        config.setValue(value);
        return config;
    }

    private String encrypt(String publicKeyBase64, String plainText) throws Exception {
        byte[] keyBytes = Base64.getDecoder().decode(publicKeyBase64);
        PublicKey publicKey = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(keyBytes));
        Cipher cipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
        cipher.init(Cipher.ENCRYPT_MODE, publicKey, new OAEPParameterSpec(
                "SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT));
        return Base64.getEncoder().encodeToString(cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8)));
    }

}