package im.zhaojun.zfile.module.log.service;

import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.link.event.DeleteExpireLinkEvent;
import im.zhaojun.zfile.module.log.mapper.DownloadLogMapper;
import im.zhaojun.zfile.module.log.model.dto.DownloadStorageOptionDTO;
import im.zhaojun.zfile.module.log.model.entity.DownloadLog;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.model.result.DownloadLogResult;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link DownloadLogService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DownloadLogService 单元测试")
class DownloadLogServiceTest {

    @Mock
    private DownloadLogMapper downloadLogMapper;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private StorageSourceService storageSourceService;

    @Mock
    private SystemConfigService systemConfigService;

    @InjectMocks
    private DownloadLogService downloadLogService;

    @Nested
    @DisplayName("存储源名称与访问地址")
    class DisplayTest {

        @Test
        @DisplayName("存储源选项名称依次取快照、现存存储源、已删除占位，有快照时不查询存储源")
        void getStorageOptions_resolvesNamesBySnapshotThenCurrentSource() {
            DownloadStorageOptionDTO named = option("a", "快照");
            DownloadStorageOptionDTO blank = option("b", "  ");
            DownloadStorageOptionDTO missing = option("c", null);
            when(downloadLogMapper.getStorageOptions()).thenReturn(List.of(named, blank, missing));
            StorageSource live = new StorageSource();
            live.setName("现存B");
            when(storageSourceService.findByStorageKey("b")).thenReturn(live);
            when(storageSourceService.findByStorageKey("c")).thenReturn(null);

            List<DownloadStorageOptionDTO> result = downloadLogService.getStorageOptions();

            assertEquals("快照", result.get(0).getStorageName());
            assertEquals("现存B", result.get(1).getStorageName());
            assertEquals("已删除存储源(c)", result.get(2).getStorageName());
            verify(storageSourceService, never()).findByStorageKey("a");
        }

        @Test
        @DisplayName("有短链 key 时填短链地址，否则按存储源与路径填直链地址")
        void fillLinks_shortKeyOrPath() {
            SystemConfigDTO config = new SystemConfigDTO();
            config.setDirectLinkPrefix("directlink");
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.example.com/");
            when(systemConfigService.getSystemConfig()).thenReturn(config);
            DownloadLogResult shortOne = new DownloadLogResult();
            shortOne.setShortKey("abc123");
            DownloadLogResult blankKey = new DownloadLogResult();
            blankKey.setShortKey("");
            blankKey.setStorageKey("live");
            blankKey.setPath("/b/c.txt");

            downloadLogService.fillLinks(List.of(shortOne, blankKey));

            assertEquals("https://zfile.example.com/s/abc123", shortOne.getShortLink());
            assertNull(shortOne.getPathLink());
            assertEquals("https://zfile.example.com/directlink/live/b/c.txt", blankKey.getPathLink());
            assertNull(blankKey.getShortLink());
        }

        private DownloadStorageOptionDTO option(String key, String name) {
            DownloadStorageOptionDTO option = new DownloadStorageOptionDTO();
            option.setStorageKey(key);
            option.setStorageName(name);
            return option;
        }

    }

    @Nested
    @DisplayName("batchSaveAsync")
    class BatchSaveAsyncTest {

        @Test
        @DisplayName("空日志列表不应写入 Mapper")
        void batchSaveAsync_emptyList_shouldSkipInsert() {
            downloadLogService.batchSaveAsync(List.of());

            verify(downloadLogMapper, never()).insert((DownloadLog) any());
        }

        @Test
        @DisplayName("批量日志应逐条写入 Mapper")
        void batchSaveAsync_logs_shouldInsertAll() {
            DownloadLog first = new DownloadLog();
            first.setPath("/first.txt");
            DownloadLog second = new DownloadLog();
            second.setPath("/second.txt");

            downloadLogService.batchSaveAsync(List.of(first, second));

            verify(downloadLogMapper).insert(first);
            verify(downloadLogMapper).insert(second);
        }

        @Test
        @DisplayName("单条写入失败不向外抛出，其余记录继续写入")
        void batchSaveAsync_oneInsertFails_continuesWithRest() {
            DownloadLog failing = new DownloadLog();
            failing.setPath("/failing.txt");
            DownloadLog next = new DownloadLog();
            next.setPath("/next.txt");
            when(downloadLogMapper.insert(failing)).thenThrow(new RuntimeException("db error"));

            assertDoesNotThrow(() -> downloadLogService.batchSaveAsync(List.of(failing, next)));

            verify(downloadLogMapper).insert(next);
        }

        @Test
        @DisplayName("存储源存在且无快照名时补全存储源名称快照")
        void batchSaveAsync_fillsStorageNameSnapshot_whenStorageExists() {
            DownloadLog downloadLog = new DownloadLog();
            downloadLog.setStorageKey("local");
            StorageSource storageSource = new StorageSource();
            storageSource.setName("我的本地存储");
            when(storageSourceService.findByStorageKey("local")).thenReturn(storageSource);

            downloadLogService.batchSaveAsync(List.of(downloadLog));

            assertEquals("我的本地存储", downloadLog.getStorageName());
            verify(downloadLogMapper).insert(downloadLog);
        }

        @Test
        @DisplayName("已有快照名时不覆盖也不查询存储源")
        void batchSaveAsync_keepsExistingSnapshot() {
            DownloadLog downloadLog = new DownloadLog();
            downloadLog.setStorageKey("local");
            downloadLog.setStorageName("下载时点名");

            downloadLogService.batchSaveAsync(List.of(downloadLog));

            assertEquals("下载时点名", downloadLog.getStorageName());
            verify(storageSourceService, never()).findByStorageKey(any());
        }

    }

    @Nested
    @DisplayName("删除")
    class DeleteTest {

        @Test
        @DisplayName("批量删除的审计日志记录实际删除数量")
        void removeBatchByIds_auditsActualDeletedCount() {
            List<Integer> ids = List.of(1, 2);
            when(downloadLogMapper.deleteByIds(ids)).thenReturn(1);

            downloadLogService.removeBatchByIds(ids);

            verify(auditLogService).success(AuditLogActionEnum.DOWNLOAD_LOG_BATCH_DELETE, "DOWNLOAD_LOG", null,
                    null, "批量删除下载日志，共 1 条");
        }

    }

    @Nested
    @DisplayName("event")
    class EventTest {

        @Test
        @DisplayName("删除过期短链事件应清理过期短链日志")
        void deleteExpireShortLinkLog_event_shouldDeleteExpireLog() {
            downloadLogService.deleteExpireShortLinkLog(new DeleteExpireLinkEvent());

            verify(downloadLogMapper).deleteExpireShortLinkLog();
        }

    }

}