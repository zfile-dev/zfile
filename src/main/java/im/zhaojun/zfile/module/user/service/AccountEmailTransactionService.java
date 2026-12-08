package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import im.zhaojun.zfile.module.registration.service.EmailCodeEngine;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import jakarta.annotation.Resource;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;

import java.util.Map;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 用户邮箱绑定事务服务，由 {@link AccountEmailService} 校验后调用。
 */
@Service
public class AccountEmailTransactionService {

    @Resource
    private UserMapper userMapper;

    @Resource
    private AccountEmailCodeService accountEmailCodeService;

    @Resource
    private AuditLogService auditLogService;

    /**
     * 消费已校验的验证码并绑定邮箱。
     *
     * @param   userId
     *          当前用户 ID
     * @param   email
     *          规范化后的待绑定邮箱
     * @param   verifiedPassword
     *          校验当前密码时读到的密码哈希；期间密码被修改时拒绝绑定
     * @param   verifiedCode
     *          已校验的验证码及本次发送信息
     */
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(cacheNames = UserService.USER_CACHE_KEY, allEntries = true)
    public void bind(Integer userId, String email, String verifiedPassword,
                     EmailCodeEngine.VerifiedCode verifiedCode) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.BIZ_USER_NOT_EXIST);
        }
        if (!Objects.equals(user.getPassword(), verifiedPassword)) {
            throw new BizException(ErrorCode.BIZ_PASSWORD_CHANGED_CONCURRENTLY);
        }
        accountEmailCodeService.consume(verifiedCode);
        String oldEmail = user.getEmail();
        Boolean oldEmailVerified = user.getEmailVerified();
        user.setEmail(email);
        user.setEmailVerified(true);
        userMapper.updateById(user);
        userMapper.update(null, Wrappers.<User>update()
                .eq("id", userId)
                .set("pending_email", null));
        List<Map<String, Object>> changes = new ArrayList<>();
        AuditValueFormatter.addChange(changes, "email", oldEmail, email);
        AuditValueFormatter.addChange(changes, "emailVerified", oldEmailVerified, true);
        auditLogService.success(AuditLogActionEnum.USER_UPDATE, "USER", userId, user.getUsername(),
                "用户绑定邮箱", AuditValueFormatter.buildChangeDetail(changes));
    }

}