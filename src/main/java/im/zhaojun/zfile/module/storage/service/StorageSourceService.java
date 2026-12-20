package im.zhaojun.zfile.module.storage.service;

import cn.hutool.core.util.ObjUtil;
import im.zhaojun.zfile.module.storage.cache.ZFileCacheManager;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.InvalidStorageSourceBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StrPool;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.password.model.dto.VerifyResultDTO;
import im.zhaojun.zfile.module.password.service.PasswordConfigService;
import im.zhaojun.zfile.module.readme.model.ResolvedReadme;
import im.zhaojun.zfile.module.readme.service.ReadmeConfigService;
import im.zhaojun.zfile.module.storage.constant.ReservedStorageKeywords;
import im.zhaojun.zfile.module.storage.context.StorageAccessScope;
import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.convert.StorageSourceConvert;
import im.zhaojun.zfile.module.storage.event.StorageSourceCopyEvent;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceMapper;
import im.zhaojun.zfile.module.storage.model.bo.InitializationInfoBO;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceAllParamDTO;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceDTO;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceInitDTO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.enums.SearchModeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.IStorageParam;
import im.zhaojun.zfile.module.storage.model.request.admin.CopyStorageSourceRequest;
import im.zhaojun.zfile.module.storage.model.request.admin.UpdateStorageSortRequest;
import im.zhaojun.zfile.module.storage.model.request.base.FileListConfigRequest;
import im.zhaojun.zfile.module.storage.model.request.base.SaveStorageSourceRequest;
import im.zhaojun.zfile.module.storage.model.result.SaveStorageSourceResult;
import im.zhaojun.zfile.module.storage.model.result.StorageSourceConfigResult;
import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.util.*;

/**
 * 存储源基本信息 Service
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class StorageSourceService {

    @Resource
    private StorageSourceMapper storageSourceMapper;

    @Resource
    private StorageSourceQueryService storageSourceQueryService;

    @Resource
    private StorageSourcePersistenceService storageSourcePersistenceService;

    @Resource
    private StorageSourceTransactionService storageSourceTransactionService;

    @Resource
    private StorageSourceConvert storageSourceConvert;

    @Resource
    private StorageSourceConfigService storageSourceConfigService;

    @Resource
    private PasswordConfigService passwordConfigService;

    @Resource
    private UserStorageSourceService userStorageSourceService;

    @Resource
    private ReadmeConfigService readmeConfigService;

    @Resource
    private ZFileCacheManager zfileCacheManager;

    @Resource
    private StorageSourceAuditRecorder storageSourceAuditRecorder;

    @Resource
    private SystemConfigService systemConfigService;

    @Resource
    private StorageSourceLicensePolicy storageSourceLicensePolicy;


    public List<StorageSource> findAllOrderByOrderNum() {
        return storageSourceMapper.findAllOrderByOrderNum();
    }



    /**
     * 获取指定用户可访问的存储源列表
     *
     * @param   userId
     *          用户 ID，为 null 时返回空列表
     *
     * @return 存储源列表
     */
    public List<StorageSource> findAllEnableOrderByOrderNum(Integer userId) {
        if (userId == null) {
            return Collections.emptyList();
        }
        return zfileCacheManager.findAllEnableOrderByOrderNum(userId, userEnableStorageSourceId -> {
            return storageSourceMapper.findUserEnableList(userEnableStorageSourceId);
        });
    }

    public StorageSource findById(Integer id) {
        return storageSourceQueryService.findById(id);
    }


    /**
     * 根据存储源 key 获取存储源
     *
     * @param   storageKey
     *          存储源 key
     *
     * @return  存储源信息，不存在时返回 null
     */
    public StorageSource findByStorageKey(String storageKey) {
        return storageSourceQueryService.findByStorageKey(storageKey);
    }


    /**
     * 根据存储源 key 获取存储源 id
     *
     * @param   storageKey
     *          存储源 key
     *
     * @return  存储源 id，不存在时返回 null
     */
    public Integer findIdByKey(String storageKey) {
        return Optional.ofNullable(findByStorageKey(storageKey)).map(StorageSource::getId).orElse(null);
    }


    /**
     * 根据存储源 id 获取存储源 key
     *
     * @param   id
     *          存储源 id
     *
     * @return  存储源 key
     */
    public String findStorageKeyById(Integer id){
        return Optional.ofNullable(findById(id)).map(StorageSource::getKey).orElse(null);
    }


    /**
     * 获取指定存储源 DTO 对象, 此对象包含详细的参数设置.
     *
     * @param   id
     *          存储源 ID
     *
     * @return  存储源 DTO
     */
    public StorageSourceDTO findDTOById(Integer id) {
        return storageSourceQueryService.findDTOById(id);
    }


    /**
     * 判断存储源 key 是否已存在。已存在的结果可能来自缓存；查不到时不缓存，每次都查询数据库
     *
     * @param   storageKey
     *          存储源 key
     *
     * @return  是否已存在
     */
    public boolean existByStorageKey(String storageKey) {
        return findByStorageKey(storageKey) != null;
    }


    /**
     * 删除指定存储源设置, 会级联删除其参数设置
     *
     * @param   id
     *          存储源 ID
     */
    public StorageSource deleteById(Integer id) {
        log.info("删除 id 为 {} 的存储源", id);
        StorageSource storageSource = findById(id);

        if (storageSource == null) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_FOUND);
        }

        // 事务内：原子级联删除（主行 + 各子表监听器同事务，全部成功或全部回滚）
        storageSourceTransactionService.deleteStorageSourceCascade(storageSource);

        // 事务外：销毁运行时上下文（DB 已提交，网络 / 上下文 teardown 不持有写锁）
        StorageSourceContext.destroy(storageSource);
        log.info("删除存储源 {} 成功", id);
        storageSourceAuditRecorder.recordDelete(id, storageSource);
        return storageSource;
    }


    /**
     * 交换存储源排序
     *
     * @param   updateStorageSortRequestList
     *          更新排序的存储源 id 及排序值列表
     */
    public void updateStorageSort(List<UpdateStorageSortRequest> updateStorageSortRequestList) {
        storageSourceTransactionService.updateStorageSort(updateStorageSortRequestList);
    }


    /**
     * 启用存储源，落库后记录审计日志并初始化运行时上下文。
     *
     * @param   storageId
     *          存储源 ID
     */
    public void enable(Integer storageId) {
        StorageSource storageSource = requireStorageSource(storageId);
        Boolean oldEnable = storageSource.getEnable();
        storageSource.setEnable(true);
        storageSourcePersistenceService.updateById(storageSource);
        storageSourceAuditRecorder.recordEnable(storageId, storageSource, oldEnable);
        initStorageContext(storageId);
    }

    /**
     * 停用存储源，落库后记录审计日志并销毁运行时上下文。
     *
     * @param   storageId
     *          存储源 ID
     */
    public void disable(Integer storageId) {
        StorageSource storageSource = requireStorageSource(storageId);
        Boolean oldEnable = storageSource.getEnable();
        storageSource.setEnable(false);
        storageSourcePersistenceService.updateById(storageSource);
        storageSourceAuditRecorder.recordDisable(storageId, storageSource, oldEnable);
        StorageSourceContext.destroy(storageSource);
    }

    /**
     * 修改读取 readme.md 的开关，落库后记录审计日志。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   status
     *          是否启用读取 readme.md
     */
    public void changeCompatibilityReadme(Integer storageId, Boolean status) {
        StorageSource storageSource = requireStorageSource(storageId);
        Boolean oldStatus = storageSource.getCompatibilityReadme();
        storageSource.setCompatibilityReadme(status);
        storageSourcePersistenceService.updateById(storageSource);
        storageSourceAuditRecorder.recordCompatibilityReadme(storageId, storageSource, oldStatus, status);
    }

    private StorageSource requireStorageSource(Integer storageId) {
        StorageSource storageSource = findById(storageId);
        if (storageSource == null) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_FOUND);
        }
        return storageSource;
    }


    private void validateReauthorizedTokens(SaveStorageSourceRequest request) {
        if (!request.isReauthorized()) return;
        if (!request.getType().isOAuthToken()) return;
        StorageSourceAllParamDTO param = request.getStorageSourceAllParam();
        if (param == null || StringUtils.isBlank(param.getAccessToken()) || StringUtils.isBlank(param.getRefreshToken())
                || param.getAccessToken().matches("[*•\\s]+") || param.getRefreshToken().matches("[*•\\s]+")) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "重新授权时请提供完整的访问令牌和刷新令牌");
        }
    }

    /**
     * 保存存储源，事务代码放到 saveStorageSourceData 中，只处理必要数据库操作，避免存储源初始化（含网络 I/O）产生大事务。
     *
     * @param   saveStorageSourceRequest
     *          存储源 DTO 对象
     */
    public SaveStorageSourceResult saveStorageSource(SaveStorageSourceRequest saveStorageSourceRequest) {
        boolean isSave = ObjUtil.isEmpty(saveStorageSourceRequest.getId());
        boolean isEdit = !isSave;

        // 根路径空间由存储源页面、固定功能路由和直链共享，别名必须在落库前排除冲突。
        validateStorageKey(saveStorageSourceRequest.getKey());
        validateLocalFilePath(saveStorageSourceRequest);
        validateReauthorizedTokens(saveStorageSourceRequest);
        if (isSave) {
            storageSourceLicensePolicy.checkCanCreateStorageSource();
        }

        log.info("尝试保存存储源, id: {}, name: {}, key: {}, type: {}",
                saveStorageSourceRequest.getId(), saveStorageSourceRequest.getName(),
                saveStorageSourceRequest.getKey(), saveStorageSourceRequest.getType().getDescription());

        StorageSource storageSource = storageSourceConvert.saveRequestToEntity(saveStorageSourceRequest);

        // 事务前：记录旧存储源信息（用于事务后 destroy）
        StorageSource oldStorageSource = null;
        List<StorageSourceConfig> oldConfigList = Collections.emptyList();
        if (isEdit) {
            oldStorageSource = findById(saveStorageSourceRequest.getId());
            oldConfigList = storageSourceConfigService.selectStorageConfigByStorageId(saveStorageSourceRequest.getId());
        }

        if (storageSource.getSearchMode() == null) {
            storageSource.setSearchMode(oldStorageSource == null ? SearchModeEnum.SEARCH_ALL_MODE : oldStorageSource.getSearchMode());
        }

        if (isEdit && !saveStorageSourceRequest.isReauthorized()) {
            preserveOAuthTokenFromDb(saveStorageSourceRequest, oldConfigList);
        }

        // 事务内只做 DB 操作
        Integer storageId = storageSourceTransactionService
                .saveStorageSourceData(storageSource, saveStorageSourceRequest, isSave);

        // 事务已提交后销毁旧上下文
        if (oldStorageSource != null) {
            StorageSourceContext.destroy(oldStorageSource);
        }

        // 事务外初始化，网络 I/O 不占用写锁
        StorageSource dbResult = findById(storageId);
        InitializationInfoBO initializationInfo = null;
        List<StorageSourceConfig> newConfigList = null;
        if (Boolean.TRUE.equals(dbResult.getEnable())) {
            newConfigList = storageSourceConfigService.selectStorageConfigByStorageId(storageId);
            StorageSourceInitDTO storageSourceInitDTO = StorageSourceInitDTO.convert(dbResult, newConfigList);
            try {
                StorageSourceContext.init(storageSourceInitDTO);
                log.info("根据参数初始化存储源成功, id: {}, name: {}", storageId, dbResult.getName());
                initializationInfo = InitializationInfoBO.success();
                InitializationInfoBO.putInitializationInfo(storageId, initializationInfo);
            } catch (Exception e) {
                log.error("存储源初始化失败, id: {}", storageId, e);
                String errorMsg = e.getCause() != null ? e.getCause().getMessage() : e.getMessage();
                initializationInfo = InitializationInfoBO.fail(errorMsg);
                InitializationInfoBO.putInitializationInfo(storageId, initializationInfo);
            }
        } else {
            log.info("存储源未启用，跳过初始化, id: {}, name: {}", storageId, dbResult.getName());
        }

        if (newConfigList == null) {
            newConfigList = storageSourceConfigService.selectStorageConfigByStorageId(storageId);
        }
        storageSourceAuditRecorder.recordSave(isSave, storageId, oldStorageSource, dbResult,
                oldConfigList, newConfigList, initializationInfo);
        return new SaveStorageSourceResult(storageId, initializationInfo);
    }


    /**
     * 编辑存储源且未重新授权时，用数据库中的 OAuth token 覆盖请求中的 token，
     * 避免表单长时间未刷新时把已过期的 token 写回数据库。
     * 回显给管理端的 token 为 MASKED_TOKEN_PLACEHOLDER 占位符，经此方法覆盖后不会写入数据库。
     *
     * @param   request
     *          保存存储源请求，其 storageSourceAllParam 的 token 三字段将被回填为库中现值
     *
     * @param   oldConfigList
     *          数据库中该存储源已有的参数配置
     */
    private void preserveOAuthTokenFromDb(SaveStorageSourceRequest request, List<StorageSourceConfig> oldConfigList) {
        StorageSourceAllParamDTO allParam = request.getStorageSourceAllParam();
        if (allParam == null || oldConfigList.isEmpty()) {
            return;
        }
        allParam.applySavedTokens(oldConfigList);
    }


    /**
     * 校验存储源别名是合法单路径段，且不与系统保留路径或当前直链前缀冲突。
     *
     * @param   key
     *          存储源别名
     */
    private void validateStorageKey(String key) {
        // 空别名由持久化层在首次插入后使用存储源 ID 自动生成。
        if (StringUtils.isEmpty(key)) {
            return;
        }
        if (!ReservedStorageKeywords.isValidPathSegment(key)) {
            throw new BizException(ErrorCode.BIZ_STORAGE_KEY_INVALID);
        }
        if (ReservedStorageKeywords.isReserved(key)) {
            throw new BizException(ErrorCode.BIZ_STORAGE_KEY_RESERVED);
        }
        SystemConfigDTO systemConfig = systemConfigService.getSystemConfig();
        String currentPrefix = systemConfig == null ? null : systemConfig.getDirectLinkPrefix();
        String normalizedKey = ReservedStorageKeywords.normalize(key);
        String normalizedPrefix = ReservedStorageKeywords.normalize(currentPrefix);
        if (!normalizedPrefix.isEmpty() && normalizedKey.equals(normalizedPrefix)) {
            throw new BizException(ErrorCode.BIZ_STORAGE_KEY_RESERVED);
        }
    }



    /**
     * 校验本地存储源的文件路径：非空、绝对路径，且 canonical 归一化后不能是文件系统根目录。
     *
     * <p>本地存储源以 filePath 为根对外提供文件读写，挂载文件系统根会直接暴露服务器全部文件，
     * 其他绝对路径均允许挂载。
     *
     * @param   request
     *          保存存储源请求
     */
    private void validateLocalFilePath(SaveStorageSourceRequest request) {
        if (request.getType() != StorageTypeEnum.LOCAL) {
            return;
        }
        StorageSourceAllParamDTO allParam = request.getStorageSourceAllParam();
        String filePath = allParam == null ? null : allParam.getFilePath();
        if (StringUtils.isBlank(filePath)) {
            throw new BizException(ErrorCode.BIZ_STORAGE_LOCAL_FILE_PATH_INVALID, "本地存储源文件路径不能为空");
        }
        File file = new File(filePath);
        if (!file.isAbsolute()) {
            throw new BizException(ErrorCode.BIZ_STORAGE_LOCAL_FILE_PATH_INVALID, "本地存储源文件路径必须是绝对路径");
        }
        String canonicalPath;
        try {
            canonicalPath = file.getCanonicalPath();
        } catch (IOException e) {
            throw new BizException(ErrorCode.BIZ_STORAGE_LOCAL_FILE_PATH_INVALID, "本地存储源文件路径解析失败");
        }
        if (isFileSystemRoot(canonicalPath)) {
            throw new BizException(ErrorCode.BIZ_STORAGE_LOCAL_FILE_PATH_INVALID, "本地存储源文件路径不能是文件系统根目录");
        }
    }


    private static boolean isFileSystemRoot(String canonicalPath) {
        for (File root : File.listRoots()) {
            try {
                if (root.getCanonicalPath().equals(canonicalPath)) {
                    return true;
                }
            } catch (IOException ignored) {
                // 单个根目录解析失败不影响其余根目录的比较
            }
        }
        return false;
    }


    private void initStorageContext(Integer storageId) {
        StorageSource storageSource = findById(storageId);
        List<StorageSourceConfig> storageSourceConfigList =
                storageSourceConfigService.selectStorageConfigByStorageId(storageId);
        StorageSourceInitDTO storageSourceInitDTO =
                StorageSourceInitDTO.convert(storageSource, storageSourceConfigList);
        StorageSourceContext.init(storageSourceInitDTO);
        log.info("初始化存储源上下文成功, id: {}, name: {}", storageId, storageSource.getName());
    }


    /**
     * 获取存储源初始化状态信息（避免 N+1 查询）
     *
     * @param   storageSource
     *          存储源实体
     *
     * @return  初始化状态信息，停用状态返回 null
     */
    public InitializationInfoBO getInitializationInfo(StorageSource storageSource) {
        if (storageSource == null) {
            return null;
        }
        Integer storageId = storageSource.getId();

        // 先从缓存获取（启动时初始化失败的信息保存在这里）
        InitializationInfoBO cachedInfo = InitializationInfoBO.getInitializationInfo(storageId);
        if (cachedInfo != null) {
            return cachedInfo;
        }

        // 缓存没有，检查上下文
        try {
            AbstractBaseFileService<?> service = StorageSourceContext.getByStorageId(storageId);
            if (service.isInitialized()) {
                return InitializationInfoBO.success();
            } else {
                return InitializationInfoBO.fail("存储源未初始化完成");
            }
        } catch (InvalidStorageSourceBizException e) {
            // 存储源未在上下文中（可能是停用状态）
            if (Boolean.TRUE.equals(storageSource.getEnable())) {
                return InitializationInfoBO.fail("存储源初始化失败");
            }
            return null; // 停用状态不返回初始化信息
        }
    }


    public StorageSourceConfigResult getStorageConfigSource(FileListConfigRequest fileListConfigRequest) {
        // 密码校验、目录缓存键和 README 下载地址必须使用同一个用户根目录。
        try (StorageAccessScope ignored = StorageAccessScope.open()) {
            return resolveStorageConfig(fileListConfigRequest);
        }
    }

    private StorageSourceConfigResult resolveStorageConfig(FileListConfigRequest fileListConfigRequest) {
        String storageKey = fileListConfigRequest.getStorageKey();

        StorageSource storageSource = findByStorageKey(storageKey);
        if (storageSource == null) {
            throw new InvalidStorageSourceBizException(storageKey);
        }

        Integer storageId = storageSource.getId();

        AbstractBaseFileService<IStorageParam> baseFileService = StorageSourceContext.getByStorageId(storageId);
        String fullPath = StringUtils.concat(baseFileService.getCurrentUserBasePath(), fileListConfigRequest.getPath());

        VerifyResultDTO verifyPassword = passwordConfigService.verifyPassword(storageId, fullPath, fileListConfigRequest.getPassword());

        ResolvedReadme readmeByPath = null;
        if (verifyPassword.isPassed()) {
            readmeByPath = readmeConfigService.getByStorageAndPath(storageId, fileListConfigRequest.getPath(), storageSource.getCompatibilityReadme());
        } else {
            log.info("文件夹密码验证失败，不获取 readme 信息, storageId: {}, path: {}", storageId, fullPath);
        }

        StorageSourceConfigResult storageSourceConfigResult = storageSourceConvert.entityToConfigResult(storageSource, readmeByPath);
        storageSourceConfigResult.setStorageId(storageId);

        HashMap<String, Boolean> permissionMap = userStorageSourceService.getCurrentUserPermissionMapByStorageId(storageId);
        storageSourceConfigResult.setPermission(permissionMap);

        storageSourceConfigResult.setMetadata(baseFileService.getStorageSourceMetadata());

        UserStorageSource userStorageSource = userStorageSourceService.getByUserIdAndStorageId(ZFileAuthUtil.getCurrentUserId(), storageId);
        if (userStorageSource == null) {
            storageSourceConfigResult.setRootPath(StrPool.SLASH);
        } else {
            storageSourceConfigResult.setRootPath(baseFileService.getCurrentUserBasePath());
        }
        return storageSourceConfigResult;
    }

    /**
     * 复制存储源，事务代码放到 copyStorageSourceData 中，只处理必要数据库操作，避免存储源初始化（含网络 I/O）产生大事务。
     *
     * @param   copyStorageSourceRequest
     *          复制存储源请求
     *
     * @return  新存储源 ID
     */
    public Integer copy(CopyStorageSourceRequest copyStorageSourceRequest) {
        String toKey = copyStorageSourceRequest.getToKey();
        validateStorageKey(toKey);
        boolean existByStorageKey = existByStorageKey(toKey);
        if (existByStorageKey) {
            throw new BizException(ErrorCode.BIZ_STORAGE_KEY_EXIST);
        }

        Integer fromStorageId = copyStorageSourceRequest.getFromId();
        StorageSource storageSource = findById(fromStorageId);
        if (storageSource == null) {
            throw new InvalidStorageSourceBizException(fromStorageId);
        }
        storageSourceLicensePolicy.checkCanCreateStorageSource();

        // 事务内只做 DB 操作
        CopyStorageSourceDataResult result = storageSourceTransactionService
                .copyStorageSourceData(storageSource, copyStorageSourceRequest);
        Integer newStorageId = result.newStorageId();
        StorageSource dbSaveResult = result.dbSaveResult();

        // 事务外初始化，网络 I/O 不占用写锁
        try {
            List<StorageSourceConfig> storageSourceConfigList = storageSourceConfigService.selectStorageConfigByStorageId(newStorageId);
            StorageSourceInitDTO storageSourceInitDTO = StorageSourceInitDTO.convert(dbSaveResult, storageSourceConfigList);
            StorageSourceContext.init(storageSourceInitDTO);
            log.info("初始化存储源成功, id: {}, name: {}, config size: {}",
                    newStorageId, dbSaveResult.getName(), storageSourceConfigList.size());
            InitializationInfoBO.putInitializationInfo(newStorageId, InitializationInfoBO.success());
        } catch (Exception e) {
            log.error("存储源初始化失败, id: {}", newStorageId, e);
            String errorMsg = e.getCause() != null ? e.getCause().getMessage() : e.getMessage();
            InitializationInfoBO.putInitializationInfo(newStorageId, InitializationInfoBO.fail(errorMsg));
        }

        storageSourceAuditRecorder.recordCopy(fromStorageId, newStorageId, dbSaveResult);
        return newStorageId;
    }


    /**
     * 复制存储源事务内结果
     */
    public record CopyStorageSourceDataResult(Integer newStorageId, StorageSource dbSaveResult) {
    }

}