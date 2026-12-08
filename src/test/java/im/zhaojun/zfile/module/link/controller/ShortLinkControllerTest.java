package im.zhaojun.zfile.module.link.controller;

import im.zhaojun.zfile.module.storage.service.StoragePermissionService;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.FilePathSecurityBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.link.model.entity.ShortLink;
import im.zhaojun.zfile.module.link.model.request.BatchGenerateLinkRequest;
import im.zhaojun.zfile.module.link.model.result.BatchGenerateLinkResponse;
import im.zhaojun.zfile.module.link.service.LinkDownloadService;
import im.zhaojun.zfile.module.link.service.ShortLinkService;
import im.zhaojun.zfile.module.link.service.WechatBrowserGuideService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.onlyoffice.context.OnlyOfficeCallbackContext;
import im.zhaojun.zfile.testutil.StorageSourceContextTestSupport;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link ShortLinkController} 控制器测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ShortLinkController 控制器测试")
class ShortLinkControllerTest {

    @Mock
    private StoragePermissionService storagePermissionService;

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private ShortLinkService shortLinkService;

    @Mock
    private StorageSourceService storageSourceService;

    @Mock
    private LinkDownloadService linkDownloadService;

    @Mock
    private WechatBrowserGuideService wechatBrowserGuideService;

    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private ShortLinkController controller;

    @AfterEach
    void tearDown() {
        StorageSourceContextTestSupport.clear();
        OnlyOfficeCallbackContext.clear();
    }

    @Nested
    @DisplayName("generatorShortLink")
    class GeneratorShortLinkTest {

        @ParameterizedTest
        @ValueSource(strings = {"/../secret.txt", "/docs/../../secret.txt", "/%2e%2e/secret.txt", "/%252e%252e/secret.txt",
                "\\..\\secret.txt"})
        @DisplayName("整批拒绝含越界路径的请求，不生成任何短链")
        void generatorShortLink_invalidBatch_rejectsBeforePersistence(String path) {
            BatchGenerateLinkRequest request = new BatchGenerateLinkRequest();
            request.setStorageKey("local");
            request.setPaths(List.of("/allowed.txt", path));
            request.setExpireTime(86400L);

            assertThrows(FilePathSecurityBizException.class, () -> controller.generatorShortLink(request));

            verifyNoInteractions(shortLinkService);
        }

        @Test
        @DisplayName("自定义 key 配合多个路径时应抛出业务异常")
        void generatorShortLink_customKeyWithMultiplePaths_shouldThrowBizException() {
            when(storageSourceService.findIdByKey("local")).thenReturn(1);
            BatchGenerateLinkRequest request = new BatchGenerateLinkRequest();
            request.setStorageKey("local");
            request.setPaths(List.of("/a.txt", "/b.txt"));
            request.setExpireTime(3600L);
            request.setCustomKey("my-key");

            BizException exception = assertThrows(BizException.class,
                    () -> controller.generatorShortLink(request));

            assertEquals(ErrorCode.BIZ_CUSTOM_SHORT_LINK_KEY_ONLY_SUPPORT_SINGLE.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("生成成功时应拼接用户绝对路径并返回完整短链")
        void generatorShortLink_shouldBuildFullPathAndReturnUrls() throws Exception {
            @SuppressWarnings("unchecked")
            AbstractBaseFileService<?> fileService = mock(AbstractBaseFileService.class);
            when(fileService.getCurrentUserBasePath()).thenReturn("/users/demo/");
            StorageSourceContextTestSupport.register("local", 1, fileService);

            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://example.com");
            when(storageSourceService.findIdByKey("local")).thenReturn(1);

            ShortLink shortLink = new ShortLink();
            shortLink.setShortKey("short1");
            when(shortLinkService.generatorShortLink(1, "/users/demo/docs/report.pdf", 3600L, null))
                    .thenReturn(shortLink);

            BatchGenerateLinkRequest request = new BatchGenerateLinkRequest();
            request.setStorageKey("local");
            request.setPaths(List.of("/docs/report.pdf"));
            request.setExpireTime(3600L);

            AjaxJson<List<BatchGenerateLinkResponse>> result = controller.generatorShortLink(request);

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            assertEquals(1, result.getData().size());
            assertEquals("https://example.com/s/short1", result.getData().get(0).getAddress());

            ArgumentCaptor<String> fullPathCaptor = ArgumentCaptor.forClass(String.class);
            verify(shortLinkService).generatorShortLink(eq(1), fullPathCaptor.capture(), eq(3600L), eq(null));
            assertEquals("/users/demo/docs/report.pdf", fullPathCaptor.getValue());

            ArgumentCaptor<Object> detailCaptor = ArgumentCaptor.forClass(Object.class);
            verify(auditLogService).success(eq(AuditLogActionEnum.SHORT_LINK_CREATE), eq("LINK"), isNull(),
                    eq("短链"), eq("创建短链 1 条"), detailCaptor.capture());
            @SuppressWarnings("unchecked")
            Map<String, Object> detail = (Map<String, Object>) detailCaptor.getValue();
            assertEquals("local", detail.get("storageKey"));
            assertEquals(1, detail.get("pathCount"));
            assertEquals(3600L, detail.get("expireTime"));
            assertEquals(false, detail.get("customKeyUsed"));
            assertEquals(1, detail.get("successCount"));
        }

    }

    @Nested
    @DisplayName("列表与删除")
    class ListAndDeleteTest {

        @Test
        @DisplayName("删除当前用户短链时应带上解析出的当前用户 ID")
        void deleteUserShortLink_shouldUseResolvedCurrentUserId() {
            OnlyOfficeCallbackContext.set(66, "/users/demo/");

            AjaxJson<Void> result = controller.deleteUserShortLink(10);

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            verify(shortLinkService).removeByUserId(10, 66);
        }

        @Test
        @DisplayName("清理过期短链时应带上解析出的当前用户 ID")
        void deleteExpiredShortLinks_shouldUseResolvedCurrentUserId() {
            OnlyOfficeCallbackContext.set(88, "/users/demo/");
            when(shortLinkService.deleteExpiredLinksByUserId(88)).thenReturn(3);

            AjaxJson<Integer> result = controller.deleteExpiredShortLinks();

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            assertEquals(3, result.getData());
        }

    }

}