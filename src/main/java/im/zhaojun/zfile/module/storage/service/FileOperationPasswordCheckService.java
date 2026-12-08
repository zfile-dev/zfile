package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.log.model.enums.AuditLogSceneEnum;
import im.zhaojun.zfile.module.password.model.dto.VerifyResultDTO;
import im.zhaojun.zfile.module.password.service.PasswordConfigService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 文件操作密码校验服务。
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class FileOperationPasswordCheckService {

    @Resource
    private PasswordConfigService passwordConfigService;

    @Resource
    private StorageSourceResolver storageSourceResolver;

    /**
     * 校验目录密码。
     *
     * @param   storageKey
     *          存储源 key
     *
     * @param   path
     *          目录路径
     *
     * @param   password
     *          输入密码
     */
    public void verifyDirectoryPassword(String storageKey, String path, String password) {
        AbstractBaseFileService<?> fileService = getRequiredFileService(storageKey);
        VerifyResultDTO verifyResultDTO = verifyDirectoryPasswordResult(fileService, path, password);
        if (!verifyResultDTO.isPassed()) {
            passwordConfigService.recordVerifyFail(storageKey, path, null, AuditLogSceneEnum.FILE_OPERATION.getValue(),
                    null, verifyResultDTO);
            throw new BizException(verifyResultDTO.getErrorCode());
        }
    }

    /**
     * 校验源目录和目标目录密码。
     *
     * @param   storageKey
     *          存储源 key
     *
     * @param   sourcePath
     *          源目录
     *
     * @param   sourcePassword
     *          源目录密码
     *
     * @param   targetPath
     *          目标目录
     *
     * @param   targetPassword
     *          目标目录密码
     */
    public void verifyBothDirectoryPasswords(String storageKey,
                                             String sourcePath,
                                             String sourcePassword,
                                             String targetPath,
                                             String targetPassword) {
        AbstractBaseFileService<?> fileService = getRequiredFileService(storageKey);
        verifyDirectoryPassword(storageKey, sourcePath, sourcePassword);
        verifyDirectoryPassword(storageKey, targetPath, targetPassword);
    }

    /**
     * 校验重命名文件夹时涉及的父目录和源文件夹自身密码。
     *
     * @param   storageKey
     *          存储源 key
     *
     * @param   parentPath
     *          父目录
     *
     * @param   parentPassword
     *          父目录密码
     *
     * @param   sourceName
     *          源文件夹名称
     *
     * @param   sourceFolderPassword
     *          源文件夹自身密码
     */
    public void verifyRenameFolderPasswords(String storageKey,
                                            String parentPath,
                                            String parentPassword,
                                            String sourceName,
                                            String sourceFolderPassword) {
        AbstractBaseFileService<?> fileService = getRequiredFileService(storageKey);
        verifyDirectoryPassword(storageKey, parentPath, parentPassword);
        verifyDirectoryPassword(storageKey, StringUtils.concat(parentPath, sourceName), sourceFolderPassword);
    }

    /**
     * 根据目录路径校验密码。
     *
     * @param   fileService
     *          存储源服务
     *
     * @param   path
     *          目录路径
     *
     * @param   password
     *          输入密码
     */
    public void verifyDirectoryPassword(AbstractBaseFileService<?> fileService, String path, String password) {
        VerifyResultDTO verifyResultDTO = verifyDirectoryPasswordResult(fileService, path, password);
        if (!verifyResultDTO.isPassed()) {
            throw new BizException(verifyResultDTO.getErrorCode());
        }
    }

    /**
     * 根据目录路径校验密码并返回结果。
     *
     * @param   fileService
     *          存储源服务
     *
     * @param   path
     *          目录路径
     *
     * @param   password
     *          输入密码
     *
     * @return  校验结果
     */
    public VerifyResultDTO verifyDirectoryPasswordResult(AbstractBaseFileService<?> fileService, String path, String password) {
        if (fileService == null) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_FOUND);
        }

        String fullPath = StringUtils.concat(fileService.getCurrentUserBasePath(), path);
        if (log.isDebugEnabled()) {
            log.debug("校验文件操作目录密码, storageId: {}, path: {}", fileService.getStorageId(), fullPath);
        }
        return passwordConfigService.verifyPassword(fileService.getStorageId(), fullPath, password);
    }

    /**
     * 根据目录路径和缓存结果校验密码。
     *
     * @param   fileService
     *          存储源服务
     *
     * @param   path
     *          目录路径
     *
     * @param   password
     *          输入密码
     *
     * @param   pathCheckCache
     *          按路径缓存校验结果
     *
     * @return  校验结果
     */
    public VerifyResultDTO verifyDirectoryPasswordResult(AbstractBaseFileService<?> fileService,
                                                         String path,
                                                         String password,
                                                         Map<String, Boolean> pathCheckCache) {
        Boolean cachedResult = pathCheckCache.get(path);
        if (BooleanUtils.isTrue(cachedResult)) {
            return VerifyResultDTO.success();
        }
        if (BooleanUtils.isFalse(cachedResult)) {
            return VerifyResultDTO.fail(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_ERROR);
        }

        VerifyResultDTO verifyResultDTO = verifyDirectoryPasswordResult(fileService, path, password);
        pathCheckCache.put(path, verifyResultDTO.isPassed());
        return verifyResultDTO;
    }

    /**
     * 校验被操作文件夹自身密码并复用路径级缓存。
     *
     * @param   fileService
     *          存储源服务
     *
     * @param   parentPath
     *          父目录
     *
     * @param   folderName
     *          文件夹名称
     *
     * @param   password
     *          输入密码
     *
     * @param   pathCheckCache
     *          按路径缓存校验结果
     *
     * @return  校验结果
     */
    public VerifyResultDTO verifySourceFolderPasswordResult(AbstractBaseFileService<?> fileService,
                                                            String parentPath,
                                                            String folderName,
                                                            String password,
                                                            Map<String, Boolean> pathCheckCache) {
        return verifyDirectoryPasswordResult(fileService,
                StringUtils.concat(parentPath, folderName),
                password,
                pathCheckCache);
    }

    private AbstractBaseFileService<?> getRequiredFileService(String storageKey) {
        AbstractBaseFileService<?> fileService = storageSourceResolver.getByStorageKey(storageKey);
        if (fileService == null) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_FOUND);
        }
        return fileService;
    }

}