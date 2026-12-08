package im.zhaojun.zfile.core.cli;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link UpdateManifestCli} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("UpdateManifestCli")
class UpdateManifestCliTest {

    @TempDir
    private Path tempDir;

    @Nested
    @DisplayName("签名验证")
    class SignatureVerificationTest {

        @Test
        @DisplayName("有效签名通过验证")
        void verifySignature_validSignature_returnsTrue() throws Exception {
            KeyPair keyPair = generateKeyPair();
            byte[] manifest = "schemaVersion=1\n".getBytes(StandardCharsets.UTF_8);

            assertTrue(UpdateManifestCli.verifySignature(manifest, sign(manifest, keyPair), keyPair.getPublic()));
        }

        @Test
        @DisplayName("清单被篡改后验证失败")
        void verifySignature_manifestTampered_returnsFalse() throws Exception {
            KeyPair keyPair = generateKeyPair();
            byte[] manifest = "schemaVersion=1\n".getBytes(StandardCharsets.UTF_8);
            byte[] signature = sign(manifest, keyPair);

            assertFalse(UpdateManifestCli.verifySignature(
                    "schemaVersion=2\n".getBytes(StandardCharsets.UTF_8), signature, keyPair.getPublic()));
        }

    }

    @Test
    @DisplayName("内置公钥可验证发布私钥生成的签名")
    void verifySignature_releaseSigningKey_returnsTrue() throws Exception {
        byte[] manifest = Files.readAllBytes(Path.of("src/test/resources/update-manifest/signed.properties"));
        String encodedSignature = Files.readString(
                Path.of("src/test/resources/update-manifest/signed.properties.sig.b64"), StandardCharsets.UTF_8).trim();

        assertTrue(UpdateManifestCli.verifySignature(manifest, Base64.getDecoder().decode(encodedSignature),
                UpdateManifestCli.loadTrustedPublicKey()));
    }

    @Test
    @DisplayName("验证后读取指定平台的更新包信息")
    void verifyAndRead_validManifest_returnsArtifact() throws Exception {
        KeyPair keyPair = generateKeyPair();
        Path manifestFile = writeSignedManifest(manifestWithUrl("https://example.com/zfile.tar.gz"), keyPair, "manifest");

        UpdateManifestCli.Artifact artifact = UpdateManifestCli.verifyAndRead(
                manifestFile, signatureFileOf(manifestFile), "linux_amd64", keyPair.getPublic());

        assertEquals("5.0.3", artifact.latestVersion());
        assertEquals("https://example.com/zfile.tar.gz", artifact.url());
        assertEquals(1024, artifact.size());
        assertEquals("a".repeat(64), artifact.sha256());
        assertEquals(4096, artifact.uncompressedSize());
        assertEquals(20, artifact.fileCount());
    }

    @Test
    @DisplayName("拒绝非 HTTPS 更新包地址")
    void verifyAndRead_httpUrl_throwsException() throws Exception {
        KeyPair keyPair = generateKeyPair();
        Path manifestFile = writeSignedManifest(manifestWithUrl("http://example.com/zfile.tar.gz"), keyPair, "manifest");

        assertThrows(IllegalArgumentException.class, () -> UpdateManifestCli.verifyAndRead(
                manifestFile, signatureFileOf(manifestFile), "linux_amd64", keyPair.getPublic()));
    }

    private static byte[] manifestWithUrl(String url) {
        return ("schemaVersion=1\n"
                + "latestVersion=5.0.3\n"
                + "artifact.linux_amd64.url=" + url + "\n"
                + "artifact.linux_amd64.size=1024\n"
                + "artifact.linux_amd64.sha256=" + "a".repeat(64) + "\n"
                + "artifact.linux_amd64.uncompressedSize=4096\n"
                + "artifact.linux_amd64.fileCount=20\n").getBytes(StandardCharsets.UTF_8);
    }

    private Path writeSignedManifest(byte[] manifest, KeyPair keyPair, String name) throws Exception {
        Path manifestFile = tempDir.resolve(name + ".properties");
        Files.write(manifestFile, manifest);
        Files.write(signatureFileOf(manifestFile), sign(manifest, keyPair));
        return manifestFile;
    }

    private static Path signatureFileOf(Path manifestFile) {
        return manifestFile.resolveSibling(manifestFile.getFileName() + ".sig");
    }

    private static KeyPair generateKeyPair() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return generator.generateKeyPair();
    }

    private static byte[] sign(byte[] content, KeyPair keyPair) throws Exception {
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(keyPair.getPrivate());
        signature.update(content);
        return signature.sign();
    }

}