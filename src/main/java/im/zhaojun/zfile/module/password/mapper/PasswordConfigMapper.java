package im.zhaojun.zfile.module.password.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import im.zhaojun.zfile.module.password.model.entity.PasswordConfig;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 存储源密码配置表 Mapper 接口
 *
 * @author zhaojun
 */
@Mapper
public interface PasswordConfigMapper extends BaseMapper<PasswordConfig> {

    /** SQLite 写事务已串行；其他数据库锁住父行以串行化同一存储源的整组替换。 */
    @Select("select id from storage_source where id = #{storageId}")
    @Select(value = "select id from storage_source where id = #{storageId} for update", databaseId = "mysql")
    @Select(value = "select id from storage_source where id = #{storageId} for update", databaseId = "postgresql")
    Integer lockStorage(@Param("storageId") Integer storageId);

    /**
     * 根据存储源 ID 获取密码规则配置
     *
     * @param   storageId
     *          存储源 ID
     *
     * @return  存储源密码规则配置列表
     */
    List<PasswordConfig> findByStorageId(@Param("storageId") Integer storageId);


    /**
     * 根据存储源 ID 删除密码规则配置
     *
     * @param   storageId
     *          存储源 ID
     *
     * @return  删除记录数
     */
    int deleteByStorageId(@Param("storageId") Integer storageId);

}