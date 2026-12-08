package im.zhaojun.zfile.module.storage.support.sftp;

import com.jcraft.jsch.HostKeyRepository;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("SFTP 主机密钥校验")
class SftpHostKeyVerifierTest {

    private static final byte[] ED25519 = Base64.getDecoder().decode(
            "AAAAC3NzaC1lZDI1NTE5AAAAIJaeZlUIuoBS6iEk9EQoOaP1+y24HB9530TidLtXZ5CG");

    private static final String ED25519_FINGERPRINT = "SHA256:ng+84Ozf3GttC7W25DjSTsILrYqwZffiEZ5UWKALRaY";

    private static final byte[] ECDSA = Base64.getDecoder().decode(
            "AAAAE2VjZHNhLXNoYTItbmlzdHAyNTYAAAAIbmlzdHAyNTYAAABBBEAhBSK0j2GVl26goUSHikUZPMOdlRfAMznElC+cSTs8/a5uaePubN5FlJ+Kt9/0cRvUFceCWlOcmKdDDyzUeGQ=");

    private static final String ED25519_ENTRY = "[nas.local]:22 ssh-ed25519 " + ED25519_FINGERPRINT;

    private final List<String> recorded = new ArrayList<>();

    private SftpHostKeyVerifier verifier(String saved) {
        return new SftpHostKeyVerifier("nas.local", 22, saved, recorded::add);
    }

    @Nested
    @DisplayName("首次连接")
    class FirstConnection {

        @Test
        @DisplayName("没有记录时接受密钥，连接成功后记录一次，之后的连接按记录校验")
        void noRecord_recordsAfterConfirm() {
            SftpHostKeyVerifier verifier = verifier(null);
            SftpHostKeyVerifier.SessionCheck first = verifier.newSessionCheck();

            assertEquals(HostKeyRepository.OK, first.check("nas.local", ED25519));
            assertEquals(List.of(), recorded);

            verifier.confirm(first);
            SftpHostKeyVerifier.SessionCheck second = verifier.newSessionCheck();
            assertEquals(HostKeyRepository.OK, second.check("nas.local", ED25519));
            verifier.confirm(second);

            assertEquals(List.of(ED25519_ENTRY), recorded);
            assertEquals(HostKeyRepository.CHANGED, verifier.newSessionCheck().check("nas.local", ECDSA));
        }

        @Test
        @DisplayName("会话未完成握手时确认不记录")
        void confirmWithoutCheck_recordsNothing() {
            SftpHostKeyVerifier verifier = verifier(null);

            verifier.confirm(verifier.newSessionCheck());

            assertEquals(List.of(), recorded);
            assertNull(verifier.trusted());
        }

        @Test
        @DisplayName("并发连接看到不同密钥时，后确认的连接被拒绝且不覆盖已记录的密钥")
        void concurrentDifferentKeys_secondConfirmRejected() {
            SftpHostKeyVerifier verifier = verifier(null);
            SftpHostKeyVerifier.SessionCheck first = verifier.newSessionCheck();
            SftpHostKeyVerifier.SessionCheck second = verifier.newSessionCheck();
            first.check("nas.local", ED25519);
            second.check("nas.local", ECDSA);

            verifier.confirm(first);
            BizException e = assertThrows(BizException.class, () -> verifier.confirm(second));

            assertEquals(ErrorCode.BIZ_SFTP_HOST_KEY_CHANGED.getCode(), e.getCode());
            assertEquals(List.of(ED25519_ENTRY), recorded);
        }

        @Test
        @DisplayName("记录属于其他主机或端口时视为没有记录，重新记录当前主机")
        void recordForOtherHostPort_rerecords() {
            SftpHostKeyVerifier verifier = verifier("[nas.local]:2222 ecdsa-sha2-nistp256 SHA256:other");
            SftpHostKeyVerifier.SessionCheck check = verifier.newSessionCheck();

            assertEquals(HostKeyRepository.OK, check.check("nas.local", ED25519));
            verifier.confirm(check);

            assertEquals(List.of(ED25519_ENTRY), recorded);
        }

    }

    @Nested
    @DisplayName("已有记录")
    class Recorded {

        @Test
        @DisplayName("密钥一致时接受且不再记录")
        void sameKey_acceptsWithoutRecording() {
            SftpHostKeyVerifier verifier = verifier(ED25519_ENTRY);
            SftpHostKeyVerifier.SessionCheck check = verifier.newSessionCheck();

            assertEquals(HostKeyRepository.OK, check.check("nas.local", ED25519));
            verifier.confirm(check);

            assertEquals(List.of(), recorded);
            assertNull(verifier.mismatchException(check));
        }

        @Test
        @DisplayName("密钥不一致时拒绝，错误信息包含已记录和服务器当前的指纹")
        void differentKey_rejectsWithBothFingerprints() {
            SftpHostKeyVerifier verifier = verifier(ED25519_ENTRY);
            SftpHostKeyVerifier.SessionCheck check = verifier.newSessionCheck();

            assertEquals(HostKeyRepository.CHANGED, check.check("nas.local", ECDSA));
            BizException e = verifier.mismatchException(check);

            assertEquals(ErrorCode.BIZ_SFTP_HOST_KEY_CHANGED.getCode(), e.getCode());
            assertTrue(e.getMessage().contains("已记录: ssh-ed25519 " + ED25519_FINGERPRINT), e.getMessage());
            assertTrue(e.getMessage().contains("服务器当前: ecdsa-sha2-nistp256 SHA256:8AFkkJHPhh1nDq1ekaZ59fGZ1+aPPiRjgkj0lQx8IJI"), e.getMessage());
            assertEquals(List.of(), recorded);
        }

        @Test
        @DisplayName("记录格式不正确时创建即报错")
        void invalidRecord_throws() {
            BizException e = assertThrows(BizException.class, () -> verifier("ssh-ed25519 SHA256:abc"));

            assertEquals(ErrorCode.BIZ_SFTP_HOST_KEY_INVALID.getCode(), e.getCode());
        }

    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "未记录时保持默认顺序 | | ssh-ed25519,ecdsa-sha2-nistp256,rsa-sha2-512,rsa-sha2-256",
            "记录 RSA 时 RSA 算法排在最前 | [nas.local]:22 ssh-rsa SHA256:x | rsa-sha2-512,rsa-sha2-256,ssh-ed25519,ecdsa-sha2-nistp256",
            "记录 ECDSA 时 ECDSA 排在最前 | [nas.local]:22 ecdsa-sha2-nistp256 SHA256:x | ecdsa-sha2-nistp256,ssh-ed25519,rsa-sha2-512,rsa-sha2-256"
    })
    @DisplayName("已记录密钥类型对应的算法优先协商")
    void preferredAlgorithms(String name, String saved, String expected) {
        assertEquals(expected, verifier(saved).preferredAlgorithms("ssh-ed25519,ecdsa-sha2-nistp256,rsa-sha2-512,rsa-sha2-256"));
    }

}