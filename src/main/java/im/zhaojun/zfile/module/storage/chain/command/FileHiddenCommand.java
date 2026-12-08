package im.zhaojun.zfile.module.storage.chain.command;

import im.zhaojun.zfile.module.filter.service.FilterConfigService;
import im.zhaojun.zfile.module.storage.chain.FileContext;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;

/**
 * 过滤此存储源通过规则隐藏的文件。
 *
 * @author zhaojun
 */
@Service
public class FileHiddenCommand {

    @Resource
    private FilterConfigService filterConfigService;

    /**
     * 隐藏命中存储源过滤规则的文件.
     *
     * @param   context
     *          文件列表规则处理上下文
     */
    public void execute(FileContext context) {
        context.setFileItemList(filterConfigService.filterHiddenItems(context.getStorageId(), context.getFileItemList()));
    }

}