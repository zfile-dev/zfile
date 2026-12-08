package im.zhaojun.zfile.module.storage.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;


/**
 * 存储源拓展设置 Mapper 接口
 *
 * @author zhaojun
 */
@Mapper
public interface StorageSourceConfigMapper extends BaseMapper<StorageSourceConfig> {

    /**
     * 根据存储源 ID 查询存储源拓展配置, 并按照存储源 id 排序
     *
     * @param   storageId
     *          存储源 ID
     *
     * @return  存储源拓展配置列表
     */
    List<StorageSourceConfig> findByStorageIdOrderById(@Param("storageId") Integer storageId);


    /**
     * 根据存储源 ID 删除存储源拓展配置
     *
     * @param   storageId
     *          存储源 ID
     *
     * @return  删除记录数
     */
    int deleteByStorageId(@Param("storageId") Integer storageId);


    /**
     * 更新存储源指定参数的值
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   name
     *          参数名
     *
     * @param   value
     *          参数值
     *
     * @return  更新记录数
     */
    int updateValueByStorageIdAndName(@Param("storageId") Integer storageId, @Param("name") String name, @Param("value") String value);

}