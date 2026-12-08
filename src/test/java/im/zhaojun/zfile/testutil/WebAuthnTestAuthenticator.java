package im.zhaojun.zfile.testutil;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 软件模拟的 ES256 WebAuthn 认证器，生成 none 证明的注册响应和带签名的认证响应。
 */
public final class WebAuthnTestAuthenticator {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final Base64.Encoder BASE64_URL = Base64.getUrlEncoder().withoutPadding();

    private final KeyPair keyPair;

    private final byte[] credentialId;

    public WebAuthnTestAuthenticator(byte[] credentialId) {
        this.credentialId = credentialId.clone();
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            this.keyPair = generator.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public String credentialIdBase64Url() {
        return BASE64_URL.encodeToString(credentialId);
    }

    /**
     * 认证器公钥的 COSE 编码，与注册完成后入库的字节一致。
     */
    public byte[] publicKeyCose() {
        ECPublicKey publicKey = (ECPublicKey) keyPair.getPublic();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeHead(out, 5, 5);
        writeInt(out, 1);
        writeInt(out, 2);
        writeInt(out, 3);
        writeInt(out, -7);
        writeInt(out, -1);
        writeInt(out, 1);
        writeInt(out, -2);
        writeBytes(out, unsigned32(publicKey.getW().getAffineX()));
        writeInt(out, -3);
        writeBytes(out, unsigned32(publicKey.getW().getAffineY()));
        return out.toByteArray();
    }

    /**
     * 生成 navigator.credentials.create() 返回值的 JSON。
     *
     * @param   challenge
     *          服务端下发的 Challenge（Base64URL）
     *
     * @param   origin
     *          clientDataJSON 中声明的来源
     *
     * @param   rpId
     *          authenticatorData 中绑定的 RP ID
     *
     * @param   transports
     *          认证器声明的传输方式
     */
    public String registrationJson(String challenge, String origin, String rpId, List<String> transports) {
        ByteArrayOutputStream authData = new ByteArrayOutputStream();
        authData.writeBytes(sha256(rpId.getBytes(StandardCharsets.UTF_8)));
        authData.write(0x41);
        authData.writeBytes(ByteBuffer.allocate(4).putInt(0).array());
        authData.writeBytes(new byte[16]);
        authData.writeBytes(ByteBuffer.allocate(2).putShort((short) credentialId.length).array());
        authData.writeBytes(credentialId);
        authData.writeBytes(publicKeyCose());

        ByteArrayOutputStream attestation = new ByteArrayOutputStream();
        writeHead(attestation, 5, 3);
        writeText(attestation, "fmt");
        writeText(attestation, "none");
        writeText(attestation, "attStmt");
        writeHead(attestation, 5, 0);
        writeText(attestation, "authData");
        writeBytes(attestation, authData.toByteArray());

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("attestationObject", BASE64_URL.encodeToString(attestation.toByteArray()));
        response.put("clientDataJSON", BASE64_URL.encodeToString(clientData("webauthn.create", challenge, origin)));
        response.put("transports", transports);
        return credentialJson(response);
    }

    /**
     * 生成 navigator.credentials.get() 返回值的 JSON，使用认证器私钥签名。
     *
     * @param   userHandle
     *          响应携带的 userHandle，username-first 流程可为 null
     */
    public String assertionJson(String challenge, String origin, String rpId, long signCount, byte[] userHandle) {
        byte[] authData = ByteBuffer.allocate(37)
                .put(sha256(rpId.getBytes(StandardCharsets.UTF_8)))
                .put((byte) 0x01)
                .putInt((int) signCount)
                .array();
        byte[] clientData = clientData("webauthn.get", challenge, origin);
        byte[] signedData = ByteBuffer.allocate(authData.length + 32)
                .put(authData)
                .put(sha256(clientData))
                .array();

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("authenticatorData", BASE64_URL.encodeToString(authData));
        response.put("clientDataJSON", BASE64_URL.encodeToString(clientData));
        response.put("signature", BASE64_URL.encodeToString(sign(signedData)));
        if (userHandle != null) {
            response.put("userHandle", BASE64_URL.encodeToString(userHandle));
        }
        return credentialJson(response);
    }

    private String credentialJson(Map<String, Object> response) {
        Map<String, Object> credential = new LinkedHashMap<>();
        credential.put("type", "public-key");
        credential.put("id", credentialIdBase64Url());
        credential.put("rawId", credentialIdBase64Url());
        credential.put("response", response);
        credential.put("clientExtensionResults", Map.of());
        try {
            return MAPPER.writeValueAsString(credential);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private byte[] clientData(String type, String challenge, String origin) {
        Map<String, Object> clientData = new LinkedHashMap<>();
        clientData.put("type", type);
        clientData.put("challenge", challenge);
        clientData.put("origin", origin);
        clientData.put("crossOrigin", false);
        try {
            return MAPPER.writeValueAsBytes(clientData);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private byte[] sign(byte[] data) {
        try {
            Signature signature = Signature.getInstance("SHA256withECDSA");
            signature.initSign(keyPair.getPrivate());
            signature.update(data);
            return signature.sign();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] sha256(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] unsigned32(BigInteger value) {
        byte[] raw = value.toByteArray();
        byte[] result = new byte[32];
        int length = Math.min(raw.length, 32);
        System.arraycopy(raw, raw.length - length, result, 32 - length, length);
        return result;
    }

    private static void writeInt(ByteArrayOutputStream out, long value) {
        if (value >= 0) {
            writeHead(out, 0, value);
        } else {
            writeHead(out, 1, -1 - value);
        }
    }

    private static void writeBytes(ByteArrayOutputStream out, byte[] value) {
        writeHead(out, 2, value.length);
        out.writeBytes(value);
    }

    private static void writeText(ByteArrayOutputStream out, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        writeHead(out, 3, bytes.length);
        out.writeBytes(bytes);
    }

    private static void writeHead(ByteArrayOutputStream out, int majorType, long value) {
        int major = majorType << 5;
        if (value < 24) {
            out.write(major | (int) value);
        } else if (value < 256) {
            out.write(major | 24);
            out.write((int) value);
        } else {
            out.write(major | 25);
            out.write((int) (value >> 8));
            out.write((int) value);
        }
    }

}