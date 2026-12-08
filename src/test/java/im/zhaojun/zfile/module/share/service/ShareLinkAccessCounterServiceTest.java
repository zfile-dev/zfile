package im.zhaojun.zfile.module.share.service;

import im.zhaojun.zfile.module.share.mapper.ShareLinkMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link ShareLinkAccessCounterService} 单元测试。
 * <p>
 * 验证访问 / 下载次数缓冲：累计到阈值才批量写库、空 key 直接忽略。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ShareLinkAccessCounterService 单元测试")
class ShareLinkAccessCounterServiceTest {

    @Mock
    private ShareLinkMapper shareLinkMapper;

    @InjectMocks
    private ShareLinkAccessCounterService shareLinkAccessCounterService;

    @Test
    @DisplayName("访问次数累计到阈值时才写入数据库")
    void incrementAccessCount_reachThreshold_shouldFlushDelta() {
        for (int i = 0; i < 9; i++) {
            shareLinkAccessCounterService.incrementAccessCount("share1");
        }
        verify(shareLinkMapper, never()).incrementAccessCount(anyString(), anyInt());

        shareLinkAccessCounterService.incrementAccessCount("share1");

        verify(shareLinkMapper).incrementAccessCount("share1", 10);
    }

    @Test
    @DisplayName("下载次数累计到阈值时才写入数据库")
    void incrementDownloadCount_reachThreshold_shouldFlushDelta() {
        for (int i = 0; i < 10; i++) {
            shareLinkAccessCounterService.incrementDownloadCount("share1");
        }

        verify(shareLinkMapper).incrementDownloadCount("share1", 10);
    }

    @Test
    @DisplayName("刷新期间新增的访问次数不应丢失")
    void incrementAccessCount_duringFlush_shouldKeepNewDelta() throws Exception {
        CountDownLatch flushStarted = new CountDownLatch(1);
        CountDownLatch allowFlushComplete = new CountDownLatch(1);
        doAnswer(invocation -> {
            flushStarted.countDown();
            assertTrue(allowFlushComplete.await(3, TimeUnit.SECONDS));
            return null;
        }).doAnswer(invocation -> null)
                .when(shareLinkMapper).incrementAccessCount("share1", 10);

        Thread thresholdThread = new Thread(() -> {
            for (int i = 0; i < 10; i++) {
                shareLinkAccessCounterService.incrementAccessCount("share1");
            }
        });
        thresholdThread.start();
        assertTrue(flushStarted.await(3, TimeUnit.SECONDS));

        for (int i = 0; i < 10; i++) {
            shareLinkAccessCounterService.incrementAccessCount("share1");
        }
        allowFlushComplete.countDown();
        thresholdThread.join(3000);

        verify(shareLinkMapper, times(2)).incrementAccessCount("share1", 10);
    }

}