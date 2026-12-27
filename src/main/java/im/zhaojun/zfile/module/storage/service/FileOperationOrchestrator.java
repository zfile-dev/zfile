package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.StorageSourceFileForbiddenAccessBizException;
import im.zhaojun.zfile.core.exception.biz.StorageSourceUploadFileNotAllowedBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.CollectionUtils;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.onlyoffice.model.OnlyOfficeFile;
import im.zhaojun.zfile.module.onlyoffice.util.OnlyOfficeKeyCacheUtils;
import im.zhaojun.zfile.module.storage.context.StorageAccessScope;
import im.zhaojun.zfile.module.storage.driver.StoragePath;
import im.zhaojun.zfile.module.storage.extension.FolderOperationGuard;
import im.zhaojun.zfile.module.storage.extension.ProtectedPathGuard;
import im.zhaojun.zfile.module.storage.extension.UploadRules;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.UploadConflictStrategyEnum;
import im.zhaojun.zfile.module.storage.model.result.UploadConflictDecision;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.service.base.BatchMoveSupport;
import im.zhaojun.zfile.module.storage.service.upload.UploadConflictResolveService;
import im.zhaojun.zfile.module.storage.service.upload.UploadConflictStrategyContext;
import im.zhaojun.zfile.module.storage.service.upload.UploadWriteLockService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.function.ThrowingFunction;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.Lock;
import java.util.function.BooleanSupplier;

/**
 * 编排用户文件操作的权限、规则、路径保护和缓存清理，实际存储操作交给存储源 Service。
 *
 * @author zhaojun
 */
@Service
@Slf4j
public class FileOperationOrchestrator {

    @Resource
    private StoragePermissionService storagePermissionService;

    @Resource
    private ActiveContentSecurityService activeContentSecurityService;

    @Resource
    private UploadRules uploadRules;

    @Resource
    private ProtectedPathGuard protectedPathGuard;

    @Resource
    private FolderOperationGuard folderOperationGuard;

    @Resource
    private StorageSourceService storageSourceService;

    @Resource
    private UploadWriteLockService uploadWriteLockService;

    @Resource
    private UploadConflictResolveService uploadConflictResolveService;

    /**
     * 创建文件夹。
     *
     * @param   fileService
     *          存储源服务
     * @param   path
     *          父目录路径
     * @param   name
     *          文件夹名称
     * @return  是否创建成功
     */
    public boolean newFolder(AbstractBaseFileService<?> fileService, String path, String name) {
        storagePermissionService.check(fileService, FileOperatorTypeEnum.NEW_FOLDER);
        try (var scope = StorageAccessScope.open()) {
            checkPath(fileService, buildFullPath(fileService, path, name), FileTypeEnum.FOLDER);
            return fileService.newFolder(path, name);
        }
    }

    /**
     * 删除文件。
     *
     * @param   fileService
     *          存储源服务
     * @param   path
     *          父目录路径
     * @param   name
     *          文件名称
     * @return  是否删除成功
     */
    public boolean deleteFile(AbstractBaseFileService<?> fileService, String path, String name) {
        requireDeleteName(name);
        storagePermissionService.check(fileService, FileOperatorTypeEnum.DELETE);
        try (var scope = StorageAccessScope.open()) {
            String fullPath = buildFullPath(fileService, path, name);
            checkOperationRules(FileOperatorTypeEnum.DELETE, false, () -> {
                checkPath(fileService, fullPath, FileTypeEnum.FILE);
                checkMutablePath(fullPath);
            });
            boolean result = fileService.deleteFile(path, name);
            clearOnlyOfficeCache(fullPath, fileService.getStorageId(), false);
            return result;
        }
    }

    /**
     * 删除文件夹。
     *
     * @param   fileService
     *          存储源服务
     * @param   path
     *          父目录路径
     * @param   name
     *          文件夹名称
     * @return  是否删除成功
     */
    public boolean deleteFolder(AbstractBaseFileService<?> fileService, String path, String name) {
        requireDeleteName(name);
        storagePermissionService.check(fileService, FileOperatorTypeEnum.DELETE);
        try (var scope = StorageAccessScope.open()) {
            String fullPath = buildFullPath(fileService, path, name);
            checkOperationRules(FileOperatorTypeEnum.DELETE, false, () -> {
                checkPath(fileService, fullPath, FileTypeEnum.FOLDER);
                checkMutablePath(fullPath);
            });
            checkFolderOperation(fileService, StringUtils.concat(path, name), null, FileOperatorTypeEnum.DELETE);
            boolean result = fileService.deleteFolder(path, name);
            clearOnlyOfficeCache(fullPath, fileService.getStorageId(), true);
            return result;
        }
    }

    /**
     * 获取上传地址。
     *
     * @param   fileService
     *          存储源服务
     * @param   path
     *          父目录路径
     * @param   name
     *          文件名称
     * @param   size
     *          文件大小
     * @return  上传地址
     */
    public String getUploadUrl(AbstractBaseFileService<?> fileService, String path, String name, Long size) {
        storagePermissionService.check(fileService, FileOperatorTypeEnum.UPLOAD);
        try (var scope = StorageAccessScope.open()) {
            String fullPath = buildFullPath(fileService, path, name);
            checkPath(fileService, fullPath, FileTypeEnum.FILE);
            checkUpload(fileService, fullPath, FileTypeEnum.FILE);
            activeContentSecurityService.checkUploadActiveContent(fileService.getStorageId(), name);
            String result = fileService.getUploadUrl(path, name, size);
            clearOnlyOfficeCache(fullPath, fileService.getStorageId(), false);
            return result;
        }
    }

    /**
     * 上传文件：校验上传权限、路径、上传规则与活动内容，按限速配置包装输入流后写入存储源。
     *
     * @param   fileService
     *          代理传输存储源服务
     * @param   pathAndName
     *          文件路径及名称
     * @param   inputStream
     *          文件输入流
     * @param   size
     *          文件大小
     */
    public void uploadFile(AbstractProxyTransferService<?> fileService, String pathAndName,
                           InputStream inputStream, Long size) throws Exception {
        storagePermissionService.check(fileService, FileOperatorTypeEnum.UPLOAD);
        try (var scope = StorageAccessScope.open()) {
            String fullPath = checkUploadTarget(fileService, pathAndName);
            InputStream effectiveInputStream = isProxyUploadRequestBodyLimited()
                    ? inputStream : fileService.wrapProxyUploadInputStream(inputStream);
            fileService.uploadFile(pathAndName, effectiveInputStream, size);
            clearOnlyOfficeCache(fullPath, fileService.getStorageId(), false);
        }
    }

    String checkUploadTarget(AbstractBaseFileService<?> fileService, String pathAndName) {
        String fullPath = buildFullPath(fileService, pathAndName);
        checkPath(fileService, fullPath, FileTypeEnum.FILE);
        checkUpload(fileService, fullPath, FileTypeEnum.FILE);
        activeContentSecurityService.checkUploadActiveContent(fileService.getStorageId(), FileUtils.getName(pathAndName));
        return fullPath;
    }

    /**
     * 持有上传目标的写入锁，按冲突策略确定最终文件名后写入上传内容；冲突决策为跳过时不打开上传内容。
     *
     * @param   fileService
     *          代理传输存储源服务
     * @param   path
     *          上传目录
     * @param   name
     *          原始文件名
     * @param   strategy
     *          冲突策略
     * @param   size
     *          文件大小
     * @param   content
     *          按冲突决策打开上传内容，返回的输入流在写入结束后由本方法关闭
     * @return  上传冲突决策
     */
    public UploadConflictDecision uploadFileWithConflictStrategy(AbstractProxyTransferService<?> fileService,
                                                                 String path, String name,
                                                                 UploadConflictStrategyEnum strategy, Long size,
                                                                 ThrowingFunction<UploadConflictDecision, InputStream> content) throws Exception {
        try (var scope = StorageAccessScope.open()) {
            String accessRoot = fileService.getCurrentUserBasePath();
            Integer storageId = fileService.getStorageId();
            Lock lock = uploadWriteLockService.getLock(storageId, StoragePath.resolve(accessRoot, StringUtils.concat(path, name)));
            while (true) {
                Lock held = lock;
                held.lock();
                try {
                    UploadConflictDecision decision = uploadConflictResolveService.resolve(fileService, path, name, strategy);
                    if (decision.isSkipped()) {
                        return decision;
                    }
                    String visibleTarget = StringUtils.concat(decision.getPath(), decision.getName());
                    lock = uploadWriteLockService.getLock(storageId, StoragePath.resolve(accessRoot, visibleTarget));
                    if (lock != held) {
                        // 重命名选到了另一把锁。释放原锁后，在最终目标锁内重新确认名称仍可用。
                        continue;
                    }
                    try (UploadConflictStrategyContext.Scope ignored = UploadConflictStrategyContext.use(strategy);
                         InputStream inputStream = content.applyWithException(decision)) {
                        uploadFile(fileService, visibleTarget, inputStream, size);
                    }
                    return decision;
                } finally {
                    held.unlock();
                }
            }
        }
    }

    /**
     * 重命名文件。
     *
     * @param   fileService
     *          存储源服务
     * @param   path
     *          父目录路径
     * @param   name
     *          原文件名称
     * @param   newName
     *          新文件名称
     * @return  是否重命名成功
     */
    public boolean renameFile(AbstractBaseFileService<?> fileService, String path, String name, String newName) {
        return rename(fileService, path, name, newName, false);
    }

    /**
     * 重命名文件夹。
     *
     * @param   fileService
     *          存储源服务
     * @param   path
     *          父目录路径
     * @param   name
     *          原文件夹名称
     * @param   newName
     *          新文件夹名称
     * @return  是否重命名成功
     */
    public boolean renameFolder(AbstractBaseFileService<?> fileService, String path, String name, String newName) {
        return rename(fileService, path, name, newName, true);
    }

    /**
     * 移动文件。
     *
     * @param   fileService
     *          存储源服务
     * @param   path
     *          源父目录路径
     * @param   name
     *          源名称
     * @param   targetPath
     *          目标父目录路径
     * @param   targetName
     *          目标名称
     * @return  是否移动成功
     */
    public boolean moveFile(AbstractBaseFileService<?> fileService, String path, String name,
                            String targetPath, String targetName) {
        return move(fileService, path, name, targetPath, targetName, false);
    }

    /**
     * 移动文件夹。
     *
     * @param   fileService
     *          存储源服务
     * @param   path
     *          源父目录路径
     * @param   name
     *          源名称
     * @param   targetPath
     *          目标父目录路径
     * @param   targetName
     *          目标名称
     * @return  是否移动成功
     */
    public boolean moveFolder(AbstractBaseFileService<?> fileService, String path, String name,
                              String targetPath, String targetName) {
        return move(fileService, path, name, targetPath, targetName, true);
    }

    /**
     * 复制文件。
     *
     * @param   fileService
     *          存储源服务
     * @param   path
     *          源父目录路径
     * @param   name
     *          源名称
     * @param   targetPath
     *          目标父目录路径
     * @param   targetName
     *          目标名称
     * @return  是否复制成功
     */
    public boolean copyFile(AbstractBaseFileService<?> fileService, String path, String name,
                            String targetPath, String targetName) {
        return copy(fileService, path, name, targetPath, targetName, false);
    }

    /**
     * 复制文件夹。
     *
     * @param   fileService
     *          存储源服务
     * @param   path
     *          源父目录路径
     * @param   name
     *          源名称
     * @param   targetPath
     *          目标父目录路径
     * @param   targetName
     *          目标名称
     * @return  是否复制成功
     */
    public boolean copyFolder(AbstractBaseFileService<?> fileService, String path, String name,
                              String targetPath, String targetName) {
        return copy(fileService, path, name, targetPath, targetName, true);
    }

    private boolean copy(AbstractBaseFileService<?> fileService, String path, String name,
                         String targetPath, String targetName, boolean folder) {
        storagePermissionService.check(fileService, FileOperatorTypeEnum.COPY);
        try (var scope = StorageAccessScope.open()) {
            FileTypeEnum type = folder ? FileTypeEnum.FOLDER : FileTypeEnum.FILE;
            String source = buildFullPath(fileService, path, name);
            String target = buildFullPath(fileService, targetPath, targetName);
            checkOperationRules(FileOperatorTypeEnum.COPY, false, () -> {
                checkPath(fileService, source, type);
                checkPath(fileService, target, type);
                checkMutablePath(target);
                checkUpload(fileService, target, type);
            });
            if (folder) {
                checkFolderOperation(fileService, StringUtils.concat(path, name),
                        StringUtils.concat(targetPath, targetName), FileOperatorTypeEnum.COPY);
                return writeTarget(fileService, targetPath, targetName,
                        () -> fileService.copyFolder(path, name, targetPath, targetName));
            }
            activeContentSecurityService.checkIntroduceActiveContent(fileService.getStorageId(), name, targetName);
            return writeTarget(fileService, targetPath, targetName,
                    () -> fileService.copyFile(path, name, targetPath, targetName));
        }
    }

    private boolean rename(AbstractBaseFileService<?> fileService, String path, String name, String newName, boolean folder) {
        storagePermissionService.check(fileService, FileOperatorTypeEnum.RENAME);
        try (var scope = StorageAccessScope.open()) {
            String sourceFullPath = buildFullPath(fileService, path, name);
            String targetFullPath = buildFullPath(fileService, path, newName);
            checkOperationRules(FileOperatorTypeEnum.RENAME, false, () -> {
                checkPath(fileService, sourceFullPath, folder ? FileTypeEnum.FOLDER : FileTypeEnum.FILE);
                checkPath(fileService, targetFullPath, folder ? FileTypeEnum.FOLDER : FileTypeEnum.FILE);
                checkMutablePath(sourceFullPath);
                checkMutablePath(targetFullPath);
                checkRename(fileService, sourceFullPath, targetFullPath, folder);
            });
            if (folder) {
                checkFolderOperation(fileService, StringUtils.concat(path, name),
                        StringUtils.concat(path, newName), FileOperatorTypeEnum.RENAME);
            }
            if (!folder) {
                activeContentSecurityService.checkIntroduceActiveContent(fileService.getStorageId(), name, newName);
            }
            boolean result = writeTarget(fileService, path, newName, () -> folder
                    ? fileService.renameFolder(path, name, newName)
                    : fileService.renameFile(path, name, newName));
            clearOnlyOfficeCache(sourceFullPath, fileService.getStorageId(), folder);
            return result;
        }
    }

    private boolean move(AbstractBaseFileService<?> fileService, String path, String name,
                         String targetPath, String targetName, boolean folder) {
        storagePermissionService.check(fileService, FileOperatorTypeEnum.MOVE);
        try (var scope = StorageAccessScope.open()) {
            String sourceFullPath = checkMove(fileService, path, name, targetPath, targetName, folder);
            boolean result = writeTarget(fileService, targetPath, targetName, () -> folder
                    ? fileService.moveFolder(path, name, targetPath, targetName)
                    : fileService.moveFile(path, name, targetPath, targetName));
            clearOnlyOfficeCache(sourceFullPath, fileService.getStorageId(), folder);
            return result;
        }
    }

    private boolean writeTarget(AbstractBaseFileService<?> service, String path, String name, BooleanSupplier operation) {
        if (!UploadConflictStrategyContext.requiresConditionalCreate()) {
            return operation.getAsBoolean();
        }
        StoragePath target = StoragePath.resolve(service.getCurrentUserBasePath(), StringUtils.concat(path, name));
        Lock lock = uploadWriteLockService.getLock(service.getStorageId(), target);
        lock.lock();
        try {
            uploadConflictResolveService.resolve(service, path, name, UploadConflictStrategyEnum.FAIL_ON_EXIST);
            return operation.getAsBoolean();
        } finally {
            lock.unlock();
        }
    }

    Map<String, String> moveBatch(AbstractBaseFileService<?> fileService, BatchMoveSupport driver,
                                  String source, List<String> names, String target, FileTypeEnum type) {
        storagePermissionService.check(fileService, FileOperatorTypeEnum.MOVE);
        boolean folder = type == FileTypeEnum.FOLDER;
        Map<String, String> failures = new HashMap<>();
        List<String> allowed = new ArrayList<>();
        try (var scope = StorageAccessScope.open()) {
            for (String name : names) {
                try {
                    checkMove(fileService, source, name, target, name, folder);
                    allowed.add(name);
                } catch (RuntimeException e) {
                    failures.put(name, e.getMessage());
                }
            }
            if (!allowed.isEmpty()) {
                try {
                    failures.putAll(driver.moveBatch(source, allowed, target, type));
                } catch (RuntimeException e) {
                    allowed.forEach(name -> failures.put(name, e.getMessage()));
                } finally {
                    for (String name : allowed) {
                        clearOnlyOfficeCache(StringUtils.concat(fileService.getCurrentUserBasePath(), source, name), fileService.getStorageId(), folder);
                    }
                }
            }
        }
        return failures;
    }

    private String checkMove(AbstractBaseFileService<?> fileService, String path, String name,
                             String targetPath, String targetName, boolean folder) {
        String sourceFullPath = buildFullPath(fileService, path, name);
        String targetFullPath = buildFullPath(fileService, targetPath, targetName);
        checkOperationRules(FileOperatorTypeEnum.MOVE, false, () -> {
            checkPath(fileService, sourceFullPath, folder ? FileTypeEnum.FOLDER : FileTypeEnum.FILE);
            checkPath(fileService, targetFullPath, folder ? FileTypeEnum.FOLDER : FileTypeEnum.FILE);
            checkMutablePath(sourceFullPath);
            checkMutablePath(targetFullPath);
            checkRename(fileService, sourceFullPath, targetFullPath, folder);
        });
        if (folder) {
            checkFolderOperation(fileService, StringUtils.concat(path, name),
                    StringUtils.concat(targetPath, targetName), FileOperatorTypeEnum.MOVE);
        }
        if (!folder) {
            activeContentSecurityService.checkIntroduceActiveContent(fileService.getStorageId(), name, targetName);
        }
        return sourceFullPath;
    }

    /**
     * 删除目标由父目录和名称拼接，名称为空时目标就是父目录本身，父目录为 / 时会删掉整个存储根目录或用户根目录。
     */
    private void requireDeleteName(String name) {
        if (StringUtils.isBlank(name)) {
            throw new BizException(ErrorCode.BIZ_FILE_PATH_ILLEGAL);
        }
    }

    private String buildFullPath(AbstractBaseFileService<?> fileService, String path, String name) {
        return buildFullPath(fileService, StringUtils.concat(path, name));
    }

    private String buildFullPath(AbstractBaseFileService<?> fileService, String pathAndName) {
        String fullPath = checkedFullPath(StringUtils.concat(fileService.getCurrentUserBasePath(), pathAndName));
        storageSourceService.checkMountWrite(fileService.getStorageId(), pathAndName);
        return fullPath;
    }

    /**
     * 每个写操作都在调用存储源前经过此处。对象存储和网盘的 Service 会把路径原样拼成对象 key 或 API 路径，
     * 自身不拒绝 {@code ..} 段，路径中含相对段时在这里拒绝，避免写到用户根目录之外或绕过按路径匹配的规则。
     */
    private String checkedFullPath(String fullPath) {
        FileUtils.checkPathSecurity(fullPath);
        return fullPath;
    }

    /**
     * 目录整体删除、移动、改名或复制前，由 {@link FolderOperationGuard} 校验随目录一起变动的内容，
     * 规则异常补充本次操作的说明后抛出。
     */
    private void checkFolderOperation(AbstractBaseFileService<?> fileService, String sourcePath,
                                      String targetPath, FileOperatorTypeEnum operation) {
        checkOperationRules(operation, true,
                () -> folderOperationGuard.check(fileService, sourcePath, targetPath, operation));
    }

    private void checkOperationRules(FileOperatorTypeEnum operation, boolean descendants, Runnable check) {
        try {
            check.run();
        } catch (BizException e) {
            String prefix = "无法" + operation.getName() + (descendants ? "此目录：" : "：");
            if (e instanceof StorageSourceFileForbiddenAccessBizException forbidden) {
                String reason = descendants ? "目录内存在受访问规则限制的内容，本次操作未执行" : "文件或目录受访问规则限制";
                throw new StorageSourceFileForbiddenAccessBizException(
                        forbidden.getStorageId(), forbidden.getPath(), prefix + reason, e);
            }
            String uploadReason = descendants ? "目录内存在不符合上传规则的目标项，本次操作未执行"
                    : "目标名称或路径不符合上传规则";
            if (e instanceof StorageSourceUploadFileNotAllowedBizException upload) {
                throw new StorageSourceUploadFileNotAllowedBizException(upload.getStorageId(), prefix + uploadReason, e);
            }
            if (ErrorCode.BIZ_RENAME_FILE_TYPE_NOT_ALLOWED.getCode().equals(e.getCode())) {
                throw new BizException(ErrorCode.BIZ_RENAME_FILE_TYPE_NOT_ALLOWED, prefix + uploadReason, e);
            }
            throw e;
        }
    }

    private void checkPath(AbstractBaseFileService<?> fileService, String fullPath, FileTypeEnum fileType) {
        storagePermissionService.checkFilePath(fileService.getStorageId(), fullPath, fileType);
    }

    private void checkMutablePath(String fullPath) {
        protectedPathGuard.checkMutablePath(fullPath);
    }

    private void checkUpload(AbstractBaseFileService<?> fileService, String fullPath, FileTypeEnum fileType) {
        uploadRules.checkUpload(fileService.getStorageId(), fullPath, fileType);
    }

    private void checkRename(AbstractBaseFileService<?> fileService, String sourceFullPath, String targetFullPath, boolean folder) {
        uploadRules.checkRename(fileService.getStorageId(), sourceFullPath, targetFullPath,
                folder ? FileTypeEnum.FOLDER : FileTypeEnum.FILE);
    }

    private boolean isProxyUploadRequestBodyLimited() {
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attrs == null) {
            return false;
        }
        return Boolean.TRUE.equals(attrs.getRequest()
                .getAttribute(AbstractProxyTransferService.REQUEST_ATTRIBUTE_PROXY_UPLOAD_LIMITED));
    }

    private void clearOnlyOfficeCache(String fullPath, Integer storageId, boolean isFolder) {
        try {
            String storageKey = storageSourceService.findStorageKeyById(storageId);
            if (isFolder) {
                List<OnlyOfficeFile> caches = OnlyOfficeKeyCacheUtils.removeByFolder(new OnlyOfficeFile(storageKey, fullPath));
                if (CollectionUtils.isNotEmpty(caches) && log.isDebugEnabled()) {
                    log.debug("删除/重命名文件夹时, 清除 OnlyOffice 缓存 {} 个", caches.size());
                }
            } else {
                OnlyOfficeFile onlyOfficeFile = OnlyOfficeKeyCacheUtils.removeByFile(new OnlyOfficeFile(storageKey, fullPath));
                if (onlyOfficeFile != null && log.isDebugEnabled()) {
                    log.debug("删除/重命名文件时, 清除 OnlyOffice 缓存: {}", onlyOfficeFile);
                }
            }
        } catch (Exception e) {
            log.error("清除 OnlyOffice 缓存失败", e);
        }
    }

}