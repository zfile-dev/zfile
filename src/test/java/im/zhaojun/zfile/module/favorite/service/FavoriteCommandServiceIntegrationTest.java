package im.zhaojun.zfile.module.favorite.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import im.zhaojun.zfile.module.favorite.mapper.FileFavoriteMapper;
import im.zhaojun.zfile.module.favorite.model.entity.FileFavorite;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mybatis.spring.SqlSessionTemplate;

import java.nio.file.Path;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("收藏命令服务集成测试")
class FavoriteCommandServiceIntegrationTest {

    @TempDir
    private Path tempDir;

    private FileFavoriteMapper mapper;

    private FavoriteCommandService service;

    @BeforeEach
    void setUp() throws Exception {
        var dataSource = new UnpooledDataSource("org.sqlite.JDBC",
                "jdbc:sqlite:" + tempDir.resolve("favorites.db"), null, null);
        try (var connection = dataSource.getConnection();
             var statement = connection.createStatement()) {
            statement.executeUpdate("""
                    create table file_favorite (
                        id          integer primary key autoincrement,
                        user_id     integer       not null,
                        storage_id  integer       not null,
                        file_path   varchar(1024) not null,
                        path_hash   char(32)      not null,
                        file_name   varchar(255)  not null,
                        file_type   varchar(20)   not null,
                        create_time datetime      not null
                    )
                    """);
            statement.executeUpdate("create unique index idx_favorite_unique on file_favorite (user_id, storage_id, path_hash)");
        }
        var configuration = new MybatisConfiguration();
        configuration.setEnvironment(new Environment("favorite-command", new JdbcTransactionFactory(), dataSource));
        configuration.addMapper(FileFavoriteMapper.class);
        SqlSessionFactory factory = new MybatisSqlSessionFactoryBuilder().build(configuration);
        mapper = new SqlSessionTemplate(factory).getMapper(FileFavoriteMapper.class);
        service = new FavoriteCommandService(mapper);
    }

    @Test
    @DisplayName("新增写入一行，不同用户可收藏同一路径")
    void add_insertsRows() {
        assertTrue(service.add(favorite(100, 10, "/a.mp4")));
        assertTrue(service.add(favorite(200, 10, "/a.mp4")));

        assertEquals(1, countOf(100));
        assertEquals(1, countOf(200));
    }

    @Test
    @DisplayName("同一用户存储源路径重复新增返回 false 且不新增行")
    void add_duplicateReturnsFalse() {
        assertTrue(service.add(favorite(100, 10, "/a.mp4")));

        assertFalse(service.add(favorite(100, 10, "/a.mp4")));

        assertEquals(1, countOf(100));
    }

    @Test
    @DisplayName("按 ID 删除只影响属于该用户的那一行")
    void removeById_deletesOnlyOwnRow() {
        service.add(favorite(100, 10, "/a.mp4"));
        service.add(favorite(100, 10, "/b.mp4"));
        service.add(favorite(200, 10, "/c.mp4"));
        List<FileFavorite> owned = mapper.selectList(new QueryWrapper<FileFavorite>().eq("user_id", 100).orderByAsc("id"));
        Integer foreignId = mapper.selectList(new QueryWrapper<FileFavorite>().eq("user_id", 200)).getFirst().getId();

        assertEquals(0, service.removeById(100, foreignId));
        assertEquals(1, service.removeById(100, owned.getFirst().getId()));

        assertEquals(1, countOf(100));
        assertEquals("/b.mp4", mapper.selectList(new QueryWrapper<FileFavorite>().eq("user_id", 100)).getFirst().getFilePath());
        assertEquals(1, countOf(200));
    }

    @Test
    @DisplayName("批量删除只删除该用户列表内的行，空列表和 null 不删除")
    void removeByIds_deletesOnlyOwnListedRows() {
        service.add(favorite(100, 10, "/a.mp4"));
        service.add(favorite(100, 10, "/b.mp4"));
        service.add(favorite(100, 10, "/c.mp4"));
        service.add(favorite(200, 10, "/d.mp4"));
        List<Integer> userIds = mapper.selectList(new QueryWrapper<FileFavorite>().eq("user_id", 100).orderByAsc("id"))
                .stream().map(FileFavorite::getId).toList();
        Integer foreignId = mapper.selectList(new QueryWrapper<FileFavorite>().eq("user_id", 200)).getFirst().getId();

        assertEquals(0, service.removeByIds(100, List.of()));
        assertEquals(0, service.removeByIds(100, null));
        assertEquals(2, service.removeByIds(100, List.of(userIds.get(0), userIds.get(1), foreignId)));

        assertEquals(1, countOf(100));
        assertEquals("/c.mp4", mapper.selectList(new QueryWrapper<FileFavorite>().eq("user_id", 100)).getFirst().getFilePath());
        assertEquals(1, countOf(200));
    }

    private long countOf(int userId) {
        return mapper.selectCount(new QueryWrapper<FileFavorite>().eq("user_id", userId));
    }

    private FileFavorite favorite(int userId, int storageId, String path) {
        FileFavorite favorite = new FileFavorite();
        favorite.setUserId(userId);
        favorite.setStorageId(storageId);
        favorite.setFilePath(path);
        favorite.setPathHash("hash" + path);
        favorite.setFileName(path.substring(1));
        favorite.setFileType(FileTypeEnum.FILE);
        favorite.setCreateTime(new Date());
        return favorite;
    }

}