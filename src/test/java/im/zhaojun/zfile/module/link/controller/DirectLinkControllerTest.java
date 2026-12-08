package im.zhaojun.zfile.module.link.controller;

import im.zhaojun.zfile.core.config.spring.DynamicRequestMappingRegistry;
import im.zhaojun.zfile.module.storage.service.StoragePermissionService;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.FilePathSecurityBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.link.model.request.BatchGenerateLinkRequest;
import im.zhaojun.zfile.module.link.model.result.BatchGenerateLinkResponse;
import im.zhaojun.zfile.module.link.service.LinkDownloadService;
import im.zhaojun.zfile.module.link.service.WechatBrowserGuideService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link DirectLinkController} 控制器测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DirectLinkController 控制器测试")
class DirectLinkControllerTest {

    @Mock
    private StoragePermissionService storagePermissionService;

    @Mock
    private LinkDownloadService linkDownloadService;

    @Mock
    private WechatBrowserGuideService wechatBrowserGuideService;

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private DynamicRequestMappingRegistry dynamicRequestMappingRegistry;

    @Mock
    private StorageSourceResolver storageSourceResolver;

    @Mock
    private AbstractBaseFileService<?> fileService;

    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private DirectLinkController controller;

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Nested
    @DisplayName("directLink")
    class DirectLinkTest {

        @Test
        @DisplayName("直链访问应从请求路径解析并补齐前导斜杠")
        void directLink_shouldNormalizePath() throws IOException {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/d/local/docs/a.txt");
            request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/d/{storageKey}/**");
            request.setAttribute(HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE, "/d/local/docs/a.txt");
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

            controller.directLink("local");

            verify(linkDownloadService).handleDirectLink("local", "/docs/a.txt");
        }

    }

    @Nested
    @DisplayName("generatorPathLink")
    class GeneratorPathLinkTest {

        @ParameterizedTest
        @ValueSource(strings = {"/../secret.txt", "/docs/../../secret.txt", "/%2e%2e/secret.txt", "/%252e%252e/secret.txt",
                "\\..\\secret.txt"})
        @DisplayName("整批拒绝含越界路径的请求，不解析存储源也不记录审计")
        void generatorPathLink_invalidBatch_rejects(String path) {
            BatchGenerateLinkRequest request = new BatchGenerateLinkRequest();
            request.setStorageKey("local");
            request.setPaths(List.of("/allowed.txt", path));

            assertThrows(FilePathSecurityBizException.class, () -> controller.generatorPathLink(request));

            verifyNoInteractions(storageSourceResolver, auditLogService);
        }

        @Test
        @DisplayName("存储源不存在时应抛出业务异常")
        void generatorPathLink_storageMissing_shouldThrow() {
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.example");
            when(systemConfigService.getSystemConfig()).thenReturn(createSystemConfig("/d"));
            when(storageSourceResolver.getByStorageKey("missing")).thenReturn(null);

            BatchGenerateLinkRequest request = new BatchGenerateLinkRequest();
            request.setStorageKey("missing");
            request.setPaths(List.of("/docs/a.txt"));

            BizException exception = assertThrows(BizException.class,
                    () -> controller.generatorPathLink(request));

            assertEquals(ErrorCode.BIZ_STORAGE_NOT_FOUND.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("生成路径直链时应拼接站点域名、直链前缀、存储源 key 和用户根路径")
        void generatorPathLink_success_shouldBuildDirectUrls() {
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.example");
            when(systemConfigService.getSystemConfig()).thenReturn(createSystemConfig("/d"));
            doReturn(fileService).when(storageSourceResolver).getByStorageKey("local");
            when(fileService.getCurrentUserBasePath()).thenReturn("/users/demo/");

            BatchGenerateLinkRequest request = new BatchGenerateLinkRequest();
            request.setStorageKey("local");
            request.setPaths(List.of("/docs/a.txt", "/b.txt"));

            AjaxJson<List<BatchGenerateLinkResponse>> result = controller.generatorPathLink(request);

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            assertEquals("https://zfile.example/d/local/users/demo/docs/a.txt", result.getData().get(0).getAddress());
            assertEquals("https://zfile.example/d/local/users/demo/b.txt", result.getData().get(1).getAddress());

            org.mockito.ArgumentCaptor<Object> detailCaptor = org.mockito.ArgumentCaptor.forClass(Object.class);
            verify(auditLogService).success(eq(AuditLogActionEnum.LINK_GENERATE), eq("LINK"), isNull(),
                    eq("路径直链"), eq("生成路径直链 2 条"), detailCaptor.capture());
            @SuppressWarnings("unchecked")
            Map<String, Object> detail = (Map<String, Object>) detailCaptor.getValue();
            assertEquals("local", detail.get("storageKey"));
            assertEquals(2, detail.get("pathCount"));
            assertEquals(2, detail.get("successCount"));
            assertEquals(false, detail.get("customKeyUsed"));
        }

    }

    private SystemConfigDTO createSystemConfig(String directLinkPrefix) {
        SystemConfigDTO systemConfig = new SystemConfigDTO();
        systemConfig.setDirectLinkPrefix(directLinkPrefix);
        return systemConfig;
    }

}