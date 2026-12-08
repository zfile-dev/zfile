package im.zhaojun.zfile.module.registration.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import im.zhaojun.zfile.module.registration.model.entity.RegistrationEmailCode;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Date;

@Mapper
public interface RegistrationEmailCodeMapper extends BaseMapper<RegistrationEmailCode> {

    RegistrationEmailCode findByEmail(@Param("email") String email);

    /**
     * 创建或覆盖待发送验证码。
     *
     * @param   email
     *          标准化邮箱
     * @param   requestToken
     *          本次发送标识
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
    int upsertPending(@Param("email") String email,
                      @Param("requestToken") String requestToken,
                      @Param("codeHash") String codeHash,
                      @Param("codeSalt") String codeSalt,
                      @Param("expiresAt") Date expiresAt,
                      @Param("requestIp") String requestIp,
                      @Param("lastSendAt") Date lastSendAt);

    /**
     * 激活指定发送请求的验证码。
     *
     * @param   email
     *          标准化邮箱
     * @param   requestToken
     *          本次发送标识
     * @return  影响行数
     */
    int activate(@Param("email") String email, @Param("requestToken") String requestToken);

    /**
     * 使指定发送请求的验证码失效。
     *
     * @param   email
     *          标准化邮箱
     * @param   requestToken
     *          本次发送标识
     * @return  影响行数
     */
    int invalidate(@Param("email") String email, @Param("requestToken") String requestToken);

    int incrementAttempt(@Param("id") Integer id, @Param("requestToken") String requestToken,
                         @Param("maxAttempts") int maxAttempts);

    /**
     * 原子消费有效验证码。
     *
     * @param   id
     *          验证码记录 ID
     * @param   requestToken
     *          校验时的发送标识
     * @param   consumedAt
     *          消费时间
     * @return  影响行数
     */
    int consume(@Param("id") Integer id, @Param("requestToken") String requestToken,
                @Param("consumedAt") Date consumedAt);

    int countRecentByIp(@Param("requestIp") String requestIp, @Param("since") Date since);

}