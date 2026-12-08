package im.zhaojun.zfile.module.link.service;

import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.mybatis.MyBatisPlusConfig;
import im.zhaojun.zfile.core.config.mybatis.MyDatabaseIdProvider;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.link.convert.ShortLinkConvertImpl;
import im.zhaojun.zfile.module.link.mapper.ShortLinkMapper;
import im.zhaojun.zfile.module.link.model.entity.ShortLink;
import im.zhaojun.zfile.module.link.model.request.QueryShortLinkLogRequest;
import im.zhaojun.zfile.module.link.model.request.ShortLinkListRequest;
import im.zhaojun.zfile.module.link.model.request.ShortLinkResult;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.user.context.UserExecutionContext;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.service.UserService;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.jdbc.core.JdbcTemplate;
import im.zhaojun.zfile.core.exception.core.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.sql.Timestamp;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@SpringBootTest(
        classes = ShortLinkServiceListIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@DisplayName("ShortLinkService 列表过滤集成测试")
class ShortLinkServiceListIntegrationTest {

    private static final long HOUR = 3_600_000L;

    @Autowired
    private ShortLinkService service;

    @Autowired
    private ShortLinkMapper shortLinkMapper;

    @MockitoBean
    private ShortLinkQueryService shortLinkQueryService;

    @MockitoBean
    private ShortLinkCommandService shortLinkCommandService;

    @MockitoBean
    private SystemConfigService systemConfigService;

    @MockitoBean
    private UserStorageSourceService userStorageSourceService;

    @MockitoBean
    private StorageSourceService storageSourceService;

    @MockitoBean
    private UserService userService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seed() {
        jdbcTemplate.update("delete from `user` where id in (7, 8)");
        jdbcTemplate.update("insert into `user` (id, username, nickname, email, enable) values (?, ?, ?, ?, ?)",
                7, "owner-alice", "小张", "alice@example.com", true);
        jdbcTemplate.update("insert into `user` (id, username, nickname, email, enable) values (?, ?, ?, ?, ?)",
                8, "owner-bob", "小王", "bob@example.com", false);
        shortLinkMapper.delete(null);
        long now = System.currentTimeMillis();
        insert("alpha1", 1, "/docs/a.txt", 7, ts("2024-01-10 10:00:00"), new Date(now + HOUR));
        insert("beta22", 1, "/docs/b.txt", 7, ts("2024-01-20 10:00:00"), new Date(now - HOUR));
        insert("gamma3", 2, "/img/alpha.png", 7, ts("2024-02-01 10:00:00"), ShortLink.PERMANENT_EXPIRE_DATE);
        insert("delta4", 1, "/other.txt", 8, ts("2024-01-15 10:00:00"), null);
        when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://h");
        when(storageSourceService.findById(any())).thenReturn(new StorageSource());
        when(storageSourceService.findIdByKey("s1")).thenReturn(1);
        when(userService.mapByIds(any())).thenReturn(new HashMap<>());
    }

    @Test
    @DisplayName("同一创建时间的大 ID 排在前面，分页与导出顺序一致")
    void adminListAndExportOrderTiesByDescendingId() {
        insert("newest", 2, "/extra", 7, ts("2024-02-01 10:00:00"), null);
        QueryShortLinkLogRequest request = new QueryShortLinkLogRequest();
        request.setLimit(1);
        List<String> exported = service.getAdminShortLinkExportList(request).stream()
                .map(ShortLinkResult::getShortKey).toList();
        assertEquals(List.of("newest", "gamma3", "beta22", "delta4", "alpha1"), exported);
        for (int i = 0; i < exported.size(); i++) {
            request.setPage(i + 1);
            assertEquals(List.of(exported.get(i)), service.getAdminShortLinkList(request).getRecords().stream()
                    .map(ShortLinkResult::getShortKey).toList());
        }
    }

    static Stream<Arguments> userFilters() {
        return Stream.of(
                Arguments.of("只返回当前用户的短链，按创建时间倒序",
                        (Consumer<ShortLinkListRequest>) r -> { },
                        List.of("gamma3", "beta22", "alpha1")),
                Arguments.of("关键词匹配短链 key 或路径",
                        (Consumer<ShortLinkListRequest>) r -> r.setKeyword(" alpha "),
                        List.of("gamma3", "alpha1")),
                Arguments.of("有效状态包含未过期与永久链接",
                        (Consumer<ShortLinkListRequest>) r -> r.setStatus("active"),
                        List.of("gamma3", "alpha1")),
                Arguments.of("过期状态只含已过期链接，状态大小写不敏感",
                        (Consumer<ShortLinkListRequest>) r -> r.setStatus("EXPIRED"),
                        List.of("beta22")),
                Arguments.of("all 状态不过滤",
                        (Consumer<ShortLinkListRequest>) r -> r.setStatus("all"),
                        List.of("gamma3", "beta22", "alpha1")),
                Arguments.of("按存储源 key 过滤",
                        (Consumer<ShortLinkListRequest>) r -> r.setStorageKey(" s1 "),
                        List.of("beta22", "alpha1")),
                Arguments.of("创建时间起止均包含边界",
                        (Consumer<ShortLinkListRequest>) r -> {
                            r.setCreateDateStart(ts("2024-01-20 10:00:00"));
                            r.setCreateDateEnd(ts("2024-02-01 10:00:00"));
                        },
                        List.of("gamma3", "beta22")),
                Arguments.of("多个条件取交集",
                        (Consumer<ShortLinkListRequest>) r -> {
                            r.setStorageKey("s1");
                            r.setStatus("active");
                        },
                        List.of("alpha1")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("userFilters")
    @DisplayName("当前用户短链列表过滤")
    void getUserShortLinkList_filters(String name, Consumer<ShortLinkListRequest> customizer, List<String> expectedKeys) {
        ShortLinkListRequest request = new ShortLinkListRequest();
        customizer.accept(request);

        var page = UserExecutionContext.runAs(7, () -> service.getUserShortLinkList(request));

        assertEquals(expectedKeys, page.getRecords().stream().map(ShortLinkResult::getShortKey).toList());
        assertEquals((long) expectedKeys.size(), page.getTotal());
    }

    static Stream<Arguments> adminFilters() {
        return Stream.of(
                Arguments.of("无条件返回全部",
                        (Consumer<QueryShortLinkLogRequest>) r -> { },
                        List.of("gamma3", "beta22", "delta4", "alpha1")),
                Arguments.of("按创建者过滤",
                        (Consumer<QueryShortLinkLogRequest>) r -> r.setUserId(8),
                        List.of("delta4")),
                Arguments.of("按存储源 id 过滤",
                        (Consumer<QueryShortLinkLogRequest>) r -> r.setStorageId("2"),
                        List.of("gamma3")),
                Arguments.of("关键词同时模糊匹配 key 与路径并去除首尾空白",
                        (Consumer<QueryShortLinkLogRequest>) r -> r.setKeyword(" alpha "),
                        List.of("gamma3", "alpha1")),
                Arguments.of("日期区间包含末日整天",
                        (Consumer<QueryShortLinkLogRequest>) r -> r.setSearchDate(
                                List.of(ts("2024-01-15 00:00:00"), ts("2024-01-20 00:00:00"))),
                        List.of("beta22", "delta4")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("adminFilters")
    @DisplayName("管理员短链列表过滤")
    void getAdminShortLinkList_filters(String name, Consumer<QueryShortLinkLogRequest> customizer, List<String> expectedKeys) {
        QueryShortLinkLogRequest request = new QueryShortLinkLogRequest();
        customizer.accept(request);

        var page = service.getAdminShortLinkList(request);

        assertEquals(expectedKeys, page.getRecords().stream().map(ShortLinkResult::getShortKey).toList());
    }

    @Test
    @DisplayName("管理员导出返回全部匹配记录，忽略分页，按创建时间倒序并补充创建者信息")
    void getAdminShortLinkExportList_returnsAllMatchingRows() {
        User creator = new User();
        creator.setUsername("alice");
        when(userService.mapByIds(any())).thenReturn(new HashMap<>(Map.of(7, creator)));
        QueryShortLinkLogRequest request = new QueryShortLinkLogRequest();
        request.setKeyword("docs");
        request.setLimit(1);

        List<ShortLinkResult> records = service.getAdminShortLinkExportList(request);

        assertEquals(List.of("beta22", "alpha1"), records.stream().map(ShortLinkResult::getShortKey).toList());
        assertEquals(List.of("alice", "alice"), records.stream().map(ShortLinkResult::getUsername).toList());
    }

    @Test
    @DisplayName("按存储源、路径与失效时间查询短链")
    void findByStorageIdAndUrl_shouldMatchExpireDate() {
        ShortLink found = service.findByStorageIdAndUrl(2, "/img/alpha.png", ShortLink.PERMANENT_EXPIRE_DATE);

        assertEquals("gamma3", found.getShortKey());
    }

    private static Date ts(String value) {
        return Timestamp.valueOf(value);
    }

    private void insert(String key, int storageId, String url, Integer userId, Date createDate, Date expireDate) {
        ShortLink link = new ShortLink();
        link.setShortKey(key);
        link.setStorageId(storageId);
        link.setUrl(url);
        link.setUserId(userId);
        link.setCreateDate(createDate);
        link.setExpireDate(expireDate);
        shortLinkMapper.insert(link);
    }


    static Stream<Arguments> userKeywordFilters() {
        return Stream.of(false, true).flatMap(export -> Stream.of(
                Arguments.of(export, " owner-alice ", List.of("gamma3", "beta22", "alpha1")),
                Arguments.of(export, "小张", List.of("gamma3", "beta22", "alpha1")),
                Arguments.of(export, "alice@example", List.of("gamma3", "beta22", "alpha1")),
                Arguments.of(export, "小王", List.of("delta4")),
                Arguments.of(export, "not-found", List.of()),
                Arguments.of(export, "' OR 1=1 --", List.of())));
    }

    @ParameterizedTest(name = "导出={0}, 用户关键词={1}")
    @MethodSource("userKeywordFilters")
    @DisplayName("用户关键词匹配真实用户资料，未匹配时返回空结果")
    void adminQueriesFilterByUserKeyword(boolean export, String keyword, List<String> expected) {
        QueryShortLinkLogRequest request = new QueryShortLinkLogRequest();
        request.setUserKeyword(keyword);
        request.setLimit(1);
        if (export) {
            assertEquals(expected, service.getAdminShortLinkExportList(request).stream()
                    .map(ShortLinkResult::getShortKey).toList());
        } else {
            var page = service.getAdminShortLinkList(request);
            assertEquals(expected.size(), page.getTotal());
            assertEquals(expected.stream().limit(1).toList(), page.getRecords().stream()
                    .map(ShortLinkResult::getShortKey).toList());
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    @DisplayName("管理员查询拒绝同时指定用户 ID 和用户关键词")
    void adminQueriesRejectConflictingUserFilters(boolean export) {
        QueryShortLinkLogRequest request = new QueryShortLinkLogRequest();
        request.setUserId(7);
        request.setUserKeyword("alice");
        assertThrows(BizException.class, () -> {
            if (export) service.getAdminShortLinkExportList(request);
            else service.getAdminShortLinkList(request);
        });
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan("im.zhaojun.zfile.module.link.mapper")
    @Import({
            DataSourceBeanPostProcessor.class,
            MyDatabaseIdProvider.class,
            MyBatisPlusConfig.class,
            ShortLinkConvertImpl.class,
            ShortLinkService.class
    })
    static class TestApplication {
    }

}