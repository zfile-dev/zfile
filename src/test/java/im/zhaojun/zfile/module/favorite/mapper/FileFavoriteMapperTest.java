package im.zhaojun.zfile.module.favorite.mapper;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import im.zhaojun.zfile.module.favorite.model.dto.FavoriteStorageCount;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("收藏存储源聚合查询")
class FileFavoriteMapperTest {

    @TempDir
    private Path tempDir;

    @Test
    @DisplayName("真实 SQL 按用户和来源计数，包含文件与文件夹")
    void countsFavoritesByUserAndStorage() throws Exception {
        SqlSessionFactory factory = createFactory();
        try (var session = factory.openSession()) {
            FileFavoriteMapper mapper = session.getMapper(FileFavoriteMapper.class);
            Map<Integer, Long> counts = mapper.selectStorageCountsByUserId(100).stream()
                    .collect(Collectors.toMap(FavoriteStorageCount::getStorageId, FavoriteStorageCount::getCount));

            assertEquals(Map.of(10, 2L, 20, 1L), counts);
            assertTrue(mapper.selectStorageCountsByUserId(300).isEmpty());
        }
    }

    private SqlSessionFactory createFactory() throws Exception {
        var dataSource = new UnpooledDataSource("org.sqlite.JDBC",
                "jdbc:sqlite:" + tempDir.resolve("favorites.db"), null, null);
        try (var connection = dataSource.getConnection();
             var statement = connection.createStatement()) {
            statement.executeUpdate("""
                    create table file_favorite (
                        user_id integer not null,
                        storage_id integer not null,
                        file_type varchar(20) not null
                    )
                    """);
            statement.executeUpdate("""
                    insert into file_favorite (user_id, storage_id, file_type)
                    values (100, 10, 'FILE'), (100, 10, 'FOLDER'), (100, 20, 'FILE'),
                           (200, 10, 'FILE'), (200, 30, 'FOLDER')
                    """);
        }
        var configuration = new MybatisConfiguration();
        configuration.setEnvironment(new Environment("favorite-counts", new JdbcTransactionFactory(), dataSource));
        configuration.addMapper(FileFavoriteMapper.class);
        return new MybatisSqlSessionFactoryBuilder().build(configuration);
    }

}