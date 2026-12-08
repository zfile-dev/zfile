package im.zhaojun.zfile.module.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import im.zhaojun.zfile.module.user.model.entity.UserPasskey;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

/**
 * 用户 Passkey 凭证 Mapper
 *
 * @author zhaojun
 */
@Mapper
public interface UserPasskeyMapper extends BaseMapper<UserPasskey> {

    /**
     * 根据用户 ID 查询所有 Passkey
     *
     * @param userId 用户 ID
     * @return Passkey 列表
     */
    List<UserPasskey> listByUserId(@Param("userId") Integer userId);

    /**
     * 根据凭证 ID 查询 Passkey
     *
     * @param credentialId 凭证 ID
     * @return Passkey
     */
    UserPasskey findByCredentialId(@Param("credentialId") String credentialId);

    /**
     * 根据用户 ID 和凭证 ID 删除 Passkey
     *
     * @param userId       用户 ID
     * @param credentialId 凭证 ID
     * @return 删除行数
     */
    int deleteByUserIdAndCredentialId(@Param("userId") Integer userId, @Param("credentialId") String credentialId);

    /**
     * 按 WebAuthn 签名计数规则记录一次通过验证的断言：新计数为 0 时仅在已存计数也为 0（认证器不支持计数，
     * 如同步 Passkey）时更新最后使用时间；新计数大于 0 时仅在大于已存计数时写入新计数和最后使用时间。
     *
     * @param   credentialId
     *          凭证 ID
     *
     * @param   userId
     *          用户 ID
     *
     * @param   signCount
     *          本次断言的签名计数
     *
     * @param   lastUsedAt
     *          最后使用时间
     *
     * @return  更新行数；0 表示凭证不存在、不属于该用户，或已存计数不满足上述规则
     */
    int updateSignCountAndLastUsedAt(@Param("credentialId") String credentialId,
                                     @Param("userId") Integer userId,
                                     @Param("signCount") Long signCount,
                                     @Param("lastUsedAt") Date lastUsedAt);

    /**
     * 统计用户绑定的 Passkey 数量
     *
     * @param userId 用户 ID
     * @return 数量
     */
    int countByUserId(@Param("userId") Integer userId);

}