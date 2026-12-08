package im.zhaojun.zfile.module.storage.chain.command;

import im.zhaojun.zfile.core.util.CollectionUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.password.service.PasswordConfigService;
import im.zhaojun.zfile.module.storage.chain.FileContext;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 在文件列表返回前为每个子文件夹标记密码保护状态。
 *
 * @author zhaojun
 */
@Service
@RequiredArgsConstructor
public class FolderPasswordMarkCommand {

    private final PasswordConfigService passwordConfigService;

    private final SystemConfigService systemConfigService;

    /**
     * 为列表中的子文件夹标记密码保护状态.
     *
     * @param   context
     *          文件列表规则处理上下文
     */
    public void execute(FileContext context) {
        // 全局开关关闭时不标记密码保护状态, 前端不展示锁图标 (不影响进入文件夹时的密码校验, 校验由 FolderPasswordVerifyCommand 独立负责)
        if (systemConfigService.getSystemConfig().getShowFolderPasswordBadge() == Boolean.FALSE) {
            return;
        }

        List<FileItemResult> fileItemList = context.getFileItemList();
        if (CollectionUtils.isEmpty(fileItemList)) {
            return;
        }

        // 存储源用户基目录, 用于拼接子文件夹全路径
        String basePath = context.getFileService().getCurrentUserBasePath();

        // 收集所有子文件夹的全路径
        List<String> folderFullPaths = new ArrayList<>();
        for (FileItemResult fileItem : fileItemList) {
            if (fileItem.getType() == FileTypeEnum.FOLDER) {
                folderFullPaths.add(StringUtils.concat(basePath, fileItem.getFullPath()));
            }
        }
        if (folderFullPaths.isEmpty()) {
            return;
        }

        // 一次性解析出处于密码保护规则下的文件夹全路径集合
        Set<String> protectedPaths = passwordConfigService.resolveProtectedFolderPaths(
                context.getStorageId(), context.getOperatorUserId(), folderFullPaths);
        if (protectedPaths.isEmpty()) {
            return;
        }

        // 回填标记: 仅对受保护的子文件夹设置 true, 其余保持 null
        for (FileItemResult fileItem : fileItemList) {
            if (fileItem.getType() == FileTypeEnum.FOLDER
                    && protectedPaths.contains(StringUtils.concat(basePath, fileItem.getFullPath()))) {
                fileItem.setPasswordProtected(Boolean.TRUE);
            }
        }
    }

}