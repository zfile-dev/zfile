package im.zhaojun.zfile.module.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import im.zhaojun.zfile.module.user.model.entity.UserPreference;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 用户个人偏好 Mapper。
 *
 * @author zhaojun
 */
@Mapper
public interface UserPreferenceMapper extends BaseMapper<UserPreference> {

    /**
     * 根据用户 ID 查询偏好列表。
     *
     * @param   userId
     *          用户 ID
     * @return  偏好列表
     */
    @Select("select * from user_preference where user_id = #{userId}")
    List<UserPreference> listByUserId(@Param("userId") Integer userId);

    /**
     * 批量新增或更新用户偏好。
     *
     * @param   preferences
     *          用户偏好列表
     * @return  受影响行数
     */
    int batchUpsert(@Param("preferences") List<UserPreference> preferences);

}