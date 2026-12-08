package im.zhaojun.zfile.module.user.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.entity.User;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

/**
 * 用户数量授权策略扩展点。免费版与开源版最多支持 5 个业务用户，捐赠版 Pro / Max 授权不限制；
 * 既有超额用户不受影响，仅阻止继续新增或复制。
 *
 * @author zhaojun
 */
public interface UserLicensePolicy {

    int FREE_MAX_USERS = 5;

    /**
     * 校验当前授权是否允许新增业务用户；达到上限时抛出业务异常。
     */
    void checkCanCreateUser();

    /**
     * 获取当前授权允许的最大业务用户数，不限制时返回 null。
     *
     * @return  最大业务用户数或 null
     */
    Integer getMaxUsers();

    /**
     * 统计当前业务用户数（排除匿名、新用户模板、LDAP 模板等虚拟用户）。
     *
     * @return  业务用户数
     */
    long countBusinessUsers();

    @Component
    class Default implements UserLicensePolicy {

        @Resource
        private UserMapper userMapper;

        @Override
        public void checkCanCreateUser() {
            Integer maxUsers = getMaxUsers();
            if (maxUsers != null && countBusinessUsers() >= maxUsers) {
                throw new BizException(ErrorCode.BIZ_LICENSE_USER_LIMIT_EXCEEDED);
            }
        }

        @Override
        public Integer getMaxUsers() {
            return FREE_MAX_USERS;
        }

        @Override
        public long countBusinessUsers() {
            Long count = userMapper.selectCount(Wrappers.<User>lambdaQuery()
                    .notIn(User::getId, UserConstant.VIRTUAL_USER_IDS));
            return count == null ? 0L : count;
        }

    }

}