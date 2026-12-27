package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.storage.cache.ZFileCacheManager;
import im.zhaojun.zfile.module.storage.event.StorageSourceCopyEvent;
import im.zhaojun.zfile.module.storage.event.StorageSourceDeleteEvent;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceMapper;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.request.admin.CopyStorageSourceRequest;
import im.zhaojun.zfile.module.storage.model.request.admin.UpdateStorageSortRequest;
import im.zhaojun.zfile.module.storage.model.request.base.SaveStorageSourceRequest;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 存储源事务服务，负责事务内纯数据库操作。
 *
 * @author zhaojun
 */
@Slf4j
@Service
@CacheConfig(cacheNames = "storageSource")
public class StorageSourceTransactionService {

    @Resource
    private StorageSourceMapper storageSourceMapper;

    @Resource
    private StorageSourcePersistenceService storageSourcePersistenceService;

    @Resource
    private StorageSourceConfigService storageSourceConfigService;

    @Resource
    private UserStorageSourceService userStorageSourceService;

    @Resource
    private ApplicationEventPublisher applicationEventPublisher;

    @Resource
    private ZFileCacheManager zfileCacheManager;

    @Resource
    private AuditLogService auditLogService;

    @Resource
    private StorageSourceLicensePolicy storageSourceLicensePolicy;

    /**
     * 交换存储源排序。
     *
     * @param   updateStorageSortRequestList
     *          更新排序请求列表
     */
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(allEntries = true)
    public void updateStorageSort(List<UpdateStorageSortRequest> updateStorageSortRequestList) {
        Map<Integer, Integer> currentOrder = new HashMap<>();
        for (StorageSource storage : storageSourceMapper.findAllOrderByOrderNum()) {
            currentOrder.put(storage.getId(), storage.getOrderNum());
        }
        List<Map<String, Object>> changes = new ArrayList<>();
        for (int i = 0; i < updateStorageSortRequestList.size(); i++) {
            UpdateStorageSortRequest item = updateStorageSortRequestList.get(i);
            if (item == null || item.getId() == null || !currentOrder.containsKey(item.getId())) {
                throw new BizException(ErrorCode.BIZ_CONFLICT, "存储源不存在或重复，请刷新列表后重新排序");
            }
            Integer oldOrder = currentOrder.remove(item.getId());
            if (!Objects.equals(i, oldOrder)) {
                log.info("变更存储源 {} 顺序号为 {}", item.getId(), i);
                storageSourceMapper.updateSetOrderNumById(i, item.getId());
                changes.add(AuditValueFormatter.buildChange(
                        "storage[" + item.getId() + "].orderNum", oldOrder, i));
            }
        }
        if (!changes.isEmpty()) {
            zfileCacheManager.clearUserEnableStorageSourceCache();
            auditLogService.success(AuditLogActionEnum.STORAGE_SORT, "STORAGE", null,
                    "存储源排序", "调整存储源排序", AuditValueFormatter.buildChangeDetail(changes));
        }
    }

    /**
     * 保存存储源数据（事务内，仅数据库操作）。
     *
     * @param   storageSource
     *          存储源实体
     *
     * @param   saveStorageSourceRequest
     *          存储源请求
     *
     * @param   isSave
     *          是否新增
     *
     * @return  存储源 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public Integer saveStorageSourceData(StorageSource storageSource, SaveStorageSourceRequest saveStorageSourceRequest, boolean isSave) {
        if (isSave) {
            storageSourceLicensePolicy.checkCanCreateStorageSource();
        }
        StorageSource dbSaveResult = storageSourcePersistenceService.saveOrUpdate(storageSource);

        log.info("保存存储源成功, id: {}, name: {}, key: {}, type: {}",
                dbSaveResult.getId(), dbSaveResult.getName(),
                dbSaveResult.getKey(), dbSaveResult.getType().getDescription());

        Integer storageId = dbSaveResult.getId();

        List<StorageSourceConfig> storageSourceConfigList =
                storageSourceConfigService.storageSourceAllParamToConfigList(storageId,
                        dbSaveResult.getType(),
                        saveStorageSourceRequest.getStorageSourceAllParam());
        storageSourceConfigService.saveBatch(storageId, storageSourceConfigList);
        log.info("保存存储源参数成功, id: {}, name: {}, config size: {}",
                dbSaveResult.getId(), dbSaveResult.getName(), storageSourceConfigList.size());

        if (isSave) {
            userStorageSourceService.addDefaultPermissionsForAllUsersInStorageSource(storageId);
        }

        return storageId;
    }

    /**
     * 复制存储源数据（事务内，仅数据库操作）。
     *
     * @param   sourceStorageSource
     *          源存储源实体
     *
     * @param   copyStorageSourceRequest
     *          复制存储源请求
     *
     * @return  复制结果
     */
    @Transactional(rollbackFor = Exception.class)
    public StorageSourceService.CopyStorageSourceDataResult copyStorageSourceData(StorageSource sourceStorageSource, CopyStorageSourceRequest copyStorageSourceRequest) {
        storageSourceLicensePolicy.checkCanCreateStorageSource();
        Integer fromStorageId = sourceStorageSource.getId();

        StorageSource newStorageSource = new StorageSource();
        BeanUtils.copyProperties(sourceStorageSource, newStorageSource);
        newStorageSource.setId(null);
        newStorageSource.setMountPath(null);
        newStorageSource.setOrderNum(null);
        newStorageSource.setKey(copyStorageSourceRequest.getToKey());
        newStorageSource.setName(copyStorageSourceRequest.getToName());
        StorageSource dbSaveResult = storageSourcePersistenceService.saveOrUpdate(newStorageSource);
        Integer newStorageId = dbSaveResult.getId();
        log.info("复制存储源成功，源 [id: {}, name: {}, key: {}], 复制后 [id: {}, name: {}, key: {}, type: {}]",
                fromStorageId, sourceStorageSource.getName(), sourceStorageSource.getKey(),
                newStorageId, dbSaveResult.getName(),
                dbSaveResult.getKey(), dbSaveResult.getType().getDescription());

        applicationEventPublisher.publishEvent(new StorageSourceCopyEvent(fromStorageId, newStorageId));
        return new StorageSourceService.CopyStorageSourceDataResult(newStorageId, dbSaveResult);
    }

    /**
     * 级联删除存储源相关的其他表中的数据或删除存储源主表数据（事务内，原子级联删除）。
     *
     * @param   storageSource
     *          待删除的存储源实体
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteStorageSourceCascade(StorageSource storageSource) {
        applicationEventPublisher.publishEvent(new StorageSourceDeleteEvent(storageSource));
        storageSourcePersistenceService.deleteStorageSource(storageSource);
    }

}