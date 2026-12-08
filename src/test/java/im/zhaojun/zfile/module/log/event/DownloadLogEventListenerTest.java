package im.zhaojun.zfile.module.log.event;

import im.zhaojun.zfile.module.log.model.entity.DownloadLog;
import im.zhaojun.zfile.module.log.service.DownloadLogService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.mockito.Mockito.verify;

/**
 * {@link DownloadLogEventListener} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DownloadLogEventListener 单元测试")
class DownloadLogEventListenerTest {

    @Mock
    private DownloadLogService downloadLogService;

    @InjectMocks
    private DownloadLogEventListener downloadLogEventListener;

    @Nested
    @DisplayName("handleDownloadLogEvent")
    class HandleDownloadLogEventTest {

        @Test
        @DisplayName("下载日志事件应写入下载日志")
        void handleDownloadLogEvent_shouldSaveDownloadLog() {
            DownloadLog downloadLog = new DownloadLog();

            downloadLogEventListener.handleDownloadLogEvent(new DownloadLogEvent(downloadLog));

            verify(downloadLogService).batchSaveAsync(List.of(downloadLog));
        }

    }

}