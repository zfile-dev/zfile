package im.zhaojun.zfile.core.util;

import cn.hutool.crypto.SecureUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.crypto.Cipher;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("加密 Provider 配置")
class CryptoProviderInitializerTest {

    @Test
    @DisplayName("Hutool 加密与直接 JCA 查找选用同一 Provider，不显式使用 BouncyCastle")
    void disableHutoolBouncyCastle_hutoolUsesJcaLookup() throws Exception {
        CryptoProviderInitializer.disableHutoolBouncyCastle();

        String hutoolProvider = SecureUtil.createCipher("AES/CBC/PKCS5Padding").getProvider().getName();

        assertEquals(Cipher.getInstance("AES/CBC/PKCS5Padding").getProvider().getName(), hutoolProvider);
    }

}