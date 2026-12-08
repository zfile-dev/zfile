package im.zhaojun.zfile.module.storage.extension;

import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 不移除条目的默认实现，没有其他 {@link SystemEntryFilter} 时生效。
 *
 * @author zhaojun
 */
@Component
public class NoopSystemEntryFilter implements SystemEntryFilter {

    @Override
    public List<FileItemResult> filter(List<FileItemResult> items) {
        return items;
    }

}