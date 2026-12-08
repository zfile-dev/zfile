package im.zhaojun.zfile.module.storage.controller.file;

import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.DateUtils;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.NewFileTemplateTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.UploadConflictStrategyEnum;
import im.zhaojun.zfile.module.storage.model.request.operator.*;
import im.zhaojun.zfile.module.storage.model.result.UploadConflictCheckResult;
import im.zhaojun.zfile.module.storage.model.result.UploadConflictDecision;
import im.zhaojun.zfile.module.storage.model.result.UploadPrepareResult;
import im.zhaojun.zfile.module.storage.model.result.operator.BatchOperatorResult;
import im.zhaojun.zfile.module.storage.model.result.operator.NewFileResult;
import im.zhaojun.zfile.module.storage.service.BatchFileOperationService;
import im.zhaojun.zfile.module.storage.service.FileOperationOrchestrator;
import im.zhaojun.zfile.module.storage.service.FileOperationPasswordCheckService;
import im.zhaojun.zfile.module.storage.service.StoragePermissionService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.service.file.NewFileTemplateService;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
import im.zhaojun.zfile.module.storage.service.upload.UploadConflictCheckService;
import im.zhaojun.zfile.module.storage.service.upload.UploadConflictResolveService;
import im.zhaojun.zfile.module.storage.service.upload.UploadConflictStrategyContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.io.InputStream;
import java.util.*;

/**
 * 文件操作相关接口, 如新建文件夹, 上传文件, 删除文件, 移动文件等.
 *
 * @author zhaojun
 */
@Tag(name = "文件操作模块")
@ApiSort(3)
@Slf4j
@RestController
@RequestMapping("/api/file/operator")
@RequiredArgsConstructor
public class FileOperatorController {

    private final FileOperationPasswordCheckService fileOperationPasswordCheckService;

    private final StoragePermissionService storagePermissionService;

    private final FileOperationOrchestrator fileOperationOrchestrator;

    private final StorageSourceResolver storageSourceResolver;

    private final AuditLogService auditLogService;

    private final NewFileTemplateService newFileTemplateService;

    private final UploadConflictResolveService uploadConflictResolveService;

    private final UploadConflictCheckService uploadConflictCheckService;

    private final BatchFileOperationService batchFileOperationService;

    @ApiOperationSupport(order = 1)
    @Operation(summary = "创建文件夹")
    @PostMapping("/mkdir")
    @DemoDisable
    public AjaxJson<Void> mkdir(@Valid @RequestBody NewFolderRequest newFolderRequest) {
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
                return AjaxJson.getSuccess("创建成功");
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


    @ApiOperationSupport(order = 2)
    @Operation(summary = "批量删除文件/文件夹")
    @PostMapping("/delete/batch")
    @DemoDisable
    public AjaxJson<List<BatchOperatorResult>> deleteFile(@Valid @RequestBody BatchDeleteRequest batchDeleteRequest) {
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
            return AjaxJson.getSuccessData(batchOperatorResults);
        } catch (Exception e) {
            Map<String, Object> detail = AuditValueFormatter.detail("storageKey", batchDeleteRequest.getStorageKey(),
                    "action", "delete",
                    "message", LogSanitizer.sanitizeAuditMessage(e.getMessage()));
            recordFileAuditFailure(AuditLogActionEnum.FILE_DELETE, null,
                    "批量删除文件失败", detail);
            throw e;
        }
    }


    @ApiOperationSupport(order = 3)
    @Operation(summary = "重命名文件")
    @PostMapping("/rename/file")
    @DemoDisable
    public AjaxJson<Void> rename(@Valid @RequestBody RenameFileRequest renameFileRequest) {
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
                return AjaxJson.getSuccess("重命名成功");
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


    @ApiOperationSupport(order = 4)
    @Operation(summary = "重命名文件夹")
    @PostMapping("/rename/folder")
    @DemoDisable
    public AjaxJson<Void> renameFolder(@Valid @RequestBody RenameFolderRequest renameFolderRequest) {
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
                return AjaxJson.getSuccess("重命名成功");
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

    @ApiOperationSupport(order = 5)
    @Operation(summary = "上传文件")
    @PostMapping("/upload/file")
    @DemoDisable
    public AjaxJson<String> getUploadFileUrl(@Valid @RequestBody UploadFileRequest uploadFileRequest) {
        if (log.isDebugEnabled()) {
            log.debug("获取上传地址, storageKey: {}, 路径: {}, 文件名: {}, 大小: {}",
                    uploadFileRequest.getStorageKey(), uploadFileRequest.getPath(),
                    uploadFileRequest.getName(), uploadFileRequest.getSize());
        }
        Map<String, Object> detail = AuditValueFormatter.detail("storageKey", uploadFileRequest.getStorageKey(),
                "path", uploadFileRequest.getPath(),
                "name", uploadFileRequest.getName(),
                "size", uploadFileRequest.getSize());
        try {
            storagePermissionService.check(uploadFileRequest.getStorageKey(), FileOperatorTypeEnum.UPLOAD);
            fileOperationPasswordCheckService.verifyDirectoryPassword(uploadFileRequest.getStorageKey(),
                    uploadFileRequest.getPath(),
                    uploadFileRequest.getPassword());
            AbstractBaseFileService<?> fileService = storageSourceResolver.getByStorageKey(uploadFileRequest.getStorageKey());
            UploadConflictDecision decision = uploadConflictResolveService.resolve(fileService,
                    uploadFileRequest.getPath(), uploadFileRequest.getName(), UploadConflictStrategyEnum.OVERWRITE);
            String uploadUrl;
            try (UploadConflictStrategyContext.Scope ignored =
                     UploadConflictStrategyContext.use(UploadConflictStrategyEnum.OVERWRITE)) {
                uploadUrl = fileOperationOrchestrator.getUploadUrl(fileService,
                        decision.getPath(), decision.getName(), uploadFileRequest.getSize());
            }
            recordFileAuditSuccess(AuditLogActionEnum.FILE_UPLOAD, uploadFileRequest.getName(),
                    "获取上传地址成功", detail);
            return AjaxJson.getSuccessData(uploadUrl);
        } catch (Exception e) {
            recordFileAuditFailure(AuditLogActionEnum.FILE_UPLOAD, uploadFileRequest.getName(),
                    "获取上传地址失败", AuditValueFormatter.detailWithMessage(detail, e.getMessage()));
            throw e;
        }
    }

    @ApiOperationSupport(order = 5)
    @Operation(summary = "上传文件准备(按冲突策略落定最终名)")
    @PostMapping("/upload/file/prepare")
    @DemoDisable
    public AjaxJson<UploadPrepareResult> prepareUploadFile(@Valid @RequestBody UploadFileRequest uploadFileRequest) {
        String fileName = uploadFileRequest.getName();
        UploadConflictStrategyEnum strategy = uploadFileRequest.getConflictStrategy() == null
                ? UploadConflictStrategyEnum.OVERWRITE
                : uploadFileRequest.getConflictStrategy();
        Map<String, Object> detail = AuditValueFormatter.detail("storageKey", uploadFileRequest.getStorageKey(),
                "path", uploadFileRequest.getPath(),
                "name", fileName,
                "size", uploadFileRequest.getSize(),
                "conflictStrategy", strategy.getValue());
        try {
            storagePermissionService.check(uploadFileRequest.getStorageKey(), FileOperatorTypeEnum.UPLOAD);
            FileUtils.checkPathSecurity(uploadFileRequest.getPath());
            fileOperationPasswordCheckService.verifyDirectoryPassword(uploadFileRequest.getStorageKey(),
                    uploadFileRequest.getPath(),
                    uploadFileRequest.getPassword());
            AbstractBaseFileService<?> fileService = storageSourceResolver.getByStorageKey(uploadFileRequest.getStorageKey());
            UploadConflictDecision decision = uploadConflictResolveService.resolve(fileService,
                    uploadFileRequest.getPath(), fileName, strategy);
            if (decision.isSkipped()) {
                recordFileAuditSuccess(AuditLogActionEnum.FILE_UPLOAD, fileName, "上传准备跳过", detail);
                return AjaxJson.getSuccessData(UploadPrepareResult.skipped(decision));
            }
            try (UploadConflictStrategyContext.Scope ignored = UploadConflictStrategyContext.use(strategy)) {
                String uploadUrl = fileOperationOrchestrator.getUploadUrl(fileService, decision.getPath(), decision.getName(),
                        uploadFileRequest.getSize());
                recordFileAuditSuccess(AuditLogActionEnum.FILE_UPLOAD, decision.getName(),
                        "上传准备完成", detail);
                return AjaxJson.getSuccessData(UploadPrepareResult.upload(uploadUrl, decision));
            }
        } catch (Exception e) {
            recordFileAuditFailure(AuditLogActionEnum.FILE_UPLOAD, fileName,
                    "上传准备失败", AuditValueFormatter.detailWithMessage(detail, e.getMessage()));
            throw e;
        }
    }

    @ApiOperationSupport(order = 5)
    @Operation(summary = "批量上传冲突预检")
    @PostMapping("/upload/conflicts/check")
    @DemoDisable
    public AjaxJson<List<UploadConflictCheckResult>> checkUploadConflicts(
            @Valid @RequestBody UploadConflictCheckRequest request) {
        storagePermissionService.check(request.getStorageKey(), FileOperatorTypeEnum.UPLOAD);
        AbstractBaseFileService<?> fileService = storageSourceResolver.getByStorageKey(request.getStorageKey());
        return AjaxJson.getSuccessData(uploadConflictCheckService.checkConflicts(fileService, request));
    }

    @ApiOperationSupport(order = 5)
    @Operation(summary = "上传空文件")
    @PostMapping("/upload/empty/file")
    @DemoDisable
    public AjaxJson<UploadConflictDecision> uploadEmptyFile(@Valid @RequestBody UploadFileRequest uploadFileRequest) throws Exception {
        String fileName = uploadFileRequest.getName();
        UploadConflictStrategyEnum strategy = uploadFileRequest.getConflictStrategy() == null
                ? UploadConflictStrategyEnum.OVERWRITE
                : uploadFileRequest.getConflictStrategy();
        Map<String, Object> detail = AuditValueFormatter.detail("storageKey", uploadFileRequest.getStorageKey(),
                "path", uploadFileRequest.getPath(),
                "name", fileName,
                "size", 0,
                "conflictStrategy", strategy.getValue());
        try {
            storagePermissionService.check(uploadFileRequest.getStorageKey(), FileOperatorTypeEnum.UPLOAD);
            FileUtils.checkPathSecurity(uploadFileRequest.getPath());
            fileOperationPasswordCheckService.verifyDirectoryPassword(uploadFileRequest.getStorageKey(),
                    uploadFileRequest.getPath(),
                    uploadFileRequest.getPassword());
            AbstractBaseFileService<?> fileService = storageSourceResolver.getByStorageKey(uploadFileRequest.getStorageKey());
            if (!(fileService instanceof AbstractProxyTransferService<?> proxyService)) {
                throw new BizException(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION);
            }
            UploadConflictDecision decision = fileOperationOrchestrator.uploadFileWithConflictStrategy(proxyService,
                    uploadFileRequest.getPath(), fileName, strategy, 0L,
                    target -> InputStream.nullInputStream());
            if (decision.isSkipped()) {
                log.info("上传空文件跳过(目标已存在), storageKey: {}, 路径: {}, 名称: {}, 策略: {}",
                        uploadFileRequest.getStorageKey(), uploadFileRequest.getPath(), fileName, strategy.getValue());
                recordFileAuditSuccess(AuditLogActionEnum.FILE_UPLOAD, fileName, "上传空文件跳过", detail);
                return AjaxJson.getSuccessData(decision);
            }
            log.info("上传空文件成功, storageKey: {}, 路径: {}, 名称: {}",
                    uploadFileRequest.getStorageKey(), uploadFileRequest.getPath(), decision.getName());
            recordFileAuditSuccess(AuditLogActionEnum.FILE_UPLOAD, decision.getName(),
                    "上传空文件成功", detail);
            return AjaxJson.getSuccessData(decision);
        } catch (Exception e) {
            recordFileAuditFailure(AuditLogActionEnum.FILE_UPLOAD, fileName,
                    "上传空文件失败", AuditValueFormatter.detailWithMessage(detail, e.getMessage()));
            throw e;
        }
    }

    @ApiOperationSupport(order = 6)
    @Operation(summary = "(移动/复制)(文件/文件夹)")
    @PostMapping("/{action:move|copy}/{type:file|folder}")
    @DemoDisable
    public AjaxJson<List<BatchOperatorResult>> moveFile(@Valid @RequestBody BatchMoveOrCopyFileRequest batchMoveOrCopyFileRequest,
                                    @PathVariable("action") String action,
                                    @PathVariable("type") String type) {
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
            return AjaxJson.getSuccessData(batchOperatorResults);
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

    @ApiOperationSupport(order = 7)
    @Operation(summary = "新建文件")
    @PostMapping("/new/file")
    @DemoDisable
    public AjaxJson<NewFileResult> newFile(@Valid @RequestBody NewFileRequest request) throws Exception {
        String fileName = request.getName();
        Map<String, Object> detail = AuditValueFormatter.detail("storageKey", request.getStorageKey(),
                "path", request.getPath(),
                "name", fileName,
                "templateType", request.getTemplateType());
        try {
            storagePermissionService.check(request.getStorageKey(), FileOperatorTypeEnum.NEW_FILE);
            NewFileTemplateTypeEnum templateType = NewFileTemplateTypeEnum.ofIgnoreCase(request.getTemplateType());
            String baseName = StringUtils.trim(request.getName());
            FileUtils.checkPathSecurity(request.getPath());
            fileName = baseName + "." + templateType.getExtension();
            detail = AuditValueFormatter.detail("storageKey", request.getStorageKey(),
                    "path", request.getPath(),
                    "name", fileName,
                    "templateType", request.getTemplateType());

            fileOperationPasswordCheckService.verifyDirectoryPassword(request.getStorageKey(),
                    request.getPath(),
                    request.getPassword());

            AbstractBaseFileService<?> fileService = storageSourceResolver.getByStorageKey(request.getStorageKey());
            if (!(fileService instanceof AbstractProxyTransferService<?> proxyService)) {
                throw new BizException(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION);
            }

            String fullPath = StringUtils.concat(request.getPath(), fileName);
            NewFileTemplateService.NewFileTemplate template = newFileTemplateService.resolve(templateType);
            fileOperationOrchestrator.uploadFileWithConflictStrategy(proxyService, request.getPath(), fileName,
                    UploadConflictStrategyEnum.FAIL_ON_EXIST, template.size(), target -> template.inputStreamSupplier().get());

            log.info("新建文件成功, storageKey: {}, 路径: {}, 名称: {}, 类型: {}, 大小: {}",
                    request.getStorageKey(), request.getPath(), fileName, templateType, template.size());
            recordFileAuditSuccess(AuditLogActionEnum.FILE_NEW_FILE, fileName,
                    "新建文件成功", detail);
            return AjaxJson.getSuccessData(NewFileResult.builder()
                    .path(request.getPath())
                    .name(fileName)
                    .fullPath(fullPath)
                    .size(template.size())
                    .time(DateUtils.formatDateTime(new Date()))
                    .build());
        } catch (Exception e) {
            recordFileAuditFailure(AuditLogActionEnum.FILE_NEW_FILE, fileName,
                    "新建文件失败", AuditValueFormatter.detailWithMessage(detail, e.getMessage()));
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