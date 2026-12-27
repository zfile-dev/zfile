package im.zhaojun.zfile.module.user.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.CollectionUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.permission.service.PermissionCatalogService;
import im.zhaojun.zfile.module.storage.event.StorageSourceCopyEvent;
import im.zhaojun.zfile.module.storage.event.StorageSourceDeleteEvent;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceMapper;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceAllParamDTO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.service.StorageSourceCapabilityService;
import im.zhaojun.zfile.module.storage.service.StorageSourceQueryService;
import im.zhaojun.zfile.module.user.event.UserCopyEvent;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.mapper.UserStorageSourceMapper;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.dto.StorageUserPermissionItemDTO;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import im.zhaojun.zfile.module.user.model.request.BatchUserPermissionRequest;
import im.zhaojun.zfile.module.user.model.request.BatchUserPermissionRequest.Operation;
import im.zhaojun.zfile.module.user.model.request.SaveStorageUserPermissionRequest;
import im.zhaojun.zfile.module.user.model.response.StorageUserPermissionResponse;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
public class UserStorageSourceService {

    public static final String USER_STORAGE_SOURCE_CACHE_KEY = "userStorageSource";

    @Resource
    private UserMapper userMapper;

    @Resource
    private StorageSourceMapper storageSourceMapper;

    @Resource
    private StorageSourceQueryService storageSourceQueryService;

    @Resource
    private UserStorageSourceMapper userStorageSourceMapper;

    @Resource
    private UserStorageSourceQueryService userStorageSourceQueryService;

    @Resource
    private UserStorageSourceCommandService userStorageSourceCommandService;

    @Resource
    private StorageSourceCapabilityService storageSourceCapabilityService;

    @Resource
    private UserStorageRootPathNormalizer userStorageRootPathNormalizer;

    @Resource
    private UserQueryService userQueryService;

    @Resource
    private UserStorageRootPathResolver userStorageRootPathResolver;


    /**
     * 查询用户在指定存储源上的权限，见 {@link UserStorageSourceQueryService#getByUserIdAndStorageId}。
     */
    public UserStorageSource getByUserIdAndStorageId(Integer userId, Integer storageId) {
        return userStorageSourceQueryService.getByUserIdAndStorageId(userId, storageId);
    }

    /**
     * 查询用户在存储源上的授权根路径；用户未授权该存储源或未设置根路径时返回 "/"。
     *
     * @param   userId
     *          用户 ID
     *
     * @param   storageId
     *          存储源 ID
     *
     * @return  授权根路径
     */
    public String getRootPathOrRoot(Integer userId, Integer storageId) {
        UserStorageSource userStorageSource = getByUserIdAndStorageId(userId, storageId);
        if (userStorageSource == null || StringUtils.isEmpty(userStorageSource.getRootPath())) {
            return StringUtils.SLASH;
        }
        return userStorageSource.getRootPath();
    }

    /**
     * 见 {@link UserStorageSourceQueryService#existsCustomProxyLimitSpeedByStorageId}。
     */
    public boolean existsCustomProxyLimitSpeedByStorageId(Integer storageId) {
        return userStorageSourceQueryService.existsCustomProxyLimitSpeedByStorageId(storageId);
    }

    /**
     * 判断当前登录用户在指定存储策略是否有指定操作的权限
     *
     * @param   storageId
     *          存储策略 ID
     *
     * @param   operatorTypeEnum
     *          操作类型
     *
     * @return  当前登录用户在指定存储策略是否有指定操作的权限
     */
    public boolean hasCurrentUserStorageOperatorPermission(Integer storageId, FileOperatorTypeEnum operatorTypeEnum) {
        if (storageId == null || operatorTypeEnum == null) {
            return false;
        }
        UserStorageSource userStorageSource = getByUserIdAndStorageId(ZFileAuthUtil.getCurrentUserId(), storageId);
        return hasPermission(userStorageSource, operatorTypeEnum);
    }

    /**
     * 判断当前登录用户在指定存储源的授权已启用，且包含指定操作权限。不校验用户本身的启用状态。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   operatorTypeEnum
     *          操作类型
     *
     * @return  未登录、授权不存在或未启用、权限集合不含该操作时返回 false
     */
    public boolean hasCurrentUserEnabledStorageOperatorPermission(Integer storageId,
                                                                  FileOperatorTypeEnum operatorTypeEnum) {
        Integer currentUserId = ZFileAuthUtil.getCurrentUserId();
        if (currentUserId == null) {
            return false;
        }
        UserStorageSource userStorageSource = getByUserIdAndStorageId(currentUserId, storageId);
        if (userStorageSource == null || !Boolean.TRUE.equals(userStorageSource.getEnable())) {
            return false;
        }
        return hasPermission(userStorageSource, operatorTypeEnum);
    }

    /**
     * 校验当前用户是否有指定存储源的指定操作权限（包含用户启用状态、存储源授权状态、具体权限的完整校验）
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   operatorTypeEnum
     *          操作类型，若为 null 则仅校验存储源是否可访问
     *
     * @return  是否允许访问
     */
    public boolean checkCurrentUserPermission(Integer storageId, FileOperatorTypeEnum operatorTypeEnum) {
        User currentUser = ZFileAuthUtil.getCurrentUser();
        if (!User.isEnabled(currentUser)) {
            return false;
        }

        Integer currentUserId = currentUser.getId();
        if (currentUserId == null) {
            return false;
        }

        UserStorageSource userStorageSource = getByUserIdAndStorageId(currentUserId, storageId);
        if (userStorageSource == null) {
            return false;
        }

        Boolean enable = userStorageSource.getEnable();
        if (enable == null || !enable) {
            return false;
        }

        if (operatorTypeEnum == null || operatorTypeEnum == FileOperatorTypeEnum.AVAILABLE) {
            return true;
        }

        return hasPermission(userStorageSource, operatorTypeEnum);
    }

    /**
     * 判断指定用户在指定存储策略是否有指定操作的权限（分享模式下按分享者判断）
     */
    public boolean hasUserStorageOperatorPermission(Integer userId, Integer storageId, FileOperatorTypeEnum operatorTypeEnum) {
        if (userId == null) {
            return hasCurrentUserStorageOperatorPermission(storageId, operatorTypeEnum);
        }
        UserStorageSource userStorageSource = getByUserIdAndStorageId(userId, storageId);
        return hasPermission(userStorageSource, operatorTypeEnum);
    }

    /**
     * 判断指定用户能否在存储源上用 OnlyOffice 编辑并保存文档。编辑结果通过上传覆盖原文件，因此需同时具备在线编辑和上传权限。
     *
     * @param   userId
     *          用户 ID
     *
     * @param   storageId
     *          存储源 ID
     *
     * @return  同时具备在线编辑和上传权限时返回 true
     */
    public boolean hasOnlyOfficeEditPermission(Integer userId, Integer storageId) {
        return hasUserStorageOperatorPermission(userId, storageId, FileOperatorTypeEnum.ONLYOFFICE_EDIT)
                && hasUserStorageOperatorPermission(userId, storageId, FileOperatorTypeEnum.UPLOAD);
    }

    private static boolean hasPermission(UserStorageSource userStorageSource, FileOperatorTypeEnum operatorTypeEnum) {
        if (userStorageSource == null || userStorageSource.getPermissions() == null) {
            return false;
        }
        return userStorageSource.getPermissions().contains(operatorTypeEnum.getValue());
    }


    /**
     * 获取当前登录用户在指定存储策略的权限支持情况，数据结构为 Map，Key 为权限名称，Value 为布尔值表示是否支持
     *
     * @param   storageId
     *          存储策略 ID
     *
     * @return  当前登录用户在指定存储策略的权限支持情况
     */
    public HashMap<String, Boolean> getCurrentUserPermissionMapByStorageId(Integer storageId) {
        Integer currentUserId = ZFileAuthUtil.getCurrentUserId();
        UserStorageSource userStorageSource = getByUserIdAndStorageId(currentUserId, storageId);
        return buildPermissionMap(userStorageSource);
    }


    /**
     * 获取指定用户在指定存储源下的权限映射表
     */
    public HashMap<String, Boolean> getPermissionMapByUserIdAndStorageId(Integer userId, Integer storageId) {
        if (userId == null || storageId == null) {
            return buildPermissionMap(null);
        }
        UserStorageSource userStorageSource = getByUserIdAndStorageId(userId, storageId);
        return buildPermissionMap(userStorageSource);
    }


    private HashMap<String, Boolean> buildPermissionMap(UserStorageSource userStorageSource) {
        HashMap<String, Boolean> map = new HashMap<>();
        Set<String> permissions = userStorageSource != null ? userStorageSource.getPermissions() : null;
        for (FileOperatorTypeEnum operatorTypeEnum : FileOperatorTypeEnum.values()) {
            map.put(operatorTypeEnum.getValue(), permissions != null && permissions.contains(operatorTypeEnum.getValue()));
        }
        return map;
    }


    /**
     * 新增存储源时，按各用户的默认权限为该存储源添加授权；默认权限为空的用户得到未启用的授权。
     *
     * @param   storageId
     *          存储源 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void addDefaultPermissionsForAllUsersInStorageSource(Integer storageId) {
        log.info("为存储源添加默认权限, storageId: {}", storageId);
        List<User> users = userMapper.selectList(null);
        for (User user : users) {
            Set<String> defaultPermissions = user.getDefaultPermissions();
            UserStorageSource userStorageSource = new UserStorageSource();
            userStorageSource.setUserId(user.getId());
            userStorageSource.setStorageSourceId(storageId);
            userStorageSource.setRootPath(StringUtils.SLASH);
            userStorageSource.setPermissions(defaultPermissions);
            userStorageSource.setEnable(CollectionUtils.isNotEmpty(defaultPermissions));
            userStorageSourceMapper.insert(userStorageSource);
            log.info("为用户添加存储源的默认权限: username: {}, storageId: {}, defaultPermissions: {}", user.getUsername(), storageId, defaultPermissions);
        }
    }


    /**
     * 存储源视角：获取指定存储源下全部用户的权限明细。没有授权记录的用户按其默认权限回显。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @return  存储源视角权限分配回显
     */
    public StorageUserPermissionResponse getStoragePermissionDetail(Integer storageId) {
        StorageSource storageSource = storageSourceMapper.selectById(storageId);
        if (storageSource == null) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_FOUND);
        }

        var limits = storageSourceCapabilityService.proxyLimits(storageId);

        StorageSourceAllParamDTO storageParam = storageSourceQueryService.findDTOById(storageId).getStorageSourceAllParam();

        Map<Integer, UserStorageSource> existingByUserId = userStorageSourceMapper.selectByStorageId(storageId).stream()
                .collect(Collectors.toMap(UserStorageSource::getUserId, Function.identity(), (a, b) -> a));

        List<User> users = userMapper.selectList(Wrappers.<User>lambdaQuery().orderByAsc(User::getId));
        List<StorageUserPermissionItemDTO> itemList = new ArrayList<>(users.size());
        for (User user : users) {
            UserStorageSource existing = existingByUserId.get(user.getId());
            StorageUserPermissionItemDTO.StorageUserPermissionItemDTOBuilder builder = StorageUserPermissionItemDTO.builder()
                    .userId(user.getId())
                    .username(user.getUsername())
                    .nickname(user.getNickname())
                    .builtin(user.getId() != null && user.getId() <= UserConstant.ANONYMOUS_ID);
            if (existing != null) {
                builder.rootPath(existing.getRootPath())
                        .enable(existing.getEnable())
                        .proxyLimitSpeed(existing.getProxyLimitSpeed())
                        .proxyUploadLimitSpeed(existing.getProxyUploadLimitSpeed())
                        .permissions(existing.getPermissions());
            } else {
                Set<String> defaultPermissions = user.getDefaultPermissions();
                builder.rootPath(StringUtils.SLASH)
                        .enable(CollectionUtils.isNotEmpty(defaultPermissions))
                        .proxyLimitSpeed(null)
                        .proxyUploadLimitSpeed(null)
                        .permissions(defaultPermissions);
            }
            itemList.add(builder.build());
        }

        return StorageUserPermissionResponse.builder()
                .storageSourceId(storageId)
                .storageSourceName(storageSource.getName())
                .searchEnable(Boolean.TRUE.equals(storageSource.getSearchEnable()))
                .proxyDownloadLimitConfigurable(limits.download())
                .proxyUploadLimitConfigurable(limits.upload())
                .storageProxyLimitSpeed(storageParam.getProxyLimitSpeed())
                .storageProxyUploadLimitSpeed(storageParam.getProxyUploadLimitSpeed())
                .userPermissionList(itemList)
                .build();
    }


    @Transactional(rollbackFor = Exception.class)
    public void batchChangePermissions(BatchUserPermissionRequest request) {
        if (!PermissionCatalogService.ACTIVE_PERMISSIONS.containsAll(request.permissions())
                || (request.operation() != Operation.REPLACE && request.permissions().isEmpty())
                || (request.operation() == Operation.REMOVE && request.enableAccess())) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "请选择有效的操作权限");
        }
        List<Integer> users = request.userIds().stream().distinct().sorted().toList();
        if (users.stream().anyMatch(id -> id <= UserConstant.ANONYMOUS_ID)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "仅可批量调整普通用户的权限");
        }
        for (int storageId : request.storageIds().stream().distinct().sorted().toList()) {
            if (storageSourceMapper.selectById(storageId) == null) {
                throw new BizException(ErrorCode.BIZ_STORAGE_NOT_FOUND, "存储源已删除，请刷新后重试");
            }
            userStorageSourceCommandService.changePermissions(storageId, users, request);
        }
    }

    /**
     * 批量建立或替换普通用户的完整授权。提交的根目录及限速不能因目标已删除或不支持而被静默丢弃。
     */
    @Transactional(rollbackFor = Exception.class)
    public void saveOrdinaryUserPermissions(SaveStorageUserPermissionRequest request) {
        var items = request.getUserPermissionList();
        if (CollectionUtils.isEmpty(items)) {
            throw new BizException(ErrorCode.BIZ_STORAGE_USER_PERMISSION_PARAM_INVALID, "请至少指定一名用户");
        }
        int storageId = request.getStorageSourceId();
        if (storageSourceMapper.selectById(storageId) == null) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_FOUND);
        }
        var limits = storageSourceCapabilityService.proxyLimits(storageId);
        for (var item : items) {
            if (item.getUserId() <= UserConstant.ANONYMOUS_ID || !PermissionCatalogService.ACTIVE_PERMISSIONS.containsAll(item.getPermissions())) {
                throw new BizException(ErrorCode.BIZ_STORAGE_USER_PERMISSION_PARAM_INVALID, "请选择普通用户和有效的操作权限");
            }
            limits.requireSupported(item.getProxyLimitSpeed() != null, item.getProxyUploadLimitSpeed() != null);
        }
        var users = items.stream().map(SaveStorageUserPermissionRequest.Item::getUserId).distinct().sorted().toList();
        if (users.size() != items.size()) {
            throw new BizException(ErrorCode.BIZ_STORAGE_USER_PERMISSION_PARAM_INVALID, "用户 ID 不能重复");
        }
        for (int start = 0; start < users.size(); start += 400) {
            var ids = users.subList(start, Math.min(start + 400, users.size()));
            if (userMapper.selectCount(Wrappers.<User>lambdaQuery().in(User::getId, ids)) != ids.size()) {
                throw new BizException(ErrorCode.BIZ_USER_NOT_EXIST);
            }
        }
        saveStoragePermission(request);
    }

    /**
     * 存储源视角：保存指定存储源下的用户权限。
     *
     * @param   request
     *          保存请求
     */
    public void saveStoragePermission(SaveStorageUserPermissionRequest request) {
        Integer storageId = request.getStorageSourceId();
        List<SaveStorageUserPermissionRequest.Item> items = request.getUserPermissionList();
        if (items == null || items.isEmpty()) {
            return;
        }

        List<UserStorageSource> rows = new ArrayList<>(items.size());
        for (SaveStorageUserPermissionRequest.Item item : items) {
            if (item == null || item.getUserId() == null) {
                throw new BizException(ErrorCode.BIZ_STORAGE_USER_PERMISSION_PARAM_INVALID, "用户 ID 不能为空");
            }
            String rootPath = item.getRootPath();
            String username = null;
            if (UserConstant.NEW_USER_TEMPLATE_ID.equals(item.getUserId()) && rootPath != null && rootPath.contains("${")) {
                User user = userQueryService.getById(item.getUserId());
                if (user == null) {
                    throw new BizException(ErrorCode.BIZ_USER_NOT_EXIST);
                }
                username = user.getUsername();
            }
            rootPath = userStorageRootPathNormalizer.normalizeForUser(rootPath, item.getUserId(), username);

            UserStorageSource row = new UserStorageSource();
            row.setUserId(item.getUserId());
            row.setStorageSourceId(storageId);
            row.setRootPath(rootPath);
            row.setEnable(BooleanUtils.isTrue(item.getEnable()));
            row.setPermissions(item.getPermissions() == null ? Collections.emptySet() : item.getPermissions());
            row.setProxyLimitSpeed(item.getProxyLimitSpeed());
            row.setProxyUploadLimitSpeed(item.getProxyUploadLimitSpeed());
            rows.add(row);
        }

        userStorageSourceCommandService.saveByStorageId(storageId, rows);
    }


    /**
     * 监听存储源删除事件，根据存储源 id 删除相关的用户权限
     *
     * @param   storageSourceDeleteEvent
     *          存储源删除事件
     */
    @EventListener
    public void onStorageSourceDelete(StorageSourceDeleteEvent storageSourceDeleteEvent) {
        Integer storageId = storageSourceDeleteEvent.getId();
        int updateRows = userStorageSourceCommandService.deleteByStorageId(storageId);
        log.info("删除存储源 [id {}, name: {}, type: {}] 时，关联删除存储源用户权限 {} 条",
                storageId,
                storageSourceDeleteEvent.getName(),
                storageSourceDeleteEvent.getType().getDescription(),
                updateRows);
    }


    /**
     * 监听存储源复制事件, 复制存储源时, 复制用户的存储源权限
     *
     * @param   storageSourceCopyEvent
     *          存储源复制事件
     */
    @EventListener
    public void onStorageSourceCopy(StorageSourceCopyEvent storageSourceCopyEvent) {
        Integer fromId = storageSourceCopyEvent.getFromId();
        Integer newId = storageSourceCopyEvent.getNewId();

        List<UserStorageSource> userStorageSourceList = userStorageSourceMapper.selectByStorageId(fromId);

        userStorageSourceList.forEach(userStorageSource -> {
            UserStorageSource newUserStorageSource = new UserStorageSource();
            BeanUtils.copyProperties(userStorageSource, newUserStorageSource);
            newUserStorageSource.setId(null);
            newUserStorageSource.setStorageSourceId(newId);
            userStorageSourceMapper.insert(newUserStorageSource);
        });

        log.info("复制存储源 ID 为 {} 的存储源用户权限设置到存储源 ID 为 {} 成功, 共 {} 条", fromId, newId, userStorageSourceList.size());
    }


    /**
     * 监听用户复制事件, 复制用户时, 复制原用户的存储源权限到新用户.
     * <p>
     * 从新用户模板复制时把根路径变量固化为新用户的实际路径；实际目录由建号入口在事务提交后通过
     * {@link UserRootDirectoryService#initializeTemplateRootDirectories} 创建。
     *
     * @param   userCopyEvent
     *          用户复制事件
     */
    @EventListener
    public void onUserCopy(UserCopyEvent userCopyEvent) {
        Integer fromId = userCopyEvent.getFromId();
        Integer newId = userCopyEvent.getNewId();

        List<UserStorageSource> userStorageSourceList = userStorageSourceMapper.selectExistingStorageGrants(fromId);

        for (UserStorageSource userStorageSource : userStorageSourceList) {
            UserStorageSource newUserStorageSource = new UserStorageSource();
            BeanUtils.copyProperties(userStorageSource, newUserStorageSource);
            newUserStorageSource.setId(null);
            newUserStorageSource.setUserId(newId);
            if (UserConstant.NEW_USER_TEMPLATE_ID.equals(fromId)
                    && newUserStorageSource.getRootPath() != null
                    && newUserStorageSource.getRootPath().contains("${")) {
                User targetUser = userQueryService.getById(newId);
                if (targetUser == null) {
                    throw new BizException(ErrorCode.BIZ_USER_NOT_EXIST);
                }
                userStorageRootPathNormalizer.normalizeTemplate(newUserStorageSource.getRootPath(), targetUser.getUsername());
                newUserStorageSource.setRootPath(
                        userStorageRootPathResolver.resolveTemplate(newUserStorageSource.getRootPath(), newId));
            }
            userStorageSourceMapper.insert(newUserStorageSource);
        }

        log.info("复制 ID 为 {} 的存储源用户权限设置到用户 ID 为 {} 成功, 共 {} 条", fromId, newId, userStorageSourceList.size());
    }

}