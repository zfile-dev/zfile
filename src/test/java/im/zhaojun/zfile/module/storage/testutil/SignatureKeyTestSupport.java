package im.zhaojun.zfile.module.storage.testutil;

import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.storage.util.ProxyDownloadUrlUtils;
import im.zhaojun.zfile.module.storage.util.S3MultipartTokenUtils;
import org.springframework.test.util.ReflectionTestUtils;

import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.mock;

/**
 * {@link ProxyDownloadUrlUtils} 和 {@link S3MultipartTokenUtils} 首次签名时从 SpringUtil 取得
 * {@link SystemConfigService} 并缓存到私有静态字段，之后不再重新获取；测试经此类替换两处缓存以固定 AES 密钥，
 * 并在 {@link Restore#close()} 中还原原值。
 */
public final class SignatureKeyTestSupport {

    public static final String AES_HEX_KEY = "00112233445566778899aabbccddeeff";

    private static final String FIELD = "systemConfigService";

    private SignatureKeyTestSupport() {
    }

    /**
     * 创建只提供固定 AES 密钥的配置服务，其他方法返回 Mockito 默认值。
     *
     * @return  配置服务
     */
    public static SystemConfigService fixedKeyConfigService() {
        return mock(SystemConfigService.class, invocation -> "getAesHexKeyOrGenerate".equals(invocation.getMethod().getName())
                ? AES_HEX_KEY
                : RETURNS_DEFAULTS.answer(invocation));
    }

    /**
     * 让两个签名工具使用给定的配置服务。
     *
     * @param   systemConfigService
     *          配置服务
     * @return  还原替换前缓存的句柄
     */
    public static Restore use(SystemConfigService systemConfigService) {
        Object previousProxy = ReflectionTestUtils.getField(ProxyDownloadUrlUtils.class, FIELD);
        Object previousS3 = ReflectionTestUtils.getField(S3MultipartTokenUtils.class, FIELD);
        ReflectionTestUtils.setField(ProxyDownloadUrlUtils.class, FIELD, systemConfigService);
        ReflectionTestUtils.setField(S3MultipartTokenUtils.class, FIELD, systemConfigService);
        return () -> {
            ReflectionTestUtils.setField(ProxyDownloadUrlUtils.class, FIELD, previousProxy);
            ReflectionTestUtils.setField(S3MultipartTokenUtils.class, FIELD, previousS3);
        };
    }

    @FunctionalInterface
    public interface Restore extends AutoCloseable {

        @Override
        void close();

    }

}