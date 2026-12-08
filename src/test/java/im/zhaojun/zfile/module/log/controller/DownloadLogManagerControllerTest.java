package im.zhaojun.zfile.module.log.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.link.model.request.QueryDownloadLogRequest;
import im.zhaojun.zfile.module.log.convert.DownloadLogConvertImpl;
import im.zhaojun.zfile.module.log.model.entity.DownloadLog;
import im.zhaojun.zfile.module.log.model.result.DownloadLogResult;
import im.zhaojun.zfile.module.log.service.DownloadLogService;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("DownloadLogManagerController 结果装配单元测试")
class DownloadLogManagerControllerTest {

    @Mock
    private DownloadLogService downloadLogService;

    @Mock
    private StorageSourceService storageSourceService;

    private DownloadLogManagerController controller;

    @BeforeEach
    void setUp() {
        controller = new DownloadLogManagerController(storageSourceService, new DownloadLogConvertImpl(),
                downloadLogService);
    }

    private static DownloadLog log(int id, String storageKey, String storageName, String shortKey, String path) {
        DownloadLog entity = new DownloadLog();
        entity.setId(id);
        entity.setStorageKey(storageKey);
        entity.setStorageName(storageName);
        entity.setShortKey(shortKey);
        entity.setPath(path);
        return entity;
    }

    private static StorageSource storage(String name) {
        StorageSource source = new StorageSource();
        source.setName(name);
        return source;
    }

    @Test
    @DisplayName("列表存储源名称依次取快照、现存存储源、已删除占位，同一存储源只查询一次，并为整页结果填充链接")
    void list_shouldResolveStorageNamesAndFillLinks() {
        Page<DownloadLog> page = new Page<>(1, 10);
        page.setTotal(42);
        page.setRecords(List.of(
                log(1, "snap", "快照名", "abc123", "/a.txt"),
                log(2, "live", null, null, "/b/c.txt"),
                log(3, "live", null, "", "/d.txt"),
                log(4, "gone", null, null, "/e.txt")));
        when(downloadLogService.selectPage(any(), any())).thenReturn(page);
        when(storageSourceService.findByStorageKey("live")).thenReturn(storage("现存名"));
        when(storageSourceService.findByStorageKey("snap")).thenReturn(storage("现存名2"));
        when(storageSourceService.findByStorageKey("gone")).thenReturn(null);

        QueryDownloadLogRequest request = new QueryDownloadLogRequest();
        request.setPage(1);
        request.setLimit(10);
        AjaxJson<List<DownloadLogResult>> result = controller.list(request);

        assertEquals(42L, result.getDataCount());
        Map<Integer, DownloadLogResult> byId = result.getData().stream()
                .collect(Collectors.toMap(DownloadLogResult::getId, Function.identity()));
        assertEquals("快照名", byId.get(1).getStorageName());
        assertEquals("现存名", byId.get(2).getStorageName());
        assertEquals("现存名", byId.get(3).getStorageName());
        assertEquals("已删除存储源(gone)", byId.get(4).getStorageName());
        verify(storageSourceService, times(1)).findByStorageKey("live");
        verify(downloadLogService).fillLinks(result.getData());
    }

}