package im.zhaojun.zfile.core.config.security.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import im.zhaojun.zfile.core.config.security.model.SaTokenData;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * Sa-Token 登录会话持久化 Mapper。
 *
 * @author zhaojun
 */
@Mapper
public interface SaTokenDataMapper extends BaseMapper<SaTokenData> {

    /**
     * 删除已过期的 Sa-Token 数据。
     *
     * @param   now
     *          当前时间戳，单位毫秒
     * @return  删除数量
     */
    @Delete("delete from sa_token_data where expire_time != -1 and expire_time <= #{now}")
    int deleteExpired(@Param("now") long now);

}