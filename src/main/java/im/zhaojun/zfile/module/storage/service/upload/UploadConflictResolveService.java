package im.zhaojun.zfile.module.storage.service.upload;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.UploadConflictStrategyEnum;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.model.result.UploadConflictDecision;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.StoragePermissionService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.Set;

/**
 * 写入前重新检查远端文件状态，避免预检后的变化导致意外覆盖。
 *
 * @author zhaojun
 */
@Service
public class UploadConflictResolveService {

    @Resource
    private StoragePermissionService storagePermissionService;

    /**
     * 重命名取名的最大尝试次数.
     */
    private static final int MAX_RENAME_ATTEMPTS = 1000;

    /**
     * 以写入时刻的真实存储状态解析最终上传行为.
     *
     * @param   fileService
     *          存储源服务
     * @param   path
     *          上传目录
     * @param   name
     *          原始文件名
     * @param   strategy
     *          冲突策略
     * @return  上传冲突决策
     */
    public UploadConflictDecision resolve(AbstractBaseFileService<?> fileService,
                                          String path,
                                          String name,
                                          UploadConflictStrategyEnum strategy) {
        UploadConflictStrategyEnum actualStrategy = strategy == null
                ? UploadConflictStrategyEnum.OVERWRITE
                : strategy;
        FileItemResult existingItem = getExistingItem(fileService, path, name);
        if (existingItem == null) {
            // 写入那一刻已不存在: 含 RENAME 原名已空的情况, 直接用原名
            return UploadConflictDecision.upload(path, name, name);
        }

        return switch (actualStrategy) {
            case OVERWRITE -> {
                if (existingItem.getType() == FileTypeEnum.FOLDER) {
                    // 不允许用文件覆盖同名目录
                    throw new BizException(ErrorCode.BIZ_FILE_ALREADY_EXIST);
                }
                storagePermissionService.check(fileService, FileOperatorTypeEnum.UPLOAD_OVERWRITE);
                yield UploadConflictDecision.of(path, name, name, false, false, true);
            }
            case SKIP -> UploadConflictDecision.skipped(path, name);
            case FAIL_ON_EXIST -> throw new BizException(ErrorCode.BIZ_FILE_ALREADY_EXIST);
            case RENAME -> resolveRename(fileService, path, name);
        };
    }

    /**
     * 预检阶段生成建议名, 综合目标目录真实存在的名称与本批次已占位的名称, 避免同批次内互撞.
     *
     * @param   existingNames
     *          目标目录真实存在的名称集合
     * @param   reservedNames
     *          本批次已占位的名称集合, 会被本方法写入
     * @param   name
     *          原始文件名
     * @return  可用的建议名
     */
    public String reserveSuggestedName(Collection<String> existingNames, Set<String> reservedNames, String name) {
        if (!contains(existingNames, name) && reservedNames.add(name)) {
            return name;
        }
        for (int i = 1; i <= MAX_RENAME_ATTEMPTS; i++) {
            String candidate = appendIndex(name, i);
            if (!contains(existingNames, candidate) && reservedNames.add(candidate)) {
                return candidate;
            }
        }
        throw new BizException(ErrorCode.BIZ_FILE_ALREADY_EXIST);
    }

    /**
     * 在文件名末尾扩展名之前插入序号, 隐藏文件与无扩展名文件在末尾追加.
     *
     * @param   name
     *          原始文件名
     * @param   index
     *          序号
     * @return  追加序号后的文件名
     */
    public String appendIndex(String name, int index) {
        int dotIndex = name.lastIndexOf('.');
        if (dotIndex <= 0 || dotIndex == name.length() - 1) {
            // 无扩展名(README)、隐藏文件(.env)、以点结尾(file.) 一律末尾追加
            return name + "(" + index + ")";
        }
        return name.substring(0, dotIndex) + "(" + index + ")" + name.substring(dotIndex);
    }

    private UploadConflictDecision resolveRename(AbstractBaseFileService<?> fileService, String path, String name) {
        for (int i = 1; i <= MAX_RENAME_ATTEMPTS; i++) {
            String candidate = appendIndex(name, i);
            if (getExistingItem(fileService, path, candidate) == null) {
                return UploadConflictDecision.upload(path, name, candidate);
            }
        }
        throw new BizException(ErrorCode.BIZ_FILE_ALREADY_EXIST);
    }

    /**
     * 查询目标是否存在, 兼容 getFileItem 返回 null 或抛出文件不存在两种约定.
     */
    private FileItemResult getExistingItem(AbstractBaseFileService<?> fileService, String path, String name) {
        try {
            return fileService.getFileItem(StringUtils.concat(path, name));
        } catch (BizException e) {
            // 文件不存在, 或父目录尚不存在(写时建路径的存储源上传文件夹时子目录待创建): 均视为目标不存在, 无冲突
            if (ErrorCode.BIZ_FILE_NOT_EXIST.getCode().equals(e.getCode())
                    || ErrorCode.BIZ_FOLDER_NOT_EXIST.getCode().equals(e.getCode())) {
                return null;
            }
            throw e;
        }
    }

    private boolean contains(Collection<String> existingNames, String name) {
        return existingNames != null && existingNames.contains(name);
    }

}