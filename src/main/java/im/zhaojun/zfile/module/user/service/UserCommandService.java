package im.zhaojun.zfile.module.user.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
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
import im.zhaojun.zfile.module.storage.cache.ZFileCacheManager;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.user.constant.LoginType;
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
import im.zhaojun.zfile.module.user.model.request.PatchAdminProfileRequest;
import im.zhaojun.zfile.module.user.model.request.PatchUserRequest;
import im.zhaojun.zfile.module.user.model.request.SaveUserRequest;
import im.zhaojun.zfile.module.user.model.request.UpdateUserPwdRequest;
import im.zhaojun.zfile.module.user.service.login.LoginPolicy;
import im.zhaojun.zfile.module.user.service.login.UserLoginPolicyService;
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
    private UserLoginPolicyService loginPolicies;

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
        requireAdminEnabled(saveUserRequest.getId(), saveUserRequest.getEnable());
        boolean create = saveUserRequest.getId() == null;
        User oldUser = create ? null : userMapper.selectById(saveUserRequest.getId());
        boolean externallyManaged = !create && externalAccountPolicy.isExternallyManaged(saveUserRequest.getId());
        if ((externallyManaged || saveUserRequest.isMergeStoragePermissions()) && oldUser == null) {
            throw new BizException(ErrorCode.BIZ_USER_NOT_EXIST);
        }

        User user = new User();
        user.setId(saveUserRequest.getId());
        String policy = saveUserRequest.getLoginPolicy();
        boolean policyChanged = policy != null && (oldUser == null || !policy.equals(oldUser.getLoginPolicy()));
        if (policyChanged) {
            if (externallyManaged || (!create && UserConstant.VIRTUAL_USER_IDS.contains(user.getId()))) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "此账号不支持修改登录方式");
            }
            loginPolicies.validate(policy, false);
            user.setLoginPolicy(policy);
        }
        String effectivePolicy = policy == null && oldUser != null ? oldUser.getLoginPolicy() : policy;
        if (prepared != null && !LoginPolicy.allows(effectivePolicy, LoginType.PASSWORD)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "此账号未允许密码登录");
        }
        boolean preserveEmail = UserConstant.ADMIN_ID.equals(user.getId()) && saveUserRequest.isMergeStoragePermissions()
                && saveUserRequest.getEmail() == null && saveUserRequest.getEmailVerified() == null;
        if (externallyManaged) {
            user.setUsername(oldUser.getUsername());
            user.setNickname(oldUser.getNickname());
            user.setEmail(oldUser.getEmail());
            user.setEmailVerified(oldUser.getEmailVerified());
        } else {
            user.setUsername(saveUserRequest.getUsername());
            user.setNickname(saveUserRequest.getNickname());
            if (!preserveEmail) {
                user.setEmail(userAccountIdentifierService.normalizeEmail(saveUserRequest.getEmail()));
                user.setEmailVerified(Boolean.TRUE.equals(saveUserRequest.getEmailVerified()));
            }
        }
        userAccountIdentifierService.validateAvailable(user.getUsername(), user.getEmail(), user.getId());
        user.setEnable(saveUserRequest.getEnable());
        user.setDefaultPermissions(saveUserRequest.getDefaultPermissions());
        applyPreparedPassword(user, oldUser, prepared);

        List<UserStorageSource> grants = saveUserRequest.getUserStorageSourceList();
        if (grants != null) {
            normalizeUserStorageRootPaths(grants, user.getId(), user.getUsername());
        }
        if (create) {
            userLicensePolicy.checkCanCreateUser();
            if (prepared == null && requiresInitialPassword(policy)) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "新增用户允许密码登录时，请设置密码");
            }
            userMapper.insert(user);
        } else {
            userMapper.updateById(user);
            if (preserveEmail) {
                // 邮箱由独立的验证流程维护，仅为返回值和审计补齐未写入的字段。
                user.setEmail(oldUser.getEmail());
                user.setEmailVerified(oldUser.getEmailVerified());
            }
            if (policyChanged) {
                loginPolicies.changed(user.getId(), policy);
            } else if (UserConstant.ADMIN_ID.equals(user.getId()) && oldUser != null &&
                    Boolean.TRUE.equals(oldUser.getEmailVerified()) && Boolean.FALSE.equals(user.getEmailVerified())) {
                loginPolicies.requireAccess(user.getId());
            }
        }
        if (!saveUserRequest.isMergeStoragePermissions()) {
            userStorageSourceCommandService.syncByUserId(user.getId(), grants);
        } else if (grants != null && !grants.isEmpty()) {
            userStorageSourceCommandService.mergeByUserId(user.getId(), grants);
        } else if (user.getEnable() != null && !Objects.equals(user.getEnable(), oldUser.getEnable())) {
            zfileCacheManager.clearUserEnableStorageSourceCache(user.getId());
        }
        updateAdminLoginRedirectIfNeeded(saveUserRequest.getId(), saveUserRequest.getAdminLoginRedirect());
        auditLogService.success(create ? AuditLogActionEnum.USER_CREATE : AuditLogActionEnum.USER_UPDATE,
                "USER", user.getId(), user.getUsername(),
                create ? "创建用户" : "更新用户",
                buildUserAuditDetail(oldUser, user, StringUtils.isNotBlank(saveUserRequest.getPassword())));
        return user;
    }

    /**
     * 局部更新普通用户。仅写入补丁中显式提供的列；外部托管账号的身份字段会被忽略；授权列表为 null 时保留原授权。
     */
    @CacheEvict(allEntries = true)
    @Transactional(rollbackFor = Exception.class)
    public User patchUser(Integer userId, PatchUserRequest patch, PasswordPolicyService.PreparedPassword prepared) {
        if (userId == null || UserConstant.ADMIN_ID.equals(userId)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST);
        }
        User oldUser = userMapper.selectById(userId);
        if (oldUser == null) {
            throw new BizException(ErrorCode.BIZ_USER_NOT_EXIST);
        }
        boolean externallyManaged = externalAccountPolicy.isExternallyManaged(userId);

        User update = new User();
        update.setId(userId);
        String policy = patch.getLoginPolicy();
        if (policy != null) {
            if (externallyManaged || UserConstant.VIRTUAL_USER_IDS.contains(userId)) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "此账号不支持修改登录方式");
            }
            loginPolicies.validate(policy, false);
            if (!policy.equals(oldUser.getLoginPolicy())) {
                update.setLoginPolicy(policy);
            }
        }
        boolean clearEmail = false;
        if (!externallyManaged) {
            update.setUsername(patch.getUsername());
            update.setNickname(patch.getNickname());
            if (patch.getEmail() != null) {
                String normalizedEmail = userAccountIdentifierService.normalizeEmail(patch.getEmail());
                update.setEmail(normalizedEmail);
                clearEmail = normalizedEmail == null && oldUser.getEmail() != null;
                boolean emailChanged = !Objects.equals(normalizedEmail, oldUser.getEmail());
                if (normalizedEmail == null) {
                    update.setEmailVerified(false);
                } else if (patch.getEmailVerified() != null) {
                    update.setEmailVerified(patch.getEmailVerified());
                } else if (emailChanged) {
                    update.setEmailVerified(false);
                }
            } else {
                update.setEmailVerified(patch.getEmailVerified());
            }
        }
        userAccountIdentifierService.validateAvailable(update.getUsername(), update.getEmail(), userId);
        update.setEnable(patch.getEnable());
        update.setDefaultPermissions(patch.getDefaultPermissions());
        if (prepared != null) {
            LoginPolicy.require(update.getLoginPolicy() == null ? oldUser : update, LoginType.PASSWORD);
        }
        applyPreparedPassword(update, oldUser, prepared);

        String effectiveUsername = update.getUsername() == null ? oldUser.getUsername() : update.getUsername();
        List<UserStorageSource> grants = patch.getUserStorageSourceList();
        if (grants != null) {
            normalizeUserStorageRootPaths(grants, userId, effectiveUsername);
        }
        if (hasUserColumnChanges(update, prepared != null)) {
            int affected = userMapper.updateById(update);
            if (update.getLoginPolicy() != null) {
                if (affected != 1) {
                    throw new BizException(ErrorCode.BIZ_CONFLICT, "用户已变更，请重新加载");
                }
                loginPolicies.changed(userId, policy);
            }
        }
        if (clearEmail) {
            userMapper.update(null, Wrappers.<User>lambdaUpdate()
                    .eq(User::getId, userId)
                    .set(User::getEmail, null));
        }
        if (grants != null && (!grants.isEmpty() || patch.isReplaceStoragePermissions())) {
            patchGrants(userId, grants, patch.isReplaceStoragePermissions());
        } else if (update.getEnable() != null && !Objects.equals(update.getEnable(), oldUser.getEnable())) {
            zfileCacheManager.clearUserEnableStorageSourceCache(userId);
        }
        User saved = userMapper.selectById(userId);
        auditLogService.success(AuditLogActionEnum.USER_UPDATE, "USER", saved.getId(), saved.getUsername(),
                "更新用户", buildUserAuditDetail(oldUser, saved, prepared != null));
        return saved;
    }

    /**
     * 管理员资料补丁只写入显式允许的列，避免并发的账户身份变更被旧快照覆盖。
     * 仅在用户表字段确有变化时记录 USER_UPDATE，存储权限和跳转配置沿用各自的专项审计。
     */
    @CacheEvict(allEntries = true)
    @Transactional(rollbackFor = Exception.class)
    public void patchAdminProfile(PatchAdminProfileRequest patch) {
        User original = requireAdminUser();
        var changes = new ArrayList<Map<String, Object>>();
        User update = new User();
        update.setId(UserConstant.ADMIN_ID);
        if (patch.getNickname() != null) {
            update.setNickname(patch.getNickname());
            AuditValueFormatter.addChange(changes, "nickname", original.getNickname(), update.getNickname());
        }
        if (patch.getDefaultPermissions() != null) {
            update.setDefaultPermissions(patch.getDefaultPermissions());
            AuditValueFormatter.addChange(changes, "defaultPermissions", sortedPermissions(original), sortedPermissions(update));
        }
        if (update.getNickname() != null || update.getDefaultPermissions() != null) {
            userMapper.updateById(update);
        }
        if (patch.getUserStorageSourceList() != null) {
            normalizeUserStorageRootPaths(patch.getUserStorageSourceList(), UserConstant.ADMIN_ID, original.getUsername());
            patchGrants(UserConstant.ADMIN_ID, patch.getUserStorageSourceList(), patch.isReplaceStoragePermissions());
        }
        updateAdminLoginRedirectIfNeeded(UserConstant.ADMIN_ID, patch.getAdminLoginRedirect());
        if (!changes.isEmpty()) {
            auditLogService.success(AuditLogActionEnum.USER_UPDATE, "USER", UserConstant.ADMIN_ID, original.getUsername(),
                    "更新管理员资料", AuditValueFormatter.buildChangeDetail(changes));
        }
    }

    private void patchGrants(Integer userId, List<UserStorageSource> grants, boolean replace) {
        if (replace) {
            userStorageSourceCommandService.syncByUserId(userId, grants);
        } else if (!grants.isEmpty()) {
            userStorageSourceCommandService.mergeByUserId(userId, grants);
        }
    }

    private boolean requiresInitialPassword(String policy) {
        if (policy == null || LoginPolicy.INHERIT.equals(policy)) {
            return Boolean.TRUE.equals(systemConfigService.getSystemConfig().getPasswordLoginEnable());
        }
        return LoginPolicy.allows(policy, LoginType.PASSWORD);
    }

    private void applyPreparedPassword(User target, User oldUser, PasswordPolicyService.PreparedPassword prepared) {
        if (prepared == null) {
            return;
        }
        // 载入当前密码，确认按其历史准备新密码后密码未被修改
        target.setPassword(oldUser == null ? null : oldUser.getPassword());
        passwordPolicyService.apply(target, prepared);
    }

    private boolean hasUserColumnChanges(User update, boolean passwordChanged) {
        return passwordChanged
                || update.getLoginPolicy() != null
                || update.getUsername() != null
                || update.getNickname() != null
                || update.getEmail() != null
                || update.getEmailVerified() != null
                || update.getEnable() != null
                || update.getDefaultPermissions() != null;
    }

    private void normalizeUserStorageRootPaths(List<UserStorageSource> rows, Integer userId, String username) {
        for (UserStorageSource row : rows) {
            if (row == null || row.getStorageSourceId() == null) {
                throw new BizException(ErrorCode.BIZ_STORAGE_USER_PERMISSION_PARAM_INVALID);
            }
            row.setRootPath(userStorageRootPathNormalizer.normalizeForUser(row.getRootPath(), userId, username));
        }
    }

    private void requireAdminEnabled(Integer id, Boolean enable) {
        if (UserConstant.ADMIN_ID.equals(id) && Boolean.FALSE.equals(enable)) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN, "不能禁用内置管理员");
        }
    }

    private void updateAdminLoginRedirectIfNeeded(Integer userId, String adminLoginRedirect) {
        if (!Objects.equals(UserConstant.ADMIN_ID, userId) || adminLoginRedirect == null) {
            return;
        }

        SystemConfigDTO systemConfigDTO = new SystemConfigDTO();
        systemConfigDTO.setAdminLoginRedirect(adminLoginRedirect);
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
        requireAdminEnabled(id, enable);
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
        loginPolicies.requirePassword(user);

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
        user.setLoginPolicy(LoginPolicy.INHERIT);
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
        account.setLoginPolicy(user.getLoginPolicy());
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
     * @param   loginPolicy
     *          已解析到具体应用的登录策略
     * @return  新用户 ID
     */
    @CacheEvict(allEntries = true)
    @Transactional(rollbackFor = Exception.class)
    public Integer createSsoJitUser(String username, String nickname, String pendingEmail, String loginPolicy) {
        userAccountIdentifierService.validateAvailable(username, null, null);
        if (!User.isEnabled(userMapper.selectById(UserConstant.NEW_USER_TEMPLATE_ID))) {
            throw new BizException(ErrorCode.BIZ_SSO_JIT_DISABLED);
        }
        User account = new User();
        account.setUsername(username);
        account.setNickname(nickname);
        account.setEmailVerified(false);
        account.setLoginPolicy(loginPolicy);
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
        if (newUser.getLoginPolicy() != null) {
            AuditValueFormatter.addChange(changes, "loginPolicy", userValue(oldUser, User::getLoginPolicy), newUser.getLoginPolicy());
        }
        if (passwordChanged) {
            changes.add(AuditValueFormatter.buildChange("password",
                    oldUser == null ? null : oldUser.getPassword(), newUser.getPassword()));
        }
        return AuditValueFormatter.buildChangeDetail(changes);
    }

    @CacheEvict(allEntries = true)
    @Transactional(rollbackFor = Exception.class)
    public void updateLoginPolicies(List<Integer> ids, String policy) {
        loginPolicies.validate(policy, false);
        for (Integer id : new HashSet<>(ids)) {
            if (UserConstant.VIRTUAL_USER_IDS.contains(id) || UserConstant.ADMIN_ID.equals(id)) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "批量修改不支持管理员、匿名用户和模板");
            }
            externalAccountPolicy.requireLocallyManaged(id);
            User user = userMapper.selectById(id);
            if (user == null) {
                throw new BizException(ErrorCode.BIZ_USER_NOT_EXIST);
            }
            if (policy.equals(user.getLoginPolicy())) {
                continue;
            }
            if (userMapper.update(null, Wrappers.<User>lambdaUpdate().eq(User::getId, id)
                    .set(User::getLoginPolicy, policy)) != 1) {
                throw new BizException(ErrorCode.BIZ_CONFLICT, "用户已变更，请重新加载");
            }
            loginPolicies.changed(id, policy);
            auditLogService.success(AuditLogActionEnum.USER_UPDATE, "USER", id, user.getUsername(),
                    "调整登录方式", Map.of("loginPolicy", policy));
        }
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