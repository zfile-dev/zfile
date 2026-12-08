package im.zhaojun.zfile.module.user.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import im.zhaojun.zfile.module.storage.cache.ZFileCacheManager;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.favorite.mapper.FileFavoriteMapper;
import im.zhaojun.zfile.module.favorite.model.entity.FileFavorite;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import im.zhaojun.zfile.module.sso.mapper.UserSsoBindingMapper;
import im.zhaojun.zfile.module.sso.model.entity.UserSsoBinding;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.user.event.UserCopyEvent;
import im.zhaojun.zfile.module.user.event.UserDeleteEvent;
import im.zhaojun.zfile.module.user.mapper.AccountEmailCodeMapper;
import im.zhaojun.zfile.module.user.mapper.User2FAMapper;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.mapper.UserPasskeyMapper;
import im.zhaojun.zfile.module.user.mapper.UserPreferenceMapper;
import im.zhaojun.zfile.module.user.mapper.UserStorageSourceMapper;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.entity.AccountEmailCode;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.entity.UserPasskey;
import im.zhaojun.zfile.module.user.model.entity.UserPreference;
import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import im.zhaojun.zfile.module.user.model.request.CopyUserRequest;
import im.zhaojun.zfile.module.user.model.request.SaveUserRequest;
import im.zhaojun.zfile.module.user.model.request.UpdateUserPwdRequest;
import im.zhaojun.zfile.module.user.util.PasswordVerifyUtils;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 用户命令服务，负责写入与缓存失效。
 *
 * @author zhaojun
 */
@Slf4j
@Service
@CacheConfig(cacheNames = UserService.USER_CACHE_KEY)
public class UserCommandService {

    @Resource
    private UserMapper userMapper;

    @Resource
    private UserStorageSourceMapper userStorageSourceMapper;

    @Resource
    private UserSsoBindingMapper userSsoBindingMapper;

    @Resource
    private User2FAMapper user2FAMapper;

    @Resource
    private UserPasskeyMapper userPasskeyMapper;

    @Resource
    private UserPreferenceMapper userPreferenceMapper;

    @Resource
    private AccountEmailCodeMapper accountEmailCodeMapper;

    @Resource
    private FileFavoriteMapper fileFavoriteMapper;

    @Resource
    private UserStorageSourceCommandService userStorageSourceCommandService;

    @Resource
    private UserQueryService userQueryService;

    @Resource
    private ApplicationEventPublisher applicationEventPublisher;

    @Resource
    private ZFileCacheManager zfileCacheManager;

    @Resource
    private SystemConfigService systemConfigService;

    @Resource
    private AuditLogService auditLogService;

    @Resource
    private PasswordPolicyService passwordPolicyService;

    @Resource
    private UserAccountIdentifierService userAccountIdentifierService;

    @Resource
    private User2FAService user2FAService;

    @Resource
    private UserStorageRootPathNormalizer userStorageRootPathNormalizer;

    @Resource
    private ExternalAccountPolicy externalAccountPolicy;

    @Resource
    private UserLicensePolicy userLicensePolicy;

    /**
     * 保存或更新用户。
     *
     * @param   saveUserRequest
     *          用户信息
     *
     * @param   prepared
     *          由 {@link UserService#saveOrUpdate} 在事务外准备的新密码，未修改密码时为 null
     *
     * @return  保存后的用户
     */
    @CacheEvict(allEntries = true)
    @Transactional(rollbackFor = Exception.class)
    public User saveOrUpdate(SaveUserRequest saveUserRequest, PasswordPolicyService.PreparedPassword prepared) {
        boolean create = saveUserRequest.getId() == null;
        User oldUser = create ? null : userMapper.selectById(saveUserRequest.getId());
        User externallyManagedUser = null;
        if (saveUserRequest.getId() != null && externalAccountPolicy.isExternallyManaged(saveUserRequest.getId())) {
            externallyManagedUser = oldUser;
            if (externallyManagedUser == null) {
                throw new BizException(ErrorCode.BIZ_USER_NOT_EXIST);
            }
        }
        String username = externallyManagedUser == null ? saveUserRequest.getUsername() : externallyManagedUser.getUsername();
        String nickname = externallyManagedUser == null ? saveUserRequest.getNickname() : externallyManagedUser.getNickname();
        String normalizedEmail = externallyManagedUser == null
                ? userAccountIdentifierService.normalizeEmail(saveUserRequest.getEmail()) : externallyManagedUser.getEmail();
        userAccountIdentifierService.validateAvailable(
                username, normalizedEmail, saveUserRequest.getId());

        User user = new User();
        user.setId(saveUserRequest.getId());
        user.setUsername(username);
        user.setNickname(nickname);
        user.setEmail(normalizedEmail);
        user.setEmailVerified(externallyManagedUser == null
                ? Boolean.TRUE.equals(saveUserRequest.getEmailVerified()) : externallyManagedUser.getEmailVerified());
        user.setEnable(saveUserRequest.getEnable());
        user.setDefaultPermissions(saveUserRequest.getDefaultPermissions());
        if (prepared != null) {
            // 载入当前密码，确认按其历史准备新密码后密码未被修改
            user.setPassword(oldUser == null ? null : oldUser.getPassword());
            passwordPolicyService.apply(user, prepared);
        }

        normalizeUserStorageRootPaths(saveUserRequest.getUserStorageSourceList(), saveUserRequest.getId(), username);
        if (create) {
            userLicensePolicy.checkCanCreateUser();
            userMapper.insert(user);
        } else {
            userMapper.updateById(user);
        }
        userStorageSourceCommandService.syncByUserId(user.getId(), saveUserRequest.getUserStorageSourceList());
        updateAdminLoginRedirectIfNeeded(saveUserRequest);
        auditLogService.success(create ? AuditLogActionEnum.USER_CREATE : AuditLogActionEnum.USER_UPDATE,
                "USER", user.getId(), user.getUsername(),
                create ? "创建用户" : "更新用户",
                buildUserAuditDetail(oldUser, user, StringUtils.isNotBlank(saveUserRequest.getPassword())));
        return user;
    }

    private void normalizeUserStorageRootPaths(List<UserStorageSource> rows, Integer userId, String username) {
        if (rows == null) {
            return;
        }
        for (UserStorageSource row : rows) {
            if (row == null || row.getStorageSourceId() == null) {
                throw new BizException(ErrorCode.BIZ_STORAGE_USER_PERMISSION_PARAM_INVALID);
            }
            row.setRootPath(userStorageRootPathNormalizer.normalizeForUser(row.getRootPath(), userId, username));
        }
    }

    private void updateAdminLoginRedirectIfNeeded(SaveUserRequest saveUserRequest) {
        if (!Objects.equals(UserConstant.ADMIN_ID, saveUserRequest.getId())
                || saveUserRequest.getAdminLoginRedirect() == null) {
            return;
        }

        SystemConfigDTO systemConfigDTO = new SystemConfigDTO();
        systemConfigDTO.setAdminLoginRedirect(saveUserRequest.getAdminLoginRedirect());
        systemConfigService.updateSystemConfig(systemConfigDTO);
    }

    /**
     * 更新用户启用状态。
     *
     * @param   id
     *          用户 ID
     *
     * @param   enable
     *          是否启用
     */
    @CacheEvict(key = "#id")
    public void updateUserEnable(Integer id, boolean enable) {
        User oldUser = userMapper.selectById(id);
        User user = new User();
        user.setId(id);
        user.setEnable(enable);
        userMapper.updateById(user);
        zfileCacheManager.clearUserEnableStorageSourceCache(id);
        User auditUser = userQueryService.getById(id);
        auditLogService.success(AuditLogActionEnum.USER_UPDATE, "USER", id,
                auditUser == null ? null : auditUser.getUsername(),
                enable ? "启用用户" : "禁用用户",
                AuditValueFormatter.buildChangeDetail(
                        "enable", oldUser == null ? null : oldUser.getEnable(), enable));
    }

    /**
     * 校验能否通过用户管理为指定用户设置本地密码，在准备密码前调用：匿名用户和外部目录限制的用户不能设置。
     *
     * @param   userId
     *          用户 ID，新建用户时为 null
     */
    public void requirePasswordSettable(Integer userId) {
        if (Objects.equals(userId, UserConstant.ANONYMOUS_ID)) {
            throw new BizException(ErrorCode.BIZ_ANONYMOUS_USER_PASSWORD_FORBIDDEN);
        }
        externalAccountPolicy.requirePasswordSettable(userId);
    }

    /**
     * 初始化管理员用户名、密码、权限。
     *
     * @param   username
     *          用户名
     *
     * @param   prepared
     *          事务外按管理员当前状态准备的密码，见 {@link PasswordPolicyService#prepare}
     *
     * @return  是否更新成功
     */
    @CacheEvict(allEntries = true)
    public boolean initAdminUser(String username, PasswordPolicyService.PreparedPassword prepared) {
        User user = requireAdminUser();
        changeAdminUsername(user, username);
        passwordPolicyService.apply(user, prepared);

        Set<String> defaultPermissions = new HashSet<>();
        for (FileOperatorTypeEnum value : FileOperatorTypeEnum.values()) {
            if (!StringUtils.startWith(value.getValue(), "ignore")) {
                defaultPermissions.add(value.getValue());
            }
        }
        user.setDefaultPermissions(defaultPermissions);
        return userMapper.updateById(user) == 1;
    }

    /**
     * 修改指定用户的密码。用户已有本地密码时须校验旧密码；没有本地密码 (如仅通过 SSO 创建) 时直接设置新密码。
     * 只写入密码相关字段，以单条语句完成，仅当密码仍等于校验时读到的值才写入。
     *
     * @param   id
     *          用户 ID
     *
     * @param   updateUserPwdRequest
     *          修改密码请求对象
     */
    @CacheEvict(allEntries = true)
    public void updatePasswordById(Integer id, UpdateUserPwdRequest updateUserPwdRequest) {
        User user = userMapper.selectById(id);
        if (user == null) {
            throw new BizException(ErrorCode.BIZ_USER_NOT_EXIST);
        }
        if (Objects.equals(id, UserConstant.ANONYMOUS_ID)) {
            throw new BizException(ErrorCode.BIZ_ANONYMOUS_USER_PASSWORD_FORBIDDEN);
        }
        externalAccountPolicy.requireLocallyManaged(id);

        if (StringUtils.isNotBlank(user.getPassword()) &&
                !PasswordVerifyUtils.verify(user.getPassword(), user.getSalt(), updateUserPwdRequest.getOldPassword())) {
            throw new BizException(ErrorCode.BIZ_OLD_PASSWORD_ERROR);
        }

        if (!updateUserPwdRequest.getNewPassword().equals(updateUserPwdRequest.getConfirmPassword())) {
            throw new BizException(ErrorCode.BIZ_PASSWORD_NOT_SAME);
        }

        PasswordPolicyService.PreparedPassword prepared =
                passwordPolicyService.prepare(user, updateUserPwdRequest.getNewPassword());
        LambdaUpdateWrapper<User> update = Wrappers.<User>lambdaUpdate()
                .set(User::getPassword, prepared.hash())
                .set(User::getSalt, PasswordVerifyUtils.NO_SALT)
                .set(User::getPasswordUpdateTime, prepared.updateTime())
                .set(User::getPasswordHistory, prepared.historyJson())
                .eq(User::getId, id);
        if (prepared.previousHash() == null) {
            update.isNull(User::getPassword);
        } else {
            update.eq(User::getPassword, prepared.previousHash());
        }
        if (userMapper.update(null, update) != 1) {
            throw new BizException(ErrorCode.BIZ_PASSWORD_CHANGED_CONCURRENTLY);
        }
        auditLogService.success(AuditLogActionEnum.USER_UPDATE, "USER", id, user.getUsername(),
                "更新用户登录信息", passwordChangeDetail());
    }

    /**
     * 密码校验通过后，把库中的哈希替换为当前格式。密码本身没有变化，不更新密码修改时间和历史密码；
     * 仅当库中哈希仍等于校验时读到的值才写入，避免覆盖并发修改的新密码。
     *
     * @param   id
     *          用户 ID
     *
     * @param   verifiedHash
     *          校验时读到的 password 列的值
     *
     * @param   newHash
     *          由同一明文生成的当前格式哈希
     */
    @CacheEvict(allEntries = true)
    public void upgradePasswordHash(Integer id, String verifiedHash, String newHash) {
        userMapper.update(null, Wrappers.<User>lambdaUpdate()
                .set(User::getPassword, newHash)
                .set(User::getSalt, PasswordVerifyUtils.NO_SALT)
                .eq(User::getId, id)
                .eq(User::getPassword, verifiedHash));
    }

    /**
     * 根据 ID 删除用户。
     *
     * @param   id
     *          用户 ID
     */
    @CacheEvict(allEntries = true)
    @Transactional(rollbackFor = Exception.class)
    public void deleteById(Integer id) {
        User user = userMapper.selectById(id);
        if (user == null) {
            throw new BizException(ErrorCode.BIZ_USER_NOT_EXIST);
        }
        if (user.getId() <= UserConstant.ANONYMOUS_ID) {
            throw new BizException(ErrorCode.BIZ_DELETE_BUILT_IN_USER);
        }

        int deleteUserCount = userMapper.deleteById(id);
        log.info("删除用户, userId: {}, deleteCount: {}", id, deleteUserCount);

        int deleteUserStorageSourceCount = userStorageSourceMapper.deleteByUserId(id);
        log.info("删除用户存储策略权限, userId: {}, deleteCount: {}", id, deleteUserStorageSourceCount);

        int deleteSsoBindingCount = userSsoBindingMapper.delete(Wrappers.<UserSsoBinding>lambdaQuery()
                .eq(UserSsoBinding::getUserId, id));
        log.info("删除用户 SSO 外部账号绑定, userId: {}, deleteCount: {}", id, deleteSsoBindingCount);

        deleteUserOwnedData(id);

        applicationEventPublisher.publishEvent(new UserDeleteEvent(user));
        zfileCacheManager.clearUserEnableStorageSourceCache(id);
        auditLogService.success(AuditLogActionEnum.USER_DELETE, "USER", id, user.getUsername(), "删除用户");
    }

    /**
     * 删除只属于该用户的数据：双因素认证密钥、通行密钥、个人偏好、账号邮箱验证码和收藏，账号删除后这些数据不再有读取方。
     *
     * @param   userId
     *          被删除的用户 ID
     */
    private void deleteUserOwnedData(Integer userId) {
        int deleted = user2FAMapper.deleteByUserId(userId);
        deleted += userPasskeyMapper.delete(Wrappers.<UserPasskey>lambdaQuery().eq(UserPasskey::getUserId, userId));
        deleted += userPreferenceMapper.delete(Wrappers.<UserPreference>lambdaQuery()
                .eq(UserPreference::getUserId, userId));
        deleted += accountEmailCodeMapper.delete(Wrappers.<AccountEmailCode>lambdaQuery()
                .eq(AccountEmailCode::getUserId, userId));
        deleted += fileFavoriteMapper.delete(Wrappers.<FileFavorite>lambdaQuery().eq(FileFavorite::getUserId, userId));
        log.info("删除用户登录凭据、个人偏好与收藏, userId: {}, deleteCount: {}", userId, deleted);
    }

    /**
     * 救援式重置管理员用户名和密码。
     *
     * <p>供本机 CLI（{@code zfile reset-admin}）经回环地址调用。密码、2FA 与登录校验配置
     * 在同一事务内更新，成功审计在整体提交后写入，避免审计并发写入打断 SQLite 配置更新。
     *
     * @param   username
     *          新管理员用户名
     *
     * @param   passwordHash
     *          新管理员密码的 {@link PasswordVerifyUtils#hash} 结果，在事务外计算
     */
    @CacheEvict(allEntries = true)
    @Transactional(rollbackFor = Exception.class)
    public void rescueResetAdmin(String username, String passwordHash) {
        checkSystemInstalledForAdminReset();
        User user = requireAdminUser();
        String oldUsername = changeAdminUsername(user, username);
        user.setPassword(passwordHash);
        user.setSalt(PasswordVerifyUtils.NO_SALT);
        user.setPasswordUpdateTime(new Date());
        userMapper.updateById(user);
        user2FAService.disable(UserConstant.ADMIN_ID);
        systemConfigService.resetLoginVerifyMode();

        auditLogService.success(AuditLogActionEnum.USER_UPDATE, "USER", UserConstant.ADMIN_ID, user.getUsername(),
                "救援重置管理员登录信息(CLI)", loginInfoChangeDetail(oldUsername, username));
    }

    private void checkSystemInstalledForAdminReset() {
        if (!Boolean.TRUE.equals(systemConfigService.getSystemConfig().getInstalled())) {
            throw new BizException(ErrorCode.BIZ_SYSTEM_NOT_INIT);
        }
    }

    private User requireAdminUser() {
        User user = userMapper.selectById(UserConstant.ADMIN_ID);
        if (user == null) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "系统异常，管理员用户不存在，请检测数据库或重建数据库。");
        }
        return user;
    }

    /**
     * 校验新用户名未被其他账号占用后写入管理员实体，不落库。
     *
     * @param   admin
     *          管理员用户
     * @param   username
     *          新用户名
     * @return  修改前的用户名
     */
    private String changeAdminUsername(User admin, String username) {
        userAccountIdentifierService.validateAvailable(username, admin.getEmail(), admin.getId());
        String oldUsername = admin.getUsername();
        admin.setUsername(username);
        return oldUsername;
    }

    /**
     * 复制用户。
     *
     * @param   copyUserRequest
     *          复制用户请求
     *
     * @param   prepared
     *          由 {@link UserService#copy} 在事务外准备的新密码，未指定新密码时为 null
     *
     * @return  新用户 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public Integer copy(CopyUserRequest copyUserRequest, PasswordPolicyService.PreparedPassword prepared) {
        String toUsername = copyUserRequest.getToUsername();
        userAccountIdentifierService.validateAvailable(toUsername, null, null);

        Integer fromUserId = copyUserRequest.getFromId();
        User user = userQueryService.getById(fromUserId);
        if (user == null) {
            throw new BizException(ErrorCode.BIZ_USER_NOT_EXIST);
        }

        User account = new User();
        account.setUsername(toUsername);
        account.setNickname(copyUserRequest.getToNickname());
        // 邮箱是用户身份标识且具有唯一约束，新用户须重新绑定并验证邮箱；密码历史不继承，修改时间从复制时算起
        account.setEmailVerified(false);
        account.setPasswordUpdateTime(new Date());
        if (prepared == null) {
            account.setPassword(user.getPassword());
            account.setSalt(user.getSalt());
        } else {
            passwordPolicyService.apply(account, prepared);
        }
        Integer newUserId = insertFromTemplate(fromUserId, account).getId();
        log.info("复制用户成功，源 [id: {}, username: {}, nickname: {}], 复制后 [id: {}, username: {}, nickname: {}]",
                fromUserId, user.getUsername(), user.getNickname(),
                newUserId, account.getUsername(), account.getNickname());

        auditLogService.success(AuditLogActionEnum.USER_COPY, "USER", newUserId, account.getUsername(),
                "复制用户", Map.of("fromUserId", fromUserId, "toUserId", newUserId));
        return newUserId;
    }

    /**
     * 按新用户模板创建无本地密码的 SSO 用户。新用户模板停用表示站点不接受自动建号，此时不创建用户，
     * 报 {@link ErrorCode#BIZ_SSO_JIT_DISABLED}。
     * 外部身份绑定须在调用方同一事务内完成，避免产生无法登录的孤立用户。
     *
     * @param   username
     *          新用户用户名
     * @param   nickname
     *          新用户昵称
     * @param   pendingEmail
     *          待验证邮箱，可为空
     * @return  新用户 ID
     */
    @CacheEvict(allEntries = true)
    @Transactional(rollbackFor = Exception.class)
    public Integer createSsoJitUser(String username, String nickname, String pendingEmail) {
        userAccountIdentifierService.validateAvailable(username, null, null);
        if (!User.isEnabled(userMapper.selectById(UserConstant.NEW_USER_TEMPLATE_ID))) {
            throw new BizException(ErrorCode.BIZ_SSO_JIT_DISABLED);
        }
        User account = new User();
        account.setUsername(username);
        account.setNickname(nickname);
        account.setEmailVerified(false);
        account.setPendingEmail(userAccountIdentifierService.normalizeEmail(pendingEmail));
        Integer newUserId = insertFromTemplate(UserConstant.NEW_USER_TEMPLATE_ID, account).getId();
        auditLogService.success(AuditLogActionEnum.USER_CREATE, "USER", newUserId, username,
                "通过 SSO 自动创建用户");
        return newUserId;
    }

    /**
     * 以模板用户为模板写入新用户，并发布 {@link UserCopyEvent} 复制模板的存储源授权和规则。新用户的启用状态和默认权限取自模板，
     * 模板停用时新用户同样停用、无法登录；用户名、邮箱、密码等其余字段由调用方在 account 中给出。
     * 须在调用方的写事务内调用，后续步骤失败时新用户随事务回滚。
     *
     * @param   templateId
     *          模板用户 ID：新用户模板、LDAP 用户模板或被复制的用户
     *
     * @param   account
     *          新用户，写入后回填 ID
     *
     * @return  写入后的新用户
     */
    public User insertFromTemplate(Integer templateId, User account) {
        userLicensePolicy.checkCanCreateUser();
        User template = userMapper.selectById(templateId);
        if (template == null) {
            throw new BizException(ErrorCode.BIZ_USER_NOT_EXIST);
        }
        account.setId(null);
        account.setEnable(template.getEnable());
        account.setDefaultPermissions(template.getDefaultPermissions() == null
                ? null : new HashSet<>(template.getDefaultPermissions()));
        account.setCreateTime(new Date());
        userMapper.insert(account);
        applicationEventPublisher.publishEvent(new UserCopyEvent(templateId, account.getId()));
        return account;
    }

    /**
     * 检查用户名是否重复。
     *
     * @param   ignoreUserId
     *          忽略的用户 ID
     *
     * @param   username
     *          用户名
     *
     * @return  是否重复
     */
    public boolean checkDuplicateUsername(Integer ignoreUserId, String username) {
        return userMapper.countByUsername(username, ignoreUserId) > 0
                || userMapper.countByEmail(userAccountIdentifierService.normalizeEmail(username), ignoreUserId) > 0;
    }

    private Map<String, Object> buildUserAuditDetail(User oldUser, User newUser, boolean passwordChanged) {
        List<Map<String, Object>> changes = new ArrayList<>();
        AuditValueFormatter.addChange(changes, "username", userValue(oldUser, User::getUsername),
                newUser.getUsername());
        AuditValueFormatter.addChange(changes, "nickname", userValue(oldUser, User::getNickname),
                newUser.getNickname());
        AuditValueFormatter.addChange(changes, "email", userValue(oldUser, User::getEmail), newUser.getEmail());
        AuditValueFormatter.addChange(changes, "emailVerified", userValue(oldUser, User::getEmailVerified),
                newUser.getEmailVerified());
        AuditValueFormatter.addChange(changes, "enable", userValue(oldUser, User::getEnable), newUser.getEnable());
        AuditValueFormatter.addChange(changes, "defaultPermissions", sortedPermissions(oldUser),
                sortedPermissions(newUser));
        if (passwordChanged) {
            changes.add(AuditValueFormatter.buildChange("password",
                    oldUser == null ? null : oldUser.getPassword(), newUser.getPassword()));
        }
        return AuditValueFormatter.buildChangeDetail(changes);
    }

    private Map<String, Object> passwordChangeDetail() {
        return AuditValueFormatter.buildChangeDetail(List.of(
                AuditValueFormatter.buildChange("password", "configured", "updated")));
    }

    private Map<String, Object> loginInfoChangeDetail(String oldUsername, String newUsername) {
        List<Map<String, Object>> changes = new ArrayList<>();
        AuditValueFormatter.addChange(changes, "username", oldUsername, newUsername);
        changes.add(AuditValueFormatter.buildChange("password", "configured", "updated"));
        return AuditValueFormatter.buildChangeDetail(changes);
    }

    private List<String> sortedPermissions(User user) {
        if (user == null || user.getDefaultPermissions() == null) {
            return null;
        }
        return user.getDefaultPermissions().stream().sorted().toList();
    }

    private <T> T userValue(User user, java.util.function.Function<User, T> getter) {
        return user == null ? null : getter.apply(user);
    }

}