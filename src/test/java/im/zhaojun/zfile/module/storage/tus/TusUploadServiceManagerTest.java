package im.zhaojun.zfile.module.storage.tus;

import im.zhaojun.zfile.core.util.json.JsonUtil;
import jakarta.servlet.ServletInputStream;
import me.desair.tus.server.HttpHeader;
import me.desair.tus.server.TusFileUploadService;
import me.desair.tus.server.upload.UploadInfo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.DelegatingServletInputStream;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link TusUploadServiceManager} 默认值解析与 tus 服务配置测试。
 *
 * @author zhaojun
 */
@DisplayName("TusUploadServiceManager 默认值解析与 tus 服务配置测试")
class TusUploadServiceManagerTest {

    @TempDir
    Path storagePath;

    @Test
    @DisplayName("空路径应回退到系统临时目录下的 tus")
    void resolveStoragePath_blankPath_returnTempTusPath() {
        assertEquals(Paths.get(System.getProperty("java.io.tmpdir"), "tus").toString(),
                TusUploadServiceManager.resolveStoragePath(""));
    }

    @Test
    @DisplayName("空过期时间应回退默认值")
    void resolveUploadExpiration_nullValue_returnDefault() {
        assertEquals(TusUploadConstant.DEFAULT_UPLOAD_EXPIRATION,
                TusUploadServiceManager.resolveUploadExpiration(null));
    }

    @Test
    @DisplayName("非法最大上传大小应回退默认值")
    void resolveMaxUploadSize_invalidValue_returnDefault() {
        assertEquals(TusUploadConstant.DEFAULT_MAX_UPLOAD_SIZE,
                TusUploadServiceManager.resolveMaxUploadSize(0L));
    }

    @Test
    @DisplayName("刷新单文件上限后应按新上限校验并提示")
    void refresh_newMaxUploadSize_shouldReportNewLimit() throws Exception {
        TusUploadServiceManager manager = new TusUploadServiceManager();
        manager.refresh(storagePath.toString(), 60000L, 1048576L);
        manager.refresh(storagePath.toString(), 60000L, 2097152L);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", TusUploadConstant.DEFAULT_UPLOAD_URI);
        request.addHeader(HttpHeader.TUS_RESUMABLE, "1.0.0");
        request.addHeader(HttpHeader.UPLOAD_LENGTH, 2097153);
        MockHttpServletResponse response = new MockHttpServletResponse();

        manager.currentService().process(request, response, "7");

        assertEquals(413, response.getStatus());
        assertEquals("文件超过系统限制，单文件上限 2 MB",
                JsonUtil.parseNode(response.getContentAsString(StandardCharsets.UTF_8)).path("msg").asText());
    }

    @Test
    @DisplayName("创建会话的 POST 携带文件数据时应拒绝，数据只能经 PATCH 上传")
    void process_postWithUploadData_shouldRejectCreation() throws Exception {
        TusUploadServiceManager manager = new TusUploadServiceManager();
        manager.refresh(storagePath.toString(), 60000L, 1048576L);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", TusUploadConstant.DEFAULT_UPLOAD_URI);
        request.addHeader(HttpHeader.TUS_RESUMABLE, "1.0.0");
        request.addHeader(HttpHeader.UPLOAD_LENGTH, 3);
        request.addHeader(HttpHeader.CONTENT_TYPE, "application/offset+octet-stream");
        request.addHeader(HttpHeader.CONTENT_LENGTH, 3);
        request.setContent("abc".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();

        manager.currentService().process(request, response, "7");

        assertEquals(400, response.getStatus());
        assertNull(response.getHeader(HttpHeader.LOCATION));
    }

    @Test
    @DisplayName("跨域请求的 tus 响应不写入跨域响应头")
    void process_requestWithOrigin_shouldNotSetCorsHeaders() throws Exception {
        TusUploadServiceManager manager = new TusUploadServiceManager();
        manager.refresh(storagePath.toString(), 60000L, 1048576L);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", TusUploadConstant.DEFAULT_UPLOAD_URI);
        request.addHeader(HttpHeader.TUS_RESUMABLE, "1.0.0");
        request.addHeader(HttpHeader.UPLOAD_LENGTH, 3);
        request.addHeader("Origin", "https://other.example.com");
        MockHttpServletResponse response = new MockHttpServletResponse();

        manager.currentService().process(request, response, "7");

        assertEquals(201, response.getStatus());
        assertNull(response.getHeader("Access-Control-Allow-Origin"));
        assertNull(response.getHeader("Access-Control-Expose-Headers"));
    }

    @Test
    @DisplayName("清理任务删除过期的已完成会话")
    void cleanup_expiredCompletedUpload_shouldRemoveSession() throws Exception {
        TusUploadServiceManager manager = new TusUploadServiceManager();
        manager.refresh(storagePath.toString(), 50L, 1048576L);
        TusFileUploadService service = manager.currentService();
        String location = createUpload(service);
        MockHttpServletRequest patch = patchRequest(location);
        patch.setContent("abc".getBytes(StandardCharsets.UTF_8));
        service.process(patch, new MockHttpServletResponse(), "7");
        assertFalse(service.getUploadInfo(location, "7").isUploadInProgress());

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (service.getUploadInfo(location, "7") != null && System.nanoTime() < deadline) {
            TimeUnit.MILLISECONDS.sleep(20);
            manager.cleanup();
        }

        assertNull(service.getUploadInfo(location, "7"));
    }

    @Test
    @DisplayName("会话被仍在接收数据的 PATCH 锁定时，读取会话等待锁释放且不打断该请求")
    void getUploadInfo_whilePatchHoldsLock_shouldWaitForRelease() throws Exception {
        TusUploadServiceManager manager = new TusUploadServiceManager();
        manager.refresh(storagePath.toString(), 60000L, 1048576L);
        TusFileUploadService service = manager.currentService();
        String location = createUpload(service);
        CountDownLatch reading = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        MockHttpServletRequest patch = patchRequest(location, new InputStream() {

            private int remaining = 3;

            @Override
            public int read() throws IOException {
                reading.countDown();
                try {
                    if (!release.await(5, TimeUnit.SECONDS)) {
                        throw new IOException("等待放行请求体超时");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException(e);
                }
                return remaining-- > 0 ? 'a' : -1;
            }

        });
        CompletableFuture<Void> patching = CompletableFuture.runAsync(() -> {
            try {
                service.process(patch, new MockHttpServletResponse(), "7");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        assertTrue(reading.await(5, TimeUnit.SECONDS));

        CompletableFuture<UploadInfo> uploadInfo = CompletableFuture.supplyAsync(() -> {
            try {
                return service.getUploadInfo(location, "7");
            } catch (Exception e) {
                throw new CompletionException(e);
            }
        });
        assertThrows(TimeoutException.class, () -> uploadInfo.get(500, TimeUnit.MILLISECONDS));
        release.countDown();

        assertEquals(3L, uploadInfo.get(5, TimeUnit.SECONDS).getOffset());
        patching.get(5, TimeUnit.SECONDS);
    }

    private String createUpload(TusFileUploadService service) throws IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", TusUploadConstant.DEFAULT_UPLOAD_URI);
        request.addHeader(HttpHeader.TUS_RESUMABLE, "1.0.0");
        request.addHeader(HttpHeader.UPLOAD_LENGTH, 3);
        MockHttpServletResponse response = new MockHttpServletResponse();
        service.process(request, response, "7");
        assertEquals(201, response.getStatus());
        return URI.create(response.getHeader(HttpHeader.LOCATION)).getPath();
    }

    private MockHttpServletRequest patchRequest(String location) {
        MockHttpServletRequest request = new MockHttpServletRequest("PATCH", location);
        request.addHeader(HttpHeader.TUS_RESUMABLE, "1.0.0");
        request.addHeader(HttpHeader.UPLOAD_OFFSET, 0);
        request.addHeader(HttpHeader.CONTENT_LENGTH, 3);
        request.setContentType("application/offset+octet-stream");
        return request;
    }

    private MockHttpServletRequest patchRequest(String location, InputStream body) {
        MockHttpServletRequest request = new MockHttpServletRequest("PATCH", location) {

            @Override
            public ServletInputStream getInputStream() {
                return new DelegatingServletInputStream(body);
            }

        };
        request.addHeader(HttpHeader.TUS_RESUMABLE, "1.0.0");
        request.addHeader(HttpHeader.UPLOAD_OFFSET, 0);
        request.addHeader(HttpHeader.CONTENT_LENGTH, 3);
        request.setContentType("application/offset+octet-stream");
        return request;
    }

}