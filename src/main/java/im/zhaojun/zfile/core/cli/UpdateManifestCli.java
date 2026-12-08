package im.zhaojun.zfile.core.cli;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Properties;
import java.util.regex.Pattern;

/**
 * 使用内置 RSA 公钥验证 Native 更新清单的 CLI。
 * 更新脚本须在下载、解压或执行新二进制前完成验证。
 *
 * @author zhaojun
 */
public final class UpdateManifestCli {

    private static final String COMMAND = "verify-update-manifest";

    private static final String PUBLIC_KEY_BASE64 = "MIIBojANBgkqhkiG9w0BAQEFAAOCAY8AMIIBigKCAYEA4VsAndjy1v8kS7Yc2CtOLVd0aSEjC3oLHLH7X+Hf5nW3APHTZLdSU3qBytJjDgsDfliL7AXNwvz/EWh3pg37qAsirGSeQVLV3aYL7mM+gil6IE0e4KrohF3Ycx/Fzb3f4QzXFmE2KgoMd34IK4KlFmMwDZqzXauEBVnesbx7epiQE+gXfgafdazrspWJM8dNS1aj8WoRPqmseY6xfD/cpKr6qJTEmP3GyjOntQv3kxnkVaQcosU+RlMIn/C+KrmvxbY0aIi8SA5+Zxb/w0TAeDYd70CaFQG+s3o7kBpri92Odp0zITLhLvO044QK1owqaLD4dUcY7TZ8I3iuhNlTohDGqIos2QXRI5EGTXFdNMjOjsRtpiINNWuR1ckOJY1JKIB0PxsJLIj/5Blgo/Izl0qDqitjkkMQs3cMLl5ldbPhLeZzQmZSnG5Xp/VhHDgNwggFWZ01dsg7Fm3RqrSAAzjm0j7JQb55SM83kxCwFOHy3qRfvr17XV9t5+pdyXudAgMBAAE=";

    private static final Pattern ARTIFACT_PATTERN = Pattern.compile("[a-z0-9_]+", Pattern.CASE_INSENSITIVE);

    private static final Pattern SHA256_PATTERN = Pattern.compile("[0-9a-f]{64}");

    private UpdateManifestCli() {
    }

    /**
     * 判断参数是否为更新清单验证命令。
     *
     * @param   argument
     *          命令行参数
     * @return  是否为更新清单验证命令
     */
    public static boolean isCommand(String argument) {
        return COMMAND.equals(argument);
    }

    /**
     * 验证更新清单并输出指定平台的可信属性。
     *
     * @param   args
     *          完整命令行参数
     */
    public static void run(String[] args) {
        try {
            Options options = parseArgs(args);
            Artifact artifact = verifyAndRead(options.manifest, options.signature, options.artifact,
                    loadTrustedPublicKey());
            System.out.println("latestVersion=" + artifact.latestVersion());
            System.out.println("url=" + artifact.url());
            System.out.println("size=" + artifact.size());
            System.out.println("sha256=" + artifact.sha256());
            System.out.println("uncompressedSize=" + artifact.uncompressedSize());
            System.out.println("fileCount=" + artifact.fileCount());
        } catch (Exception e) {
            System.err.println("验证更新清单失败: " + e.getMessage());
            System.exit(1);
        }
    }

    static Artifact verifyAndRead(Path manifestPath, Path signaturePath, String artifactName,
                                  PublicKey publicKey) throws Exception {
        byte[] manifest = Files.readAllBytes(manifestPath);
        byte[] signature = Files.readAllBytes(signaturePath);
        if (!verifySignature(manifest, signature, publicKey)) {
            throw new IllegalArgumentException("数字签名不匹配");
        }

        Properties properties = new Properties();
        properties.load(new ByteArrayInputStream(manifest));
        if (!"1".equals(required(properties, "schemaVersion"))) {
            throw new IllegalArgumentException("不支持的清单协议版本");
        }
        if (!ARTIFACT_PATTERN.matcher(artifactName).matches()) {
            throw new IllegalArgumentException("非法的平台标识: " + artifactName);
        }

        String prefix = "artifact." + artifactName + ".";
        String version = required(properties, "latestVersion");
        String url = required(properties, prefix + "url");
        String sha256 = required(properties, prefix + "sha256").toLowerCase();
        long size = positiveLong(properties, prefix + "size");
        long uncompressedSize = positiveLong(properties, prefix + "uncompressedSize");
        long fileCount = positiveLong(properties, prefix + "fileCount");

        if (!url.startsWith("https://")) {
            throw new IllegalArgumentException("更新包地址必须使用 HTTPS");
        }
        if (!SHA256_PATTERN.matcher(sha256).matches()) {
            throw new IllegalArgumentException("更新包 SHA-256 格式无效");
        }
        return new Artifact(version, url, size, sha256, uncompressedSize, fileCount);
    }

    static boolean verifySignature(byte[] manifest, byte[] signatureBytes, PublicKey publicKey) throws Exception {
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initVerify(publicKey);
        signature.update(manifest);
        return signature.verify(signatureBytes);
    }

    static PublicKey loadPublicKey(String encoded) throws Exception {
        byte[] keyBytes = Base64.getDecoder().decode(encoded);
        return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(keyBytes));
    }

    static PublicKey loadTrustedPublicKey() throws Exception {
        return loadPublicKey(PUBLIC_KEY_BASE64);
    }

    private static Options parseArgs(String[] args) {
        Path manifest = null;
        Path signature = null;
        String artifact = null;
        for (int i = 1; i < args.length; i++) {
            switch (args[i]) {
                case "--manifest" -> manifest = Path.of(readValue(args, ++i, "--manifest"));
                case "--signature" -> signature = Path.of(readValue(args, ++i, "--signature"));
                case "--artifact" -> artifact = readValue(args, ++i, "--artifact");
                default -> throw new IllegalArgumentException("未知参数: " + args[i]);
            }
        }
        if (manifest == null || signature == null || artifact == null) {
            throw new IllegalArgumentException("必须指定 --manifest、--signature 和 --artifact");
        }
        return new Options(manifest, signature, artifact);
    }

    private static String readValue(String[] args, int index, String argument) {
        if (index >= args.length) {
            throw new IllegalArgumentException("参数 " + argument + " 缺少值");
        }
        return args[index];
    }

    private static String required(Properties properties, String key) {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("更新清单缺少属性: " + key);
        }
        return value.trim();
    }

    private static long positiveLong(Properties properties, String key) {
        try {
            long value = Long.parseLong(required(properties, key));
            if (value <= 0) {
                throw new IllegalArgumentException("更新清单属性必须大于 0: " + key);
            }
            return value;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("更新清单属性不是有效整数: " + key);
        }
    }

    record Artifact(String latestVersion, String url, long size, String sha256,
                    long uncompressedSize, long fileCount) {
    }

    private record Options(Path manifest, Path signature, String artifact) {
    }

}