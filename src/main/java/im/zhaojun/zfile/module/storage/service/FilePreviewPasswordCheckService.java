package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.password.model.dto.VerifyResultDTO;
import im.zhaojun.zfile.module.password.service.PasswordConfigService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 文件预览密码校验服务。
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class FilePreviewPasswordCheckService {

    @Resource
    private PasswordConfigService passwordConfigService;

    @Resource
    private StorageSourceResolver storageSourceResolver;

    /**
     * 按文件父目录校验预览密码。
     *
     * @param   storageKey
     *          存储源 key
     *
     * @param   filePath
     *          文件路径
     *
     * @param   password
     *          输入密码
     */
    public void verifyPreviewFileAccess(String storageKey, String filePath, String password) {
        AbstractBaseFileService<?> fileService = storageSourceResolver.getByStorageKey(storageKey);
        if (fileService == null) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_FOUND);
        }

        String parentPath = FileUtils.getParentPath(filePath);
        String fullPath = StringUtils.concat(fileService.getCurrentUserBasePath(), parentPath);
        if (log.isDebugEnabled()) {
            log.debug("校验文件预览目录密码, storageId: {}, filePath: {}, parentPath: {}",
                    fileService.getStorageId(),
                    filePath,
                    fullPath);
        }
        VerifyResultDTO verifyResultDTO = passwordConfigService.verifyPassword(fileService.getStorageId(), fullPath, password);
        if (!verifyResultDTO.isPassed()) {
            throw new BizException(verifyResultDTO.getErrorCode());
        }
    }

}