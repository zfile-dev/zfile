package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.biz.StorageSourceIllegalOperationBizException;
import im.zhaojun.zfile.core.util.ActiveContentFileUtils;
import im.zhaojun.zfile.core.util.DownloadPresentationResolver.DownloadPresentation;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link ActiveContentSecurityService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ActiveContentSecurityService 单元测试")
class ActiveContentSecurityServiceTest {

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private UserStorageSourceService userStorageSourceService;

    @InjectMocks
    private ActiveContentSecurityService activeContentSecurityService;

    @Nested
    @DisplayName("下载展示策略")
    class ResolveDownloadPresentationTest {

        @ParameterizedTest
        @ValueSource(strings = {"工作簿.xlsx", "report.docx", "document.pdf", "video.mp4", "evil.html"})
        @DisplayName("存储源强制下载时返回二进制流附件并禁用类型嗅探")
        void resolveDownloadPresentation_forceDownload_shouldReturnOctetStreamAttachment(String fileName) {
            DownloadPresentation presentation =
                    activeContentSecurityService.resolveDownloadPresentation(fileName, true);

            assertEquals(MediaType.APPLICATION_OCTET_STREAM, presentation.contentType());
            assertTrue(presentation.attachment());
            assertNull(presentation.contentSecurityPolicy());
            assertTrue(presentation.noSniff());
            verifyNoInteractions(systemConfigService);
        }

        @Test
        @DisplayName("预览开关关闭时 HTML 降级为二进制流附件并禁用嗅探")
        void resolveDownloadPresentation_htmlWhenPreviewDisabled_shouldDowngradeToAttachment() {
            mockPreviewAllowed(false);

            DownloadPresentation presentation =
                    activeContentSecurityService.resolveDownloadPresentation("evil.html", false);

            assertEquals(MediaType.APPLICATION_OCTET_STREAM, presentation.contentType());
            assertTrue(presentation.attachment());
            assertNull(presentation.contentSecurityPolicy());
            assertTrue(presentation.noSniff());
        }

        @Test
        @DisplayName("预览开关关闭时 SVG 保留 MIME 并附加禁用脚本的 CSP")
        void resolveDownloadPresentation_svgWhenPreviewDisabled_shouldKeepMimeWithCsp() {
            mockPreviewAllowed(false);

            DownloadPresentation presentation =
                    activeContentSecurityService.resolveDownloadPresentation("icon.svg", false);

            assertEquals(ActiveContentFileUtils.IMAGE_SVG, presentation.contentType());
            assertFalse(presentation.attachment());
            assertEquals(ActiveContentSecurityService.SVG_SCRIPT_DISABLED_CSP, presentation.contentSecurityPolicy());
            assertTrue(presentation.noSniff());
        }

        @Test
        @DisplayName("预览开关关闭时普通文本文件保持原样内联")
        void resolveDownloadPresentation_textWhenPreviewDisabled_shouldKeepInline() {
            DownloadPresentation presentation =
                    activeContentSecurityService.resolveDownloadPresentation("readme.txt", false);

            assertEquals(MediaType.TEXT_PLAIN, presentation.contentType());
            assertFalse(presentation.attachment());
            assertNull(presentation.contentSecurityPolicy());
            assertFalse(presentation.noSniff());
            verifyNoInteractions(systemConfigService);
        }

        @Test
        @DisplayName("预览开关关闭时未知后缀按二进制流附件处理")
        void resolveDownloadPresentation_unknownExtensionWhenPreviewDisabled_shouldReturnOctetStreamAttachment() {
            DownloadPresentation presentation =
                    activeContentSecurityService.resolveDownloadPresentation("data.xyzabc", false);

            assertEquals(MediaType.APPLICATION_OCTET_STREAM, presentation.contentType());
            assertTrue(presentation.attachment());
            assertNull(presentation.contentSecurityPolicy());
            assertFalse(presentation.noSniff());
        }

        @Test
        @DisplayName("预览开关开启时 HTML 保持 text/html 内联")
        void resolveDownloadPresentation_htmlWhenPreviewAllowed_shouldKeepInline() {
            mockPreviewAllowed(true);

            DownloadPresentation presentation =
                    activeContentSecurityService.resolveDownloadPresentation("evil.html", false);

            assertEquals(MediaType.TEXT_HTML, presentation.contentType());
            assertFalse(presentation.attachment());
            assertNull(presentation.contentSecurityPolicy());
            assertFalse(presentation.noSniff());
        }

        @Test
        @DisplayName("预览开关开启时 SVG 保持内联且不附加 CSP")
        void resolveDownloadPresentation_svgWhenPreviewAllowed_shouldKeepInlineWithoutCsp() {
            mockPreviewAllowed(true);

            DownloadPresentation presentation =
                    activeContentSecurityService.resolveDownloadPresentation("icon.svg", false);

            assertEquals(ActiveContentFileUtils.IMAGE_SVG, presentation.contentType());
            assertFalse(presentation.attachment());
            assertNull(presentation.contentSecurityPolicy());
            assertFalse(presentation.noSniff());
        }

        private void mockPreviewAllowed(boolean allowed) {
            SystemConfigDTO systemConfig = new SystemConfigDTO();
            systemConfig.setAllowActiveContentPreview(allowed);
            when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);
        }

    }

    @Nested
    @DisplayName("上传权限校验")
    class CheckUploadActiveContentTest {

        @Test
        @DisplayName("普通文件无需可执行内容权限直接放行")
        void checkUploadActiveContent_normalFile_shouldPass() {
            activeContentSecurityService.checkUploadActiveContent(1, "readme.txt");

            verifyNoInteractions(userStorageSourceService);
        }

        @Test
        @DisplayName("持有权限时允许上传可执行内容文件")
        void checkUploadActiveContent_withPermission_shouldPass() {
            when(userStorageSourceService.checkCurrentUserPermission(1, FileOperatorTypeEnum.UPLOAD_ACTIVE_CONTENT))
                    .thenReturn(true);

            assertDoesNotThrow(() -> activeContentSecurityService.checkUploadActiveContent(1, "evil.html"));
        }

        @Test
        @DisplayName("缺少权限时拒绝上传可执行内容文件")
        void checkUploadActiveContent_withoutPermission_shouldThrow() {
            when(userStorageSourceService.checkCurrentUserPermission(1, FileOperatorTypeEnum.UPLOAD_ACTIVE_CONTENT))
                    .thenReturn(false);

            StorageSourceIllegalOperationBizException exception = assertThrows(StorageSourceIllegalOperationBizException.class,
                    () -> activeContentSecurityService.checkUploadActiveContent(1, "evil.html"));

            assertEquals(1, exception.getStorageId());
            assertEquals("uploadActiveContent", exception.getAction());
            assertEquals("41018", exception.getCode());
            assertEquals("缺少「上传可执行内容」权限，无法执行此操作。请联系管理员在「用户管理 → 对应用户 → 存储源授权」中检查当前存储源的权限。",
                    exception.getMessage());
        }

    }

    @Nested
    @DisplayName("引入可执行内容校验")
    class CheckIntroduceActiveContentTest {

        @Test
        @DisplayName("普通文件改为可执行内容后缀且无权限时拒绝")
        void checkIntroduceActiveContent_plainToActiveWithoutPermission_shouldThrow() {
            when(userStorageSourceService.checkCurrentUserPermission(1, FileOperatorTypeEnum.UPLOAD_ACTIVE_CONTENT))
                    .thenReturn(false);

            StorageSourceIllegalOperationBizException exception = assertThrows(StorageSourceIllegalOperationBizException.class,
                    () -> activeContentSecurityService.checkIntroduceActiveContent(1, "evil.txt", "evil.html"));

            assertEquals(1, exception.getStorageId());
            assertEquals("uploadActiveContent", exception.getAction());
            assertEquals("41018", exception.getCode());
            assertEquals("缺少「上传可执行内容」权限，无法执行此操作。请联系管理员在「用户管理 → 对应用户 → 存储源授权」中检查当前存储源的权限。",
                    exception.getMessage());
        }

        @Test
        @DisplayName("普通文件改为可执行内容后缀且有权限时放行")
        void checkIntroduceActiveContent_plainToActiveWithPermission_shouldPass() {
            when(userStorageSourceService.checkCurrentUserPermission(1, FileOperatorTypeEnum.UPLOAD_ACTIVE_CONTENT))
                    .thenReturn(true);

            assertDoesNotThrow(() -> activeContentSecurityService.checkIntroduceActiveContent(1, "evil.txt", "evil.html"));
        }

        @Test
        @DisplayName("源已是可执行内容时不校验权限")
        void checkIntroduceActiveContent_activeToActive_shouldPass() {
            assertDoesNotThrow(() -> activeContentSecurityService.checkIntroduceActiveContent(1, "a.html", "b.html"));

            verify(userStorageSourceService, never())
                    .checkCurrentUserPermission(1, FileOperatorTypeEnum.UPLOAD_ACTIVE_CONTENT);
        }

        @Test
        @DisplayName("普通文件之间改名不校验权限")
        void checkIntroduceActiveContent_plainToPlain_shouldPass() {
            assertDoesNotThrow(() -> activeContentSecurityService.checkIntroduceActiveContent(1, "a.txt", "b.txt"));

            verifyNoInteractions(userStorageSourceService);
        }

    }

}