package im.zhaojun.zfile.module.storage.extension;

import im.zhaojun.zfile.module.storage.chain.FileContext;
import org.springframework.stereotype.Component;

/**
 * 不过滤文件列表的默认实现，没有其他 {@link FileListAccessFilter} 时生效。
 *
 * @author zhaojun
 */
@Component
public class NoopFileListAccessFilter implements FileListAccessFilter {

    @Override
    public void execute(FileContext context) {
    }

}