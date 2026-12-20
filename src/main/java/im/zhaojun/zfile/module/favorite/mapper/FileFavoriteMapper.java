package im.zhaojun.zfile.module.favorite.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import im.zhaojun.zfile.module.favorite.model.dto.FavoriteStorageCount;
import im.zhaojun.zfile.module.favorite.model.entity.FileFavorite;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Result;
import org.apache.ibatis.annotations.Results;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * @author zhaojun
 */
@Mapper
public interface FileFavoriteMapper extends BaseMapper<FileFavorite> {

    /** SQLite 按完整路径建唯一索引；其他数据库以路径 MD5 建索引。查询始终返回存储源内的绝对路径。 */
    @Select("""
            <script>
            SELECT id, file_path FROM file_favorite
            WHERE user_id = #{userId} AND storage_id = #{storageId}
            <choose>
                <when test="_databaseId == 'sqlite'">
                    AND file_path IN
                    <foreach collection="paths" item="path" open="(" close=")" separator=",">#{path}</foreach>
                </when>
                <otherwise>
                    AND path_hash IN
                    <foreach collection="hashes" item="hash" open="(" close=")" separator=",">#{hash}</foreach>
                </otherwise>
            </choose>
            </script>
            """)
    @Results(@Result(column = "file_path", property = "filePath"))
    List<FileFavorite> findByAbsolutePaths(@Param("userId") Integer userId, @Param("storageId") Integer storageId,
                                          @Param("paths") List<String> paths, @Param("hashes") List<String> hashes);

    @Select("""
            SELECT id, file_path FROM file_favorite
            WHERE user_id = #{userId} AND storage_id = #{storageId}
            LIMIT #{limit}
            """)
    @Results(@Result(column = "file_path", property = "filePath"))
    List<FileFavorite> findLimitedByStorage(@Param("userId") Integer userId, @Param("storageId") Integer storageId,
                                            @Param("limit") int limit);

    @Select("""
            select storage_id, count(*) as favorite_count
            from file_favorite
            where user_id = #{userId}
            group by storage_id
            """)
    @Results({
            @Result(column = "storage_id", property = "storageId"),
            @Result(column = "favorite_count", property = "count")
    })
    List<FavoriteStorageCount> selectStorageCountsByUserId(@Param("userId") Integer userId);

}