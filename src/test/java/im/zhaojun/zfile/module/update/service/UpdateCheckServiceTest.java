package im.zhaojun.zfile.module.update.service;

import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.monitor.model.result.BuildInfoResult;
import im.zhaojun.zfile.module.monitor.service.BuildInfoProvider;
import im.zhaojun.zfile.module.update.client.UpdateMetadataClient;
import im.zhaojun.zfile.module.update.config.UpdateCheckProperties;
import im.zhaojun.zfile.module.update.model.UpdateCheckResult;
import im.zhaojun.zfile.module.update.model.UpdateMetadata;
import im.zhaojun.zfile.module.update.model.UpdateSection;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link UpdateCheckService} 单元测试.
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("更新检测服务")
class UpdateCheckServiceTest {

    @Mock
    private UpdateMetadataClient updateMetadataClient;

    @Mock
    private UpdateCheckProperties updateCheckProperties;

    @Mock
    private BuildInfoProvider buildInfoProvider;

    private MutableClock clock;

    private UpdateCheckService updateCheckService;

    private URI metadataUri;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        updateCheckService = new UpdateCheckService(updateMetadataClient, updateCheckProperties, buildInfoProvider, clock);
        metadataUri = URI.create("https://docs.zfile.vip/update/latest.json");
        when(updateCheckProperties.getMetadataUri()).thenReturn(metadataUri);
    }

    @Test
    @DisplayName("文档站版本更高时返回新版本及更新内容")
    void checkUpdate_latestVersionIsNewer_returnsUpdateContent() {
        UpdateMetadata metadata = metadata("5.0.1");
        when(updateMetadataClient.fetch(metadataUri)).thenReturn(metadata);
        when(buildInfoProvider.get()).thenReturn(buildInfo("5.0.0"));

        UpdateCheckResult result = updateCheckService.checkUpdate();

        assertTrue(result.isUpdateAvailable());
        assertTrue(result.isVersionComparable());
        assertEquals("5.0.0", result.getCurrentVersion());
        assertEquals("5.0.1", result.getLatestVersion());
        assertEquals(List.of("支持检测更新"), result.getSections().getFirst().getItems());
    }

    @Test
    @DisplayName("当前版本更高时不提示更新")
    void checkUpdate_currentVersionIsNewer_returnsNoUpdate() {
        when(updateMetadataClient.fetch(metadataUri)).thenReturn(metadata("5.0.0"));
        when(buildInfoProvider.get()).thenReturn(buildInfo("5.0.1"));

        UpdateCheckResult result = updateCheckService.checkUpdate();

        assertFalse(result.isUpdateAvailable());
        assertTrue(result.isVersionComparable());
        assertTrue(result.isCurrentVersionAhead());
    }

    @Test
    @DisplayName("缓存未满 30 分钟时复用，到期后重新获取")
    void checkUpdate_cacheExpiresAfter30Minutes() {
        when(updateMetadataClient.fetch(metadataUri)).thenReturn(metadata("5.0.1"), metadata("5.0.2"));
        when(buildInfoProvider.get()).thenReturn(buildInfo("5.0.0"));

        Instant initialTime = Instant.parse("2026-01-01T00:00:00Z");
        Instant beforeExpiry = initialTime.plus(Duration.ofMinutes(30)).minusMillis(1);
        Instant expiry = initialTime.plus(Duration.ofMinutes(30));

        clock.setInstant(initialTime);
        assertEquals("5.0.1", updateCheckService.checkUpdate().getLatestVersion());

        clock.setInstant(beforeExpiry);
        assertEquals("5.0.1", updateCheckService.checkUpdate().getLatestVersion());
        verify(updateMetadataClient).fetch(metadataUri);

        clock.setInstant(expiry);
        assertEquals("5.0.2", updateCheckService.checkUpdate().getLatestVersion());
        verify(updateMetadataClient, times(2)).fetch(metadataUri);
    }

    @Test
    @DisplayName("首次读取元数据失败时返回可诊断业务异常")
    void checkUpdate_firstFetchFails_throwsBizException() {
        IllegalStateException cause = new IllegalStateException("连接超时");
        when(updateMetadataClient.fetch(metadataUri)).thenThrow(cause);

        BizException exception = assertThrows(BizException.class, updateCheckService::checkUpdate);

        assertEquals("43000", exception.getCode());
        assertEquals("检测更新失败: 连接超时", exception.getMessage());
        assertSame(cause, exception.getCause());
    }

    @Test
    @DisplayName("缓存到期后刷新失败不能返回过期版本")
    void checkUpdate_expiredCacheRefreshFails_throwsBizException() {
        when(updateMetadataClient.fetch(metadataUri))
                .thenReturn(metadata("5.0.1"))
                .thenThrow(new IllegalStateException("连接超时"));
        when(buildInfoProvider.get()).thenReturn(buildInfo("5.0.0"));

        assertEquals("5.0.1", updateCheckService.checkUpdate().getLatestVersion());
        clock.setInstant(clock.instant().plus(Duration.ofMinutes(30)));

        BizException exception = assertThrows(BizException.class, updateCheckService::checkUpdate);

        assertEquals("检测更新失败: 连接超时", exception.getMessage());
        verify(updateMetadataClient, times(2)).fetch(metadataUri);
    }

    @Test
    @DisplayName("元数据协议版本不支持时拒绝使用")
    void checkUpdate_schemaVersionUnsupported_throwsBizException() {
        UpdateMetadata metadata = metadata("5.0.1");
        metadata.setSchemaVersion(2);
        when(updateMetadataClient.fetch(metadataUri)).thenReturn(metadata);

        BizException exception = assertThrows(BizException.class, updateCheckService::checkUpdate);

        assertTrue(exception.getMessage().contains("不支持的元数据协议版本"));
    }

    private UpdateMetadata metadata(String version) {
        UpdateSection section = new UpdateSection();
        section.setTitle("新功能");
        section.setItems(List.of("支持检测更新"));

        UpdateMetadata metadata = new UpdateMetadata();
        metadata.setSchemaVersion(1);
        metadata.setLatestVersion(version);
        metadata.setReleaseDate("2026-07-13");
        metadata.setTitle("ZFile " + version);
        metadata.setSummary("版本更新摘要");
        metadata.setChangelogUrl("https://docs.zfile.vip/changelog/");
        metadata.setDownloadUrl("https://docs.zfile.vip/install/guide#edition=pro");
        metadata.setSections(List.of(section));
        return metadata;
    }

    private BuildInfoResult buildInfo(String version) {
        BuildInfoResult result = new BuildInfoResult();
        result.setVersion(version);
        return result;
    }

    private static class MutableClock extends Clock {

        private Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        private void setInstant(Instant instant) {
            this.instant = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }

    }

}