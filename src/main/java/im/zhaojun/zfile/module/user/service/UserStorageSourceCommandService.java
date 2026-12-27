package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.storage.cache.ZFileCacheManager;
import im.zhaojun.zfile.module.storage.service.StorageSourceCapabilityService;
import im.zhaojun.zfile.module.storage.service.StorageSourceCapabilityService.ProxyLimits;
import im.zhaojun.zfile.module.user.mapper.UserStorageSourceMapper;
import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import im.zhaojun.zfile.module.user.model.request.BatchUserPermissionRequest;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static im.zhaojun.zfile.module.user.service.UserStorageSourceService.USER_STORAGE_SOURCE_CACHE_KEY;

/**
 * 用户存储源权限命令服务，负责写入与缓存失效。
 *
 * @author zhaojun
 */
@Slf4j
@Service
@CacheConfig(cacheNames = USER_STORAGE_SOURCE_CACHE_KEY)
public class UserStorageSourceCommandService {

    @Resource
    private UserStorageSourceMapper userStorageSourceMapper;

    @Resource
    private StorageSourceCapabilityService storageSourceCapabilityService;

    @Resource
    private ZFileCacheManager zfileCacheManager;

    @Resource
    private AuditLogService auditLogService;

    /**
     * 删除指定存储策略 ID 的存储策略权限。
     *
     * @param   storageId
     *          存储策略 ID
     * @return  删除的条数
     */
    @CacheEvict(allEntries = true)
    public int deleteByStorageId(Integer storageId) {
        int deleteSize = userStorageSourceMapper.deleteByStorageId(storageId);
        zfileCacheManager.clearUserEnableStorageSourceCache();
        log.info("删除存储源 ID 为 {} 的存储源用户权限 {} 条", storageId, deleteSize);
        return deleteSize;
    }

    /**
     * 存储源视角保存，用于编辑某个存储源不同用户的权限
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   rows
     *          待保存的存储源用户权限行，每行需含 userId
     */
    @CacheEvict(allEntries = true)
    @Transactional(rollbackFor = Exception.class)
    public void saveByStorageId(Integer storageId, List<UserStorageSource> rows) {
        var limits = storageSourceCapabilityService.proxyLimits(storageId);
        Set<Integer> affectedUserIds = new HashSet<>();
        List<Map<String, Object>> changes = new ArrayList<>();
        int insertCount = 0;
        int updateCount = 0;
        for (UserStorageSource row : rows) {
            row.setStorageSourceId(storageId);
            affectedUserIds.add(row.getUserId());
            UserStorageSource existing = userStorageSourceMapper.getByUserIdAndStorageId(row.getUserId(), storageId);
            applyLimits(limits, existing, row);
            appendPermissionChanges(changes, "user[" + row.getUserId() + "]", existing, row);
            if (existing == null) {
                row.setId(null);
                userStorageSourceMapper.insert(row);
                insertCount++;
            } else {
                row.setId(existing.getId());
                userStorageSourceMapper.updateStoragePermissionById(row);
                updateCount++;
            }
        }
        affectedUserIds.forEach(zfileCacheManager::clearUserEnableStorageSourceCache);
        Map<String, Object> detail = AuditValueFormatter.buildChangeDetail(changes);
        detail.put("affectedUserIds", affectedUserIds.stream().sorted().toList());
        detail.put("insertCount", insertCount);
        detail.put("updateCount", updateCount);
        auditLogService.success(AuditLogActionEnum.STORAGE_USER_PERMISSION_UPDATE, "STORAGE", storageId,
                "存储源用户权限", "更新存储源用户权限", detail);
        log.info("存储源视角保存用户权限完成, storageId: {}, 新增: {} 条, 更新: {} 条", storageId, insertCount, updateCount);
    }

    @CacheEvict(allEntries = true)
    @Transactional(rollbackFor = Exception.class)
    public void changePermissions(int storageId, List<Integer> users, BatchUserPermissionRequest request) {
        List<Map<String, Object>> changes = new ArrayList<>();
        for (int start = 0; start < users.size(); start += 400) {
            var ids = users.subList(start, Math.min(start + 400, users.size()));
            var targets = userStorageSourceMapper.selectPermissionTargets(storageId, ids);
            // 不推断缺失的授权根目录，避免把用户意外开放到整个存储源。
            if (!ids.equals(targets.stream().map(UserStorageSource::getUserId).toList())) {
                throw new BizException(ErrorCode.BIZ_CONFLICT, "用户已变更或缺少授权记录，请先核对用户和授予根目录");
            }
            for (UserStorageSource row : targets) {
                Set<String> next = new HashSet<>(sortedPermissions(row));
                switch (request.operation()) {
                    case ADD -> next.addAll(request.permissions());
                    case REMOVE -> next.removeAll(request.permissions());
                    case REPLACE -> next = new HashSet<>(request.permissions());
                }
                String prefix = "user[" + row.getUserId() + "]";
                AuditValueFormatter.addChange(changes, prefix + ".permissions", sortedPermissions(row),
                        next.stream().sorted().toList());
                if (request.enableAccess()) {
                    AuditValueFormatter.addChange(changes, prefix + ".enable", row.getEnable(), true);
                }
                if (next.equals(row.getPermissions()) && (!request.enableAccess() || Boolean.TRUE.equals(row.getEnable()))) {
                    continue;
                }
                row.setPermissions(next);
                if (userStorageSourceMapper.updateOperationPermissions(row, request.enableAccess()) != 1) {
                    throw new BizException(ErrorCode.BIZ_CONFLICT, "授权记录已变更，请刷新后重试");
                }
            }
        }
        users.forEach(zfileCacheManager::clearUserEnableStorageSourceCache);
        Map<String, Object> detail = AuditValueFormatter.buildChangeDetail(changes);
        detail.put("affectedUserIds", users);
        detail.put("operation", request.operation().name());
        auditLogService.success(AuditLogActionEnum.STORAGE_USER_PERMISSION_UPDATE, "STORAGE", storageId,
                "存储源用户权限", "批量调整用户权限", detail);
    }

    /**
     * 用户视角保存，用于编辑某个用户不同存储源的权限
     *
     * @param   userId
     *          用户 ID
     *
     * @param   rows
     *          该用户的全量存储源权限行
     */
    @CacheEvict(allEntries = true)
    @Transactional(rollbackFor = Exception.class)
    public void syncByUserId(Integer userId, List<UserStorageSource> rows) {
        saveUserGrants(userId, rows == null ? Collections.emptyList() : rows, true);
    }

    @CacheEvict(allEntries = true)
    @Transactional(rollbackFor = Exception.class)
    public void mergeByUserId(Integer userId, List<UserStorageSource> rows) {
        saveUserGrants(userId, rows, false);
    }

    private void saveUserGrants(Integer userId, List<UserStorageSource> rows, boolean replaceAll) {
        List<UserStorageSource> existingList = replaceAll
                ? userStorageSourceMapper.selectByUserId(userId)
                : userStorageSourceMapper.selectUserGrants(userId, rows.stream().map(UserStorageSource::getStorageSourceId).toList());
        Map<Integer, UserStorageSource> existingByStorageId = new HashMap<>();
        for (UserStorageSource existing : existingList) {
            existingByStorageId.putIfAbsent(existing.getStorageSourceId(), existing);
        }

        List<Map<String, Object>> changes = new ArrayList<>();

        int insertCount = 0;
        int updateCount = 0;
        for (UserStorageSource row : rows) {
            row.setUserId(userId);
            Integer storageSourceId = row.getStorageSourceId();
            UserStorageSource existing = existingByStorageId.remove(storageSourceId);
            if (!replaceAll || existing != null) {
                applyLimits(storageSourceCapabilityService.proxyLimits(storageSourceId), existing, row);
            }
            appendPermissionChanges(changes, "storage[" + storageSourceId + "]", existing, row);
            if (existing == null) {
                row.setId(null);
                userStorageSourceMapper.insert(row);
                insertCount++;
            } else {
                row.setId(existing.getId());
                userStorageSourceMapper.updateStoragePermissionById(row);
                updateCount++;
            }
        }

        int deleteCount = 0;
        if (replaceAll) {
            for (UserStorageSource existing : existingByStorageId.values()) {
                appendPermissionChanges(changes, "storage[" + existing.getStorageSourceId() + "]", existing, null);
                userStorageSourceMapper.deleteById(existing.getId());
                deleteCount++;
            }
        }

        zfileCacheManager.clearUserEnableStorageSourceCache(userId);
        Map<String, Object> detail = AuditValueFormatter.buildChangeDetail(changes);
        detail.put("insertCount", insertCount);
        detail.put("updateCount", updateCount);
        detail.put("deleteCount", deleteCount);
        auditLogService.success(AuditLogActionEnum.STORAGE_USER_PERMISSION_UPDATE, "USER", userId,
                "用户存储源权限", "更新用户存储源权限", detail);
        log.info("用户视角同步存储源权限完成, userId: {}, 新增: {} 条, 更新: {} 条, 删除: {} 条",
                userId, insertCount, updateCount, deleteCount);
    }

    private void applyLimits(ProxyLimits limits, UserStorageSource existing, UserStorageSource row) {
        row.setProxyLimitSpeed(resolveLimit(limits.download(), row.getProxyLimitSpeed(),
                value(existing, UserStorageSource::getProxyLimitSpeed)));
        row.setProxyUploadLimitSpeed(resolveLimit(limits.upload(), row.getProxyUploadLimitSpeed(),
                value(existing, UserStorageSource::getProxyUploadLimitSpeed)));
    }

    private Integer resolveLimit(Boolean configurable, Integer requested, Integer current) {
        if (configurable == null) {
            return current;
        }
        return configurable ? requested : null;
    }

    private void appendPermissionChanges(List<Map<String, Object>> changes, String prefix,
                                         UserStorageSource oldRow, UserStorageSource newRow) {
        AuditValueFormatter.addChange(changes, prefix + ".enable", value(oldRow, UserStorageSource::getEnable),
                value(newRow, UserStorageSource::getEnable));
        AuditValueFormatter.addChange(changes, prefix + ".rootPath", value(oldRow, UserStorageSource::getRootPath),
                value(newRow, UserStorageSource::getRootPath));
        AuditValueFormatter.addChange(changes, prefix + ".permissions", sortedPermissions(oldRow),
                sortedPermissions(newRow));
        AuditValueFormatter.addChange(changes, prefix + ".proxyLimitSpeed",
                value(oldRow, UserStorageSource::getProxyLimitSpeed),
                value(newRow, UserStorageSource::getProxyLimitSpeed));
        AuditValueFormatter.addChange(changes, prefix + ".proxyUploadLimitSpeed",
                value(oldRow, UserStorageSource::getProxyUploadLimitSpeed),
                value(newRow, UserStorageSource::getProxyUploadLimitSpeed));
    }

    private List<String> sortedPermissions(UserStorageSource row) {
        if (row == null || row.getPermissions() == null) {
            return null;
        }
        return row.getPermissions().stream().sorted().toList();
    }

    private <T> T value(UserStorageSource row,
                        java.util.function.Function<UserStorageSource, T> getter) {
        return row == null ? null : getter.apply(row);
    }

}