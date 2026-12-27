package im.zhaojun.zfile.module.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface UserMapper extends BaseMapper<User> {

    record LoginSummary(Integer userId, int passkeyCount, boolean twoFaEnabled) {

    }

    List<LoginSummary> listLoginSummaries(@Param("userIds") List<Integer> userIds);

    Integer findIdByUsername(@Param("username") String username);

    /**
     * 根据已验证邮箱查询用户 ID。
     *
     * @param   email
     *          标准化邮箱
     * @return  用户 ID
     */
    Integer findIdByVerifiedEmail(@Param("email") String email);

    int countByUsername(@Param("username") String username, @Param("ignoreId") Integer ignoreId);

    int countByEmail(@Param("email") String email, @Param("ignoreId") Integer ignoreId);

}