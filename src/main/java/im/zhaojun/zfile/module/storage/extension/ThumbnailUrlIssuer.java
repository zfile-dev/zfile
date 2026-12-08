package im.zhaojun.zfile.module.storage.extension;

import im.zhaojun.zfile.module.storage.service.query.model.BrowseDirectory;
import im.zhaojun.zfile.module.share.model.entity.ShareLink;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;

import java.util.List;

/**
 * 为文件列表签发缩略图地址。存储源列表接口自带的缩略图地址也由这里决定是否保留，
 * 不保留时须清空，避免绕过下载权限直接返回。
 *
 * @author zhaojun
 */
public interface ThumbnailUrlIssuer {

    /**
     * 为普通浏览的文件列表签发缩略图地址。
     *
     * @param   items
     *          已改写下载地址的文件列表
     * @param   storageKey
     *          存储源 key
     * @param   fileService
     *          存储源服务
     * @param   ruleUserId
     *          按其访问规则判断下载权限的用户 ID
     */
    void issueForList(List<FileItemResult> items, String storageKey, AbstractBaseFileService<?> fileService,
                      Integer ruleUserId, BrowseDirectory directory);

    /**
     * 为分享浏览的文件列表签发缩略图地址。
     *
     * @param   items
     *          已改写下载地址的文件列表
     * @param   shareLink
     *          分享链接
     * @param   relativePath
     *          相对分享根目录的路径
     */
    void issueForShare(List<FileItemResult> items, ShareLink shareLink, String relativePath);

}