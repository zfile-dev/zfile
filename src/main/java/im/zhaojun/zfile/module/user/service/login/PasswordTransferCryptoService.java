package im.zhaojun.zfile.module.user.service.login;

import cn.hutool.core.util.HexUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.config.constant.SystemConfigConstant;
import im.zhaojun.zfile.module.config.mapper.SystemConfigMapper;
import im.zhaojun.zfile.module.config.model.entity.SystemConfig;
import im.zhaojun.zfile.module.user.model.result.LoginPasswordPublicKeyResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;

/**
 * 登录类密码字段的传输层加解密服务。
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class PasswordTransferCryptoService {

    public static final String ENCRYPT_PREFIX = "ZFILE_RSA_PASSWORD_V1:";

    private static final String ALGORITHM = "RSA-OAEP-256";

    private static final String RSA_ALGORITHM = "RSA";

    private static final String CIPHER_TRANSFORMATION = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding";

    private static final OAEPParameterSpec OAEP_SHA256_SPEC = new OAEPParameterSpec(
            "SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT);

    @Resource
    private SystemConfigMapper systemConfigMapper;

    private volatile KeyPairConfig cachedKeyPairConfig;

    /**
     * 获取登录密码加密公钥。
     *
     * @return  公钥信息
     */
    public LoginPasswordPublicKeyResult getPublicKey() {
        KeyPairConfig config = getKeyPairConfigOrGenerate();
        return new LoginPasswordPublicKeyResult(ALGORITHM, config.publicKey(), ENCRYPT_PREFIX, buildKeyId(config.publicKey()));
    }

    /**
     * 仅在字段带加密前缀时解密，未带前缀的旧前端明文请求保持原样。
     *
     * @param   value
     *          待处理字段值
     *
     * @return  明文密码
     */
    public String decryptIfEncrypted(String value) {
        if (StringUtils.isBlank(value) || !value.startsWith(ENCRYPT_PREFIX)) {
            return value;
        }

        String cipherBase64 = value.substring(ENCRYPT_PREFIX.length());
        try {
            byte[] cipherBytes = Base64.getDecoder().decode(cipherBase64);
            PrivateKey privateKey = decodePrivateKey(getKeyPairConfigOrGenerate().privateKey());
            Cipher cipher = Cipher.getInstance(CIPHER_TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, privateKey, OAEP_SHA256_SPEC);
            return new String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.warn("登录密码传输密文解密失败: {}", e.getMessage());
            throw new BizException(ErrorCode.BIZ_PASSWORD_DECRYPT_FAILED);
        }
    }

    private synchronized KeyPairConfig getKeyPairConfigOrGenerate() {
        if (cachedKeyPairConfig != null) {
            return cachedKeyPairConfig;
        }

        SystemConfig publicKeyConfig = systemConfigMapper.findByName(SystemConfigConstant.LOGIN_PASSWORD_RSA_PUBLIC_KEY);
        SystemConfig privateKeyConfig = systemConfigMapper.findByName(SystemConfigConstant.LOGIN_PASSWORD_RSA_PRIVATE_KEY);
        if (publicKeyConfig != null && privateKeyConfig != null
                && StringUtils.isNotBlank(publicKeyConfig.getValue())
                && StringUtils.isNotBlank(privateKeyConfig.getValue())) {
            cachedKeyPairConfig = new KeyPairConfig(publicKeyConfig.getValue(), privateKeyConfig.getValue());
            return cachedKeyPairConfig;
        }

        KeyPairConfig generated = generateKeyPairConfig();
        saveConfig(publicKeyConfig, SystemConfigConstant.LOGIN_PASSWORD_RSA_PUBLIC_KEY,
                "登录密码传输 RSA 公钥", generated.publicKey());
        saveConfig(privateKeyConfig, SystemConfigConstant.LOGIN_PASSWORD_RSA_PRIVATE_KEY,
                "登录密码传输 RSA 私钥", generated.privateKey());
        log.info("登录密码传输 RSA 密钥对已生成");
        cachedKeyPairConfig = generated;
        return generated;
    }

    private KeyPairConfig generateKeyPairConfig() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance(RSA_ALGORITHM);
            generator.initialize(2048);
            KeyPair keyPair = generator.generateKeyPair();
            return new KeyPairConfig(
                    Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded()),
                    Base64.getEncoder().encodeToString(keyPair.getPrivate().getEncoded()));
        } catch (Exception e) {
            log.error("生成登录密码传输 RSA 密钥对失败", e);
            throw new BizException(ErrorCode.SYSTEM_ERROR);
        }
    }

    private void saveConfig(SystemConfig config, String name, String title, String value) {
        if (config == null) {
            SystemConfig insert = new SystemConfig();
            insert.setName(name);
            insert.setTitle(title);
            insert.setValue(value);
            systemConfigMapper.insert(insert);
            return;
        }

        config.setTitle(title);
        config.setValue(value);
        systemConfigMapper.updateById(config);
    }

    private PrivateKey decodePrivateKey(String privateKeyBase64) throws Exception {
        byte[] keyBytes = Base64.getDecoder().decode(privateKeyBase64);
        return KeyFactory.getInstance(RSA_ALGORITHM).generatePrivate(new PKCS8EncodedKeySpec(keyBytes));
    }

    private String buildKeyId(String publicKeyBase64) {
        try {
            PublicKey publicKey = KeyFactory.getInstance(RSA_ALGORITHM)
                    .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(publicKeyBase64)));
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(publicKey.getEncoded());
            return HexUtil.encodeHexStr(digest).substring(0, 16);
        } catch (Exception e) {
            log.warn("生成登录密码传输公钥指纹失败: {}", e.getMessage());
            return "";
        }
    }

    private record KeyPairConfig(String publicKey, String privateKey) {
    }

}