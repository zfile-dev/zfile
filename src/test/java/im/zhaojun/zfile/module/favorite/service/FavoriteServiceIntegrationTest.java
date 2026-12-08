package im.zhaojun.zfile.module.favorite.service;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import im.zhaojun.zfile.module.favorite.mapper.FileFavoriteMapper;
import im.zhaojun.zfile.module.favorite.model.request.FavoriteListRequest;
import im.zhaojun.zfile.module.favorite.model.result.FavoriteResult;
import im.zhaojun.zfile.module.favorite.model.result.FavoriteStorageResult;
import im.zhaojun.zfile.module.storage.cache.ZFileCacheManager;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceMapper;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.user.context.UserExecutionContext;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

@DisplayName("FavoriteService 真实数据库集成测试")
class FavoriteServiceIntegrationTest {

    @TempDir
    private Path tempDir;

    private final ZFileCacheManager cacheManager = new ZFileCacheManager();

    private SqlSession session;

    private FileFavoriteMapper fileFavoriteMapper;

    private FavoriteService favoriteService;

    @BeforeEach
    void setUp() throws Exception {
        cacheManager.clearUserEnableStorageSourceCache();
        var dataSource = new UnpooledDataSource("org.sqlite.JDBC",
                "jdbc:sqlite:" + tempDir.resolve("favorite-storages.db"), null, null);
        try (var connection = dataSource.getConnection();
             var statement = connection.createStatement()) {
            statement.executeUpdate("""
                    create table file_favorite (
                        id integer primary key autoincrement,
                        user_id integer not null,
                        storage_id integer not null,
                        file_path varchar(1024),
                        path_hash char(32),
                        file_name varchar(255),
                        file_type varchar(20) not null,
                        create_time datetime
                    )
                    """);
            statement.executeUpdate("""
                    create table storage_source (
                        id integer primary key,
                        name varchar(100) not null,
                        `key` varchar(100) not null unique,
                        type varchar(30),
                        enable boolean not null,
                        order_num integer,
                        search_enable boolean,
                        default_switch_to_img_mode boolean,
                        gallery_mode varchar(30),
                        gallery_auto_ratio integer,
                        gallery_auto_min_image_count integer
                    )
                    """);
            statement.executeUpdate("create table `user` (id integer primary key, enable boolean not null)");
            statement.executeUpdate("""
                    create table user_storage_source (
                        user_id integer not null,
                        storage_source_id integer not null,
                        enable boolean not null,
                        unique (user_id, storage_source_id)
                    )
                    """);
            statement.executeUpdate("insert into `user` (id, enable) values (100, true), (200, true), (300, false)");
            statement.executeUpdate("""
                    insert into storage_source (id, name, `key`, enable, order_num)
                    values (1, '本地存储', 'local', true, 2)
                    """);
            statement.executeUpdate("""
                    insert into user_storage_source (user_id, storage_source_id, enable)
                    values (100, 1, true), (200, 1, true), (300, 1, true)
                    """);
            statement.executeUpdate("""
                    insert into file_favorite (user_id, storage_id, file_type)
                    values (100, 1, 'FILE'), (100, 1, 'FOLDER'), (100, 1, 'FOLDER'),
                           (100, 1, 'FILE'), (100, 1, 'FILE'), (200, 1, 'FILE'), (300, 1, 'FILE')
                    """);
        }

        var configuration = new MybatisConfiguration();
        configuration.setEnvironment(new Environment("favorite-storages", new JdbcTransactionFactory(), dataSource));
        configuration.addMapper(FileFavoriteMapper.class);
        var interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.SQLITE));
        configuration.addInterceptor(interceptor);
        String mapperResource = "mapper/StorageSourceMapper.xml";
        try (var input = Resources.getResourceAsStream(mapperResource)) {
            new XMLMapperBuilder(input, configuration, mapperResource, configuration.getSqlFragments()).parse();
        }
        session = new MybatisSqlSessionFactoryBuilder().build(configuration).openSession(true);

        var storageSourceService = new StorageSourceService();
        ReflectionTestUtils.setField(storageSourceService, "storageSourceMapper", session.getMapper(StorageSourceMapper.class));
        ReflectionTestUtils.setField(storageSourceService, "zfileCacheManager", cacheManager);
        fileFavoriteMapper = session.getMapper(FileFavoriteMapper.class);
        favoriteService = favoriteService(storageSourceService);
    }

    @AfterEach
    void tearDown() {
        if (session != null) {
            session.close();
        }
        cacheManager.clearUserEnableStorageSourceCache();
    }

    private FavoriteService favoriteService(StorageSourceService storageSourceService) {
        return new FavoriteService(null, fileFavoriteMapper, null, null, null, storageSourceService,
                mock(UserStorageSourceService.class));
    }

    private List<FavoriteStorageResult> favoriteStorages(Integer userId) {
        return UserExecutionContext.runAs(userId, favoriteService::getFavoriteStorages);
    }

    @Test
    @DisplayName("真实查询返回本地存储及当前用户的五条收藏数量")
    void returnsLocalStorageWithCurrentUserCount() {
        List<FavoriteStorageResult> results = favoriteStorages(100);

        assertEquals(1, results.size());
        assertEquals("local", results.getFirst().getKey());
        assertEquals("本地存储", results.getFirst().getName());
        assertEquals(5L, results.getFirst().getCount());

        assertEquals(1L, favoriteStorages(200).getFirst().getCount());
        assertTrue(favoriteStorages(300).isEmpty());
    }

    @Test
    @DisplayName("仅返回已启用且获授权的收藏来源并保持配置顺序")
    void filtersUnavailableAndUnfavoritedStoragesInConfiguredOrder() throws Exception {
        try (var statement = session.getConnection().createStatement()) {
            statement.executeUpdate("""
                    insert into storage_source (id, name, `key`, enable, order_num)
                    values (2, '云盘', 'cloud', true, 1), (3, '文档', 'docs', true, 0),
                           (4, '停用来源', 'disabled', false, 0), (5, '已撤权来源', 'revoked', true, 0),
                           (6, '其他来源', 'other', true, 0)
                    """);
            statement.executeUpdate("""
                    insert into user_storage_source (user_id, storage_source_id, enable)
                    values (100, 2, true), (100, 3, true), (100, 4, true), (100, 5, false)
                    """);
            statement.executeUpdate("""
                    insert into file_favorite (user_id, storage_id, file_type)
                    values (100, 2, 'FILE'), (100, 2, 'FOLDER'), (100, 4, 'FILE'),
                           (100, 5, 'FILE'), (100, 6, 'FILE'), (200, 3, 'FILE')
                    """);
        }

        List<FavoriteStorageResult> results = favoriteStorages(100);

        assertEquals(List.of("cloud", "local"), results.stream().map(FavoriteStorageResult::getKey).toList());
        assertEquals(List.of(2L, 5L), results.stream().map(FavoriteStorageResult::getCount).toList());
    }

    @Test
    @DisplayName("来源缓存命中时仍更新数量，最后一条收藏移除后隐藏来源")
    void updatesCountsAndRemovesEmptyStorageWithCachedSources() throws Exception {
        assertEquals(5L, favoriteStorages(100).getFirst().getCount());

        try (var statement = session.getConnection().createStatement()) {
            statement.executeUpdate("delete from file_favorite where user_id = 100 and file_type = 'FOLDER'");
            statement.executeUpdate("update storage_source set name = '改名后的存储' where id = 1");
        }
        session.clearCache();
        FavoriteStorageResult cached = favoriteStorages(100).getFirst();
        assertEquals("本地存储", cached.getName());
        assertEquals(3L, cached.getCount());

        try (var statement = session.getConnection().createStatement()) {
            statement.executeUpdate("delete from file_favorite where user_id = 100");
        }
        session.clearCache();
        assertTrue(favoriteStorages(100).isEmpty());
    }

    @Test
    @DisplayName("关键字匹配当前用户收藏的文件名或路径，并按请求的列排序")
    void favoritePage_keywordMatchesNameOrPathOfCurrentUserInRequestedOrder() throws Exception {
        try (var statement = session.getConnection().createStatement()) {
            statement.executeUpdate("delete from file_favorite");
            statement.executeUpdate("""
                    insert into file_favorite (user_id, storage_id, file_path, file_name, file_type)
                    values (100, 1, '/docs/report.pdf', 'report.pdf', 'FILE'),
                           (100, 1, '/report/a.mp4', 'a.mp4', 'FILE'),
                           (100, 1, '/misc/b.txt', 'b.txt', 'FILE'),
                           (200, 1, '/report/c.txt', 'c.txt', 'FILE')
                    """);
        }
        FavoriteService pageService = favoriteService(mock(StorageSourceService.class));
        FavoriteListRequest request = new FavoriteListRequest();
        request.setKeyword(" report ");
        request.setOrderBy("file_name");
        request.setOrderDirection("asc");

        List<FavoriteResult> records = UserExecutionContext.runAs(100,
                () -> pageService.getFavoritePage(request)).getRecords();

        assertEquals(List.of("a.mp4", "report.pdf"), records.stream().map(FavoriteResult::getFileName).toList());
    }

}