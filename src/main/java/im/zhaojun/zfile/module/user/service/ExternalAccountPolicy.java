package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.response.UserDetailResponse;
import im.zhaojun.zfile.module.user.model.result.CheckLoginResult;

import java.util.List;

/**
 * 由外部目录管理的账号的限制：账号资料和登录凭证以外部目录为准，本地不能修改。
 *
 * @author zhaojun
 */
public interface ExternalAccountPolicy {

    /**
     * 账号是否由外部目录管理。
     *
     * @param   userId
     *          用户 ID，可为 null
     * @return  由外部目录管理时返回 true
     */
    boolean isExternallyManaged(Integer userId);

    /**
     * 校验账号资料和登录凭证可在本地修改，由外部目录管理时抛出业务异常。
     *
     * @param   userId
     *          用户 ID
     */
    void requireLocallyManaged(Integer userId);

    /**
     * 校验管理员能为该用户设置本地密码，不允许时抛出业务异常。
     *
     * @param   userId
     *          用户 ID，新建用户时为 null
     */
    default void requirePasswordSettable(Integer userId) {
        if (UserConstant.LDAP_USER_TEMPLATE_ID.equals(userId)) {
            throw new BizException(ErrorCode.BIZ_LDAP_TEMPLATE_PASSWORD_FORBIDDEN);
        }
        if (userId != null) {
            requireLocallyManaged(userId);
        }
    }

    /**
     * 向用户详情写入外部目录管理状态。
     *
     * @param   response
     *          用户详情
     */
    void fillUserDetail(UserDetailResponse response);

    default void fillUserDetails(List<UserDetailResponse> responses) {
        responses.forEach(this::fillUserDetail);
    }

    /**
     * 向登录状态写入当前用户的外部目录管理状态。
     *
     * @param   result
     *          登录状态
     * @param   userId
     *          当前用户 ID
     */
    void fillCheckLogin(CheckLoginResult result, Integer userId);

}