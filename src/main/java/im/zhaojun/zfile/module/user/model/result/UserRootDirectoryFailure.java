package im.zhaojun.zfile.module.user.model.result;

/**
 * 用户目录创建失败的存储源。
 *
 * @param storageId
 *          存储源 ID
 * @param storageName
 *          存储源名称，存储源已被删除时为 null
 */
public record UserRootDirectoryFailure(Integer storageId, String storageName) {
}