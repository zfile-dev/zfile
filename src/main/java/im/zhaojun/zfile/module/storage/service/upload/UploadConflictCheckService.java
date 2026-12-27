package im.zhaojun.zfile.module.storage.service.upload;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.request.operator.UploadConflictCheckRequest;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.model.result.UploadConflictCheckResult;
import im.zhaojun.zfile.module.storage.service.FileOperationPasswordCheckService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * 批量检查远端文件与同批次文件的上传命名冲突，返回可写性和建议名称。
 *
 * @author zhaojun
 */
@Service
public class UploadConflictCheckService {

    @Resource
    private FileOperationPasswordCheckService fileOperationPasswordCheckService;

    @Resource
    private UploadConflictResolveService uploadConflictResolveService;

    /**
     * 批量预检上传冲突。
     *
     * @param   fileService
     *          目标存储源服务
     * @param   request
     *          批量冲突预检请求（含待上传项与各目录密码）
     * @return  逐项冲突预检结果，目录密码 / 校验异常时该目录下各项标记为失败
     */
    public List<UploadConflictCheckResult> checkConflicts(AbstractBaseFileService<?> fileService,
                                                          UploadConflictCheckRequest request) {
        return checkConflicts(fileService, request, (path, name) -> {});
    }

    public List<UploadConflictCheckResult> checkConflicts(AbstractBaseFileService<?> fileService,
                                                          UploadConflictCheckRequest request,
                                                          BiConsumer<String, String> checkTarget) {
        Map<String, List<UploadConflictCheckRequest.Item>> itemsByPath = new LinkedHashMap<>();
        for (UploadConflictCheckRequest.Item item : request.getItems()) {
            itemsByPath.computeIfAbsent(item.getPath(), ignored -> new ArrayList<>()).add(item);
        }

        List<UploadConflictCheckResult> results = new ArrayList<>();
        for (Map.Entry<String, List<UploadConflictCheckRequest.Item>> entry : itemsByPath.entrySet()) {
            String path = entry.getKey();
            List<UploadConflictCheckRequest.Item> pathItems = entry.getValue();
            try {
                FileUtils.checkPathSecurity(path);
                String password = resolvePathPassword(request, path);
                fileOperationPasswordCheckService.verifyDirectoryPassword(fileService, path, password);

                List<FileItemResult> fileItems = listExistingFiles(fileService, path);
                Map<String, FileItemResult> existingItemMap = new HashMap<>();
                for (FileItemResult fileItem : fileItems) {
                    existingItemMap.put(fileItem.getName(), fileItem);
                }
                Set<String> reservedNames = new HashSet<>();
                List<UploadConflictCheckResult> directoryResults = new ArrayList<>(pathItems.size());
                for (var item : pathItems) {
                    directoryResults.add(buildConflictCheckResult(path, item, existingItemMap, reservedNames, checkTarget));
                }
                results.addAll(directoryResults);
            } catch (BizException e) {
                for (UploadConflictCheckRequest.Item item : pathItems) {
                    UploadConflictCheckResult failed = UploadConflictCheckResult.failed(path, item.getName(), e.getCode(), e.getMessage());
                    failed.setId(item.getId());
                    results.add(failed);
                }
            } catch (Exception e) {
                for (UploadConflictCheckRequest.Item item : pathItems) {
                    UploadConflictCheckResult failed = UploadConflictCheckResult.failed(path, item.getName(),
                            ErrorCode.SYSTEM_ERROR.getCode(), e.getMessage());
                    failed.setId(item.getId());
                    results.add(failed);
                }
            }
        }
        return results;
    }

    private List<FileItemResult> listExistingFiles(AbstractBaseFileService<?> fileService, String path) throws Exception {
        try {
            return fileService.fileList(path);
        } catch (BizException e) {
            // 如果报错目录不存在且存储源是上传时会自动创建不存在文件夹的，直接返回空列表
            if (ErrorCode.BIZ_FOLDER_NOT_EXIST.getCode().equals(e.getCode())
                    && !fileService.getStorageSourceMetadata().isNeedCreateFolderBeforeUpload()) {
                return Collections.emptyList();
            }
            throw e;
        }
    }

    private String resolvePathPassword(UploadConflictCheckRequest request, String path) {
        Map<String, String> pathPasswordMap = request.getPathPasswordMap();
        if (pathPasswordMap != null && StringUtils.isNotEmpty(pathPasswordMap.get(path))) {
            return pathPasswordMap.get(path);
        }
        return request.getPassword();
    }

    private UploadConflictCheckResult buildConflictCheckResult(String path,
                                                              UploadConflictCheckRequest.Item item,
                                                              Map<String, FileItemResult> existingItemMap,
                                                              Set<String> reservedNames,
                                                              BiConsumer<String, String> checkTarget) {
        String suggestedName = null;
        try {
            FileUtils.checkNameSecurity(item.getName());
            checkTarget.accept(path, item.getName());
            suggestedName = uploadConflictResolveService.reserveSuggestedName(existingItemMap.keySet(), reservedNames, item.getName());
            if (!item.getName().equals(suggestedName)) {
                checkTarget.accept(path, suggestedName);
            }
        } catch (BizException e) {
            if (suggestedName != null) {
                reservedNames.remove(suggestedName);
            }
            var failed = UploadConflictCheckResult.failed(path, item.getName(), e.getCode(), e.getMessage());
            failed.setId(item.getId());
            return failed;
        }
        FileItemResult existingItem = existingItemMap.get(item.getName());
        UploadConflictCheckResult result = new UploadConflictCheckResult();
        result.setId(item.getId());
        result.setPath(path);
        result.setName(item.getName());
        result.setExists(existingItem != null);
        result.setExistingType(existingItem == null ? null : existingItem.getType());
        result.setDirectoryConflict(existingItem != null && existingItem.getType() == FileTypeEnum.FOLDER);
        result.setSuggestedName(suggestedName);
        result.setBatchConflict(existingItem == null && !suggestedName.equals(item.getName()));
        return result;
    }

}