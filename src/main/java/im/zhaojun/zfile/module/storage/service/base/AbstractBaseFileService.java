package im.zhaojun.zfile.module.storage.service.base;

import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.annotation.FileOperatorCheck;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseDirectory;
import cn.hutool.core.util.ObjUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.InitializeStorageSourceBizException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.core.util.StrPool;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import im.zhaojun.zfile.module.onlyoffice.context.OnlyOfficeCallbackContext;
import im.zhaojun.zfile.module.share.context.ShareAccessContext;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.context.StorageAccessScope;
import im.zhaojun.zfile.module.storage.driver.StoragePath;
import im.zhaojun.zfile.module.storage.driver.StorageBrowser.Entry;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.IStorageParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import im.zhaojun.zfile.module.user.service.UserStorageRootPathResolver;
import jakarta.annotation.Resource;
import lombok.Getter;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * @author zhaojun
 */
public abstract class AbstractBaseFileService<P extends IStorageParam> implements BaseFileService {

    @Resource
    private UserStorageSourceService userStorageSourceService;

    @Resource
    private UserStorageRootPathResolver userStorageRootPathResolver;

    @Getter
    public P param;

    @Getter
    protected boolean isInitialized = false;

    @Getter
    protected Integer storageId;

    @Getter
    private String name;

    public void init(String name, Integer storageId, P param) {
        if (!ObjUtil.hasNull(this.name, this.storageId, this.param)) {
            throw new IllegalStateException("请勿重复初始化");
        }
        if (ObjUtil.hasEmpty(name, storageId, param)) {
            throw new IllegalStateException("初始化参数不能为空");
        }
        this.name = name;
        this.storageId = storageId;
        this.param = param;
        init();
    }

    /**
     * 初始化存储源, 在调用前要设置存储的 {@link #storageId} 属性. 和 {@link #param} 属性.
     */
    public abstract void init();

    /**
     * 测试是否连接成功，以存储源基础目录为根列举文件，不叠加任何用户授权根路径.
     */
    public void testConnection() {
        try {
            fileListInStorageRoot(StringUtils.SLASH);
            isInitialized = true;
        } catch (Exception e) {
            throw new InitializeStorageSourceBizException("初始化异常, 错误信息为: " + e.getMessage(), storageId, e);
        }
    }

    protected String getStorageSimpleInfo() {
        return String.format("存储源 [id=%s, name=%s, type: %s]", storageId, name, getStorageTypeEnum().getDescription());
    }

    /**
     * 为文件类型的结果填充下载直链：基于当前用户基础路径 + 目录 + 文件名拼接后取下载地址，目录类型不设置。
     *
     * @param   fileItemResult
     *          文件项结果（须已设置 type 与 name）
     *
     * @param   folderPath
     *          文件所在目录路径
     */
    protected void fillFileItemDownloadUrl(FileItemResult fileItemResult, String folderPath) {
        if (fileItemResult.getType() == FileTypeEnum.FILE && shouldGenerateFileDownloadUrl()) {
            fileItemResult.setUrl(getDownloadUrl(StringUtils.concat(getCurrentUserBasePath(), folderPath, fileItemResult.getName())));
        }
    }


    /** 管理员路径选择和目录树无需补查文件详情。 */
    protected boolean shouldLoadFileDetails() {
        return !StorageContextFlag.ROOT_BROWSE.isActive() && !StorageContextFlag.FOLDERS_ONLY.isActive();
    }

    protected boolean shouldGenerateFileDownloadUrl() {
        return shouldLoadFileDetails() && !StorageContextFlag.METADATA_ONLY.isActive();
    }


    public abstract StorageSourceMetadata getStorageSourceMetadata();

    /** 应用层已解析浏览目录。旧驱动从同一操作的授权根读取可见路径。 */
    @FileOperatorCheck(FileOperatorTypeEnum.AVAILABLE)
    public List<FileItemResult> listForBrowse(BrowseDirectory directory) throws Exception {
        return fileList(directory.getVisiblePath());
    }

    /**
     * 以存储源基础目录为根列出文件，不拼接当前用户授权根路径。
     *
     * @param   folderPath
     *          相对存储源基础目录的文件夹路径
     * @return  文件列表
     */
    public List<FileItemResult> fileListInStorageRoot(String folderPath) throws Exception {
        try (StorageContextFlag.Scope browse = StorageContextFlag.ROOT_BROWSE.enter();
             StorageContextFlag.Scope io = StorageContextFlag.ROOT_IO.enter()) {
            return fileList(folderPath);
        }
    }

    /**
     * 直短链已包含创建者的授权根。外部跳转后无法得知下载结果，先查文件并复用本次查询返回的地址。
     */
    public String resolveLinkDownloadUrl(String storageFilePath) {
        try (var ignored = StorageContextFlag.ROOT_IO.enter()) {
            FileItemResult item = getFileItem(storageFilePath);
            if (item == null || item.getType() != FileTypeEnum.FILE) {
                throw new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST);
            }
            return item.getUrl();
        }
    }

    /**
     * 按存储源根口径逐级创建缺失目录。仅供用户目录初始化调用。
     * 已授权的目录初始化不受用户“新建文件夹”权限限制。
     *
     * @param   path
     *          已解析的用户根目录
     * @throws  Exception
     *          列举或创建失败，保留原始异常
     */
    public void ensureDirectoryInStorageRoot(String path) throws Exception {
        try (StorageContextFlag.Scope io = StorageContextFlag.ROOT_IO.enter();
             StorageContextFlag.Scope browse = StorageContextFlag.ROOT_BROWSE.enter()) {
            String parent = "/";
            for (String segment : path.substring(1).split("/")) {
                if (segment.isEmpty()) {
                    continue;
                }
                FileItemResult existing = findDirectoryEntry(parent, segment);
                if (existing == null) {
                    Exception creationFailure = null;
                    try {
                        if (!newFolder(parent, segment)) {
                            creationFailure = new IllegalStateException("创建目录返回失败: " + StringUtils.concat(parent, segment));
                        }
                    } catch (Exception e) {
                        creationFailure = e;
                    }
                    // 并发创建只有在再次确认目标确实为目录时才视为成功。
                    try {
                        existing = findDirectoryEntry(parent, segment);
                        if (existing == null) {
                            throw new IllegalStateException("创建后目录不存在: " + StringUtils.concat(parent, segment));
                        }
                    } catch (Exception verificationFailure) {
                        if (creationFailure != null) {
                            creationFailure.addSuppressed(verificationFailure);
                            throw creationFailure;
                        }
                        throw verificationFailure;
                    }
                }
                if (existing.getType() != FileTypeEnum.FOLDER) {
                    throw new IllegalStateException("用户目录路径被文件占用: " + StringUtils.concat(parent, segment));
                }
                parent = StringUtils.concat(parent, segment);
            }
        }
    }

    private FileItemResult findDirectoryEntry(String parent, String name) throws Exception {
        return fileList(parent).stream().filter(item -> name.equals(item.getName())).findFirst().orElse(null);
    }

    /** 将访问者可见路径转换为存储源内路径，驱动配置的本地目录或对象键前缀由各驱动另行拼接。 */
    protected StoragePath toStoragePath(String visiblePath) {
        return StoragePath.resolve(getCurrentUserBasePath(), visiblePath);
    }

    protected StoragePath toStoragePath(String visibleFolder, String name) {
        return toStoragePath(StringUtils.concat(visibleFolder, name));
    }

    protected List<FileItemResult> toFileList(List<Entry> entries, String visibleFolderPath, StoragePath directory,
                                              boolean issueUrls) {
        List<FileItemResult> items = new ArrayList<>(entries.size());
        for (Entry entry : entries) {
            FileItemResult item = toFileItem(entry, visibleFolderPath);
            if (issueUrls && entry.type() == FileTypeEnum.FILE) {
                item.setUrl(getDownloadUrl(StringUtils.concat(directory.value(), entry.name())));
            }
            items.add(item);
        }
        return items;
    }

    protected FileItemResult toFileItem(Entry entry, String visibleFolderPath) {
        FileItemResult item = new FileItemResult();
        item.setName(entry.name());
        item.setDisplayName(entry.displayName());
        item.setType(entry.type());
        item.setSize(entry.size());
        if (entry.modifiedAt() != null) {
            item.setTime(Date.from(entry.modifiedAt()));
        }
        item.setPath(visibleFolderPath);
        return item;
    }

    public String getCurrentUserBasePath() {
        // 存储源根路径模式，用于需忽略用户根目录的场景
        if (StorageContextFlag.ROOT_IO.isActive()) {
            return StrPool.SLASH;
        }

        // 检查是否为 OnlyOffice 回调上下文，如果是则返回缓存的用户根目录
        if (OnlyOfficeCallbackContext.isCallbackContext()) {
            return OnlyOfficeCallbackContext.getBasePath();
        }

        // 检查是否为分享访问，如果是则返回分享的基础路径
        if (ShareAccessContext.isShareAccess()) {
            return ShareAccessContext.getShareBasePath();
        }

        // 普通访问根据当前用户及存储源初始化状态解析根目录。
        Integer userId = isInitialized ? ZFileAuthUtil.getCurrentUserId() : UserConstant.ADMIN_ID;
        return StorageAccessScope.userRoot(this, userId, () -> resolveUserRoot(userId));
    }

    private String resolveUserRoot(Integer userId) {
        UserStorageSource permission = userStorageSourceService.getByUserIdAndStorageId(userId, storageId);
        return userStorageRootPathResolver.resolve(permission == null ? null : permission.getRootPath(), userId);
    }


    /**
     * 当前存储源的下载 URL 是否为永久有效。
     * 永久 URL 直接返回原始地址，临时 URL 走虚拟重定向。
     *
     * @return  是否永久有效
     */
    public boolean isDownloadUrlPermanent() {
        return false;
    }

    /** 仅有目录元数据时，能否不访问远端存储生成永久下载地址。 */
    public boolean canBuildPermanentUrlFromPath() {
        return isDownloadUrlPermanent();
    }

    @Override
    public void destroy() {

    }

}