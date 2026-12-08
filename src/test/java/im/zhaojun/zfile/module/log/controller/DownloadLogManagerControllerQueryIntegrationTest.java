package im.zhaojun.zfile.module.log.controller;

import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.mybatis.MyBatisPlusConfig;
import im.zhaojun.zfile.core.config.mybatis.MyDatabaseIdProvider;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.link.model.request.QueryDownloadLogRequest;
import im.zhaojun.zfile.module.log.convert.DownloadLogConvertImpl;
import im.zhaojun.zfile.module.log.mapper.DownloadLogMapper;
import im.zhaojun.zfile.module.log.model.entity.DownloadLog;
import im.zhaojun.zfile.module.log.model.result.DownloadLogResult;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.service.DownloadLogService;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.sql.Timestamp;
import java.util.Date;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

/**
 * 列表与按条件删除共用同一套过滤条件，这里以真实数据库验证各条件的命中范围。
 */
@SpringBootTest(
        classes = DownloadLogManagerControllerQueryIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@DisplayName("DownloadLogManagerController 查询条件集成测试")
class DownloadLogManagerControllerQueryIntegrationTest {

    @Autowired
    private DownloadLogManagerController controller;

    @Autowired
    private DownloadLogMapper downloadLogMapper;

    @MockitoBean
    private SystemConfigService systemConfigService;

    @MockitoBean
    private StorageSourceService storageSourceService;

    @MockitoBean
    private AuditLogService auditLogService;

    @BeforeEach
    void seed() {
        downloadLogMapper.delete(null);
        insert("/docs/a.txt", "s1", "directLink", null, "10.0.0.1", "https://ref.a/", "Chrome", "2024-03-01 10:00:00");
        insert("/docs/b.txt", "s1", "shortLink", "k-b", "10.0.0.2", "https://ref.b/", "Firefox", "2024-03-02 10:00:00");
        insert("/img/c.png", "s2", "file", null, "10.0.1.3", null, "Safari", "2024-03-03 23:59:59");
        insert("/img/d.png", "s2", "preview", "k-d", "10.0.1.4", "https://ref.a/x", null, "2024-03-05 00:00:00");
        SystemConfigDTO config = new SystemConfigDTO();
        config.setDirectLinkPrefix("dl");
        when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://h");
        when(systemConfigService.getSystemConfig()).thenReturn(config);
    }

    static Stream<Arguments> filters() {
        return Stream.of(
                Arguments.of("无条件返回全部，按创建时间倒序",
                        (Consumer<QueryDownloadLogRequest>) r -> { },
                        List.of("/img/d.png", "/img/c.png", "/docs/b.txt", "/docs/a.txt")),
                Arguments.of("存储源精确匹配",
                        (Consumer<QueryDownloadLogRequest>) r -> r.setStorageKey("s2"),
                        List.of("/img/d.png", "/img/c.png")),
                Arguments.of("路径模糊匹配",
                        (Consumer<QueryDownloadLogRequest>) r -> r.setPath("docs"),
                        List.of("/docs/b.txt", "/docs/a.txt")),
                Arguments.of("下载类型多选取并集",
                        (Consumer<QueryDownloadLogRequest>) r -> r.setDownloadType(List.of("file", "directLink")),
                        List.of("/img/c.png", "/docs/a.txt")),
                Arguments.of("短链 key 模糊匹配",
                        (Consumer<QueryDownloadLogRequest>) r -> r.setShortKey("-b"),
                        List.of("/docs/b.txt")),
                Arguments.of("IP 模糊匹配",
                        (Consumer<QueryDownloadLogRequest>) r -> r.setIp("10.0.1."),
                        List.of("/img/d.png", "/img/c.png")),
                Arguments.of("Referer 模糊匹配",
                        (Consumer<QueryDownloadLogRequest>) r -> r.setReferer("ref.a"),
                        List.of("/img/d.png", "/docs/a.txt")),
                Arguments.of("User-Agent 模糊匹配",
                        (Consumer<QueryDownloadLogRequest>) r -> r.setUserAgent("fox"),
                        List.of("/docs/b.txt")),
                Arguments.of("日期区间包含末日整天",
                        (Consumer<QueryDownloadLogRequest>) r -> r.setSearchDate(
                                List.of(ts("2024-03-02 12:00:00"), ts("2024-03-03 00:00:01"))),
                        List.of("/img/c.png", "/docs/b.txt")),
                Arguments.of("单个日期作为起止同一天",
                        (Consumer<QueryDownloadLogRequest>) r -> r.setSearchDate(List.of(ts("2024-03-05 15:00:00"))),
                        List.of("/img/d.png")),
                Arguments.of("多个条件取交集",
                        (Consumer<QueryDownloadLogRequest>) r -> {
                            r.setStorageKey("s1");
                            r.setIp("10.0.0.2");
                        },
                        List.of("/docs/b.txt")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("filters")
    @DisplayName("列表按条件过滤")
    void list_shouldApplyFilters(String name, Consumer<QueryDownloadLogRequest> customizer, List<String> expectedPaths) {
        QueryDownloadLogRequest request = new QueryDownloadLogRequest();
        customizer.accept(request);

        var result = controller.list(request);

        assertEquals(expectedPaths, result.getData().stream().map(DownloadLogResult::getPath).toList());
        assertEquals((long) expectedPaths.size(), result.getDataCount());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("filters")
    @DisplayName("按查询条件删除的范围与列表命中范围一致")
    void batchDeleteBySearchParams_shouldRemoveExactlyListedRows(
            String name, Consumer<QueryDownloadLogRequest> customizer, List<String> expectedPaths) {
        QueryDownloadLogRequest request = new QueryDownloadLogRequest();
        customizer.accept(request);

        controller.batchDeleteBySearchParams(request);

        List<String> remaining = downloadLogMapper.selectList(null).stream().map(DownloadLog::getPath).sorted().toList();
        List<String> expectedRemaining = Stream.of("/docs/a.txt", "/docs/b.txt", "/img/c.png", "/img/d.png")
                .filter(p -> !expectedPaths.contains(p)).toList();
        assertEquals(expectedRemaining, remaining);
    }

    @Test
    @DisplayName("同一创建时间按 ID 降序分页，并返回总数")
    void list_shouldPaginate() {
        insert("/docs/new.txt", "s1", "file", null, null, null, null, "2024-03-02 10:00:00");
        QueryDownloadLogRequest request = new QueryDownloadLogRequest();
        request.setPage(2);
        request.setLimit(3);

        var result = controller.list(request);

        assertEquals(List.of("/docs/b.txt", "/docs/a.txt"), result.getData().stream().map(DownloadLogResult::getPath).toList());
        assertEquals(5L, result.getDataCount());
    }

    private static Date ts(String value) {
        return Timestamp.valueOf(value);
    }

    private void insert(String path, String storageKey, String type, String shortKey, String ip, String referer,
                        String userAgent, String createTime) {
        DownloadLog entity = new DownloadLog();
        entity.setPath(path);
        entity.setStorageKey(storageKey);
        entity.setStorageName("name");
        entity.setDownloadType(type);
        entity.setShortKey(shortKey);
        entity.setIp(ip);
        entity.setReferer(referer);
        entity.setUserAgent(userAgent);
        entity.setCreateTime(ts(createTime));
        downloadLogMapper.insert(entity);
    }

    @SpringBootConfiguration
    @org.mybatis.spring.annotation.MapperScan("im.zhaojun.zfile.module.log.mapper")
    @EnableAutoConfiguration
    @Import({
            DataSourceBeanPostProcessor.class,
            MyDatabaseIdProvider.class,
            MyBatisPlusConfig.class,
            DownloadLogService.class,
            DownloadLogConvertImpl.class,
            DownloadLogManagerController.class
    })
    static class TestApplication {
    }

}