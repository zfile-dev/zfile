package im.zhaojun.zfile.module.storage.support;

import cn.hutool.extra.spring.SpringUtil;
import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.extension.NoopStorageParamDefCustomizer;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceParamDef;
import im.zhaojun.zfile.module.storage.service.impl.GoogleDriveServiceImpl;
import im.zhaojun.zfile.module.storage.service.impl.S3ServiceImpl;
import im.zhaojun.zfile.testutil.SpringUtilTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("存储源参数定义")
class StorageSourceSupportTest {

    private ApplicationContext previousContext;

    private MockEnvironment environment;

    private Object previousBeanFactory;

    @BeforeEach
    void setUp() {
        clearParamCache();
        environment = new MockEnvironment();
        GenericApplicationContext context = new GenericApplicationContext();
        context.setEnvironment(environment);
        previousContext = SpringUtil.getApplicationContext();
        new SpringUtil().setApplicationContext(context);
        previousBeanFactory = SpringUtilTestSupport.install(new NoopStorageParamDefCustomizer());
    }

    @AfterEach
    void tearDown() {
        SpringUtilTestSupport.restore(previousBeanFactory);
        new SpringUtil().setApplicationContext(previousContext);
        clearParamCache();
    }

    @Nested
    @DisplayName("参数默认值")
    class DefaultValueTest {

        @Test
        @DisplayName("从 Spring 配置解析各参数默认值")
        void getStorageSourceParamList_configuredProperties_resolvesDefaults() {
            environment.withProperty("zfile.gd.clientId", "client-id")
                    .withProperty("zfile.gd.clientSecret", "client-secret")
                    .withProperty("zfile.gd.redirectUri", "https://example.test/callback");

            var params = StorageSourceSupport.getStorageSourceParamList(new GoogleDriveServiceImpl());

            Map.of("clientId", "client-id", "clientSecret", "client-secret",
                    "redirectUri", "https://example.test/callback").forEach((key, value) ->
                    assertThat(params).filteredOn(param -> param.getKey().equals(key))
                            .singleElement().satisfies(param -> {
                                assertThat(param.getDefaultValue()).isEqualTo(value);
                                assertThat(param.isRequired()).isFalse();
                            }));
        }

        @Test
        @DisplayName("缺少配置时保留占位符及普通默认值")
        void getStorageSourceParamList_missingProperties_preservesDefaults() {
            var params = StorageSourceSupport.getStorageSourceParamList(new GoogleDriveServiceImpl());

            assertThat(params).filteredOn(param -> param.getKey().equals("clientId"))
                    .extracting(StorageSourceParamDef::getDefaultValue).containsExactly("${zfile.gd.clientId}");
            assertThat(params).filteredOn(param -> param.getKey().equals("basePath"))
                    .extracting(StorageSourceParamDef::getDefaultValue).containsExactly("/");
            assertThat(params).filteredOn(param -> param.getKey().equals("accessToken"))
                    .extracting(StorageSourceParamDef::getDefaultValue).containsExactly("");
        }

        @Test
        @DisplayName("配置为空字符串时保留必填约束")
        void getStorageSourceParamList_emptyProperty_keepsRequired() {
            environment.withProperty("zfile.gd.clientId", "");

            var params = StorageSourceSupport.getStorageSourceParamList(new GoogleDriveServiceImpl());

            assertThat(params).filteredOn(param -> param.getKey().equals("clientId"))
                    .singleElement().satisfies(param -> {
                        assertThat(param.getDefaultValue()).isEmpty();
                        assertThat(param.isRequired()).isTrue();
                    });
        }

    }

    @Nested
    @DisplayName("S3 地域参数")
    class S3RegionTest {

        @Test
        @DisplayName("地域为选填，EndPoint 仍为必填")
        void getStorageSourceParamList_s3Region_isOptional() {
            var params = StorageSourceSupport.getStorageSourceParamList(new S3ServiceImpl());

            assertThat(params).filteredOn(param -> param.getKey().equals("region"))
                    .singleElement().satisfies(param -> assertThat(param.isRequired()).isFalse());
            assertThat(params).filteredOn(param -> param.getKey().equals("endPoint"))
                    .singleElement().satisfies(param -> assertThat(param.isRequired()).isTrue());
        }

    }

    @Nested
    @DisplayName("二级分组")
    class SubGroupTest {

        @Test
        @DisplayName("二级分组名称按分组 key 推导，未分组的参数名称为空串")
        void getStorageSourceParamList_subGroupName_derivedFromSubGroup() {
            var params = StorageSourceSupport.getStorageSourceParamList(new S3ServiceImpl());

            assertThat(params).filteredOn(param -> !param.getSubGroup().isEmpty()).isNotEmpty()
                    .allSatisfy(param -> assertThat(param.getSubGroupName())
                            .isEqualTo(StorageParamItem.SUB_GROUP_NAMES.get(param.getSubGroup())));
            assertThat(params).filteredOn(param -> param.getSubGroup().isEmpty()).isNotEmpty()
                    .allSatisfy(param -> assertThat(param.getSubGroupName()).isEmpty());
        }

    }

    private void clearParamCache() {
        Map<?, ?> cache = (Map<?, ?>) ReflectionTestUtils.getField(StorageSourceSupport.class, "STORAGE_SOURCE_PARAM_CACHE");
        cache.remove(GoogleDriveServiceImpl.class);
        cache.remove(S3ServiceImpl.class);
    }

}