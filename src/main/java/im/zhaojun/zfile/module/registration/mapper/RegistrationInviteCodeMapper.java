package im.zhaojun.zfile.module.registration.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import im.zhaojun.zfile.module.registration.model.entity.RegistrationInviteCode;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Date;

@Mapper
public interface RegistrationInviteCodeMapper extends BaseMapper<RegistrationInviteCode> {

    /**
     * 在批次和邀请码均有效且仍有额度时原子消费一次。
     *
     * @param   id
     *          邀请码 ID
     * @param   now
     *          消费时间
     * @return  影响行数
     */
    int consume(@Param("id") Integer id, @Param("now") Date now);

}