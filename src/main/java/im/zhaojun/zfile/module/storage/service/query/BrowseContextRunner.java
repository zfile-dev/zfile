package im.zhaojun.zfile.module.storage.service.query;

import im.zhaojun.zfile.module.share.context.ShareAccessContext;
import im.zhaojun.zfile.module.storage.context.StorageAccessScope;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseSceneResolved;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseSceneTypeEnum;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseScope;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.concurrent.Callable;

/**
 * 浏览上下文运行器。
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class BrowseContextRunner {

    /**
     * 在指定作用域中执行浏览逻辑。
     *
     * @param   resolved
     *          浏览场景解析结果
     *
     * @param   action
     *          实际执行逻辑
     *
     * @return  执行结果
     */
    public <T> T run(BrowseSceneResolved resolved, Callable<T> action) throws Exception {
        try (StorageAccessScope ignored = StorageAccessScope.open()) {
            BrowseScope scope = resolved.getScope();
            if (resolved.getSceneType() != BrowseSceneTypeEnum.SHARE || scope == null) {
                return action.call();
            }
            log.debug("进入分享浏览作用域, storageKey: {}, shareKey: {}", resolved.getStorageKey(), scope.getShareKey());
            return ShareAccessContext.withShare(scope.getShareKey(), scope.getShareBasePath(), scope.getShareUserId(),
                    scope.isIgnoreFolderPassword(), action);
        }
    }

}