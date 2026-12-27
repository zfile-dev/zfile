package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.log.model.enums.AuditLogSceneEnum;
import im.zhaojun.zfile.module.password.model.dto.VerifyResultDTO;
import im.zhaojun.zfile.module.password.service.PasswordConfigService;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.request.operator.BatchDeleteRequest;
import im.zhaojun.zfile.module.storage.model.request.operator.BatchMoveOrCopyFileRequest;
import im.zhaojun.zfile.module.storage.model.result.operator.BatchOperatorResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.BatchMoveSupport;
import im.zhaojun.zfile.module.storage.service.upload.UploadConflictStrategyContext;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Slf4j
@Service
public class BatchFileOperationService {

    /**
     * 批量移动 / 复制日志与失败提示中 action、type 参数对应的中文名称
     */
    private static final Map<String, String> OPERATION_LABELS = Map.of(
            "move", "移动",
            "copy", "复制",
            "file", "文件",
            "folder", "文件夹");

    @Resource
    private FileOperationPasswordCheckService fileOperationPasswordCheckService;

    @Resource
    private FileOperationOrchestrator fileOperationOrchestrator;

    @Resource
    private PasswordConfigService passwordConfigService;

    /**
     * 批量删除文件 / 文件夹，逐项校验父目录与源文件夹密码后执行删除。
     *
     * @param   fileService
     *          存储源服务
     *
     * @param   storageKey
     *          存储源 key（用于密码失败审计）
     *
     * @param   deleteItems
     *          待删除项列表
     *
     * @return  逐项操作结果
     */
    public List<BatchOperatorResult> deleteBatch(AbstractBaseFileService<?> fileService, String storageKey,
                                                 List<BatchDeleteRequest.DeleteItem> deleteItems) {
        Map<String, Boolean> pathCheckCache = new HashMap<>();
        List<BatchOperatorResult> batchOperatorResults = new ArrayList<>();

        for (var item : deleteItems) {
            if (item == null || StringUtils.isBlank(item.getName()) || StringUtils.isBlank(item.getPath()) || item.getType() == null) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST);
            }
            FileUtils.checkPathSecurity(item.getPath());
            checkPathSegment(item.getName());
        }

        for (BatchDeleteRequest.DeleteItem deleteItem : deleteItems) {
            String deletePath = deleteItem.getPath();
            String deleteName = deleteItem.getName();
            FileTypeEnum deleteType = deleteItem.getType();
            String parentPathPassword = resolvePassword(deleteItem.getParentPathPassword(), deleteItem.getPassword());
            String sourceFolderPassword = resolvePassword(deleteItem.getSourceFolderPassword(), deleteItem.getPassword());

            Boolean pathCheckResult = pathCheckCache.get(deletePath);

            // 缓存值为 false, 则即为失败, 直接跳过此删除的文件
            if (BooleanUtils.isFalse(pathCheckResult)) {
                batchOperatorResults.add(BatchOperatorResult.fail(deletePath, deleteName, "密码错误"));
                continue;
            }

            // 缓存没有, 则进行校验
            if (pathCheckResult == null) {
                VerifyResultDTO verifyResultDTO = fileOperationPasswordCheckService.verifyDirectoryPasswordResult(fileService,
                        deletePath,
                        parentPathPassword,
                        pathCheckCache);
                if (!verifyResultDTO.isPassed()) {
                    log.warn("因密码原因删除失败, 类型: {}, 路径: {}, 名称: {}, 原因: {}", deleteType, deletePath, deleteName, verifyResultDTO.getErrorCode());
                    passwordConfigService.recordVerifyFail(storageKey, deletePath, deleteName,
                            AuditLogSceneEnum.DELETE_PARENT.getValue(), deleteName, verifyResultDTO);
                    batchOperatorResults.add(passwordFail(deletePath, deleteName, verifyResultDTO, deletePath));
                    continue;
                }
            }

            if (deleteType == FileTypeEnum.FOLDER) {
                VerifyResultDTO verifyResultDTO = fileOperationPasswordCheckService.verifySourceFolderPasswordResult(fileService,
                        deletePath,
                        deleteName,
                        sourceFolderPassword,
                        pathCheckCache);
                if (!verifyResultDTO.isPassed()) {
                    String sourceFolderPath = StringUtils.concat(deletePath, deleteName);
                    log.warn("因源文件夹密码原因删除失败, 路径: {}, 名称: {}, 原因: {}", deletePath, deleteName, verifyResultDTO.getErrorCode());
                    passwordConfigService.recordVerifyFail(storageKey, sourceFolderPath, deleteName,
                            AuditLogSceneEnum.DELETE_SOURCE_FOLDER.getValue(), deleteName, verifyResultDTO);
                    batchOperatorResults.add(passwordFail(deletePath, deleteName, verifyResultDTO, sourceFolderPath));
                    continue;
                }
            }

            boolean succeeded = false;
            try {
                if (deleteType == FileTypeEnum.FILE) {
                    succeeded = fileOperationOrchestrator.deleteFile(fileService, deletePath, deleteName);
                } else if (deleteType == FileTypeEnum.FOLDER) {
                    succeeded = fileOperationOrchestrator.deleteFolder(fileService, deletePath, deleteName);
                }

                if (succeeded) {
                    batchOperatorResults.add(BatchOperatorResult.success(deletePath, deleteName));
                } else {
                    batchOperatorResults.add(BatchOperatorResult.fail(deletePath, deleteName, "操作失败"));
                }
            } catch (Exception e) {
                log.error("删除文件/文件夹失败, 文件路径: {}, 文件名称: {}", deletePath, deleteName, e);
                batchOperatorResults.add(BatchOperatorResult.fail(deletePath, deleteName, e.getMessage()));
            }
        }

        return batchOperatorResults;
    }

    /**
     * 批量移动 / 复制文件 / 文件夹，逐项校验源文件夹密码、拦截移动到自身子目录后执行。
     *
     * @param   fileService
     *          存储源服务
     *
     * @param   storageKey
     *          存储源 key（用于密码失败审计）
     *
     * @param   action
     *          操作类型：move / copy
     *
     * @param   type
     *          资源类型：file / folder
     *
     * @param   request
     *          批量移动 / 复制请求
     *
     * @return  逐项操作结果
     */
    public List<BatchOperatorResult> moveOrCopyBatch(AbstractBaseFileService<?> fileService, String storageKey,
                                                     String action, String type, BatchMoveOrCopyFileRequest request) {
        List<BatchOperatorResult> batchOperatorResults = new ArrayList<>();

        List<String> targetNameList = request.getTargetNameList();
        if (targetNameList == null || request.getNameList() == null || targetNameList.size() != request.getNameList().size()) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST);
        }
        FileUtils.checkPathSecurity(request.getPath(), request.getTargetPath());
        request.getNameList().forEach(this::checkPathSegment);
        targetNameList.forEach(this::checkPathSegment);
        String srcPath = request.getPath();
        String targetPath = request.getTargetPath();
        Map<String, Boolean> pathCheckCache = new HashMap<>();

        // 原生批量移动没有逐项目标锁或条件写入语义。
        boolean nativeMove = !UploadConflictStrategyContext.requiresConditionalCreate()
                && fileService instanceof BatchMoveSupport && "move".equals(action)
                && targetNameList.size() > 1 && targetNameList.equals(request.getNameList())
                && new HashSet<>(targetNameList).size() == targetNameList.size();
        List<Integer> pending = new ArrayList<>();

        for (int i = 0; i < targetNameList.size(); i++) {
            String srcName = request.getNameList().get(i);
            String targetName = request.getTargetNameList().get(i);

            if (StringUtils.isBlank(srcName) || StringUtils.isBlank(targetName) || StringUtils.isBlank(srcPath) || StringUtils.isBlank(targetPath)) {
                batchOperatorResults.add(BatchOperatorResult.fail(srcPath, srcName, "参数错误"));
                continue;
            }

            String srcFullPath = StringUtils.concat(srcPath, srcName);
            if ("folder".equals(type) && (targetPath.equals(srcFullPath) || targetPath.startsWith(srcFullPath + "/"))) {
                batchOperatorResults.add(BatchOperatorResult.fail(srcPath, srcName, "不能" + OPERATION_LABELS.get(action) + OPERATION_LABELS.get(type) + "到自己的子文件夹下"));
                continue;
            }

            if ("folder".equals(type)) {
                VerifyResultDTO verifyResultDTO = fileOperationPasswordCheckService.verifySourceFolderPasswordResult(fileService,
                        srcPath,
                        srcName,
                        getSourceFolderPassword(request, i),
                        pathCheckCache);
                if (!verifyResultDTO.isPassed()) {
                    log.warn("因源文件夹密码原因批量{}文件夹失败，源文件路径: {}, 源文件名称: {}, 原因: {}",
                            OPERATION_LABELS.get(action), srcPath, srcName, verifyResultDTO.getErrorCode());
                    passwordConfigService.recordVerifyFail(storageKey, srcFullPath, srcName,
                            resolveSourceFolderAuditScene(action).getValue(), srcName, verifyResultDTO);
                    batchOperatorResults.add(passwordFail(srcPath, srcName, verifyResultDTO, srcFullPath));
                    continue;
                }
            }

            if (nativeMove) {
                pending.add(i);
                batchOperatorResults.add(null);
                continue;
            }

            boolean succeeded = false;
            try {
                if ("move".equals(action)) {
                    if ("file".equals(type)) {
                        succeeded = fileOperationOrchestrator.moveFile(fileService, srcPath, srcName, targetPath, targetName);
                    } else if ("folder".equals(type)) {
                        succeeded = fileOperationOrchestrator.moveFolder(fileService, srcPath, srcName, targetPath, targetName);
                    }
                } else if ("copy".equals(action)) {
                    if ("file".equals(type)) {
                        succeeded = fileOperationOrchestrator.copyFile(fileService, srcPath, srcName, targetPath, targetName);
                    } else if ("folder".equals(type)) {
                        succeeded = fileOperationOrchestrator.copyFolder(fileService, srcPath, srcName, targetPath, targetName);
                    }
                }

                if (succeeded) {
                    batchOperatorResults.add(BatchOperatorResult.success(srcPath, srcName));
                } else {
                    batchOperatorResults.add(BatchOperatorResult.fail(srcPath, srcName, "操作失败"));
                }
            } catch (Exception e) {
                if (e instanceof BizException bizException) {
                    if (!Objects.equals(bizException.getCode(), ErrorCode.BIZ_UNSUPPORTED_OPERATION.getCode())) {
                        log.warn("批量{}{}失败，源文件路径: {}, 源文件名称: {}, 目标文件路径: {}, 目标文件名称: {}, err: {}", OPERATION_LABELS.get(action), OPERATION_LABELS.get(type), srcPath, srcName, targetPath, targetName, e.getMessage());
                    }
                } else {
                    log.error("批量{}{}失败，源文件路径: {}, 源文件名称: {}, 目标文件路径: {}, 目标文件名称: {}", OPERATION_LABELS.get(action), OPERATION_LABELS.get(type), srcPath, srcName, targetPath, targetName, e);
                }
                batchOperatorResults.add(BatchOperatorResult.fail(srcPath, srcName, e.getMessage()));
            }
        }

        if (!pending.isEmpty()) {
            List<String> names = pending.stream().map(targetNameList::get).toList();
            try {
                Map<String, String> failures = fileOperationOrchestrator.moveBatch(fileService, (BatchMoveSupport) fileService,
                        srcPath, names, targetPath, "folder".equals(type) ? FileTypeEnum.FOLDER : FileTypeEnum.FILE);
                for (int index : pending) {
                    String name = targetNameList.get(index);
                    batchOperatorResults.set(index, failures.containsKey(name)
                            ? BatchOperatorResult.fail(srcPath, name, failures.get(name))
                            : BatchOperatorResult.success(srcPath, name));
                }
            } catch (RuntimeException e) {
                for (int index : pending) {
                    batchOperatorResults.set(index, BatchOperatorResult.fail(srcPath, targetNameList.get(index), e.getMessage()));
                }
            }
        }
        return batchOperatorResults;
    }

    private BatchOperatorResult passwordFail(String path, String name, VerifyResultDTO verifyResultDTO, String passwordPath) {
        ErrorCode errorCode = verifyResultDTO.getErrorCode();
        return BatchOperatorResult.fail(path, name, errorCode.getMessage(), errorCode.getCode(), passwordPath);
    }

    private AuditLogSceneEnum resolveSourceFolderAuditScene(String action) {
        if ("copy".equals(action)) {
            return AuditLogSceneEnum.COPY_SOURCE_FOLDER;
        }
        if ("move".equals(action)) {
            return AuditLogSceneEnum.MOVE_SOURCE_FOLDER;
        }
        throw new BizException(ErrorCode.BIZ_BAD_REQUEST);
    }

    private String getSourceFolderPassword(BatchMoveOrCopyFileRequest request, int index) {
        List<String> passwordList = request.getSourceFolderPasswordList();
        if (passwordList != null && passwordList.size() > index && StringUtils.isNotEmpty(passwordList.get(index))) {
            return passwordList.get(index);
        }
        return resolvePassword(request.getSourceFolderPassword(), request.getSrcPathPassword());
    }

    private String resolvePassword(String primaryPassword, String fallbackPassword) {
        return StringUtils.isNotEmpty(primaryPassword) ? primaryPassword : fallbackPassword;
    }

    private void checkPathSegment(String name) {
        if (StringUtils.isNotBlank(name)) {
            FileUtils.checkNameSecurity(name);
        }
    }

}