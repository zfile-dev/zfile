package im.zhaojun.zfile.module.storage.support.sftp;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("SFTP 主机密钥记录")
class SftpHostKeyTest {

    /**
     * 期望值取自测试服务器上 {@code ssh-keygen -lf /etc/ssh/ssh_host_*_key.pub} 的输出。
     */
    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "ssh-ed25519, AAAAC3NzaC1lZDI1NTE5AAAAIJaeZlUIuoBS6iEk9EQoOaP1+y24HB9530TidLtXZ5CG, SHA256:ng+84Ozf3GttC7W25DjSTsILrYqwZffiEZ5UWKALRaY",
            "ecdsa-sha2-nistp256, AAAAE2VjZHNhLXNoYTItbmlzdHAyNTYAAAAIbmlzdHAyNTYAAABBBEAhBSK0j2GVl26goUSHikUZPMOdlRfAMznElC+cSTs8/a5uaePubN5FlJ+Kt9/0cRvUFceCWlOcmKdDDyzUeGQ=, SHA256:8AFkkJHPhh1nDq1ekaZ59fGZ1+aPPiRjgkj0lQx8IJI",
            "ssh-rsa, AAAAB3NzaC1yc2EAAAADAQABAAABgQCVGEcxCKbchraht1Po+zzvwZKTkHJdnZtjCajsc3aNZE5kuow1chTER7c4IIcz+DvQt3MyRvjcVwxzZSBxUvDvN/9R/bBuvSNBa+FRYtIdtyJglsV40Cs5yuG2WYFr4ExS5dvoCgI52cnYHH6MEdM3v7cIuc+zM12dutRqxtGJyQdqadKLwaR0t9Iq/QClq+82eksSOYX8aoprV/UWEqLrIExR8l+KUgXJb1Lh+jLy/Nazd9IADfsfUeIvBTa21MdmR9Yn66MXsV5P7ZD+OR5VVR2j8fH8wlzepyxhCV0bLYhynvVDPdvzSUMbMwHKWAvOg0vpxDCzHYlpXYBeHukhG7To26K+u7EV3kVGGffT7jwIgUISnQpRZ3nKtRDrs/MkWAhJDcL3xLszjW5e4puypMt1UM/tSfYKs2CP1jODxQ6WKwD0OvlA0GlX/Iv0INolNo3yF9iqc+A2bIronCHr0lXKSLnnU6GtPiMfCSHZhyg5LXP4cMPEfZSEQkx0rEU=, SHA256:4TLfJLJKxc+fa14TYeyOsgfHYLq3ghulhz8uaId8MXk"
    })
    @DisplayName("从公钥数据读出密钥类型，指纹与 ssh-keygen 一致")
    void of_matchesSshKeygen(String type, String publicKey, String fingerprint) {
        SftpHostKey hostKey = SftpHostKey.of("[nas.local]:22", Base64.getDecoder().decode(publicKey));

        assertEquals(type, hostKey.type());
        assertEquals(fingerprint, hostKey.fingerprint());
        assertEquals("[nas.local]:22 " + type + " " + fingerprint, hostKey.format());
    }

    @Test
    @DisplayName("解析保存的记录，忽略首尾和多余空白")
    void parse_valid() {
        SftpHostKey hostKey = SftpHostKey.parse("  [fe80::1]:2222   ssh-ed25519 SHA256:abc ");

        assertEquals("[fe80::1]:2222", hostKey.hostPort());
        assertEquals("ssh-ed25519", hostKey.type());
        assertEquals("SHA256:abc", hostKey.fingerprint());
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "ssh-ed25519 SHA256:abc",
            "nas.local:22 ssh-ed25519 SHA256:abc",
            "[nas.local]:22 ssh-ed25519 MD5:ab:cd",
            "256 SHA256:abc root@nas (ED25519)"
    })
    @DisplayName("格式不正确时报主机密钥格式错误")
    void parse_invalid_throws(String value) {
        BizException e = assertThrows(BizException.class, () -> SftpHostKey.parse(value));

        assertEquals(ErrorCode.BIZ_SFTP_HOST_KEY_INVALID.getCode(), e.getCode());
        assertEquals(400, e.getHttpStatus());
    }

    @Test
    @DisplayName("比较密钥时只看类型和指纹，不看主机")
    void sameKey_ignoresHost() {
        SftpHostKey recorded = SftpHostKey.parse("[a]:22 ssh-ed25519 SHA256:abc");

        assertTrue(recorded.sameKey(SftpHostKey.parse("[b]:2222 ssh-ed25519 SHA256:abc")));
        assertFalse(recorded.sameKey(SftpHostKey.parse("[a]:22 ssh-ed25519 SHA256:abd")));
        assertFalse(recorded.sameKey(SftpHostKey.parse("[a]:22 ecdsa-sha2-nistp256 SHA256:abc")));
    }

}