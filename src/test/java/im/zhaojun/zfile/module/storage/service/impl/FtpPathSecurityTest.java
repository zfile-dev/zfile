package im.zhaojun.zfile.module.storage.service.impl;

import cn.hutool.extra.ftp.Ftp;
import im.zhaojun.zfile.core.exception.biz.FilePathSecurityBizException;
import im.zhaojun.zfile.module.share.context.ShareAccessContext;
import im.zhaojun.zfile.module.storage.model.param.FtpParam;
import org.apache.commons.net.ftp.FTPClient;
import org.apache.commons.pool2.impl.GenericObjectPool;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

@DisplayName("FTP 根目录边界")
class FtpPathSecurityTest {

    private final FtpServiceImpl service = new FtpServiceImpl();

    private final FtpParam param = new FtpParam();

    @SuppressWarnings("unchecked")
    private final GenericObjectPool<Ftp> pool = mock(GenericObjectPool.class);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(param, "basePath", "/visible/");
        ReflectionTestUtils.setField(service, "param", param);
        ReflectionTestUtils.setField(service, "ftpClientPool", pool);
        ShareAccessContext.setShareAccess("fixture", "/users/alice/", 1);
    }

    @AfterEach
    void tearDown() {
        ShareAccessContext.clear();
    }

    @Nested
    @DisplayName("下载与签名")
    class Downloads {

        @ParameterizedTest
        @ValueSource(strings = {"/../secret.txt", "/docs/../../secret.txt", "/docs/..", "\\..\\secret.txt",
                "/docs\\..\\../secret.txt", "/%2e%2e/secret.txt", "/%252e%252e/secret.txt", "/.%2e%5csecret.txt"})
        @DisplayName("越界路径在签名和借用 FTP 连接前被拒绝")
        void downloadToStream_traversal_rejectsBeforeFtp(String path) {
            assertThrows(FilePathSecurityBizException.class, () -> service.getDownloadUrl(path));
            assertThrows(FilePathSecurityBizException.class, () -> service.getProxyDownloadUrl(path));
            assertThrows(FilePathSecurityBizException.class, () -> service.downloadToStream(path));
            assertThrows(FilePathSecurityBizException.class, () -> service.consumeDownloadStream(path, stream -> stream.readAllBytes()));
            verifyNoInteractions(pool);
        }

        @Test
        @DisplayName("下载只拼接存储源根目录，不重复拼接用户目录")
        void downloadToStream_normalPath_usesStorageRoot() throws Exception {
            Ftp ftp = mock(Ftp.class);
            FTPClient client = mock(FTPClient.class);
            when(pool.borrowObject()).thenReturn(ftp);
            when(ftp.getClient()).thenReturn(client);
            when(client.retrieveFileStream("/visible/users/alice/allowed.txt")).thenThrow(new IOException("fixture"));

            assertThrows(IOException.class, () -> service.downloadToStream("/users/alice/allowed.txt"));

            verify(client).retrieveFileStream("/visible/users/alice/allowed.txt");
            verify(pool).returnObject(ftp);
        }

        @Test
        @DisplayName("配置无效根目录时不发出 FTP 命令")
        void downloadToStream_invalidBase_rejectsBeforeFtp() {
            ReflectionTestUtils.setField(param, "basePath", "/../../visible");
            assertThrows(FilePathSecurityBizException.class, () -> service.downloadToStream("/allowed.txt"));
            verifyNoInteractions(pool);
        }

    }

    @Nested
    @DisplayName("查询与写入")
    class Operations {

        @ParameterizedTest
        @ValueSource(strings = {"/../secret", "/nested/../../secret", "/%2e%2e/secret", "\\..\\secret"})
        @DisplayName("查询、上传、删除和移动均拒绝越界目录")
        void fileOperations_traversal_rejectsBeforeFtp(String path) {
            assertThrows(FilePathSecurityBizException.class, () -> service.fileList(path));
            assertThrows(FilePathSecurityBizException.class, () -> service.getFileItem(path));
            assertThrows(FilePathSecurityBizException.class, () -> service.uploadFile(path, InputStream.nullInputStream(), 0L));
            assertThrows(FilePathSecurityBizException.class, () -> service.getUploadUrl(path, "a.txt", 0L));
            assertThrows(FilePathSecurityBizException.class, () -> service.newFolder(path, "folder"));
            assertThrows(FilePathSecurityBizException.class, () -> service.deleteFile(path, "a.txt"));
            assertThrows(FilePathSecurityBizException.class, () -> service.deleteFolder(path, "folder"));
            assertThrows(FilePathSecurityBizException.class, () -> service.moveFile(path, "a.txt", "/", "b.txt"));
            assertThrows(FilePathSecurityBizException.class, () -> service.moveFile("/", "a.txt", path, "b.txt"));
            verifyNoInteractions(pool);
        }

        @ParameterizedTest
        @ValueSource(strings = {".", "..", "%2e%2e", "../secret", "..\\secret"})
        @DisplayName("删除和重命名不能将名称解释为目录跳转")
        void fileOperations_traversalName_rejectsBeforeFtp(String name) {
            assertThrows(FilePathSecurityBizException.class, () -> service.newFolder("/", name));
            assertThrows(FilePathSecurityBizException.class, () -> service.deleteFile("/", name));
            assertThrows(FilePathSecurityBizException.class, () -> service.deleteFolder("/", name));
            assertThrows(FilePathSecurityBizException.class, () -> service.renameFile("/", "a.txt", name));
            assertThrows(FilePathSecurityBizException.class, () -> service.moveFolder("/", name, "/", "folder"));
            verifyNoInteractions(pool);
        }

        @Test
        @DisplayName("正常移动同时限制在存储源根和用户根下")
        void moveFile_normalPath_keepsUserRoot() throws Exception {
            Ftp ftp = mock(Ftp.class);
            FTPClient client = mock(FTPClient.class);
            when(pool.borrowObject()).thenReturn(ftp);
            when(ftp.getClient()).thenReturn(client);
            when(client.rename("/visible/users/alice/docs/a.txt", "/visible/users/alice/archive/b.txt")).thenReturn(true);

            assertTrue(service.moveFile("/docs", "a.txt", "/archive", "b.txt"));

            verify(client).rename("/visible/users/alice/docs/a.txt", "/visible/users/alice/archive/b.txt");
        }

    }

}