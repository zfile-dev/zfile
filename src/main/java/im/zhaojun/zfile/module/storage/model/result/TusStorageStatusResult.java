package im.zhaojun.zfile.module.storage.model.result;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * tus 上传缓存目录状态.
 *
 * @param   storagePath
 *          实际使用的缓存目录
 * @param   defaultStoragePath
 *          未配置缓存路径时，当前进程使用的默认缓存目录
 * @param   usingDefault
 *          是否未配置缓存路径而使用默认缓存目录
 * @param   runAsUser
 *          当前进程的运行账户
 * @param   available
 *          运行账户能否在缓存目录中写入上传数据和锁文件
 * @param   reason
 *          不可用原因，可用时为空
 * @param   usableSpace
 *          缓存目录所在磁盘的剩余空间（字节），不可用时为空
 */
@Schema(description = "tus 上传缓存目录状态")
public record TusStorageStatusResult(
        String storagePath,
        String defaultStoragePath,
        boolean usingDefault,
        String runAsUser,
        boolean available,
        String reason,
        Long usableSpace
) {

}