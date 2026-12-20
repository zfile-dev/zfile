package im.zhaojun.zfile.module.storage.extension;

import im.zhaojun.zfile.module.storage.service.query.model.BrowseDirectory;
import im.zhaojun.zfile.module.storage.model.result.DirectoryCacheInfoResult;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;

import java.util.List;

/**
 * 目录列表缓存。实现只能复用源存储返回的原始列表，隐藏、密码、访问规则和下载地址改写仍由调用方对每次请求执行。
 *
 * @author zhaojun
 */
public interface DirectoryListCache {

    /**
     * 读取目录的原始文件列表。
     *
     * @param   fileService
     *          当前请求使用的存储源 Service
     * @param   directory
     *          本次浏览已解析的目录
     * @param   loader
     *          从源存储读取目录的方法，缓存未命中时调用
     * @return  文件列表及缓存状态。列表为本次请求独有的副本，可由调用方修改
     * @throws  Exception
     *          源存储读取失败
     */
    Result list(AbstractBaseFileService<?> fileService, BrowseDirectory directory, Loader loader) throws Exception;

    /** 读取目录树。仅完整目录缓存可供复用，loader 返回的文件夹子集只用于本次请求。 */
    default Result listFolders(AbstractBaseFileService<?> fileService, BrowseDirectory directory, Loader loader) throws Exception {
        return Result.uncached(loader.load());
    }

    /**
     * 从源存储读取目录。
     */
    @FunctionalInterface
    interface Loader {

        /**
         * 读取目录的原始文件列表。
         *
         * @return  文件列表
         * @throws  Exception
         *          源存储读取失败
         */
        List<FileItemResult> load() throws Exception;

    }

    /**
     * 目录列表及其缓存状态。
     *
     * @param   items
     *          文件列表
     * @param   cacheInfo
     *          缓存状态，不展示时为 null
     */
    record Result(List<FileItemResult> items, DirectoryCacheInfoResult cacheInfo, boolean metadataOnly) {

        /**
         * 不带缓存状态的结果。
         *
         * @param   items
         *          文件列表
         * @return  结果
         */
        public static Result uncached(List<FileItemResult> items) {
            return new Result(items, null, false);
        }

        /** 驱动本身只列元数据时，即使没有启用缓存也需要按读者签发链接。 */
        public Result asMetadataOnly() {
            return metadataOnly ? this : new Result(items, cacheInfo, true);
        }

    }

}