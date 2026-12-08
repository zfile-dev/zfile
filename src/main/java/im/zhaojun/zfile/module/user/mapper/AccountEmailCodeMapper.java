package im.zhaojun.zfile.module.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import im.zhaojun.zfile.module.user.model.entity.AccountEmailCode;
import im.zhaojun.zfile.module.user.model.enums.AccountEmailCodePurpose;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Date;

@Mapper
public interface AccountEmailCodeMapper extends BaseMapper<AccountEmailCode> {

    /**
     * 查询指定用户、用途的验证码记录。
     *
     * @param   purpose
     *          验证用途
     * @param   userId
     *          用户 ID
     * @return  验证码记录
     */
    AccountEmailCode find(@Param("purpose") AccountEmailCodePurpose purpose,
                          @Param("userId") Integer userId);

    /**
     * 创建或覆盖待发送验证码。
     *
     * @param   purpose
     *          验证用途
     * @param   userId
     *          用户 ID
     * @param   email
     *          标准化邮箱
     * @param   requestToken
     *          发送标识
     * @param   codeHash
     *          验证码摘要
     * @param   codeSalt
     *          验证码盐值
     * @param   expiresAt
     *          过期时间
     * @param   requestIp
     *          请求 IP
     * @param   lastSendAt
     *          发送时间
     * @return  影响行数
     */
    int upsertPending(@Param("purpose") AccountEmailCodePurpose purpose,
                      @Param("userId") Integer userId,
                      @Param("email") String email,
                      @Param("requestToken") String requestToken,
                      @Param("codeHash") String codeHash,
                      @Param("codeSalt") String codeSalt,
                      @Param("expiresAt") Date expiresAt,
                      @Param("requestIp") String requestIp,
                      @Param("lastSendAt") Date lastSendAt);

    /**
     * 将待发送验证码激活。
     *
     * @param   purpose
     *          验证用途
     * @param   userId
     *          用户 ID
     * @param   requestToken
     *          发送标识
     * @return  影响行数
     */
    int activate(@Param("purpose") AccountEmailCodePurpose purpose,
                 @Param("userId") Integer userId,
                 @Param("requestToken") String requestToken);

    /**
     * 将发送失败的验证码作废。
     *
     * @param   purpose
     *          验证用途
     * @param   userId
     *          用户 ID
     * @param   requestToken
     *          发送标识
     * @return  影响行数
     */
    int invalidate(@Param("purpose") AccountEmailCodePurpose purpose,
                   @Param("userId") Integer userId,
                   @Param("requestToken") String requestToken);

    /**
     * 增加失败次数并在达到上限时作废。
     *
     * @param   id
     *          记录 ID
     * @param   requestToken
     *          校验时的发送标识
     * @param   maxAttempts
     *          最大失败次数
     * @return  影响行数
     */
    int incrementAttempt(@Param("id") Integer id, @Param("requestToken") String requestToken,
                         @Param("maxAttempts") int maxAttempts);

    /**
     * 原子消费验证码。
     *
     * @param   id
     *          记录 ID
     * @param   requestToken
     *          校验时的发送标识
     * @param   consumedAt
     *          消费时间
     * @return  影响行数
     */
    int consume(@Param("id") Integer id, @Param("requestToken") String requestToken,
                @Param("consumedAt") Date consumedAt);

    /**
     * 统计 IP 最近发送的不同账号验证码记录数。
     *
     * @param   requestIp
     *          请求 IP
     * @param   since
     *          起始时间
     * @return  记录数
     */
    int countRecentByIp(@Param("requestIp") String requestIp, @Param("since") Date since);

}