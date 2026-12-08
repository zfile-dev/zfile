package im.zhaojun.zfile.module.storage.service.impl;

import cn.hutool.core.util.ReflectUtil;
import tools.jackson.databind.JsonNode;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.extension.NoopStorageParamDefCustomizer;
import im.zhaojun.zfile.module.storage.model.bo.S3MultipartTokenPayload;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.param.RainCloudParam;
import im.zhaojun.zfile.module.storage.service.NetworkProxyService;
import im.zhaojun.zfile.testutil.SpringUtilTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;
import software.amazon.awssdk.services.s3.S3Client;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("雨云存储源")
class RainCloudServiceImplTest {

    private Object previousBeanFactory;

    @BeforeEach
    void installSpringBeans() {
        previousBeanFactory = SpringUtilTestSupport.install(new NoopStorageParamDefCustomizer());
    }

    @AfterEach
    void restoreSpringBeans() {
        SpringUtilTestSupport.restore(previousBeanFactory);
    }

    @Nested
    @DisplayName("参数定义")
    class ParamDefinitionTest {

        @Test
        @DisplayName("缺少配置时统一参数加载器填充雨云隐藏默认值")
        void getInitParam_missingSettings_loadsHiddenDefaults() {
            RainCloudParam param = loadParam(Map.of());

            assertThat(param.getEndPointScheme()).isEqualTo("https");
            assertThat(param.getRegion()).isEqualTo("us-east-2");
            assertThat(param.getPathStyle()).isEqualTo("path-style");
        }

    }

    @Nested
    @DisplayName("连接与签名")
    class ConnectionTest {

        private RainCloudServiceImpl service;

        private RainCloudParam param;

        private StorageContextFlag.Scope rootIoScope;

        @BeforeEach
        void setUp() {
            param = loadParam(Map.of());
            ReflectUtil.setFieldValue(param, "accessKey", "test-access-key");
            ReflectUtil.setFieldValue(param, "secretKey", "test-secret-key");
            ReflectUtil.setFieldValue(param, "bucketName", "test-bucket");
            ReflectUtil.setFieldValue(param, "basePath", "/");
            ReflectUtil.setFieldValue(param, "corsConfigList", "[]");
            ReflectUtil.setFieldValue(param, "isPrivate", true);
            NetworkProxyService proxyService = mock(NetworkProxyService.class);
            when(proxyService.resolveProxyConfig(null)).thenReturn(ProxyConfig.disabled());
            service = new RainCloudServiceImpl();
            ReflectionTestUtils.setField(service, "networkProxyService", proxyService);
            rootIoScope = StorageContextFlag.ROOT_IO.enter();
        }

        @AfterEach
        void tearDown() {
            rootIoScope.close();
            service.destroy();
        }

        @ParameterizedTest
        @CsvSource({"cn-nb2.rains3.com,https", "https://cn-nb2.rains3.com,https", "http://cn-nb2.rains3.com,http"})
        @DisplayName("客户端和签名使用隐藏默认值，已带协议的接入点保留其协议")
        void init_endpointFormats_useRainCloudDefaults(String endPoint, String scheme) {
            ReflectUtil.setFieldValue(param, "endPoint", endPoint);

            service.init("雨云", 10, param);

            S3Client client = (S3Client) ReflectionTestUtils.getField(service, "s3ClientNew");
            assertThat(client.serviceClientConfiguration().region().id()).isEqualTo("us-east-2");
            assertThat(client.serviceClientConfiguration().endpointOverride())
                    .contains(URI.create(scheme + "://cn-nb2.rains3.com"));
            assertThat(client.utilities().getUrl(builder -> builder.bucket("test-bucket").key("docs/image.png"))
                    .toExternalForm()).isEqualTo(scheme + "://cn-nb2.rains3.com/test-bucket/docs/image.png");

            JsonNode upload = JsonUtil.parseObject(service.getUploadUrl("/docs", "image.png", 7L), JsonNode.class);
            assertRainCloudUrl(upload.path("uploadUrl").asText(), scheme);
            assertThat(upload.path("headers").path("content-type").asText()).isEqualTo("image/png");
            assertRainCloudUrl(service.getDownloadUrl("/docs/image.png"), scheme);

            S3MultipartTokenPayload payload = new S3MultipartTokenPayload();
            payload.setBucket("test-bucket");
            payload.setKey("docs/image.png");
            payload.setUploadId("test-upload-id");
            var part = service.signPart(payload, 1, 7L);
            assertRainCloudUrl(part.url().toExternalForm(), scheme);
            assertThat(part.signedHeaders().get("content-type")).containsExactly("image/png");
            assertThat(queryValue(part.url().toExternalForm(), "X-Amz-SignedHeaders"))
                    .isEqualTo("content-length;content-type;host");
        }

        @Test
        @DisplayName("运行时使用加载后的连接参数，不再次覆盖为厂商默认值")
        void init_configuredSettings_usesLoadedValues() {
            param = loadParam(Map.of("region", "main", "pathStyle", "bucket-virtual-hosting", "endPointScheme", "http",
                    "endPoint", "s3.example.test", "accessKey", "test-access-key", "secretKey", "test-secret-key",
                    "bucketName", "test-bucket"));

            service.init("雨云", 10, param);

            String url = service.getDownloadUrl("/docs/image.png");
            assertThat(URI.create(url).getScheme()).isEqualTo("http");
            assertThat(URI.create(url).getHost()).isEqualTo("test-bucket.s3.example.test");
            assertThat(URI.create(url).getPath()).isEqualTo("/docs/image.png");
            assertThat(queryValue(url, "X-Amz-Credential").split("/")[2]).isEqualTo("main");
        }

        private void assertRainCloudUrl(String url, String scheme) {
            URI uri = URI.create(url);
            assertThat(uri.getScheme()).isEqualTo(scheme);
            assertThat(uri.getHost()).isEqualTo("cn-nb2.rains3.com");
            assertThat(uri.getPath()).isEqualTo("/test-bucket/docs/image.png");
            String[] credentialScope = queryValue(url, "X-Amz-Credential").split("/");
            assertThat(credentialScope).hasSize(5);
            assertThat(credentialScope[2]).isEqualTo("us-east-2");
        }

        private String queryValue(String url, String name) {
            String value = UriComponentsBuilder.fromUriString(url).build().getQueryParams().getFirst(name);
            return UriUtils.decode(value, StandardCharsets.UTF_8);
        }

    }

    private RainCloudParam loadParam(Map<String, String> values) {
        var configs = values.entrySet().stream().map(entry -> {
            StorageSourceConfig config = new StorageSourceConfig();
            config.setName(entry.getKey());
            config.setValue(entry.getValue());
            return config;
        }).toList();
        return ReflectionTestUtils.invokeMethod(StorageSourceContext.class, "getInitParam", new RainCloudServiceImpl(), configs);
    }

}