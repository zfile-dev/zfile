package im.zhaojun.zfile.module.storage.service.impl;

import com.UpYun;
import tools.jackson.databind.JsonNode;
import com.upyun.RestManager;
import com.upyun.UpException;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.net.rest.throttle.UnlimitedTransferRateLimiter;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.share.context.ShareAccessContext;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.UpYunParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.ActiveContentSecurityService;
import im.zhaojun.zfile.testutil.SpringUtilTestSupport;
import okhttp3.MediaType;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("又拍云存储服务流程")
class UpYunServiceImplFlowTest {

    private static final String END_MARK = "g2gCZAAEbmV4dGQAA2VvZg";

    @Mock
    private UpYun upYun;

    @Mock
    private RestManager restManager;

    private UpYunParam param;

    private UpYunServiceImpl service;

    private boolean originalFirstUpload;

    private Object originalBeanFactory;

    private boolean beanFactoryInstalled;

    @BeforeEach
    void setUp() {
        service = new UpYunServiceImpl();
        ShareAccessContext.setShareAccess("fixture", "/u", 1);
        param = new UpYunParam();
        ReflectionTestUtils.setField(param, "basePath", "/base");
        ReflectionTestUtils.setField(param, "bucketName", "bkt");
        ReflectionTestUtils.setField(param, "username", "operator");
        ReflectionTestUtils.setField(param, "password", "pass word");
        ReflectionTestUtils.setField(service, "param", param);
        ReflectionTestUtils.setField(service, "upYun", upYun);
        ReflectionTestUtils.setField(service, "restManager", restManager);
        originalFirstUpload = (Boolean) ReflectionTestUtils.getField(UpYunServiceImpl.class, "isFirstUpload");
    }

    @AfterEach
    void tearDown() {
        ReflectionTestUtils.setField(UpYunServiceImpl.class, "isFirstUpload", originalFirstUpload);
        RequestContextHolder.resetRequestAttributes();
        ShareAccessContext.clear();
        if (beanFactoryInstalled) {
            SpringUtilTestSupport.restore(originalBeanFactory);
        }
    }

    private UpYun.FolderItem item(String name, String type, long size, long epochSeconds) {
        UpYun.FolderItem item = upYun.new FolderItem(name, type, size, epochSeconds);
        item.name = name;
        item.type = type;
        item.size = size;
        item.date = new java.util.Date(epochSeconds * 1000);
        return item;
    }

    private UpYun.FolderItemIter page(String iter, UpYun.FolderItem... items) {
        UpYun.FolderItemIter page = upYun.new FolderItemIter();
        page.iter = iter;
        page.files = new java.util.ArrayList<>(List.of(items));
        return page;
    }

    @Nested
    @DisplayName("列表")
    class Listing {

        @Test
        @DisplayName("按存储根、用户根和目录请求并映射文件与文件夹")
        void fileList_mapsItems() throws Exception {
            UpYun.FolderItem folder = item("sub", "folder", 0, 100);
            UpYun.FolderItem file = item("a.txt", "file", 12, 1_700_000_000L);
            when(upYun.readDirIter(anyString(), anyMap())).thenReturn(page(END_MARK, folder, file));

            List<FileItemResult> result = service.fileList("/docs");

            ArgumentCaptor<Map<String, String>> headers = ArgumentCaptor.forClass(Map.class);
            verify(upYun).readDirIter(eq("/base/u/docs"), headers.capture());
            assertEquals("100", headers.getValue().get("x-list-limit"));
            assertTrue(headers.getValue().containsKey("x-list-iter"));
            assertNull(headers.getValue().get("x-list-iter"));
            assertEquals(2, result.size());
            assertEquals(FileTypeEnum.FOLDER, result.get(0).getType());
            assertNull(result.get(0).getUrl());
            assertEquals("/docs", result.get(0).getPath());
            assertEquals(FileTypeEnum.FILE, result.get(1).getType());
            assertEquals(12L, result.get(1).getSize());
            assertEquals("http://bkt.test.upcdn.net/base/u/docs/a.txt", result.get(1).getUrl());
        }

        @Test
        @DisplayName("按 iter 继续翻页直到结束标记")
        void fileList_paginatesUntilEndMark() throws Exception {
            when(upYun.readDirIter(anyString(), anyMap())).thenReturn(
                    page("tok1", item("a", "file", 1, 1)),
                    page("tok2", item("b", "file", 2, 1)),
                    page(END_MARK, item("c", "file", 3, 1)));

            List<FileItemResult> result = service.fileList("/");

            assertEquals(List.of("a", "b", "c"), result.stream().map(FileItemResult::getName).toList());
            ArgumentCaptor<Map<String, String>> headers = ArgumentCaptor.forClass(Map.class);
            verify(upYun, times(3)).readDirIter(anyString(), headers.capture());
            assertEquals(List.of("tok1", "tok2"), headers.getAllValues().subList(1, 3).stream().map(m -> m.get("x-list-iter")).toList());
        }

        @Test
        @DisplayName("页内没有文件列表时视为空页")
        void fileList_nullFiles_skipped() throws Exception {
            UpYun.FolderItemIter empty = upYun.new FolderItemIter();
            empty.iter = END_MARK;
            empty.files = null;
            when(upYun.readDirIter(anyString(), anyMap())).thenReturn(empty);

            assertTrue(service.fileList("/").isEmpty());
        }

        @Test
        @DisplayName("响应缺少分页标记时抛出系统异常而不是无限翻页")
        void fileList_nullIter_throws() throws Exception {
            when(upYun.readDirIter(anyString(), anyMap())).thenReturn(page(null, item("a.txt", "file", 1, 1)));

            SystemException e = assertThrows(SystemException.class, () -> service.fileList("/docs"));

            assertTrue(e.getMessage().contains("/docs"), e.getMessage());
            verify(upYun).readDirIter(anyString(), anyMap());
        }

        @Test
        @DisplayName("配置加速域名时文件地址使用该域名且名称被编码")
        void fileList_customDomain_encodesName() throws Exception {
            ReflectionTestUtils.setField(param, "domain", "https://cdn.example.com");
            when(upYun.readDirIter(anyString(), anyMap())).thenReturn(page(END_MARK, item("a b.txt", "file", 1, 1)));

            List<FileItemResult> result = service.fileList("/");

            assertEquals("https://cdn.example.com/base/u/a%20b.txt", result.get(0).getUrl());
        }

    }

    @Nested
    @DisplayName("单个文件")
    class SingleItem {

        @Test
        @DisplayName("文件信息映射大小、时间与下载地址")
        void getFileItem_file() throws Exception {
            Map<String, String> info = new HashMap<>();
            info.put("x-upyun-file-size", "42");
            info.put("x-upyun-file-date", "1700000000");
            info.put("x-upyun-file-type", "file");
            when(upYun.getFileInfo("/base/u/docs/a.txt")).thenReturn(info);

            FileItemResult item = service.getFileItem("/docs/a.txt");

            assertEquals("a.txt", item.getName());
            assertEquals("/docs", item.getPath());
            assertEquals(42L, item.getSize());
            assertEquals(1_700_000_000_000L, item.getTime().getTime());
            assertEquals(FileTypeEnum.FILE, item.getType());
            assertEquals("http://bkt.test.upcdn.net/base/u/docs/a.txt", item.getUrl());
        }

        @Test
        @DisplayName("文件夹没有下载地址")
        void getFileItem_folder() throws Exception {
            Map<String, String> info = new HashMap<>();
            info.put("x-upyun-file-size", "0");
            info.put("x-upyun-file-date", "1");
            info.put("x-upyun-file-type", "folder");
            when(upYun.getFileInfo("/base/u/docs")).thenReturn(info);

            FileItemResult item = service.getFileItem("/docs");

            assertEquals(FileTypeEnum.FOLDER, item.getType());
            assertNull(item.getUrl());
        }

        @Test
        @DisplayName("文件不存在时返回空")
        void getFileItem_missing() throws Exception {
            when(upYun.getFileInfo(anyString())).thenReturn(null);

            assertNull(service.getFileItem("/nope"));
        }

        @Test
        @DisplayName("查询失败时包装并保留原因")
        void getFileItem_failure_wrapsCause() throws Exception {
            UpException cause = new UpException("boom");
            when(upYun.getFileInfo(anyString())).thenThrow(cause);

            RuntimeException e = assertThrows(RuntimeException.class, () -> service.getFileItem("/x"));

            assertSame(cause, e.getCause());
        }

    }

    @Nested
    @DisplayName("增删改")
    class Mutations {

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("创建文件夹按上游返回结果")
        void newFolder_returnsUpstreamResult(boolean result) throws Exception {
            when(upYun.mkDir("/base/u/docs/new", true)).thenReturn(result);

            assertEquals(result, service.newFolder("/docs", "new"));
        }

        @Test
        @DisplayName("创建文件夹失败时包装 IO 异常")
        void newFolder_ioFailure_wrapped() throws Exception {
            IOException cause = new IOException("net");
            when(upYun.mkDir(anyString(), eq(true))).thenThrow(cause);

            RuntimeException e = assertThrows(RuntimeException.class, () -> service.newFolder("/docs", "new"));

            assertSame(cause, e.getCause());
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("删除文件和文件夹使用同一路径")
        void delete_usesJoinedPath(boolean folder) throws Exception {
            when(upYun.deleteFile("/base/u/docs/x", null)).thenReturn(true);

            assertTrue(folder ? service.deleteFolder("/docs", "x") : service.deleteFile("/docs", "x"));
        }

        @Test
        @DisplayName("目录非空时转换为目录非空业务异常")
        void deleteFile_notEmpty_mapped() throws Exception {
            when(upYun.deleteFile(anyString(), isNull())).thenThrow(new UpException("directory not empty"));

            BizException e = assertThrows(BizException.class, () -> service.deleteFolder("/docs", "x"));

            assertEquals(ErrorCode.BIZ_DELETE_FILE_NOT_EMPTY.getCode(), e.getCode());
        }

        @Test
        @DisplayName("其他删除异常包装并保留原因")
        void deleteFile_other_wrapped() throws Exception {
            UpException cause = new UpException("permission denied");
            when(upYun.deleteFile(anyString(), isNull())).thenThrow(cause);

            RuntimeException e = assertThrows(RuntimeException.class, () -> service.deleteFile("/docs", "x"));

            assertSame(cause, e.getCause());
        }

        @Test
        @DisplayName("重命名文件以带存储空间前缀的源路径调用 move")
        void renameFile_movesWithinFolder() throws Exception {
            when(upYun.moveFile("/base/u/docs/b.txt", "/bkt/base/u/docs/a.txt")).thenReturn(true);

            assertTrue(service.renameFile("/docs", "a.txt", "b.txt"));
        }

        @Test
        @DisplayName("移动文件源带存储空间前缀、目标使用目标目录与名称")
        void moveFile_usesTargetPath() throws Exception {
            when(upYun.moveFile("/base/u/dst/y.txt", "/bkt/base/u/src/a.txt")).thenReturn(true);

            assertTrue(service.moveFile("/src", "a.txt", "/dst", "y.txt"));
        }

        @Test
        @DisplayName("复制文件源带存储空间前缀、目标使用目标目录与名称")
        void copyFile_usesTargetPath() throws Exception {
            when(upYun.copyFile("/base/u/dst/y.txt", "/bkt/base/u/src/a.txt")).thenReturn(false);

            assertFalse(service.copyFile("/src", "a.txt", "/dst", "y.txt"));
        }

        @Test
        @DisplayName("移动失败时包装并保留原因")
        void moveFile_failure_wrapped() throws Exception {
            UpException cause = new UpException("conflict");
            when(upYun.moveFile(anyString(), anyString())).thenThrow(cause);

            RuntimeException e = assertThrows(RuntimeException.class, () -> service.moveFile("/a", "x", "/b", "x"));

            assertSame(cause, e.getCause());
        }

        @Test
        @DisplayName("文件夹重命名、移动和复制不受支持")
        void folderOperations_unsupported() {
            for (Runnable operation : List.<Runnable>of(
                    () -> service.renameFolder("/a", "x", "y"),
                    () -> service.moveFolder("/a", "x", "/b", "x"),
                    () -> service.copyFolder("/a", "x", "/b", "x"))) {
                BizException e = assertThrows(BizException.class, operation::run);
                assertEquals(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION.getCode(), e.getCode());
            }
            verifyNoInteractions(upYun);
        }

    }

    @Nested
    @DisplayName("上传")
    class Upload {

        @Test
        @DisplayName("上传使用编码后的完整路径并自动建目录")
        void uploadFile_writesToEncodedPath() throws Exception {
            ReflectionTestUtils.setField(UpYunServiceImpl.class, "isFirstUpload", false);
            InputStream in = new ByteArrayInputStream(new byte[]{1});
            when(upYun.writeFile("/base/u/docs/a%20b.txt", in, true, null)).thenReturn(true);

            service.uploadFile("/docs/a b.txt", in, 1L);

            verify(upYun).writeFile("/base/u/docs/a%20b.txt", in, true, null);
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("上游返回失败时抛出上传失败")
        void uploadFile_upstreamFalse_throws(boolean firstUpload) throws Exception {
            ReflectionTestUtils.setField(UpYunServiceImpl.class, "isFirstUpload", firstUpload);
            when(upYun.writeFile(anyString(), any(InputStream.class), eq(true), isNull())).thenReturn(false);

            UpException e = assertThrows(UpException.class,
                    () -> service.uploadFile("/a.txt", new ByteArrayInputStream(new byte[0]), 0L));

            assertEquals("上传失败", e.getMessage());
        }

        @Test
        @DisplayName("并发首次上传时每个文件都会被写入")
        void uploadFile_concurrentFirstUploads_writeEveryFile() throws Exception {
            ReflectionTestUtils.setField(UpYunServiceImpl.class, "isFirstUpload", true);
            CountDownLatch firstInsideUpload = new CountDownLatch(1);
            CountDownLatch releaseFirst = new CountDownLatch(1);
            AtomicInteger written = new AtomicInteger();
            when(upYun.writeFile(anyString(), any(InputStream.class), eq(true), isNull())).thenAnswer(invocation -> {
                if (written.incrementAndGet() == 1) {
                    firstInsideUpload.countDown();
                    assertTrue(releaseFirst.await(10, TimeUnit.SECONDS));
                }
                return true;
            });
            Thread first = new Thread(() -> uploadQuietly("/first.txt"));
            Thread second = new Thread(() -> uploadQuietly("/second.txt"));

            first.start();
            assertTrue(firstInsideUpload.await(10, TimeUnit.SECONDS));
            second.start();
            long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
            while (second.getState() != Thread.State.WAITING && System.nanoTime() < deadline) {
                Thread.onSpinWait();
            }
            releaseFirst.countDown();
            first.join(10_000);
            second.join(10_000);

            verify(upYun).writeFile(eq("/base/u/first.txt"), any(InputStream.class), eq(true), isNull());
            verify(upYun).writeFile(eq("/base/u/second.txt"), any(InputStream.class), eq(true), isNull());
        }

        private void uploadQuietly(String path) {
            ShareAccessContext.setShareAccess("fixture", "/u", 1);
            try {
                service.uploadFile(path, new ByteArrayInputStream(new byte[0]), 0L);
            } catch (IOException | UpException e) {
                throw new IllegalStateException(e);
            } finally {
                ShareAccessContext.clear();
            }
        }

        @Test
        @DisplayName("直传凭证包含端点、存储空间、操作员和按规则计算的签名")
        void getUploadUrl_direct_signsPutToken() throws Exception {
            long before = System.currentTimeMillis() / 1000;

            String json = service.getUploadUrl("/docs", "a b.txt", 3L);

            long after = System.currentTimeMillis() / 1000;
            JsonNode config = JsonUtil.parseNode(json);
            assertEquals("https://v0.api.upyun.com", config.get("endpoint").asText());
            assertEquals("bkt", config.get("bucket").asText());
            assertEquals("operator", config.get("operator").asText());
            assertEquals("/base/u/docs", config.get("pathPrefix").asText());
            String uri = config.get("uriPrefix").asText();
            assertEquals("/bkt/base/u/docs/a%20b.txt", uri);
            long expireAt = config.get("expireAt").asLong();
            assertTrue(expireAt >= before + 86400 && expireAt <= after + 86400);
            String passwordMd5 = HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest("pass word".getBytes(StandardCharsets.UTF_8)));
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(passwordMd5.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            String expected = Base64.getEncoder().encodeToString(mac.doFinal(("PUT&" + uri + "&" + expireAt).getBytes(StandardCharsets.UTF_8)));
            assertEquals(expected, config.get("token").asText());
        }

    }

    @Nested
    @DisplayName("下载")
    class Download {

        private Response response(int code, String body, String contentLength) {
            Response.Builder builder = new Response.Builder()
                    .request(new Request.Builder().url("https://upyun.example/file").build())
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("m")
                    .body(ResponseBody.create(body.getBytes(StandardCharsets.UTF_8), MediaType.get("application/octet-stream")));
            if (contentLength != null) {
                builder.header("Content-Length", contentLength);
            }
            return builder.build();
        }

        private MockHttpServletResponse bind(String range) {
            MockHttpServletRequest request = new MockHttpServletRequest();
            if (range != null) {
                request.addHeader("Range", range);
            }
            MockHttpServletResponse servletResponse = new MockHttpServletResponse();
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, servletResponse));
            originalBeanFactory = SpringUtilTestSupport.install(new ActiveContentSecurityService(),
                    new UnlimitedTransferRateLimiter());
            beanFactoryInstalled = true;
            return servletResponse;
        }

        @Test
        @DisplayName("未启用 Range 时输出完整内容")
        void downloadToStream_noRange_writesWhole() throws Exception {
            MockHttpServletResponse servletResponse = bind(null);
            when(restManager.readFile("/base/docs/a.txt")).thenReturn(response(200, "0123456789", "10"));

            assertNull(service.downloadToStream("/docs/a.txt"));

            assertEquals("0123456789", servletResponse.getContentAsString());
            assertEquals(200, servletResponse.getStatus());
        }

        @Test
        @DisplayName("启用 Range 时按 Content-Length 和请求区间截取")
        void downloadToStream_range_sendsSlice() throws Exception {
            ReflectionTestUtils.setField(param, "enableRange", true);
            MockHttpServletResponse servletResponse = bind("bytes=2-5");
            when(restManager.readFile("/base/docs/a.txt")).thenReturn(response(200, "0123456789", "10"));

            service.downloadToStream("/docs/a.txt");

            assertEquals("2345", servletResponse.getContentAsString());
            assertEquals(206, servletResponse.getStatus());
            assertEquals("bytes 2-5/10", servletResponse.getHeader("Content-Range"));
        }

        @Test
        @DisplayName("上游响应体为空时报错")
        void downloadToStream_nullBody_throws() throws Exception {
            Response noBody = new Response.Builder()
                    .request(new Request.Builder().url("https://upyun.example/file").build())
                    .protocol(Protocol.HTTP_1_1).code(200).message("OK").build();
            when(restManager.readFile(anyString())).thenReturn(noBody);

            assertThrows(SystemException.class, () -> service.downloadToStream("/docs/a.txt"));
        }

        @Test
        @DisplayName("内部文件流遇到部分内容响应时报错并携带状态码")
        void consumeDownloadStream_partial_throws() throws Exception {
            when(restManager.readFile("/base/docs/a.txt")).thenReturn(response(206, "01", null));

            SystemException e = assertThrows(SystemException.class,
                    () -> service.consumeDownloadStream("/docs/a.txt", in -> in.readAllBytes()));

            assertTrue(e.getMessage().contains("206"));
        }

    }

    @Nested
    @DisplayName("下载地址与能力")
    class UrlsAndCapabilities {

        @Test
        @DisplayName("配置防盗链 token 时地址带有按规则计算的 _upt 参数")
        void originDownloadUrl_withToken_appendsUpt() throws Exception {
            ReflectionTestUtils.setField(param, "token", "secret");
            ReflectionTestUtils.setField(param, "proxyTokenTime", 600);
            long before = System.currentTimeMillis() / 1000 + 600;

            String url = service.getOriginDownloadUrl("/docs/a b.txt");

            long after = System.currentTimeMillis() / 1000 + 600;
            String prefix = "http://bkt.test.upcdn.net/base/docs/a%20b.txt?_upt=";
            assertTrue(url.startsWith(prefix));
            String upt = url.substring(prefix.length());
            assertEquals(18, upt.length());
            long etime = Long.parseLong(upt.substring(8));
            assertTrue(etime >= before && etime <= after);
            String md5 = HexFormat.of().formatHex(MessageDigest.getInstance("MD5")
                    .digest(("secret&" + etime + "&/base/docs/a b.txt").getBytes(StandardCharsets.UTF_8)));
            assertEquals(md5.substring(12, 20), upt.substring(0, 8));
        }

        @Test
        @DisplayName("配置防盗链 token 但未配置签名有效期时按 1800 秒计算")
        void originDownloadUrl_tokenWithoutValidTime_defaultsTo1800Seconds() {
            ReflectionTestUtils.setField(param, "token", "secret");
            long before = System.currentTimeMillis() / 1000 + 1800;

            String url = service.getOriginDownloadUrl("/docs/a.txt");

            long after = System.currentTimeMillis() / 1000 + 1800;
            String upt = url.substring(url.indexOf("?_upt=") + 6);
            long etime = Long.parseLong(upt.substring(8));
            assertTrue(etime >= before && etime <= after);
        }

        @Test
        @DisplayName("未配置 token 时地址不带签名参数")
        void originDownloadUrl_withoutToken_plain() {
            assertEquals("http://bkt.test.upcdn.net/base/docs/a.txt", service.getOriginDownloadUrl("/docs/a.txt"));
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("非代理下载地址是否永久取决于是否配置防盗链 token")
        void isDownloadUrlPermanent_dependsOnToken(boolean hasToken) {
            if (hasToken) {
                ReflectionTestUtils.setField(param, "token", "secret");
            }

            assertEquals(!hasToken, service.isDownloadUrlPermanent());
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("元数据随代理上传开关切换上传方式且限制文件夹操作")
        void metadata_flags(boolean proxyUpload) {
            ReflectionTestUtils.setField(param, "enableProxyUpload", proxyUpload);

            StorageSourceMetadata metadata = service.getStorageSourceMetadata();

            assertEquals(proxyUpload ? StorageSourceMetadata.UploadType.PROXY : StorageSourceMetadata.UploadType.UPYUN,
                    metadata.getUploadType());
            assertFalse(metadata.isSupportRenameFolder());
            assertFalse(metadata.isSupportMoveFolder());
            assertFalse(metadata.isSupportCopyFolder());
            assertFalse(metadata.isSupportDeleteNotEmptyFolder());
            assertTrue(metadata.isNeedCreateFolderBeforeUpload());
        }

    }

}