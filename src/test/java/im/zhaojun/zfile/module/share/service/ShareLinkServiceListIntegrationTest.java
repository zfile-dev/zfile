package im.zhaojun.zfile.module.share.service;

import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.mybatis.MyBatisPlusConfig;
import im.zhaojun.zfile.core.config.mybatis.MyDatabaseIdProvider;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.share.convert.ShareLinkConvertImpl;
import im.zhaojun.zfile.module.share.mapper.ShareLinkMapper;
import im.zhaojun.zfile.module.share.model.entity.ShareLink;
import im.zhaojun.zfile.module.share.model.enums.ShareTypeEnum;
import im.zhaojun.zfile.module.share.model.request.ShareLinkListRequest;
import im.zhaojun.zfile.module.share.model.result.ShareLinkResult;
import im.zhaojun.zfile.module.storage.service.StoragePermissionService;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.user.context.UserExecutionContext;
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
import org.junit.jupiter.params.provider.ValueSource;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.sql.Timestamp;
import java.util.List;
import java.util.stream.Stream;

import im.zhaojun.zfile.core.config.ZFileProperties;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(classes = ShareLinkServiceListIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@DisplayName("分享所属用户过滤")
class ShareLinkServiceListIntegrationTest {

    @Autowired
    private ShareLinkService service;

    @Autowired
    private ShareLinkMapper mapper;

    @MockitoBean
    private SystemConfigService systemConfigService;

    @MockitoBean
    private AuditLogService auditLogService;

    @MockitoBean
    private StoragePermissionService storagePermissionService;

    @MockitoBean
    private StorageSourceService storageSourceService;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private UserStorageSourceService userStorageSourceService;

    @MockitoBean
    private ShareLinkQueryService shareLinkQueryService;

    @MockitoBean
    private ShareLinkCommandService shareLinkCommandService;

    @MockitoBean
    private ShareLinkAccessCounterService shareLinkAccessCounterService;

    @MockitoBean
    private SharePermissionService sharePermissionService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seed() {
        jdbcTemplate.update("delete from `user` where id in (7, 8)");
        jdbcTemplate.update("insert into `user` (id, username, nickname, email, enable) values (?, ?, ?, ?, ?)",
                7, "owner-alice", "小张", "alice@example.com", true);
        jdbcTemplate.update("insert into `user` (id, username, nickname, email, enable) values (?, ?, ?, ?, ?)",
                8, "owner-bob", "小王", "bob@example.com", false);
        mapper.delete(null);
        insert("alice-doc", 7, "/docs", "2024-01-01 10:00:00");
        insert("alice-img", 7, "/images", "2024-01-02 10:00:00");
        insert("bob-doc", 8, "/docs", "2024-01-03 10:00:00");
    }

    @Test
    @DisplayName("同一创建时间的大 ID 排在前面，分页与导出顺序一致")
    void adminListAndExportOrderTiesByDescendingId() {
        insert("latest-doc", 8, "/extra", "2024-01-03 10:00:00");
        ShareLinkListRequest request = new ShareLinkListRequest();
        request.setLimit(1);
        List<String> exported = service.getAdminShareExportList(request).stream()
                .map(ShareLinkResult::getShareKey).toList();
        assertEquals(List.of("latest-doc", "bob-doc", "alice-img", "alice-doc"), exported);
        for (int i = 0; i < exported.size(); i++) {
            request.setPage(i + 1);
            assertEquals(List.of(exported.get(i)), service.getAdminShareList(request).getRecords().stream()
                    .map(ShareLinkResult::getShareKey).toList());
        }
    }

    static Stream<Arguments> adminFilters() {
        return Stream.of(false, true).flatMap(export -> Stream.of(
                Arguments.of(export, null, null, List.of("bob-doc", "alice-img", "alice-doc")),
                Arguments.of(export, 7, null, List.of("alice-img", "alice-doc")),
                Arguments.of(export, 8, null, List.of("bob-doc")),
                Arguments.of(export, 99, null, List.of()),
                Arguments.of(export, 7, "docs", List.of("alice-doc"))));
    }

    @ParameterizedTest(name = "导出={0}, 用户={1}, 关键词={2}")
    @MethodSource("adminFilters")
    @DisplayName("管理员列表与导出按所属用户及关键词取交集")
    void adminQueriesFilterByOwner(boolean export, Integer userId, String keyword, List<String> expected) {
        ShareLinkListRequest request = new ShareLinkListRequest();
        request.setUserId(userId);
        request.setKeyword(keyword);
        if (export) {
            request.setLimit(1);
            assertEquals(expected, keys(service.getAdminShareExportList(request)));
        } else {
            request.setLimit(1);
            var page = service.getAdminShareList(request);
            assertEquals(expected.size(), page.getTotal());
            assertEquals(expected.stream().limit(1).toList(), keys(page.getRecords()));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("用户列表与导出始终限于当前用户，忽略传入的其他用户 ID")
    void userQueriesKeepCurrentOwner(boolean export) {
        ShareLinkListRequest request = new ShareLinkListRequest();
        request.setUserId(8);
        request.setUserKeyword("bob");
        List<ShareLinkResult> result = UserExecutionContext.runAs(7, () -> export
                ? service.getUserShareExportList(request)
                : service.getUserShareList(request).getRecords());
        assertEquals(List.of("alice-img", "alice-doc"), keys(result));
    }

    private List<String> keys(List<ShareLinkResult> records) {
        return records.stream().map(ShareLinkResult::getShareKey).toList();
    }

    private void insert(String key, int userId, String path, String created) {
        ShareLink link = new ShareLink();
        link.setShareKey(key);
        link.setUserId(userId);
        link.setSharePath(path);
        link.setStorageKey("s1");
        link.setShareItem("[]");
        link.setShareType(ShareTypeEnum.FILE);
        link.setCreateDate(Timestamp.valueOf(created));
        mapper.insert(link);
    }


    static Stream<Arguments> userKeywordFilters() {
        return Stream.of(false, true).flatMap(export -> Stream.of(
                Arguments.of(export, " owner-alice ", List.of("alice-img", "alice-doc")),
                Arguments.of(export, "小张", List.of("alice-img", "alice-doc")),
                Arguments.of(export, "alice@example", List.of("alice-img", "alice-doc")),
                Arguments.of(export, "小王", List.of("bob-doc")),
                Arguments.of(export, "not-found", List.of()),
                Arguments.of(export, "' OR 1=1 --", List.of())));
    }

    @ParameterizedTest(name = "导出={0}, 用户关键词={1}")
    @MethodSource("userKeywordFilters")
    @DisplayName("用户关键词匹配真实用户资料，未匹配时返回空结果")
    void adminQueriesFilterByUserKeyword(boolean export, String keyword, List<String> expected) {
        ShareLinkListRequest request = new ShareLinkListRequest();
        request.setUserKeyword(keyword);
        request.setLimit(1);
        if (export) {
            assertEquals(expected, service.getAdminShareExportList(request).stream()
                    .map(ShareLinkResult::getShareKey).toList());
        } else {
            var page = service.getAdminShareList(request);
            assertEquals(expected.size(), page.getTotal());
            assertEquals(expected.stream().limit(1).toList(), page.getRecords().stream()
                    .map(ShareLinkResult::getShareKey).toList());
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    @DisplayName("管理员查询拒绝同时指定用户 ID 和用户关键词")
    void adminQueriesRejectConflictingUserFilters(boolean export) {
        ShareLinkListRequest request = new ShareLinkListRequest();
        request.setUserId(7);
        request.setUserKeyword("alice");
        assertThrows(BizException.class, () -> {
            if (export) service.getAdminShareExportList(request);
            else service.getAdminShareList(request);
        });
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan("im.zhaojun.zfile.module.share.mapper")
    @Import({DataSourceBeanPostProcessor.class, MyDatabaseIdProvider.class, MyBatisPlusConfig.class,
            ZFileProperties.class, DemoShareService.class, ShareLinkConvertImpl.class, ShareLinkService.class})
    static class TestApplication {

    }

}