package im.zhaojun.zfile.module.storage.service.impl;

import cn.hutool.extra.ssh.Sftp;
import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.SftpATTRS;
import com.jcraft.jsch.SftpException;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.FilePathSecurityBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.core.net.rest.throttle.UnlimitedTransferRateLimiter;
import im.zhaojun.zfile.module.share.context.ShareAccessContext;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.SftpParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.ActiveContentSecurityService;
import org.apache.commons.pool2.impl.GenericObjectPool;
import im.zhaojun.zfile.testutil.SpringUtilTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("SFTP 存储服务")
class SftpServiceImplTest {

    @Mock
    private GenericObjectPool<Sftp> pool;

    @Mock
    private Sftp sftp;

    @Mock
    private ChannelSftp channel;

    private SftpParam param;

    private SftpServiceImpl service;

    private StorageContextFlag.Scope rootBrowseScope;

    @BeforeEach
    void setUp() {
        service = new SftpServiceImpl();
        ShareAccessContext.setShareAccess("fixture", "/users/alice", 1);
        param = new SftpParam();
        ReflectionTestUtils.setField(param, "basePath", "/base");
        ReflectionTestUtils.setField(service, "param", param);
        ReflectionTestUtils.setField(service, "sftpClientPool", pool);
    }

    @AfterEach
    void clearBrowseContext() {
        if (rootBrowseScope != null) {
            rootBrowseScope.close();
        }
        ShareAccessContext.clear();
    }

    private void borrowSucceeds() throws Exception {
        when(pool.borrowObject()).thenReturn(sftp);
    }

    private static ChannelSftp.LsEntry entry(String name, boolean dir, long size, int mtimeSeconds) {
        ChannelSftp.LsEntry entry = mock(ChannelSftp.LsEntry.class);
        SftpATTRS attrs = attrs(dir, size, mtimeSeconds);
        when(entry.getFilename()).thenReturn(name);
        when(entry.getAttrs()).thenReturn(attrs);
        return entry;
    }

    private static SftpATTRS attrs(boolean dir, long size, int mtimeSeconds) {
        SftpATTRS attrs = transferAttrs(dir, size);
        when(attrs.getMTime()).thenReturn(mtimeSeconds);
        return attrs;
    }

    private static SftpATTRS transferAttrs(boolean dir, long size) {
        SftpATTRS attrs = mock(SftpATTRS.class);
        when(attrs.isDir()).thenReturn(dir);
        if (!dir) {
            when(attrs.getSize()).thenReturn(size);
        }
        return attrs;
    }

    @Nested
    @DisplayName("连接池借用")
    class Borrow {

        @Test
        @DisplayName("连接池耗尽时抛出连接池已满业务异常")
        void getClientFromPool_exhausted_throwsPoolFull() throws Exception {
            when(pool.borrowObject()).thenThrow(new NoSuchElementException("Timeout waiting for idle object"));

            BizException e = assertThrows(BizException.class, () -> service.getClientFromPool());

            assertEquals(ErrorCode.BIZ_SFTP_CLIENT_POOL_FULL.getCode(), e.getCode());
        }

        @Test
        @DisplayName("创建连接失败时保留原始原因")
        void getClientFromPool_connectFails_wrapsCause() throws Exception {
            IllegalStateException cause = new IllegalStateException("auth failed");
            when(pool.borrowObject()).thenThrow(cause);

            SystemException e = assertThrows(SystemException.class, () -> service.getClientFromPool());

            assertSame(cause, e.getCause());
        }

        @Test
        @DisplayName("创建连接时的业务异常（如主机密钥不一致）原样抛出，保留错误码")
        void getClientFromPool_bizException_rethrown() throws Exception {
            BizException cause = new BizException(ErrorCode.BIZ_SFTP_HOST_KEY_CHANGED);
            when(pool.borrowObject()).thenThrow(cause);

            BizException e = assertThrows(BizException.class, () -> service.getClientFromPool());

            assertSame(cause, e);
        }

        @Test
        @DisplayName("借用失败时不归还连接")
        void fileList_borrowFails_noReturn() throws Exception {
            when(pool.borrowObject()).thenThrow(new NoSuchElementException());

            assertThrows(BizException.class, () -> service.fileList("/docs"));

            verify(pool).borrowObject();
            verifyNoInteractions(sftp);
        }

    }

    @Nested
    @DisplayName("列表与元数据")
    class Listing {

        @Test
        @DisplayName("按存储根、用户根和目录拼接远端路径并映射条目")
        void fileList_mapsEntries() throws Exception {
            borrowSucceeds();
            ReflectionTestUtils.setField(param, "domain", "https://cdn.example.com");
            ChannelSftp.LsEntry folder = entry("sub", true, 0, 100);
            ChannelSftp.LsEntry file = entry("a b.txt", false, 123, 1700000000);
            when(sftp.lsEntries("/base/users/alice/docs")).thenReturn(Arrays.asList(folder, file));

            List<FileItemResult> result = service.fileList("/docs");

            assertEquals(2, result.size());
            FileItemResult dirItem = result.get(0);
            assertEquals("sub", dirItem.getName());
            assertEquals(FileTypeEnum.FOLDER, dirItem.getType());
            assertNull(dirItem.getSize());
            assertNull(dirItem.getUrl());
            assertEquals("/docs", dirItem.getPath());
            assertEquals(100_000L, dirItem.getTime().getTime());
            FileItemResult fileItem = result.get(1);
            assertEquals(FileTypeEnum.FILE, fileItem.getType());
            assertEquals(123L, fileItem.getSize());
            assertEquals(1_700_000_000_000L, fileItem.getTime().getTime());
            assertEquals("https://cdn.example.com/users/alice/docs/a%20b.txt", fileItem.getUrl());
            verify(pool).returnObject(sftp);
        }

        @Test
        @DisplayName("列目录异常时仍归还连接")
        void fileList_listFails_returnsClient() throws Exception {
            borrowSucceeds();
            when(sftp.lsEntries("/base/users/alice/docs")).thenThrow(new IllegalStateException("boom"));

            assertThrows(IllegalStateException.class, () -> service.fileList("/docs"));

            verify(pool).returnObject(sftp);
        }

        @Test
        @DisplayName("文件项带用户根查询远端并以父目录作为路径")
        void getFileItem_withUserBase_usesParentAsPath() throws Exception {
            borrowSucceeds();
            rootBrowseScope = StorageContextFlag.ROOT_BROWSE.enter();
            when(sftp.getClient()).thenReturn(channel);
            SftpATTRS fileAttrs = attrs(false, 5, 10);
            when(channel.stat("/base/users/alice/docs/r.txt")).thenReturn(fileAttrs);

            FileItemResult item = service.getFileItem("/docs/r.txt");

            assertEquals("r.txt", item.getName());
            assertEquals("/docs", item.getPath());
            assertEquals(5L, item.getSize());
            verify(pool).returnObject(sftp);
        }

        @Test
        @DisplayName("目录返回其自身信息而不是其中的子项")
        void getFileItem_directory_returnsFolderItself() throws Exception {
            borrowSucceeds();
            rootBrowseScope = StorageContextFlag.ROOT_BROWSE.enter();
            when(sftp.getClient()).thenReturn(channel);
            SftpATTRS folderAttrs = attrs(true, 0, 10);
            when(channel.stat("/base/users/alice/docs")).thenReturn(folderAttrs);

            FileItemResult item = service.getFileItem("/docs");

            assertEquals("docs", item.getName());
            assertEquals("/", item.getPath());
            assertEquals(FileTypeEnum.FOLDER, item.getType());
            assertNull(item.getSize());
        }

        @Test
        @DisplayName("路径不存在时返回空，并按存储根查询")
        void getFileItem_missingWithoutUserBase_returnsNull() throws Exception {
            borrowSucceeds();
            when(sftp.getClient()).thenReturn(channel);
            when(channel.stat("/base/docs/r.txt")).thenThrow(new SftpException(ChannelSftp.SSH_FX_NO_SUCH_FILE, "No such file"));

            assertNull(service.getFileItemInStorageRoot("/docs/r.txt"));

            verify(pool).returnObject(sftp);
        }

        @Test
        @DisplayName("路径不存在以外的远端错误保留原因抛出并归还连接")
        void getFileItem_otherRemoteError_wrapsCause() throws Exception {
            borrowSucceeds();
            when(sftp.getClient()).thenReturn(channel);
            SftpException cause = new SftpException(ChannelSftp.SSH_FX_PERMISSION_DENIED, "Permission denied");
            when(channel.stat("/base/users/alice/x")).thenThrow(cause);

            SystemException e = assertThrows(SystemException.class, () -> service.getFileItem("/x"));

            assertSame(cause, e.getCause());
            verify(pool).returnObject(sftp);
        }

        @Test
        @DisplayName("元数据声明代理上传且不支持复制")
        void metadata_proxyUploadNoCopy() {
            StorageSourceMetadata metadata = service.getStorageSourceMetadata();

            assertEquals(StorageSourceMetadata.UploadType.PROXY, metadata.getUploadType());
            assertFalse(metadata.isSupportCopyFile());
            assertFalse(metadata.isSupportCopyFolder());
            assertEquals(StorageTypeEnum.SFTP, service.getStorageTypeEnum());
        }

    }

    @Nested
    @DisplayName("写操作")
    class Writes {

        @Test
        @DisplayName("创建文件夹使用拼接后的远端路径")
        void newFolder_createsRemotePath() throws Exception {
            borrowSucceeds();

            assertTrue(service.newFolder("/docs", "new"));

            verify(sftp).mkdir("/base/users/alice/docs/new");
            verify(pool).returnObject(sftp);
        }

        @Test
        @DisplayName("删除文件返回远端结果")
        void deleteFile_returnsRemoteResult() throws Exception {
            borrowSucceeds();
            when(sftp.delFile("/base/users/alice/docs/a.txt")).thenReturn(false);

            assertFalse(service.deleteFile("/docs", "a.txt"));

            verify(pool).returnObject(sftp);
        }

        @Test
        @DisplayName("删除文件夹返回远端结果")
        void deleteFolder_returnsRemoteResult() throws Exception {
            borrowSucceeds();
            when(sftp.delDir("/base/users/alice/docs/sub")).thenReturn(true);

            assertTrue(service.deleteFolder("/docs", "sub"));

            verify(pool).returnObject(sftp);
        }

        @Test
        @DisplayName("移动文件和文件夹都使用 rename")
        void move_renamesAcrossDirectories() throws Exception {
            borrowSucceeds();
            when(sftp.getClient()).thenReturn(channel);

            assertTrue(service.moveFile("/a", "x.txt", "/b", "y.txt"));
            assertTrue(service.moveFolder("/a", "d", "/b", "e"));

            verify(channel).rename("/base/users/alice/a/x.txt", "/base/users/alice/b/y.txt");
            verify(channel).rename("/base/users/alice/a/d", "/base/users/alice/b/e");
        }

        @Test
        @DisplayName("重命名保持目录不变")
        void rename_staysInSameDirectory() throws Exception {
            borrowSucceeds();
            when(sftp.getClient()).thenReturn(channel);

            assertTrue(service.renameFile("/a", "x.txt", "z.txt"));
            assertTrue(service.renameFolder("/a", "d", "e"));

            verify(channel).rename("/base/users/alice/a/x.txt", "/base/users/alice/a/z.txt");
            verify(channel).rename("/base/users/alice/a/d", "/base/users/alice/a/e");
        }

        @Test
        @DisplayName("远端 rename 失败时包装异常并归还连接")
        void rename_remoteFails_wrapsAndReturns() throws Exception {
            borrowSucceeds();
            when(sftp.getClient()).thenReturn(channel);
            SftpException cause = new SftpException(4, "failure");
            org.mockito.Mockito.doThrow(cause).when(channel).rename("/base/users/alice/a/x", "/base/users/alice/a/y");

            SystemException e = assertThrows(SystemException.class, () -> service.renameFile("/a", "x", "y"));

            assertSame(cause, e.getCause());
            verify(pool).returnObject(sftp);
        }

        @Test
        @DisplayName("远端 move 失败时包装异常并归还连接")
        void move_remoteFails_wrapsAndReturns() throws Exception {
            borrowSucceeds();
            when(sftp.getClient()).thenReturn(channel);
            SftpException cause = new SftpException(2, "no such file");
            org.mockito.Mockito.doThrow(cause).when(channel).rename("/base/users/alice/a/x", "/base/users/alice/b/x");

            SystemException e = assertThrows(SystemException.class, () -> service.moveFile("/a", "x", "/b", "x"));

            assertSame(cause, e.getCause());
            verify(pool).returnObject(sftp);
        }

        @Test
        @DisplayName("复制不受支持")
        void copy_unsupported() {
            BizException file = assertThrows(BizException.class, () -> service.copyFile("/a", "x", "/b", "x"));
            BizException folder = assertThrows(BizException.class, () -> service.copyFolder("/a", "x", "/b", "x"));

            assertEquals(ErrorCode.BIZ_UNSUPPORTED_OPERATION.getCode(), file.getCode());
            assertEquals(ErrorCode.BIZ_UNSUPPORTED_OPERATION.getCode(), folder.getCode());
        }

        @Test
        @DisplayName("上传按父目录和文件名交给 SFTP，输入流保持打开")
        void uploadFile_uploadsAndLeavesStreamOpen() throws Exception {
            borrowSucceeds();
            boolean[] closed = new boolean[1];
            InputStream in = new ByteArrayInputStream(new byte[]{1}) {

                @Override
                public void close() throws IOException {
                    closed[0] = true;
                    super.close();
                }

            };

            service.uploadFile("/docs/r.txt", in, 1L);

            verify(sftp).upload("/base/users/alice/docs", "r.txt", in);
            assertFalse(closed[0]);
            verify(pool).returnObject(sftp);
        }

        @Test
        @DisplayName("上传失败时仍归还连接")
        void uploadFile_fails_stillReturnsClient() throws Exception {
            borrowSucceeds();
            InputStream in = new ByteArrayInputStream(new byte[]{1});
            when(sftp.upload("/base/users/alice/docs", "r.txt", in)).thenThrow(new IllegalStateException("disk full"));

            assertThrows(IllegalStateException.class, () -> service.uploadFile("/docs/r.txt", in, 1L));

            verify(pool).returnObject(sftp);
        }

    }

    @Nested
    @DisplayName("路径校验")
    class PathSecurity {

        @ParameterizedTest
        @ValueSource(strings = {"/../secret", "/docs/../../secret", "\\..\\secret", "/%2e%2e/secret", "/.%2e%5csecret"})
        @DisplayName("越界路径在借用连接前被拒绝")
        void traversal_rejectedBeforeBorrow(String path) throws Exception {
            assertThrows(FilePathSecurityBizException.class, () -> service.fileList(path));
            assertThrows(FilePathSecurityBizException.class, () -> service.getFileItem(path));
            assertThrows(FilePathSecurityBizException.class, () -> service.newFolder(path, "n"));
            assertThrows(FilePathSecurityBizException.class, () -> service.deleteFile(path, "n"));
            assertThrows(FilePathSecurityBizException.class, () -> service.deleteFolder(path, "n"));
            assertThrows(FilePathSecurityBizException.class, () -> service.moveFile(path, "n", "/t", "n"));
            assertThrows(FilePathSecurityBizException.class, () -> service.moveFile("/s", "n", path, "n"));
            assertThrows(FilePathSecurityBizException.class, () -> service.renameFile(path, "n", "m"));
            assertThrows(FilePathSecurityBizException.class, () -> service.uploadFile(path, new ByteArrayInputStream(new byte[0]), 0L));
            verifyNoInteractions(pool);
        }

        @ParameterizedTest
        @ValueSource(strings = {"..", "a/b", "a\\b"})
        @DisplayName("非法名称在借用连接前被拒绝")
        void invalidName_rejectedBeforeBorrow(String name) {
            assertThrows(RuntimeException.class, () -> service.newFolder("/docs", name));
            assertThrows(RuntimeException.class, () -> service.deleteFile("/docs", name));
            assertThrows(RuntimeException.class, () -> service.renameFile("/docs", "ok", name));
            assertThrows(RuntimeException.class, () -> service.moveFile("/docs", "ok", "/docs", name));
            verifyNoInteractions(pool);
        }

    }

    @Nested
    @DisplayName("下载")
    class Download {

        private Object originalBeanFactory;

        private boolean beanFactoryInstalled;

        private void installDownloadPresentation() {
            originalBeanFactory = SpringUtilTestSupport.install(new ActiveContentSecurityService(),
                    new UnlimitedTransferRateLimiter());
            beanFactoryInstalled = true;
        }

        @AfterEach
        void tearDownSpring() {
            if (beanFactoryInstalled) {
                SpringUtilTestSupport.restore(originalBeanFactory);
            }
            RequestContextHolder.resetRequestAttributes();
        }

        private MockHttpServletResponse bindRequest(String range) {
            rootBrowseScope = StorageContextFlag.ROOT_BROWSE.enter();
            installDownloadPresentation();
            MockHttpServletRequest request = new MockHttpServletRequest();
            if (range != null) {
                request.addHeader("Range", range);
            }
            MockHttpServletResponse response = new MockHttpServletResponse();
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, response));
            return response;
        }

        @Test
        @DisplayName("远端不存在时抛出文件不存在")
        void downloadToStream_missing_throwsNotFound() throws Exception {
            borrowSucceeds();
            when(sftp.getClient()).thenReturn(channel);
            when(channel.stat("/base/docs/a.txt")).thenThrow(new SftpException(ChannelSftp.SSH_FX_NO_SUCH_FILE, "No such file"));

            assertThrows(NotFoundAccessException.class, () -> service.downloadToStream("/docs/a.txt"));
        }

        @Test
        @DisplayName("目标为目录时抛出文件不存在")
        void downloadToStream_directory_throwsNotFound() throws Exception {
            borrowSucceeds();
            when(sftp.getClient()).thenReturn(channel);
            SftpATTRS folderAttrs = transferAttrs(true, 0);
            when(channel.stat("/base/docs")).thenReturn(folderAttrs);

            assertThrows(NotFoundAccessException.class, () -> service.downloadToStream("/docs"));
        }

        @Test
        @DisplayName("无 Range 时输出完整文件")
        void downloadToStream_noRange_writesWholeFile() throws Exception {
            MockHttpServletResponse response = bindRequest(null);
            when(pool.borrowObject()).thenReturn(sftp, sftp);
            when(sftp.getClient()).thenReturn(channel);
            SftpATTRS remote = transferAttrs(false, 10);
            when(channel.stat("/base/docs/a.txt")).thenReturn(remote);
            when(channel.get(org.mockito.ArgumentMatchers.eq("/base/docs/a.txt"), isNull(), org.mockito.ArgumentMatchers.eq(0L)))
                    .thenReturn(new ByteArrayInputStream("0123456789".getBytes(StandardCharsets.UTF_8)));

            assertNull(service.downloadToStream("/docs/a.txt"));

            assertEquals("0123456789", response.getContentAsString());
            assertEquals(200, response.getStatus());
            verify(pool, org.mockito.Mockito.times(2)).returnObject(sftp);
        }

        @Test
        @DisplayName("Range 请求从偏移读取并按区间长度截断")
        void downloadToStream_range_skipsAndTruncates() throws Exception {
            MockHttpServletResponse response = bindRequest("bytes=2-5");
            when(pool.borrowObject()).thenReturn(sftp, sftp);
            when(sftp.getClient()).thenReturn(channel);
            SftpATTRS remote = transferAttrs(false, 10);
            when(channel.stat("/base/docs/a.txt")).thenReturn(remote);
            when(channel.get(org.mockito.ArgumentMatchers.eq("/base/docs/a.txt"), isNull(), org.mockito.ArgumentMatchers.eq(2L)))
                    .thenReturn(new ByteArrayInputStream("23456789".getBytes(StandardCharsets.UTF_8)));

            service.downloadToStream("/docs/a.txt");

            assertEquals("2345", response.getContentAsString());
            assertEquals(206, response.getStatus());
            assertEquals("bytes 2-5/10", response.getHeader("Content-Range"));
            assertEquals(4, response.getContentLength());
        }

        @Test
        @DisplayName("内部文件流只拼存储根且消费后归还连接")
        void consumeDownloadStream_readsFromStorageRoot() throws Exception {
            borrowSucceeds();
            when(sftp.getClient()).thenReturn(channel);
            when(channel.get("/base/users/alice/a.txt")).thenReturn(new ByteArrayInputStream("abc".getBytes(StandardCharsets.UTF_8)));
            AtomicReference<byte[]> consumed = new AtomicReference<>();

            service.consumeDownloadStream("/users/alice/a.txt", in -> consumed.set(in.readAllBytes()));

            assertArrayEquals("abc".getBytes(StandardCharsets.UTF_8), consumed.get());
            verify(pool).returnObject(sftp);
        }

        @Test
        @DisplayName("消费者抛出异常时仍归还连接")
        void consumeDownloadStream_consumerFails_returnsClient() throws Exception {
            borrowSucceeds();
            when(sftp.getClient()).thenReturn(channel);
            when(channel.get("/base/a.txt")).thenReturn(new ByteArrayInputStream(new byte[0]));

            assertThrows(IllegalStateException.class, () -> service.consumeDownloadStream("/a.txt", in -> {
                throw new IllegalStateException("x");
            }));

            verify(pool).returnObject(sftp);
        }

    }

    @Nested
    @DisplayName("按区间读取")
    class RangeRead {

        @Test
        @DisplayName("从起始位置打开文件流，只读取请求的长度，读完后关闭流并归还连接")
        void read_readsRequestedLengthFromPosition() throws Exception {
            borrowSucceeds();
            when(sftp.getClient()).thenReturn(channel);
            CloseTrackingStream stream = new CloseTrackingStream("ABCDEFGHIJ");
            when(channel.get("/base/docs/v.mp4", null, 1000L)).thenReturn(stream);
            byte[] buffer = new byte[8];

            int read;
            try (var reader = service.openRangeReader("/docs/v.mp4")) {
                read = reader.read(1000, buffer, 2, 4);
            }

            assertEquals(4, read);
            assertEquals("ABCD", new String(buffer, 2, 4, StandardCharsets.UTF_8));
            assertTrue(stream.closed);
            verify(pool).returnObject(sftp);
        }

        @Test
        @DisplayName("起始位置在文件末尾或之后时返回 -1")
        void read_atEnd_returnsEof() throws Exception {
            borrowSucceeds();
            when(sftp.getClient()).thenReturn(channel);
            when(channel.get("/base/docs/v.mp4", null, 50L)).thenReturn(new ByteArrayInputStream(new byte[0]));

            try (var reader = service.openRangeReader("/docs/v.mp4")) {
                assertEquals(-1, reader.read(50, new byte[8], 0, 8));
            }
        }

        @Test
        @DisplayName("SFTP 读取失败时抛出 IOException 并归还连接")
        void read_sftpFailure_throwsIoException() throws Exception {
            borrowSucceeds();
            when(sftp.getClient()).thenReturn(channel);
            when(channel.get("/base/docs/v.mp4", null, 0L)).thenThrow(new SftpException(2, "No such file"));

            try (var reader = service.openRangeReader("/docs/v.mp4")) {
                IOException e = assertThrows(IOException.class, () -> reader.read(0, new byte[8], 0, 8));
                assertTrue(e.getMessage().contains("No such file"), e.getMessage());
            }
            verify(pool).returnObject(sftp);
        }

        private static final class CloseTrackingStream extends ByteArrayInputStream {

            private boolean closed;

            CloseTrackingStream(String content) {
                super(content.getBytes(StandardCharsets.UTF_8));
            }

            @Override
            public void close() throws IOException {
                closed = true;
                super.close();
            }

        }

    }

    @Nested
    @DisplayName("下载地址与销毁")
    class UrlAndLifecycle {

        @Test
        @DisplayName("配置域名时下载地址为域名拼编码路径且永久有效")
        void downloadUrl_domain_isPermanentAndEncoded() {
            ReflectionTestUtils.setField(param, "domain", "https://cdn.example.com");

            assertEquals("https://cdn.example.com/docs/a%20b.txt", service.getDownloadUrl("/docs/a b.txt"));
            assertTrue(service.isDownloadUrlPermanent());
        }

        @Test
        @DisplayName("销毁时关闭连接池")
        void destroy_closesPool() {
            service.destroy();

            verify(pool).close();
        }

        @Test
        @DisplayName("未初始化连接池时销毁不报错")
        void destroy_withoutPool_noop() {
            ReflectionTestUtils.setField(service, "sftpClientPool", null);

            service.destroy();
        }

    }

}