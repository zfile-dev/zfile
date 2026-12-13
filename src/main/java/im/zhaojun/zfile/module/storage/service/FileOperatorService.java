package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.request.operator.*;
import im.zhaojun.zfile.module.storage.model.result.operator.BatchOperatorResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class FileOperatorService {

    private final FileOperationPasswordCheckService fileOperationPasswordCheckService;

    private final StoragePermissionService storagePermissionService;

    private final FileOperationOrchestrator fileOperationOrchestrator;

    private final StorageSourceResolver storageSourceResolver;

    private final AuditLogService auditLogService;

    private final BatchFileOperationService batchFileOperationService;

    public void mkdir(NewFolderRequest newFolderRequest) {
        Map<String, Object> detail = AuditValueFormatter.detail("storageKey", newFolderRequest.getStorageKey(),
                "path", newFolderRequest.getPath(),
                "name", newFolderRequest.getName());
        try {
            fileOperationPasswordCheckService.verifyDirectoryPassword(newFolderRequest.getStorageKey(),
                    newFolderRequest.getPath(),
                    newFolderRequest.getPassword());
            AbstractBaseFileService<?> fileService = storageSourceResolver.getByStorageKey(newFolderRequest.getStorageKey());
            boolean succeeded = fileOperationOrchestrator.newFolder(fileService,
                    newFolderRequest.getPath(), newFolderRequest.getName());
            if (succeeded) {
                log.info("创建文件夹成功, storageKey: {}, 路径: {}, 名称: {}",
                        newFolderRequest.getStorageKey(), newFolderRequest.getPath(), newFolderRequest.getName());
                recordFileAuditSuccess(AuditLogActionEnum.FILE_MKDIR, newFolderRequest.getName(),
                        "创建文件夹成功", detail);
                return;
            } else {
                log.warn("创建文件夹失败, storageKey: {}, 路径: {}, 名称: {}",
                        newFolderRequest.getStorageKey(), newFolderRequest.getPath(), newFolderRequest.getName());
                throw new BizException(ErrorCode.SYSTEM_ERROR, "创建失败");
            }
        } catch (Exception e) {
            recordFileAuditFailure(AuditLogActionEnum.FILE_MKDIR, newFolderRequest.getName(),
                    "创建文件夹失败", AuditValueFormatter.detailWithMessage(detail, e.getMessage()));
            throw e;
        }
    }

    public List<BatchOperatorResult> deleteFile(BatchDeleteRequest batchDeleteRequest) {
        try {
            storagePermissionService.check(batchDeleteRequest.getStorageKey(), FileOperatorTypeEnum.DELETE);
            AbstractBaseFileService<?> fileService = storageSourceResolver.getByStorageKey(batchDeleteRequest.getStorageKey());
            if (fileService == null) {
                throw new BizException(ErrorCode.BIZ_STORAGE_NOT_FOUND);
            }

            List<BatchDeleteRequest.DeleteItem> deleteItems = batchDeleteRequest.getDeleteItems();

            List<BatchOperatorResult> batchOperatorResults = batchFileOperationService.deleteBatch(
                    fileService, batchDeleteRequest.getStorageKey(), deleteItems);

            String deleteType = resolveDeleteType(deleteItems);
            recordBatchFileAudit(AuditLogActionEnum.FILE_DELETE, batchDeleteRequest.getStorageKey(), "delete",
                    deleteType, null, null, batchOperatorResults, null, deleteSummaryPrefix(deleteType));
            return batchOperatorResults;
        } catch (Exception e) {
            Map<String, Object> detail = AuditValueFormatter.detail("storageKey", batchDeleteRequest.getStorageKey(),
                    "action", "delete",
                    "message", LogSanitizer.sanitizeAuditMessage(e.getMessage()));
            recordFileAuditFailure(AuditLogActionEnum.FILE_DELETE, null,
                    "批量删除文件失败", detail);
            throw e;
        }
    }

    public void rename(RenameFileRequest renameFileRequest) {
        Map<String, Object> detail = AuditValueFormatter.detail("storageKey", renameFileRequest.getStorageKey(),
                "type", "file",
                "path", renameFileRequest.getPath(),
                "name", renameFileRequest.getName(),
                "targetName", renameFileRequest.getNewName());
        try {
            fileOperationPasswordCheckService.verifyDirectoryPassword(renameFileRequest.getStorageKey(),
                    renameFileRequest.getPath(),
                    renameFileRequest.getPassword());
            AbstractBaseFileService<?> fileService = storageSourceResolver.getByStorageKey(renameFileRequest.getStorageKey());
            boolean succeeded = fileOperationOrchestrator.renameFile(fileService,
                    renameFileRequest.getPath(), renameFileRequest.getName(), renameFileRequest.getNewName());
            if (succeeded) {
                log.info("重命名文件成功, storageKey: {}, 路径: {}, 原名称: {}, 新名称: {}",
                        renameFileRequest.getStorageKey(), renameFileRequest.getPath(),
                        renameFileRequest.getName(), renameFileRequest.getNewName());
                recordFileAuditSuccess(AuditLogActionEnum.FILE_RENAME, renameFileRequest.getName(),
                        "重命名文件成功", detail);
                return;
            } else {
                log.warn("重命名文件失败, storageKey: {}, 路径: {}, 原名称: {}, 新名称: {}",
                        renameFileRequest.getStorageKey(), renameFileRequest.getPath(),
                        renameFileRequest.getName(), renameFileRequest.getNewName());
                throw new BizException(ErrorCode.SYSTEM_ERROR, "重命名失败");
            }
        } catch (Exception e) {
            recordFileAuditFailure(AuditLogActionEnum.FILE_RENAME, renameFileRequest.getName(),
                    "重命名文件失败", AuditValueFormatter.detailWithMessage(detail, e.getMessage()));
            throw e;
        }
    }

    public void renameFolder(RenameFolderRequest renameFolderRequest) {
        Map<String, Object> detail = AuditValueFormatter.detail("storageKey", renameFolderRequest.getStorageKey(),
                "type", "folder",
                "path", renameFolderRequest.getPath(),
                "name", renameFolderRequest.getName(),
                "targetName", renameFolderRequest.getNewName());
        try {
            fileOperationPasswordCheckService.verifyRenameFolderPasswords(renameFolderRequest.getStorageKey(),
                    renameFolderRequest.getPath(),
                    renameFolderRequest.getParentPathPassword(),
                    renameFolderRequest.getName(),
                    renameFolderRequest.getSourceFolderPassword());
            AbstractBaseFileService<?> fileService = storageSourceResolver.getByStorageKey(renameFolderRequest.getStorageKey());
            boolean succeeded = fileOperationOrchestrator.renameFolder(fileService,
                    renameFolderRequest.getPath(), renameFolderRequest.getName(), renameFolderRequest.getNewName());
            if (succeeded) {
                log.info("重命名文件夹成功, storageKey: {}, 路径: {}, 原名称: {}, 新名称: {}",
                        renameFolderRequest.getStorageKey(), renameFolderRequest.getPath(),
                        renameFolderRequest.getName(), renameFolderRequest.getNewName());
                recordFileAuditSuccess(AuditLogActionEnum.FILE_RENAME, renameFolderRequest.getName(),
                        "重命名文件夹成功", detail);
                return;
            } else {
                log.warn("重命名文件夹失败, storageKey: {}, 路径: {}, 原名称: {}, 新名称: {}",
                        renameFolderRequest.getStorageKey(), renameFolderRequest.getPath(),
                        renameFolderRequest.getName(), renameFolderRequest.getNewName());
                throw new BizException(ErrorCode.SYSTEM_ERROR, "重命名失败");
            }
        } catch (Exception e) {
            recordFileAuditFailure(AuditLogActionEnum.FILE_RENAME, renameFolderRequest.getName(),
                    "重命名文件夹失败", AuditValueFormatter.detailWithMessage(detail, e.getMessage()));
            throw e;
        }
    }

    public List<BatchOperatorResult> moveFile(BatchMoveOrCopyFileRequest batchMoveOrCopyFileRequest,
                                    String action,
                                    String type) {
        AuditLogActionEnum auditAction = resolveBatchOperationAuditAction(action);
        String summaryPrefix = "批量" + ("move".equals(action) ? "移动" : "复制") + ("file".equals(type) ? "文件" : "文件夹");
        try {
            storagePermissionService.check(batchMoveOrCopyFileRequest.getStorageKey(),
                    "move".equals(action) ? FileOperatorTypeEnum.MOVE : FileOperatorTypeEnum.COPY);
            fileOperationPasswordCheckService.verifyBothDirectoryPasswords(batchMoveOrCopyFileRequest.getStorageKey(),
                    batchMoveOrCopyFileRequest.getPath(),
                    batchMoveOrCopyFileRequest.getSrcPathPassword(),
                    batchMoveOrCopyFileRequest.getTargetPath(),
                    batchMoveOrCopyFileRequest.getTargetPathPassword());
            if (batchMoveOrCopyFileRequest.getNameList().size() != batchMoveOrCopyFileRequest.getTargetNameList().size()) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST);
            }

            String storageKey = batchMoveOrCopyFileRequest.getStorageKey();
            AbstractBaseFileService<?> fileService = storageSourceResolver.getByStorageKey(storageKey);

            List<BatchOperatorResult> batchOperatorResults = batchFileOperationService.moveOrCopyBatch(
                    fileService, storageKey, action, type, batchMoveOrCopyFileRequest);

            recordBatchFileAudit(auditAction, storageKey, action, type,
                    batchMoveOrCopyFileRequest.getPath(), batchMoveOrCopyFileRequest.getTargetPath(),
                    batchOperatorResults, batchMoveOrCopyFileRequest.getTargetNameList(), summaryPrefix);
            return batchOperatorResults;
        } catch (Exception e) {
            Map<String, Object> detail = AuditValueFormatter.detail("storageKey", batchMoveOrCopyFileRequest.getStorageKey(),
                    "action", action,
                    "type", type,
                    "path", batchMoveOrCopyFileRequest.getPath(),
                    "targetPath", batchMoveOrCopyFileRequest.getTargetPath(),
                    "message", LogSanitizer.sanitizeAuditMessage(e.getMessage()));
            recordFileAuditFailure(auditAction, null, summaryPrefix + "失败", detail);
            throw e;
        }
    }

    private void recordFileAuditSuccess(AuditLogActionEnum action, String resourceName, String summary, Object detail) {
        auditLogService.success(action, "FILE", null, resourceName, summary, detail);
    }

    private void recordFileAuditFailure(AuditLogActionEnum action, String resourceName, String summary, Object detail) {
        auditLogService.fail(action, "FILE", null, resourceName, summary, detail);
    }

    private void recordBatchFileAudit(AuditLogActionEnum action, String storageKey, String operatorAction, String type,
                                      String path, String targetPath, List<BatchOperatorResult> results,
                                      List<String> targetNames, String summaryPrefix) {
        int successCount = (int) results.stream().filter(BatchOperatorResult::isSuccess).count();
        int failCount = results.size() - successCount;
        Map<String, Object> detail = AuditValueFormatter.detail("storageKey", storageKey,
                "action", operatorAction,
                "type", type,
                "path", path,
                "targetPath", targetPath,
                "successCount", successCount,
                "failCount", failCount,
                "items", buildBatchAuditItems(results, targetNames, targetPath));
        String prefix = summaryPrefix == null ? "批量文件操作" : summaryPrefix;
        String summary = prefix + " " + results.size() + " 项";
        if (failCount == 0) {
            recordFileAuditSuccess(action, buildBatchResourceName(results), summary, detail);
        } else {
            recordFileAuditFailure(action, buildBatchResourceName(results), summary, detail);
        }
    }

    private List<Map<String, Object>> buildBatchAuditItems(List<BatchOperatorResult> results,
                                                           List<String> targetNames,
                                                           String targetPath) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (int i = 0; i < results.size(); i++) {
            BatchOperatorResult result = results.get(i);
            String targetName = targetNames != null && targetNames.size() > i ? targetNames.get(i) : null;
            items.add(AuditValueFormatter.detail("path", result.getPath(),
                    "name", result.getName(),
                    "targetPath", targetPath,
                    "targetName", targetName,
                    "result", result.isSuccess() ? "success" : "fail",
                    "message", LogSanitizer.sanitizeAuditMessage(result.getMessage())));
        }
        return items;
    }

    private String resolveDeleteType(List<BatchDeleteRequest.DeleteItem> deleteItems) {
        Set<FileTypeEnum> types = new HashSet<>();
        for (BatchDeleteRequest.DeleteItem item : deleteItems) {
            types.add(item.getType());
        }
        if (types.size() != 1) {
            return "mixed";
        }
        return types.iterator().next() == FileTypeEnum.FOLDER ? "folder" : "file";
    }

    /**
     * 按删除项类型生成批量删除的摘要前缀.
     *
     * @param   deleteType
     *          删除项类型, 取值 file / folder / mixed
     * @return  批量删除摘要前缀
     */
    private String deleteSummaryPrefix(String deleteType) {
        return switch (deleteType) {
            case "file" -> "批量删除文件";
            case "folder" -> "批量删除文件夹";
            default -> "批量删除";
        };
    }

    /**
     * 构建批量操作的资源名摘要, 取首项文件名, 多项时附加数量.
     * 批量操作没有单一资源, 资源名以首项 + 总数概括, 不写入动作描述.
     *
     * @param   results
     *          批量操作结果列表
     * @return  资源名摘要; 列表为空时返回 null
     */
    private String buildBatchResourceName(List<BatchOperatorResult> results) {
        if (results == null || results.isEmpty()) {
            return null;
        }
        String firstName = results.get(0).getName();
        if (results.size() == 1) {
            return firstName;
        }
        return firstName + " 等 " + results.size() + " 项";
    }

    private AuditLogActionEnum resolveBatchOperationAuditAction(String action) {
        if ("copy".equals(action)) {
            return AuditLogActionEnum.FILE_COPY;
        }
        if ("move".equals(action)) {
            return AuditLogActionEnum.FILE_MOVE;
        }
        throw new BizException(ErrorCode.BIZ_BAD_REQUEST);
    }

}