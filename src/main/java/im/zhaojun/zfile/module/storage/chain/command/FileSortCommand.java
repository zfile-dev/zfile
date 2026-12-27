package im.zhaojun.zfile.module.storage.chain.command;

import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.storage.chain.FileContext;
import im.zhaojun.zfile.module.storage.model.request.base.FileListRequest;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.util.FileComparator;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 根据请求中的排序参数处理文件列表。
 *
 * @author zhaojun
 */
@Service
public class FileSortCommand {

    @Resource
    private SystemConfigService systemConfigService;

    /**
     * 按照请求的排序字段和方向进行文件排序.
     *
     * @param   context
     *          文件列表规则处理上下文
     */
    public void execute(FileContext context) {
        List<FileItemResult> fileItemList = context.getFileItemList();
        FileListRequest fileListRequest = context.getFileListRequest();

        if (fileListRequest.getOrderBy() == null || fileListRequest.getOrderDirection() == null) {
            return;
        }

        // 创建副本, 防止排序和过滤对原数据产生影响
        List<FileItemResult> copyList = new ArrayList<>(fileItemList);

        boolean folderFirst = systemConfigService.getSystemConfig().getFolderFirst() != Boolean.FALSE;

        String direction = fileListRequest.getOrderDirection();
        Comparator<FileItemResult> order = new FileComparator(fileListRequest.getOrderBy(), direction, folderFirst);
        if (context.isStableSort()) {
            // 同值条目不能依赖驱动的枚举顺序，否则翻页时可能重复或漏掉文件。
            order = order.thenComparing(new FileComparator("name", direction, false))
                    .thenComparing(FileItemResult::getName).thenComparing(FileItemResult::getType);
        }
        copyList.sort(order);
        context.setFileItemList(copyList);
    }

}