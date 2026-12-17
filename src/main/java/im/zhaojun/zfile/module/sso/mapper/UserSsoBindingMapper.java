package im.zhaojun.zfile.module.sso.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import im.zhaojun.zfile.module.sso.model.entity.UserSsoBinding;
import im.zhaojun.zfile.module.sso.model.response.UserSsoBindingResponse;
import im.zhaojun.zfile.module.sso.model.response.UserSsoProvider;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

/**
 * 用户 SSO 绑定 Mapper。
 */
@Mapper
public interface UserSsoBindingMapper extends BaseMapper<UserSsoBinding> {

    /**
     * 按服务商配置和 subject 查询绑定。
     *
     * @param   ssoConfigId
     *          SSO 配置 ID
     * @param   subject
     *          外部 subject
     * @return  绑定
     */
    UserSsoBinding findByConfigIdAndSubject(@Param("ssoConfigId") Integer ssoConfigId,
                                            @Param("subject") String subject);

    /**
     * 按用户和服务商配置查询绑定。
     *
     * @param   userId
     *          用户 ID
     * @param   ssoConfigId
     *          SSO 配置 ID
     * @return  绑定
     */
    UserSsoBinding findByUserIdAndConfigId(@Param("userId") Integer userId,
                                           @Param("ssoConfigId") Integer ssoConfigId);

    List<UserSsoProvider> listProvidersByUserIds(@Param("userIds") List<Integer> userIds);

    /**
     * 查询用户绑定详情。
     *
     * @param   userId
     *          用户 ID
     * @return  绑定详情列表
     */
    List<UserSsoBindingResponse> listDetailsByUserId(@Param("userId") Integer userId);

    /**
     * 统计用户绑定数。
     *
     * @param   userId
     *          用户 ID
     * @return  绑定数
     */
    int countByUserId(@Param("userId") Integer userId);

    /**
     * 统计除指定绑定外仍可用的 SSO 登录凭证。
     *
     * @param   userId
     *          用户 ID
     * @param   excludeId
     *          排除的绑定 ID
     * @return  可用绑定数
     */
    int countEnabledOtherBindings(@Param("userId") Integer userId, @Param("excludeId") Integer excludeId);

    /**
     * 统计配置关联绑定数。
     *
     * @param   ssoConfigId
     *          SSO 配置 ID
     * @return  绑定数
     */
    int countByConfigId(@Param("ssoConfigId") Integer ssoConfigId);

    /**
     * 删除属于指定用户的绑定。
     *
     * @param   id
     *          绑定 ID
     * @param   userId
     *          用户 ID
     * @return  删除行数
     */
    int deleteByIdAndUserId(@Param("id") Integer id, @Param("userId") Integer userId);

    /**
     * 更新绑定展示信息和最近登录时间。
     *
     * @param   id
     *          绑定 ID
     * @param   externalUsername
     *          外部用户名
     * @param   externalEmail
     *          外部邮箱
     * @param   displayName
     *          显示名称
     * @param   updatedAt
     *          更新时间
     * @return  更新行数
     */
    int updateLoginInfo(@Param("id") Integer id,
                        @Param("externalUsername") String externalUsername,
                        @Param("externalEmail") String externalEmail,
                        @Param("displayName") String displayName,
                        @Param("updatedAt") Date updatedAt);

    /**
     * 更新最近登录时间。
     *
     * @param   id
     *          绑定 ID
     * @param   lastLoginAt
     *          最近登录时间
     * @return  更新行数
     */
    int updateLastLoginAt(@Param("id") Integer id, @Param("lastLoginAt") Date lastLoginAt);

}