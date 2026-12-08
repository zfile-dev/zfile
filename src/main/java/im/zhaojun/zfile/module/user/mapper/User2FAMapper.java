package im.zhaojun.zfile.module.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import im.zhaojun.zfile.module.user.model.entity.User2FA;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 用户双因素认证 Mapper
 *
 * @author zhaojun
 */
@Mapper
public interface User2FAMapper extends BaseMapper<User2FA> {

    /**
     * 根据用户 ID 查询 2FA 配置
     *
     * @param   userId
     *          用户 ID
     *
     * @return  2FA 配置
     */
    User2FA findByUserId(@Param("userId") Integer userId);

    /**
     * 根据用户 ID 删除 2FA 配置
     *
     * @param   userId
     *          用户 ID
     *
     * @return  删除行数
     */
    int deleteByUserId(@Param("userId") Integer userId);

}