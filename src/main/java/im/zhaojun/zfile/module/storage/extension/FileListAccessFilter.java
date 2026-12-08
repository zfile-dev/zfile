package im.zhaojun.zfile.module.storage.extension;

import im.zhaojun.zfile.module.storage.chain.FileContext;

/**
 * 文件列表按访问规则过滤，在隐藏规则之后、排序之前执行。
 *
 * @author zhaojun
 */
public interface FileListAccessFilter {

    /**
     * 过滤上下文中的文件列表，访问被拒绝时抛出业务异常。
     *
     * @param   context
     *          文件列表上下文
     */
    void execute(FileContext context);

}