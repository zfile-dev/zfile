package im.zhaojun.zfile.module.link.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.FilePathSecurityBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.LinkExpireDTO;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.link.convert.ShortLinkConvertImpl;
import im.zhaojun.zfile.module.link.mapper.ShortLinkMapper;
import im.zhaojun.zfile.module.link.model.entity.ShortLink;
import im.zhaojun.zfile.module.link.model.request.QueryShortLinkLogRequest;
import im.zhaojun.zfile.module.link.model.request.ShortLinkListRequest;
import im.zhaojun.zfile.module.link.model.request.ShortLinkResult;
import im.zhaojun.zfile.module.storage.event.StorageSourceDeleteEvent;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.user.context.UserExecutionContext;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.service.UserService;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link ShortLinkService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ShortLinkService 单元测试")
class ShortLinkServiceTest {

    @Mock
    private ShortLinkMapper shortLinkMapper;

    @Mock
    private ShortLinkQueryService shortLinkQueryService;

    @Mock
    private ShortLinkCommandService shortLinkCommandService;

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private UserStorageSourceService userStorageSourceService;

    @Mock
    private StorageSourceService storageSourceService;

    @Mock
    private UserService userService;

    private ShortLinkService service;

    @BeforeEach
    void setUp() {
        service = new ShortLinkService(shortLinkMapper, shortLinkQueryService, shortLinkCommandService,
                systemConfigService, userStorageSourceService, storageSourceService, userService,
                new ShortLinkConvertImpl());
    }

    private void allowExpires(Long... seconds) {
        SystemConfigDTO config = new SystemConfigDTO();
        List<LinkExpireDTO> list = new ArrayList<>();
        for (Long s : seconds) {
            LinkExpireDTO dto = new LinkExpireDTO();
            dto.setSeconds(s);
            list.add(dto);
        }
        config.setLinkExpireTimes(list);
        when(systemConfigService.getSystemConfig()).thenReturn(config);
    }

    private ShortLink generateAs(Integer userId, Long expire, String customKey) {
        return UserExecutionContext.runAs(userId,
                () -> service.generatorShortLink(5, "/docs/a.txt", expire, customKey));
    }

    @Nested
    @DisplayName("generatorShortLink")
    class GeneratorShortLinkTest {

        @ParameterizedTest
        @ValueSource(strings = {"/a/../../b", "/../secret.txt", "/users/alice/../bob/secret.txt", "/%2e%2e/secret.txt"})
        @DisplayName("路径含穿越片段时在校验过期时间前拒绝")
        void rejectsPathTraversal(String path) {
            assertThrows(FilePathSecurityBizException.class,
                    () -> service.generatorShortLink(5, path, 60L, null));

            verifyNoInteractions(systemConfigService, shortLinkMapper);
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(longs = 7200L)
        @DisplayName("过期时间为空或不在允许列表内时拒绝，不写入")
        void illegalExpire_shouldReject(Long expire) {
            allowExpires(60L);

            BizException ex = assertThrows(BizException.class,
                    () -> service.generatorShortLink(5, "/docs/a.txt", expire, null));

            assertEquals(ErrorCode.BIZ_EXPIRE_TIME_ILLEGAL.getCode(), ex.getCode());
            verify(shortLinkMapper, never()).insert(any(ShortLink.class));
        }

        @Test
        @DisplayName("限时链接按秒数计算失效时间，并记录当前登录用户")
        void timedLink_shouldComputeExpireAndCreator() {
            allowExpires(3600L);
            when(shortLinkQueryService.findByKey(any())).thenReturn(null);
            long before = System.currentTimeMillis();

            ShortLink result = generateAs(9, 3600L, null);

            long after = System.currentTimeMillis();
            assertEquals(5, result.getStorageId());
            assertEquals("/docs/a.txt", result.getUrl());
            assertEquals(9, result.getUserId());
            assertEquals(6, result.getShortKey().length());
            assertTrue(result.getExpireDate().getTime() >= before + 3_600_000L);
            assertTrue(result.getExpireDate().getTime() <= after + 3_600_000L);
            verify(shortLinkMapper).insert(result);
            verify(shortLinkMapper, never()).findByStorageIdAndUrl(anyInt(), any(), any());
        }

        @Test
        @DisplayName("匿名用户创建的链接不记录创建者")
        void anonymousCreator_shouldBeStoredAsNull() {
            allowExpires(60L);
            when(shortLinkQueryService.findByKey(any())).thenReturn(null);

            ShortLink result = generateAs(2, 60L, null);

            assertNull(result.getUserId());
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   "})
        @DisplayName("自定义 key 为空白时等同未指定，永久链接复用已有记录")
        void blankCustomKey_permanentShouldReuse(String customKey) {
            allowExpires(ShortLink.PERMANENT_EXPIRE_TIME);
            ShortLink existing = new ShortLink();
            when(shortLinkMapper.findByStorageIdAndUrl(5, "/docs/a.txt", ShortLink.PERMANENT_EXPIRE_DATE))
                    .thenReturn(existing);

            assertEquals(existing, generateAs(9, ShortLink.PERMANENT_EXPIRE_TIME, customKey));

            verify(shortLinkMapper, never()).insert(any(ShortLink.class));
        }

        @Test
        @DisplayName("永久链接不存在时新建，失效时间为永久日期")
        void permanentLink_notExisting_shouldCreateWithPermanentDate() {
            allowExpires(ShortLink.PERMANENT_EXPIRE_TIME);
            when(shortLinkMapper.findByStorageIdAndUrl(5, "/docs/a.txt", ShortLink.PERMANENT_EXPIRE_DATE))
                    .thenReturn(null);
            when(shortLinkQueryService.findByKey(any())).thenReturn(null);

            ShortLink result = generateAs(9, ShortLink.PERMANENT_EXPIRE_TIME, null);

            assertEquals(ShortLink.PERMANENT_EXPIRE_DATE, result.getExpireDate());
            verify(shortLinkMapper).insert(result);
        }

        @Test
        @DisplayName("指定自定义 key 的永久链接不复用已有记录，使用该 key 新建")
        void permanentLinkWithCustomKey_shouldNotReuse() {
            allowExpires(ShortLink.PERMANENT_EXPIRE_TIME);
            when(userStorageSourceService.hasCurrentUserEnabledStorageOperatorPermission(
                    5, FileOperatorTypeEnum.CUSTOM_SHORT_LINK_KEY)).thenReturn(true);
            when(shortLinkQueryService.findByKey("my-key")).thenReturn(null);

            ShortLink result = generateAs(9, ShortLink.PERMANENT_EXPIRE_TIME, "my-key");

            assertEquals("my-key", result.getShortKey());
            verify(shortLinkMapper, never()).findByStorageIdAndUrl(anyInt(), any(), any());
            verify(shortLinkMapper).insert(result);
        }

        @Test
        @DisplayName("限时链接即使已有相同路径的记录也新建")
        void timedLink_shouldNotReuseExisting() {
            allowExpires(60L);
            when(shortLinkQueryService.findByKey(any())).thenReturn(null);

            generateAs(9, 60L, null);

            verify(shortLinkMapper, never()).findByStorageIdAndUrl(anyInt(), any(), any());
        }

        @Test
        @DisplayName("没有自定义 key 权限时拒绝，不写入")
        void customKeyWithoutPermission_shouldReject() {
            allowExpires(60L);
            when(userStorageSourceService.hasCurrentUserEnabledStorageOperatorPermission(
                    5, FileOperatorTypeEnum.CUSTOM_SHORT_LINK_KEY)).thenReturn(false);

            BizException ex = assertThrows(BizException.class, () -> generateAs(9, 60L, "my-key"));

            assertEquals(ErrorCode.NO_CUSTOM_SHORT_LINK_KEY_PERMISSION.getCode(), ex.getCode());
            verify(shortLinkMapper, never()).insert(any(ShortLink.class));
        }

        @Test
        @DisplayName("随机 key 与已有短链冲突时重新生成直到不冲突")
        void randomKeyCollision_shouldRetryUntilFree() {
            allowExpires(60L);
            List<String> tried = new ArrayList<>();
            AtomicInteger calls = new AtomicInteger();
            when(shortLinkQueryService.findByKey(any())).thenAnswer(invocation -> {
                tried.add(invocation.getArgument(0));
                return calls.incrementAndGet() <= 3 ? new ShortLink() : null;
            });

            ShortLink result = generateAs(9, 60L, null);

            assertEquals(4, tried.size());
            assertEquals(tried.get(3), result.getShortKey());
        }

    }

    @Nested
    @DisplayName("getUserShortLinkList")
    class GetUserShortLinkListTest {

        @Test
        @DisplayName("匿名用户得到空页且不查询数据库")
        void anonymous_shouldReturnEmptyPage() {
            ShortLinkListRequest request = new ShortLinkListRequest();

            Page<ShortLinkResult> page = UserExecutionContext.runAs(2, () -> service.getUserShortLinkList(request));

            assertEquals(0, page.getTotal());
            assertTrue(page.getRecords().isEmpty());
            verifyNoInteractions(shortLinkMapper);
        }

        @Test
        @DisplayName("存储源 key 不存在时得到空页，并保留规整后的分页参数")
        void unknownStorageKey_shouldReturnEmptyPage() {
            ShortLinkListRequest request = new ShortLinkListRequest();
            request.setPage(0);
            request.setLimit(500);
            request.setStorageKey("  gone ");
            when(storageSourceService.findIdByKey("gone")).thenReturn(null);

            Page<ShortLinkResult> page = UserExecutionContext.runAs(7, () -> service.getUserShortLinkList(request));

            assertEquals(0, page.getTotal());
            assertEquals(1, page.getCurrent());
            assertEquals(100, page.getSize());
            verifyNoInteractions(shortLinkMapper);
        }

        @Test
        @DisplayName("查询结果带出存储源名称、短链地址与过期标记，同一存储源只查一次")
        void shouldBuildResultRecords() {
            ShortLink live = link(1, "aaa111", 5, null);
            ShortLink gone = link(2, "bbb222", 5, new Date(0));
            ShortLink future = link(3, "ccc333", 5, new Date(System.currentTimeMillis() + 3_600_000L));
            Page<ShortLink> dbPage = new Page<>(1, 10, 3);
            dbPage.setRecords(List.of(live, gone, future));
            when(shortLinkMapper.selectPage(any(), any())).thenReturn(dbPage);
            StorageSource storage = new StorageSource();
            storage.setName("本地");
            storage.setKey("local");
            storage.setType(StorageTypeEnum.LOCAL);
            when(storageSourceService.findById(5)).thenReturn(storage);
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://h.example.com/");

            Page<ShortLinkResult> page = UserExecutionContext.runAs(7,
                    () -> service.getUserShortLinkList(new ShortLinkListRequest()));

            assertEquals(3, page.getTotal());
            List<ShortLinkResult> records = page.getRecords();
            assertEquals("https://h.example.com/s/aaa111", records.get(0).getShortLink());
            assertEquals("本地", records.get(0).getStorageName());
            assertEquals("local", records.get(0).getStorageKey());
            assertFalse(records.get(0).getExpired());
            assertTrue(records.get(1).getExpired());
            assertFalse(records.get(2).getExpired());
            assertNull(records.get(0).getUsername());
            verify(storageSourceService, times(1)).findById(5);
            verifyNoInteractions(userService);
        }

        @Test
        @DisplayName("按创建时间倒序分页")
        void shouldOrderByCreateDateDesc() {
            Page<ShortLink> dbPage = new Page<>(2, 20, 0);
            dbPage.setRecords(List.of());
            when(shortLinkMapper.selectPage(any(), any())).thenReturn(dbPage);
            ShortLinkListRequest request = new ShortLinkListRequest();
            request.setPage(2);
            request.setLimit(20);

            UserExecutionContext.runAs(7, () -> service.getUserShortLinkList(request));

            @SuppressWarnings("unchecked")
            ArgumentCaptor<Page<ShortLink>> captor = ArgumentCaptor.forClass(Page.class);
            verify(shortLinkMapper).selectPage(captor.capture(), any());
            assertEquals(2, captor.getValue().getCurrent());
            assertEquals(20, captor.getValue().getSize());
            assertEquals("create_date", captor.getValue().orders().getFirst().getColumn());
            assertFalse(captor.getValue().orders().getFirst().isAsc());
        }

    }

    @Nested
    @DisplayName("getAdminShortLinkList")
    class GetAdminShortLinkListTest {

        @Test
        @DisplayName("管理员列表补充创建者用户名与昵称，创建者不存在时留空")
        void shouldAttachUserInfo() {
            ShortLink owned = link(1, "aaa111", 5, null);
            owned.setUserId(7);
            ShortLink orphan = link(2, "bbb222", 5, null);
            orphan.setUserId(8);
            ShortLink anonymous = link(3, "ccc333", 5, null);
            anonymous.setUserId(null);
            Page<ShortLink> dbPage = new Page<>(1, 10, 3);
            dbPage.setRecords(List.of(owned, orphan, anonymous));
            when(shortLinkMapper.selectPage(any(), any())).thenReturn(dbPage);
            User user = new User();
            user.setUsername("alice");
            user.setNickname("Alice");
            when(userService.mapByIds(any())).thenReturn(new HashMap<>(Map.of(7, user)));
            when(storageSourceService.findById(5)).thenReturn(new StorageSource());
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://h");

            List<ShortLinkResult> records = service.getAdminShortLinkList(new QueryShortLinkLogRequest()).getRecords();

            assertEquals("alice", records.get(0).getUsername());
            assertEquals("Alice", records.get(0).getNickname());
            assertNull(records.get(1).getUsername());
            assertNull(records.get(2).getUsername());
            assertNotNull(records.get(2).getShortLink());
        }

    }

    @Nested
    @DisplayName("validateCustomShortKey")
    class ValidateCustomShortKeyTest {

        @Test
        @DisplayName("自定义 key 格式非法时抛出业务异常")
        void validateCustomShortKey_invalidFormat_shouldThrowBizException() {
            BizException exception = assertThrows(BizException.class,
                    () -> service.validateCustomShortKey("ab", null));

            assertEquals(ErrorCode.BIZ_CUSTOM_SHORT_LINK_KEY_FORMAT_ILLEGAL.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("自定义 key 已存在时抛出业务异常")
        void validateCustomShortKey_duplicateKey_shouldThrowBizException() {
            when(shortLinkQueryService.findByKey("abc123")).thenReturn(new ShortLink());

            BizException exception = assertThrows(BizException.class,
                    () -> service.validateCustomShortKey("abc123", null));

            assertEquals(ErrorCode.BIZ_SHORT_LINK_KEY_ALREADY_EXIST.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("没有存储源自定义短链权限时抛出业务异常")
        void validateCustomShortKey_noPermission_shouldThrowBizException() {
            when(userStorageSourceService.hasCurrentUserEnabledStorageOperatorPermission(
                    1, FileOperatorTypeEnum.CUSTOM_SHORT_LINK_KEY)).thenReturn(false);

            BizException exception = assertThrows(BizException.class,
                    () -> service.validateCustomShortKey("abc123", 1));

            assertEquals(ErrorCode.NO_CUSTOM_SHORT_LINK_KEY_PERMISSION.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("有权限且未重复时返回原始自定义 key")
        void validateCustomShortKey_withPermission_shouldReturnKey() {
            when(userStorageSourceService.hasCurrentUserEnabledStorageOperatorPermission(
                    1, FileOperatorTypeEnum.CUSTOM_SHORT_LINK_KEY)).thenReturn(true);
            when(shortLinkQueryService.findByKey("abc123")).thenReturn(null);

            String result = service.validateCustomShortKey("abc123", 1);

            assertEquals("abc123", result);
        }

    }

    @Test
    @DisplayName("存储源删除事件关联删除该存储源的短链")
    void onStorageSourceDelete_shouldDeleteByStorageId() {
        StorageSource source = new StorageSource();
        source.setId(5);
        source.setType(StorageTypeEnum.LOCAL);
        when(shortLinkCommandService.deleteByStorageId(5)).thenReturn(3);

        service.onStorageSourceDelete(new StorageSourceDeleteEvent(source));

        verify(shortLinkCommandService).deleteByStorageId(5);
    }

    private static ShortLink link(int id, String key, int storageId, Date expire) {
        ShortLink link = new ShortLink();
        link.setId(id);
        link.setShortKey(key);
        link.setStorageId(storageId);
        link.setUrl("/f" + id);
        link.setCreateDate(new Date());
        link.setExpireDate(expire);
        return link;
    }

}