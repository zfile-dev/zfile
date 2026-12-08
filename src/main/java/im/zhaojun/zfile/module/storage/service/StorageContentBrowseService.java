package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.core.util.ExceptionMessageUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.request.BrowseStorageContentRequest;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.model.result.StorageContentBrowseItemResult;
import im.zhaojun.zfile.module.storage.model.result.StorageContentBrowseResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 已保存存储源内容浏览服务。
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class StorageContentBrowseService {

    private static final int MAX_RESULT_SIZE = 500;

    private final StorageSourceResolver storageSourceResolver;

    public StorageContentBrowseService(StorageSourceResolver storageSourceResolver) {
        this.storageSourceResolver = storageSourceResolver;
    }

    /**
     * 从已保存存储源的基础目录浏览当前层资源。
     *
     * @param   storageId
     *          存储源 ID
     * @param   request
     *          浏览请求
     * @return  当前层资源及双路径坐标
     */
    public StorageContentBrowseResult browse(Integer storageId, BrowseStorageContentRequest request) {
        if (storageId == null || request == null) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST);
        }

        String visiblePath = normalizeAbsolutePath(request.getPath(), "浏览路径");
        String rootPath = normalizeAbsolutePath(request.getRootPath(), "用户根路径");
        String storagePath = normalizeAbsolutePath(StringUtils.concat(rootPath, visiblePath), "存储源内路径");

        try {
            AbstractBaseFileService<?> fileService = storageSourceResolver.getSavedByStorageId(storageId);
            List<FileItemResult> fileList = fileService.fileListInStorageRoot(storagePath);
            validateEmptyListPath(fileService, storagePath, fileList);
            return buildResult(visiblePath, storagePath, fileList, Boolean.TRUE.equals(request.getIncludeFiles()));
        } catch (BizException e) {
            if (isPathNotFound(e)) {
                throw new NotFoundAccessException(ErrorCode.BIZ_FOLDER_NOT_EXIST);
            }
            throw e;
        } catch (Exception e) {
            String reason = ExceptionMessageUtils.rootCauseSummary(e);
            log.warn("存储源内容浏览失败, storageId: {}, rootPath: {}, path: {}, reason: {}",
                    storageId, rootPath, visiblePath, reason);
            throw new BizException(ErrorCode.BIZ_STORAGE_INIT_ERROR, "浏览失败: " + reason);
        }
    }

    private StorageContentBrowseResult buildResult(String visiblePath, String storagePath,
                                                   List<FileItemResult> fileList, boolean includeFiles) {
        List<StorageContentBrowseItemResult> items = new ArrayList<>();
        boolean truncated = false;
        if (fileList != null) {
            for (FileItemResult fileItem : fileList) {
                if (!isSelectable(fileItem, includeFiles)) {
                    continue;
                }
                if (items.size() >= MAX_RESULT_SIZE) {
                    truncated = true;
                    break;
                }
                items.add(toResultItem(fileItem, visiblePath, storagePath));
            }
        }

        StorageContentBrowseResult result = new StorageContentBrowseResult();
        result.setVisiblePath(visiblePath);
        result.setStoragePath(storagePath);
        result.setTruncated(truncated);
        result.setItems(items);
        return result;
    }

    private boolean isSelectable(FileItemResult fileItem, boolean includeFiles) {
        if (fileItem == null || StringUtils.isBlank(fileItem.getName()) || fileItem.getType() == null) {
            return false;
        }
        return includeFiles || fileItem.getType() == FileTypeEnum.FOLDER;
    }

    private StorageContentBrowseItemResult toResultItem(FileItemResult fileItem, String visiblePath,
                                                        String storagePath) {
        StorageContentBrowseItemResult result = new StorageContentBrowseItemResult();
        result.setName(fileItem.getName());
        result.setType(fileItem.getType());
        result.setVisibleFullPath(StringUtils.concat(visiblePath, fileItem.getName()));
        result.setStorageFullPath(StringUtils.concat(storagePath, fileItem.getName()));
        return result;
    }

    private String normalizeAbsolutePath(String path, String fieldName) {
        String normalized = StringUtils.isBlank(path) ? StringUtils.SLASH : path.trim();
        if (!normalized.startsWith(StringUtils.SLASH)
                || normalized.indexOf('\\') >= 0
                || containsEncodedOctet(normalized)
                || normalized.chars().anyMatch(Character::isISOControl)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, fieldName + "不合法");
        }

        for (String segment : normalized.split(StringUtils.SLASH)) {
            if (".".equals(segment) || "..".equals(segment)) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, fieldName + "不合法");
            }
        }

        normalized = StringUtils.removeDuplicateSlashesAndTrimEnd(normalized);
        return StringUtils.isEmpty(normalized) ? StringUtils.SLASH : normalized;
    }

    private boolean containsEncodedOctet(String path) {
        for (int index = 0; index + 2 < path.length(); index++) {
            if (path.charAt(index) == '%'
                    && Character.digit(path.charAt(index + 1), 16) >= 0
                    && Character.digit(path.charAt(index + 2), 16) >= 0) {
                return true;
            }
        }
        return false;
    }

    private boolean isPathNotFound(BizException exception) {
        return ErrorCode.BIZ_FILE_NOT_EXIST.getCode().equals(exception.getCode())
                || ErrorCode.BIZ_FOLDER_NOT_EXIST.getCode().equals(exception.getCode());
    }

    private void validateEmptyListPath(AbstractBaseFileService<?> fileService, String storagePath,
                                       List<FileItemResult> fileList) {
        if (StringUtils.SLASH.equals(storagePath)
                || fileList == null
                || !fileList.isEmpty()
                || !(fileService instanceof AbstractProxyTransferService<?> proxyTransferService)) {
            return;
        }

        FileItemResult pathItem = proxyTransferService.getFileItemInStorageRoot(storagePath);
        if (pathItem == null || pathItem.getType() != FileTypeEnum.FOLDER) {
            throw new NotFoundAccessException(ErrorCode.BIZ_FOLDER_NOT_EXIST);
        }
    }

}