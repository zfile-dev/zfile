package im.zhaojun.zfile.module.storage.chain.command;

import im.zhaojun.zfile.module.storage.chain.FileContext;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;


/**
 * 检查是否有权限下载和预览文件，如果都没有权限，则去除返回结果中的下载地址。
 *
 * @author zhaojun
 */
@Service
@RequiredArgsConstructor
public class FileDownloadPermissionCommand {

    private final UserStorageSourceService userStorageSourceService;

    /**
     * 当没有预览和下载权限时，去除返回结果中的 url 字段.
     *
     * @param   context
     *          文件列表规则处理上下文
     */
    public void execute(FileContext context) {
        Integer storageId = context.getStorageId();
        Integer operatorUserId = context.getOperatorUserId();

        boolean hasDownloadPermission = userStorageSourceService.hasUserStorageOperatorPermission(operatorUserId, storageId, FileOperatorTypeEnum.DOWNLOAD);
        boolean hasPreviewPermission = userStorageSourceService.hasUserStorageOperatorPermission(operatorUserId, storageId, FileOperatorTypeEnum.PREVIEW);

        context.setFileContentAllowed(hasDownloadPermission || hasPreviewPermission);
        if (context.isFileContentAllowed()) {
            return;
        }
        context.getFileItemList().forEach(file -> {
            file.setUrl(null);
            file.setDownloadUrl(null);
        });
    }

}