package im.zhaojun.zfile.module.user.service;

import cn.hutool.core.util.ObjUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.sso.mapper.UserSsoBindingMapper;
import im.zhaojun.zfile.module.sso.model.response.UserSsoProvider;
import im.zhaojun.zfile.module.storage.service.StorageSourceCapabilityService;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.mapper.UserPasskeyMapper;
import im.zhaojun.zfile.module.user.mapper.UserStorageSourceMapper;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.dto.UserStorageSourceDetailDTO;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.request.*;
import im.zhaojun.zfile.module.user.model.response.UserDetailResponse;
import im.zhaojun.zfile.module.user.model.response.UserOptionResponse;
import im.zhaojun.zfile.module.user.service.login.LoginPolicy;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;

@Slf4j
@Service
public class UserService {

    public static final String USER_CACHE_KEY = "user";

    @Resource
    private UserMapper userMapper;

    @Resource
    private UserStorageSourceMapper userStorageSourceMapper;

    @Resource
    private UserPasskeyMapper userPasskeyMapper;

    @Resource
    private UserSsoBindingMapper userSsoBindingMapper;

    @Resource
    private StorageSourceCapabilityService storageSourceCapabilityService;

    @Resource
    private User2FAService user2FAService;

    @Resource
    private ExternalAccountPolicy externalAccountPolicy;

    @Resource
    private UserQueryService userQueryService;

    @Resource
    private UserCommandService userCommandService;

    @Resource
    private PasswordPolicyService passwordPolicyService;

    @Resource
    private SystemConfigService systemConfigService;

    @Resource
    private UserRootDirectoryService userRootDirectoryService;

    @Resource
    private UserSessionService userSessionService;

    @Resource
    private UserLicensePolicy userLicensePolicy;

    /**
     * 批量查询用户并按用户 ID 建立映射，忽略 null ID 与不存在的用户。
     *
     * @param   ids
     *          用户 ID 集合
     *
     * @return  用户 ID 到用户的映射
     */
    public Map<Integer, User> mapByIds(Collection<Integer> ids) {
        Set<Integer> distinctIds = new HashSet<>();
        for (Integer id : ids) {
            if (id != null) {
                distinctIds.add(id);
            }
        }
        if (distinctIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Integer, User> userMap = new HashMap<>();
        for (User user : userMapper.selectByIds(distinctIds)) {
            userMap.put(user.getId(), user);
        }
        return userMap;
    }

    /**
     * 根据用户名获取用户
     *
     * @param   username
     *          用户名
     *
     * @return  用户
     */
    public User getByUsername(String username) {
        Integer userId = userQueryService.getIdByUsername(username);
        if (userId == null) {
            return null;
        }
        return userQueryService.getById(userId);
    }


    /**
     * 根据用户 ID 获取用户详细信息，包含用户的基本信息和用户与存储策略的关联关系.
     *
     * @param   userId
     *          用户 ID
     *
     * @return  用户详细信息
     */
    public UserDetailResponse getUserDetailById(Integer userId) {
        User user = userQueryService.getById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.BIZ_USER_NOT_EXIST);
        }
        SystemConfigDTO systemConfig = systemConfigService.getSystemConfig();
        UserDetailResponse userDetail = assembleUserDetail(user, userSsoBindingMapper.listProvidersByUserIds(List.of(userId)),
                userStorageSourceMapper.getDTOListByUserIds(List.of(userId)), userPasskeyMapper.countByUserId(userId),
                user2FAService.isEnabled(userId), systemConfig);
        externalAccountPolicy.fillUserDetail(userDetail);
        if (isAdmin(userId)) {
            userDetail.setAdminLoginRedirect(systemConfig.getAdminLoginRedirect());
        }
        return userDetail;
    }


    private UserDetailResponse assembleUserDetail(User user, List<UserSsoProvider> providers,
                                                  List<UserStorageSourceDetailDTO> userStorageListByUserId,
                                                  int passkeys, boolean twoFaEnabled, SystemConfigDTO systemConfig) {
        userStorageListByUserId.forEach(userStorageSource -> {
            Integer storageSourceId = userStorageSource.getStorageSourceId();
            var limits = storageSourceCapabilityService.proxyLimits(storageSourceId);
            userStorageSource.setProxyDownloadLimitConfigurable(limits.download());
            userStorageSource.setProxyUploadLimitConfigurable(limits.upload());
        });

        return UserDetailResponse.builder()
                .id(user.getId())
                .username(user.getUsername())
                .nickname(user.getNickname())
                .email(user.getEmail())
                .loginPolicy(user.getLoginPolicy())
                .emailVerified(user.getEmailVerified())
                .pendingEmail(user.getPendingEmail())
                .enable(user.getEnable())
                .createTime(user.getCreateTime())
                .userStorageSourceList(userStorageListByUserId)
                .defaultPermissions(user.getDefaultPermissions())
                .twoFaEnabled(twoFaEnabled)
                .passkeyCount(passkeys)
                .availableLoginMethods(LoginPolicy.available(user, systemConfig, passkeys, providers))
                .ssoBindingCount(providers.size())
                .ssoProviders(providers)
                .build();
    }


    /**
     * 根据查询条件查询用户列表
     *
     * @param   queryObj
     *          查询条件对象
     *
     * @return  用户列表
     */
    public List<UserDetailResponse> listUserDetail(QueryUserRequest queryObj) {
        List<UserDetailResponse> userDetailResponseList = new ArrayList<>();

        LambdaQueryWrapper<User> queryWrapper = new LambdaQueryWrapper<User>()
                .eq(ObjUtil.isNotEmpty(queryObj.getEnable()), User::getEnable, queryObj.getEnable())
                .ge(ObjUtil.isNotEmpty(queryObj.getDateFrom()), User::getCreateTime, queryObj.getDateFrom())
                .le(ObjUtil.isNotEmpty(queryObj.getDateTo()), User::getCreateTime, queryObj.getDateTo());
        if (StrUtil.isNotBlank(queryObj.getKeyword())) {
            String keyword = queryObj.getKeyword().trim();
            queryWrapper.and(wrapper -> wrapper.like(User::getUsername, keyword)
                    .or().like(User::getNickname, keyword)
                    .or().like(User::getEmail, keyword));
        }

        boolean sortAsc = Boolean.TRUE.equals(queryObj.getSortAsc());
        switch (queryObj.getSortField()) {
            case "username" -> queryWrapper.orderBy(true, sortAsc, User::getUsername);
            case "enable" -> queryWrapper.orderBy(true, sortAsc, User::getEnable);
            case "createTime" -> queryWrapper.orderBy(true, sortAsc, User::getCreateTime);
            default -> queryWrapper.orderBy(true, sortAsc, User::getId);
        }

        List<User> users = userMapper.selectList(queryWrapper);

        if (users.isEmpty()) {
            return userDetailResponseList;
        }

        SystemConfigDTO systemConfig = systemConfigService.getSystemConfig();
        for (int start = 0; start < users.size(); start += 400) {
            var batch = users.subList(start, Math.min(start + 400, users.size()));
            var ids = batch.stream().map(User::getId).toList();
            Map<Integer, List<UserSsoProvider>> providers = new HashMap<>();
            for (var provider : userSsoBindingMapper.listProvidersByUserIds(ids)) {
                providers.computeIfAbsent(provider.userId(), key -> new ArrayList<>()).add(provider);
            }
            Map<Integer, List<UserStorageSourceDetailDTO>> storages = new HashMap<>();
            for (var storage : userStorageSourceMapper.getDTOListByUserIds(ids)) {
                if (!Boolean.TRUE.equals(queryObj.getHideDisabledStorage()) || Boolean.TRUE.equals(storage.getEnable())) {
                    storages.computeIfAbsent(storage.getUserId(), key -> new ArrayList<>()).add(storage);
                }
            }
            Map<Integer, UserMapper.LoginSummary> summaries = new HashMap<>();
            for (var summary : userMapper.listLoginSummaries(ids)) {
                summaries.put(summary.userId(), summary);
            }
            List<UserDetailResponse> details = new ArrayList<>(batch.size());
            for (User user : batch) {
                Integer id = user.getId();
                var summary = summaries.get(id);
                if (summary == null) {
                    throw new BizException(ErrorCode.BIZ_USER_NOT_EXIST);
                }
                details.add(assembleUserDetail(user, providers.getOrDefault(id, List.of()), storages.getOrDefault(id, List.of()),
                        summary.passkeyCount(), summary.twoFaEnabled(), systemConfig));
            }
            externalAccountPolicy.fillUserDetails(details);
            userDetailResponseList.addAll(details);
        }
        return userDetailResponseList;
    }

    public List<UserOptionResponse> listUserOptions() {
        return userMapper.selectList(new LambdaQueryWrapper<User>()
                        .select(User::getId, User::getUsername, User::getNickname, User::getEmail, User::getEnable)
                        .orderByAsc(User::getId))
                .stream()
                .map(user -> new UserOptionResponse(user.getId(), user.getUsername(), user.getNickname(),
                        user.getEmail(), user.getEnable()))
                .toList();
    }


    /**
     * 保存或更新用户。设置密码时按用户当前的密码历史准备新密码；修改已有用户的密码后按安全配置注销该用户的其他会话。
     *
     * @param   saveUserRequest
     *          用户信息
     *
     * @return  保存后的用户
     */
    public User saveOrUpdate(SaveUserRequest saveUserRequest) {
        if (saveUserRequest.getId() == null) {
            userLicensePolicy.checkCanCreateUser();
        }
        PasswordPolicyService.PreparedPassword prepared = preparePasswordIfPresent(
                saveUserRequest.getId(), saveUserRequest.getPassword());
        User saved = userCommandService.saveOrUpdate(saveUserRequest, prepared);
        if (prepared != null && saveUserRequest.getId() != null) {
            userSessionService.logoutAfterPasswordChange(saveUserRequest.getId());
        }
        return saved;
    }

    public User patchUser(Integer userId, PatchUserRequest patch) {
        PasswordPolicyService.PreparedPassword prepared = preparePasswordIfPresent(userId, patch.getPassword());
        User saved = userCommandService.patchUser(userId, patch, prepared);
        if (prepared != null) {
            userSessionService.logoutAfterPasswordChange(userId);
        }
        return saved;
    }

    private PasswordPolicyService.PreparedPassword preparePasswordIfPresent(Integer userId, String rawPassword) {
        if (StringUtils.isBlank(rawPassword)) {
            return null;
        }
        userCommandService.requirePasswordSettable(userId);
        User current = userId == null ? null : userMapper.selectById(userId);
        return passwordPolicyService.prepare(current == null ? new User() : current, rawPassword);
    }


    /**
     * 按管理员当前状态校验并准备初始化密码。
     *
     * @param   password
     *          明文密码
     *
     * @return  准备写入的密码，交给 {@link UserCommandService#initAdminUser}
     */
    public PasswordPolicyService.PreparedPassword prepareAdminPassword(String password) {
        User admin = userMapper.selectById(UserConstant.ADMIN_ID);
        return passwordPolicyService.prepare(admin == null ? new User() : admin, password);
    }

    /**
     * 修改指定用户的密码，见 {@link UserCommandService#updatePasswordById}；成功后按安全配置注销该用户的其他会话。
     *
     * @param   id
     *          用户 ID
     *
     * @param   updateUserPwdRequest
     *          修改密码请求对象
     */
    public void updatePasswordById(Integer id, UpdateUserPwdRequest updateUserPwdRequest) {
        userCommandService.updatePasswordById(id, updateUserPwdRequest);
        userSessionService.logoutAfterPasswordChange(id);
    }


    /**
     * 判断用户是否为内置管理员（ID 等于 {@link UserConstant#ADMIN_ID}）
     *
     * @param   id
     *          用户 ID
     *
     * @return  是否是管理员
     */
    public boolean isAdmin(Integer id) {
        return ObjUtil.equal(UserConstant.ADMIN_ID, id);
    }


    /**
     * 复制用户。从新用户模板复制时，事务提交后创建用户目录，创建失败的原因记录在日志中。
     *
     * @param   copyUserRequest
     *          复制用户请求
     *
     * @return  新用户 ID
     */
    public Integer copy(CopyUserRequest copyUserRequest) {
        userLicensePolicy.checkCanCreateUser();
        PasswordPolicyService.PreparedPassword prepared = StringUtils.isNotEmpty(copyUserRequest.getToPassword())
                ? passwordPolicyService.prepare(new User(), copyUserRequest.getToPassword()) : null;
        Integer newUserId = userCommandService.copy(copyUserRequest, prepared);
        if (UserConstant.NEW_USER_TEMPLATE_ID.equals(copyUserRequest.getFromId())) {
            userRootDirectoryService.initializeTemplateRootDirectories(newUserId);
        }
        return newUserId;
    }

}