package im.zhaojun.zfile.core.util;

import im.zhaojun.zfile.core.net.rest.throttle.TransferRateLimiter;
import im.zhaojun.zfile.module.storage.service.ActiveContentSecurityService;
import im.zhaojun.zfile.testutil.SpringUtilTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.NullSource;
import im.zhaojun.zfile.core.exception.core.BizException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ContentDisposition;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * RequestHolder 测试类。
 */
@DisplayName("RequestHolder 测试")
class RequestHolderTest {

    private RecordingTransferRateLimiter transferRateLimiter;

    private Object previousBeanFactory;

    // writeFile 通过 SpringUtil.getBean 获取下载展示策略和限速器，因此替换静态 beanFactory。
    @BeforeEach
    void setUp() {
        transferRateLimiter = new RecordingTransferRateLimiter();
        previousBeanFactory = SpringUtilTestSupport.install(new ActiveContentSecurityService(), transferRateLimiter);
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
        SpringUtilTestSupport.restore(previousBeanFactory);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"true", "false"})
    @DisplayName("解析单次下载参数，省略时保留存储源行为")
    void isDownloadRequested_validValue(String value) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (value != null) {
            request.setParameter("download", value);
        }
        assertThat(RequestHolder.isDownloadRequested(request)).isEqualTo("true".equals(value));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "1", "TRUE", "invalid"})
    @DisplayName("单次下载参数拒绝无效值")
    void isDownloadRequested_invalidValue(String value) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("download", value);
        assertThatThrownBy(() -> RequestHolder.isDownloadRequested(request)).isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("单次下载参数拒绝重复值")
    void isDownloadRequested_duplicateValue() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("download", "true", "false");
        assertThatThrownBy(() -> RequestHolder.isDownloadRequested(request)).isInstanceOf(BizException.class);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("存储源允许预览时单次附件请求同时支持完整和分段代理下载")
    void writeFile_requestedAttachment_overridesStorageSetting(boolean partial) {
        byte[] content = {0x50, 0x4b, 0x03, 0x04, 0x01, 0x02};
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(RequestHolder.DOWNLOAD_ATTACHMENT_ATTRIBUTE, true);
        if (partial) {
            request.setParameter("download", "true");
            request.addHeader(HttpHeaders.RANGE, "bytes=0-3");
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, response));

        RequestHolder.writeFile(new ByteArrayInputStream(content), "工作簿.xlsx", 6L, null, false, false);

        assertThat(response.getStatus()).isEqualTo(partial ? 206 : 200);
        assertThat(response.getContentType()).isEqualTo("application/octet-stream");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(ContentDisposition.parse(response.getHeader(HttpHeaders.CONTENT_DISPOSITION)).getType()).isEqualTo("attachment");
        assertThat(response.getContentAsByteArray()).containsExactly(partial ? new byte[] {0x50, 0x4b, 0x03, 0x04} : content);
    }

    @Nested
    @DisplayName("isIgnorableClientDisconnect 客户端断开判定")
    class IsIgnorableClientDisconnectTest {

        @Test
        @DisplayName("message 为 null 时返回 false 且不抛 NPE")
        void nullMessage_returnsFalse() {
            IOException e = new IOException();
            assertThat(e.getMessage()).isNull();
            assertThat(RequestHolder.isIgnorableClientDisconnect(e)).isFalse();
        }

        @Test
        @DisplayName("Broken pipe → true")
        void brokenPipe_returnsTrue() {
            assertThat(RequestHolder.isIgnorableClientDisconnect(new IOException("Broken pipe"))).isTrue();
        }

        @Test
        @DisplayName("包含 Broken pipe 子串 → true")
        void containsBrokenPipe_returnsTrue() {
            assertThat(RequestHolder.isIgnorableClientDisconnect(
                    new IOException("java.io.IOException: Broken pipe"))).isTrue();
        }

        @Test
        @DisplayName("Connection reset by peer → true")
        void connectionReset_returnsTrue() {
            assertThat(RequestHolder.isIgnorableClientDisconnect(
                    new IOException("Connection reset by peer"))).isTrue();
        }

        @Test
        @DisplayName("其他错误信息 → false")
        void otherMessage_returnsFalse() {
            assertThat(RequestHolder.isIgnorableClientDisconnect(new IOException("disk full"))).isFalse();
        }

    }

    @Nested
    @DisplayName("writeFile Range 响应")
    class WriteFileRangeTest {

        @Test
        @DisplayName("上游已返回分段流时使用文件总大小生成响应头")
        void writeFile_partialInputUsesTotalSize() {
            byte[] partialBody = new byte[1024];
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.addHeader(HttpHeaders.RANGE, "bytes=1024-2047");
            MockHttpServletResponse response = new MockHttpServletResponse();
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, response));

            RequestHolder.writeFile(new ByteArrayInputStream(partialBody), "video.mp4",
                    4096L, null, true, false);

            assertThat(response.getStatus()).isEqualTo(206);
            assertThat(response.getHeader(HttpHeaders.CONTENT_RANGE)).isEqualTo("bytes 1024-2047/4096");
            assertThat(response.getHeader(HttpHeaders.ACCEPT_RANGES)).isEqualTo("bytes");
            assertThat(response.getContentLengthLong()).isEqualTo(1024L);
            assertThat(response.getContentType()).isEqualTo("video/mp4");
            assertThat(response.getContentAsByteArray()).containsExactly(partialBody);
        }

    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("强制下载的完整响应和分段响应均禁用类型嗅探")
    void writeFile_forceDownload_setsNoSniff(boolean partial) {
        byte[] content = {0x50, 0x4b, 0x03, 0x04, 0x01, 0x02};
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (partial) {
            request.addHeader(HttpHeaders.RANGE, "bytes=0-3");
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, response));

        RequestHolder.writeFile(new ByteArrayInputStream(content), "工作簿.xlsx",
                (long) content.length, null, false, true);

        assertThat(response.getStatus()).isEqualTo(partial ? 206 : 200);
        assertThat(response.getContentType()).isEqualTo("application/octet-stream");
        ContentDisposition disposition = ContentDisposition.parse(response.getHeader(HttpHeaders.CONTENT_DISPOSITION));
        assertThat(disposition.getType()).isEqualTo("attachment");
        assertThat(disposition.getFilename()).isEqualTo("工作簿.xlsx");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getContentAsByteArray()).containsExactly(partial ? new byte[] {0x50, 0x4b, 0x03, 0x04} : content);
        if (partial) {
            assertThat(response.getHeader(HttpHeaders.CONTENT_RANGE)).isEqualTo("bytes 0-3/6");
        }
    }

    @Nested
    @DisplayName("writeFile 下载限速")
    class WriteFileRateLimitTest {

        @Test
        @DisplayName("限速器给出限速值时按该值包装响应输出流并完整写出")
        void writeFile_rateLimited_wrapsOutputWithResolvedLimit() {
            byte[] payload = "limited-payload".getBytes(StandardCharsets.UTF_8);
            MockHttpServletResponse response = bindRequestContext();

            RequestHolder.writeFile(new ByteArrayInputStream(payload), "a.txt", null, 64, false, true);

            assertThat(transferRateLimiter.wrappedLimitKb).isEqualTo(64);
            assertThat(response.getContentAsByteArray()).containsExactly(payload);
        }

        @Test
        @DisplayName("限速器不限速时直接写出响应输出流")
        void writeFile_notLimited_writesWithoutWrapping() {
            byte[] payload = "plain-payload".getBytes(StandardCharsets.UTF_8);
            MockHttpServletResponse response = bindRequestContext();

            RequestHolder.writeFile(new ByteArrayInputStream(payload), "a.txt", null, 0, false, true);

            assertThat(transferRateLimiter.wrappedLimitKb).isNull();
            assertThat(response.getContentAsByteArray()).containsExactly(payload);
        }

        private MockHttpServletResponse bindRequestContext() {
            MockHttpServletResponse response = new MockHttpServletResponse();
            RequestContextHolder.setRequestAttributes(
                    new ServletRequestAttributes(new MockHttpServletRequest(), response));
            return response;
        }

    }

    /** 配置值大于 0 时限速，并记录包装输出流时使用的限速值。 */
    private static class RecordingTransferRateLimiter implements TransferRateLimiter {

        private Integer wrappedLimitKb;

        @Override
        public Integer resolveLimit(Supplier<Integer> configuredLimit) {
            Integer limit = configuredLimit.get();
            return limit != null && limit > 0 ? limit : null;
        }

        @Override
        public InputStream limit(InputStream inputStream, int limitKb) {
            throw new UnsupportedOperationException();
        }

        @Override
        public OutputStream limit(OutputStream outputStream, int limitKb) {
            wrappedLimitKb = limitKb;
            return outputStream;
        }

    }

}