package im.zhaojun.zfile.module.storage.service.impl;

import cn.hutool.extra.ftp.Ftp;
import im.zhaojun.zfile.module.storage.model.param.FtpParam;
import org.apache.commons.net.ftp.FTPClient;
import org.apache.commons.pool2.impl.GenericObjectPool;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("FTP 内部文件流下载测试")
class FtpServiceImplInternalDownloadTest {

    @Mock
    private Ftp ftp;

    @Mock
    private FTPClient ftpClient;

    @Mock
    private GenericObjectPool<Ftp> ftpClientPool;

    private FtpServiceImpl service;

    @BeforeEach
    void setUp() throws Exception {
        service = new FtpServiceImpl();
        FtpParam param = new FtpParam();
        ReflectionTestUtils.setField(param, "basePath", "/base");
        ReflectionTestUtils.setField(service, "param", param);
        ReflectionTestUtils.setField(service, "ftpClientPool", ftpClientPool);
        when(ftpClientPool.borrowObject()).thenReturn(ftp);
        when(ftp.getClient()).thenReturn(ftpClient);
    }

    @Test
    @DisplayName("消费完整内容并在确认 FTP 命令前关闭数据流")
    void consumeDownloadStream_success_closesStreamBeforeCompletingCommand() throws Exception {
        byte[] content = "ftp-history-content".getBytes(StandardCharsets.UTF_8);
        CloseTrackingInputStream inputStream = new CloseTrackingInputStream(content);
        when(ftpClient.retrieveFileStream(anyString())).thenReturn(inputStream);
        when(ftpClient.completePendingCommand()).thenAnswer(invocation -> {
            assertTrue(inputStream.closed);
            return true;
        });

        byte[][] consumed = new byte[1][];
        service.consumeDownloadStream("/docs/report.docx",
                stream -> consumed[0] = stream.readAllBytes());

        assertArrayEquals(content, consumed[0]);
        var ordered = inOrder(ftpClient, ftpClientPool);
        ordered.verify(ftpClient).completePendingCommand();
        ordered.verify(ftpClientPool).returnObject(ftp);
        verify(ftpClient).retrieveFileStream("/base/docs/report.docx");
    }

    @Test
    @DisplayName("FTP 命令未完成时报错并销毁连接")
    void consumeDownloadStream_pendingCommandFailed_throwsAndInvalidatesClient() throws Exception {
        when(ftpClient.retrieveFileStream(anyString()))
                .thenReturn(new ByteArrayInputStream("partial".getBytes(StandardCharsets.UTF_8)));
        when(ftpClient.completePendingCommand()).thenReturn(false);

        assertThrows(IOException.class, () -> service.consumeDownloadStream(
                "/docs/report.docx", stream -> stream.readAllBytes()));

        verify(ftpClientPool).invalidateObject(ftp);
        verify(ftpClientPool, never()).returnObject(ftp);
    }

    @Test
    @DisplayName("销毁连接失败时仍抛出下载命令未结束的异常")
    void consumeDownloadStream_invalidateFails_keepsCommandFailure() throws Exception {
        when(ftpClient.retrieveFileStream(anyString()))
                .thenReturn(new ByteArrayInputStream("partial".getBytes(StandardCharsets.UTF_8)));
        when(ftpClient.completePendingCommand()).thenReturn(false);
        doThrow(new IOException("connection reset")).when(ftpClientPool).invalidateObject(ftp);

        IOException exception = assertThrows(IOException.class, () -> service.consumeDownloadStream(
                "/docs/report.docx", stream -> stream.readAllBytes()));

        assertEquals("FTP 内部下载命令未正常结束: /base/docs/report.docx", exception.getMessage());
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