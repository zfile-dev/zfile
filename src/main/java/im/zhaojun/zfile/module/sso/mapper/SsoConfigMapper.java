package im.zhaojun.zfile.module.sso.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import im.zhaojun.zfile.module.sso.model.entity.SsoConfig;
import im.zhaojun.zfile.module.sso.model.response.SsoLoginItemResponse;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 单点登录配置表的 Mapper 接口
 *
 * @author OnEvent
 */
@Mapper
public interface SsoConfigMapper extends BaseMapper<SsoConfig> {

    List<SsoConfig> findAll();

    List<SsoLoginItemResponse> findAllLoginItems();

    SsoConfig findByProvider(@Param("provider") String provider);

    int countByProvider(@Param("provider") String provider, @Param("ignoreId") Integer ignoreId);

    /**
     * 更新 SSO 配置排序值。
     *
     * @param   id
     *          SSO 配置 ID
     * @param   orderNum
     *          排序值
     * @return  更新条数
     */
    int updateOrderNum(@Param("id") Integer id, @Param("orderNum") int orderNum);

    /**
     * 查询新配置应使用的排序值。
     *
     * @return  当前最大排序值加一
     */
    int selectNextOrderNum();

    void resetDirectorySchedule(@Param("id") Integer id);

    void deleteDirectoryHistory(@Param("id") Integer id);

}