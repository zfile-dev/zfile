package im.zhaojun.zfile.module.storage.service.impl;

import cn.hutool.extra.ftp.Ftp;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.model.param.FtpParam;
import org.apache.commons.net.ftp.FTPClient;
import org.apache.commons.pool2.impl.GenericObjectPool;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("FTP 写操作测试")
class FtpServiceImplWriteOperationTest {

    @Mock
    private Ftp ftp;

    @Mock
    private FTPClient ftpClient;

    @Mock
    private GenericObjectPool<Ftp> ftpClientPool;

    private FtpServiceImpl service;

    private StorageContextFlag.Scope storageRootScope;

    @BeforeEach
    void setUp() throws Exception {
        service = new FtpServiceImpl();
        FtpParam param = new FtpParam();
        ReflectionTestUtils.setField(param, "basePath", "/base");
        ReflectionTestUtils.setField(param, "encoding", "GBK");
        ReflectionTestUtils.setField(param, "ftpMode", FtpServiceImpl.FTP_MODE_PASSIVE);
        ReflectionTestUtils.setField(service, "param", param);
        ReflectionTestUtils.setField(service, "ftpClientPool", ftpClientPool);
        when(ftpClientPool.borrowObject()).thenReturn(ftp);
        storageRootScope = StorageContextFlag.ROOT_IO.enter();
    }

    @AfterEach
    void tearDown() {
        storageRootScope.close();
    }

    @Nested
    @DisplayName("创建文件夹")
    class NewFolder {

        @Test
        @DisplayName("服务端拒绝时返回失败并读取 FTP 响应")
        void newFolder_serverRejected_returnsFalseAndReadsReply() {
            when(ftp.mkdir("/base/docs")).thenReturn(false);
            when(ftp.getClient()).thenReturn(ftpClient);
            when(ftpClient.getReplyCode()).thenReturn(550);
            when(ftpClient.getReplyString()).thenReturn("550 Permission denied\r\n");

            assertFalse(service.newFolder("/", "docs"));

            verify(ftpClient).getReplyCode();
            verify(ftpClient).getReplyString();
            verify(ftpClientPool).returnObject(ftp);
        }

    }

    @Nested
    @DisplayName("删除文件和文件夹")
    class DeleteFileOrFolder {

        @Test
        @DisplayName("删除文件被拒绝时返回失败并读取 FTP 响应")
        void deleteFile_serverRejected_returnsFalseAndReadsReply() {
            when(ftp.delFile("/base/docs/report.txt")).thenReturn(false);
            when(ftp.getClient()).thenReturn(ftpClient);
            when(ftpClient.getReplyCode()).thenReturn(550);
            when(ftpClient.getReplyString()).thenReturn("550 Permission denied\r\n");

            assertFalse(service.deleteFile("/docs", "report.txt"));

            verify(ftpClient).getReplyCode();
            verify(ftpClient).getReplyString();
            verify(ftpClientPool).returnObject(ftp);
        }

        @Test
        @DisplayName("删除文件夹被拒绝时返回失败并读取 FTP 响应")
        void deleteFolder_serverRejected_returnsFalseAndReadsReply() {
            when(ftp.delDir("/base/docs")).thenReturn(false);
            when(ftp.getClient()).thenReturn(ftpClient);
            when(ftpClient.getReplyCode()).thenReturn(550);
            when(ftpClient.getReplyString()).thenReturn("550 Permission denied\r\n");

            assertFalse(service.deleteFolder("/", "docs"));

            verify(ftpClient).getReplyCode();
            verify(ftpClient).getReplyString();
            verify(ftpClientPool).returnObject(ftp);
        }

    }

    @Nested
    @DisplayName("上传文件")
    class UploadFile {

        @Test
        @DisplayName("FTP 上传成功时归还连接，输入流保持打开")
        void uploadFile_success_returnsClientAndLeavesInputStreamOpen() {
            CloseTrackingInputStream inputStream = new CloseTrackingInputStream("content".getBytes(StandardCharsets.UTF_8));
            when(ftp.upload(anyString(), anyString(), any(InputStream.class))).thenReturn(true);

            service.uploadFile("/docs/report.txt", inputStream, 7L);

            verify(ftp).upload("/base/docs", "report.txt", inputStream);
            assertFalse(inputStream.closed);
            verify(ftpClientPool).returnObject(ftp);
        }

        @Test
        @DisplayName("服务端拒绝时抛出上传失败")
        void uploadFile_serverRejected_throwsUploadError() {
            InputStream inputStream = new ByteArrayInputStream("content".getBytes(StandardCharsets.UTF_8));
            when(ftp.upload(anyString(), anyString(), any(InputStream.class))).thenReturn(false);
            when(ftp.getClient()).thenReturn(ftpClient);
            when(ftpClient.getReplyCode()).thenReturn(550);
            when(ftpClient.getReplyString()).thenReturn("550 Permission denied\r\n");

            BizException exception = assertThrows(BizException.class,
                    () -> service.uploadFile("/docs/report.txt", inputStream, 7L));

            assertEquals(ErrorCode.BIZ_UPLOAD_FILE_ERROR.getCode(), exception.getCode());
            assertEquals("FTP 上传文件失败，服务端响应码: 550", exception.getMessage());
            verify(ftpClient).getReplyString();
            verify(ftpClientPool).returnObject(ftp);
        }

    }

    @Nested
    @DisplayName("移动文件")
    class MoveFile {

        @Test
        @DisplayName("服务端拒绝时返回失败并读取 FTP 响应")
        void moveFile_serverRejected_returnsFalseAndReadsReply() throws IOException {
            when(ftp.getClient()).thenReturn(ftpClient);
            when(ftpClient.rename("/base/source/report.txt", "/base/target/report.txt")).thenReturn(false);
            when(ftpClient.getReplyCode()).thenReturn(550);
            when(ftpClient.getReplyString()).thenReturn("550 Permission denied\r\n");

            assertFalse(service.moveFile("/source", "report.txt", "/target", "report.txt"));

            verify(ftpClient).getReplyCode();
            verify(ftpClient).getReplyString();
            verify(ftpClientPool).returnObject(ftp);
        }

    }

    private static class CloseTrackingInputStream extends ByteArrayInputStream {

        private boolean closed;

        CloseTrackingInputStream(byte[] content) {
            super(content);
        }

        @Override
        public void close() throws IOException {
            closed = true;
            super.close();
        }

    }

}