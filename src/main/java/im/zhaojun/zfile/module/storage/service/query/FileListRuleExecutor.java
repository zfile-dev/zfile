package im.zhaojun.zfile.module.storage.service.query;

import im.zhaojun.zfile.module.storage.chain.FileContext;
import im.zhaojun.zfile.module.storage.chain.command.FileAccessPermissionVerifyCommand;
import im.zhaojun.zfile.module.storage.chain.command.FileDownloadPermissionCommand;
import im.zhaojun.zfile.module.storage.chain.command.FileHiddenCommand;
import im.zhaojun.zfile.module.storage.chain.command.FileSortCommand;
import im.zhaojun.zfile.module.storage.chain.command.FolderPasswordMarkCommand;
import im.zhaojun.zfile.module.storage.chain.command.FolderPasswordVerifyCommand;
import im.zhaojun.zfile.module.storage.extension.FileListAccessFilter;
import im.zhaojun.zfile.module.storage.model.request.base.FileListRequest;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseListAppRequest;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseSceneResolved;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 文件列表规则执行器。
 *
 * @author zhaojun
 */
@Service
public class FileListRuleExecutor {

    @Resource
    private FileAccessPermissionVerifyCommand fileAccessPermissionVerifyCommand;

    @Resource
    private FolderPasswordVerifyCommand folderPasswordVerifyCommand;

    @Resource
    private FileHiddenCommand fileHiddenCommand;

    @Resource
    private FileListAccessFilter fileListAccessFilter;

    @Resource
    private FileSortCommand fileSortCommand;

    @Resource
    private FileDownloadPermissionCommand fileDownloadPermissionCommand;

    @Resource
    private FolderPasswordMarkCommand folderPasswordMarkCommand;

    /**
     * 按固定业务顺序执行文件列表规则。
     *
     * @param   resolved
     *          浏览场景解析结果
     *
     * @param   request
     *          浏览请求
     *
     * @param   fileItemList
     *          原始文件列表
     *
     * @return  规则执行后的文件上下文
     */
    public FileContext execute(BrowseSceneResolved resolved,
                               BrowseListAppRequest request,
                               List<FileItemResult> fileItemList) {
        FileListRequest fileListRequest = new FileListRequest();
        fileListRequest.setStorageKey(resolved.getStorageKey());
        fileListRequest.setPath(request.getPath());
        fileListRequest.setPassword(request.getFolderPassword());
        fileListRequest.setOrderBy(request.getOrderBy());
        fileListRequest.setOrderDirection(request.getOrderDirection());

        FileContext fileContext = FileContext.builder()
                .storageId(resolved.getStorageId())
                .fileListRequest(fileListRequest)
                .fileItemList(fileItemList)
                .stableSort(request.getPage() != null)
                .fileService(resolved.getFileService())
                .operatorUserId(resolved.getOperatorUserId())
                .build();
        fileAccessPermissionVerifyCommand.execute(fileContext);
        folderPasswordVerifyCommand.execute(fileContext);
        fileHiddenCommand.execute(fileContext);
        fileListAccessFilter.execute(fileContext);
        fileSortCommand.execute(fileContext);
        fileDownloadPermissionCommand.execute(fileContext);
        folderPasswordMarkCommand.execute(fileContext);
        return fileContext;
    }

}