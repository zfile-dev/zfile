package im.zhaojun.zfile.module.storage.extension;

import im.zhaojun.zfile.module.storage.service.query.model.BrowseDirectory;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import org.springframework.stereotype.Component;

/**
 * 不缓存目录列表的默认实现，每次都从源存储读取；没有其他 {@link DirectoryListCache} 时生效。
 *
 * @author zhaojun
 */
@Component
public class NoDirectoryListCache implements DirectoryListCache {

    @Override
    public Result list(AbstractBaseFileService<?> fileService, BrowseDirectory directory, Loader loader) throws Exception {
        return Result.uncached(loader.load());
    }

}