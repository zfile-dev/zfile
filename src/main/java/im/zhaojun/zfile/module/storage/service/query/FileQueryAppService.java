package im.zhaojun.zfile.module.storage.service.query;

import im.zhaojun.zfile.module.storage.service.query.model.BrowseDirectory;
import im.zhaojun.zfile.module.storage.driver.StoragePath;
import im.zhaojun.zfile.module.storage.extension.FileAccessRules;
import im.zhaojun.zfile.module.storage.extension.DirectoryListCache;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.share.model.dto.ShareEntryDTO;
import im.zhaojun.zfile.module.share.model.enums.ShareEntryTypeEnum;
import im.zhaojun.zfile.module.share.service.ShareEntryScopeValidator;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.favorite.service.FavoriteStatusEnricher;
import im.zhaojun.zfile.module.storage.chain.FileContext;
import im.zhaojun.zfile.module.storage.extension.SystemEntryFilter;
import im.zhaojun.zfile.module.storage.extension.ThumbnailUrlIssuer;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.FileUrlRedirectHelper;
import im.zhaojun.zfile.module.storage.service.impl.CloudDrive2ServiceImpl;
import im.zhaojun.zfile.module.storage.service.impl.LocalServiceImpl;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseItemAppRequest;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseItemCoreResult;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseListAppRequest;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseListCoreResult;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseSceneResolved;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseSceneTypeEnum;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 文件查询应用服务。
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class FileQueryAppService {

    private static final int LARGE_DIRECTORY_SIZE = 2000;

    private static final int INITIAL_URL_COUNT = 400;

    @Resource
    private BrowseSceneResolver browseSceneResolver;

    @Resource
    private BrowseContextRunner browseContextRunner;

    @Resource
    private FileListRuleExecutor fileListRuleExecutor;

    @Resource
    private FileUrlRedirectHelper fileUrlRedirectHelper;

    @Resource
    private FileItemAccessService fileItemAccessService;

    @Resource
    private ShareEntryScopeValidator shareEntryScopeValidator;

    @Resource
    private FavoriteStatusEnricher favoriteStatusEnricher;

    @Resource
    private SystemConfigService systemConfigService;

    @Resource
    private SystemEntryFilter systemEntryFilter;

    @Resource
    private DirectoryListCache directoryListCache;

    @Resource
    private FileAccessRules fileAccessRules;

    @Resource
    private ThumbnailUrlIssuer thumbnailUrlIssuer;

    public BrowseListCoreResult list(BrowseListAppRequest request) throws Exception {
        request.handleDefaultValue();
        long startTime = System.currentTimeMillis();

        BrowseSceneResolved resolved = browseSceneResolver.resolve(request);
        if (resolved.getSceneType() == BrowseSceneTypeEnum.WEBDAV && resolved.getFileService() == null) {
            return BrowseListCoreResult.empty(resolved.getStorageKey(), request.getPath());
        }

        log.debug("文件列表查询开始, sceneType: {}, storageKey: {}, path: {}",
                resolved.getSceneType(),
                resolved.getStorageKey(),
                request.getPath());

        boolean rewriteUrls = request.isRewriteFileUrl() && !request.isFoldersOnly();
        BrowseListCoreResult result = browseContextRunner.run(resolved, () -> {
            BrowseDirectory directory = new BrowseDirectory(resolved.getFileService().getCurrentUserBasePath(), request.getPath());
            LocalServiceImpl local = resolved.getSceneType() == BrowseSceneTypeEnum.NORMAL && rewriteUrls
                    && resolved.getFileService() instanceof LocalServiceImpl service ? service : null;
            DirectoryListCache.Result raw = loadRawFileList(resolved, request, directory, local);
            FileContext fileContext = fileListRuleExecutor.execute(resolved, request, raw.items());

            List<FileItemResult> files = systemEntryFilter.filter(fileContext.getFileItemList());
            var page = request.getPage();
            if (page != null && page.fileType() != null) {
                files = files.stream().filter(file -> file.getType() == page.fileType()).toList();
            }
            int total = files.size();
            if (page != null) {
                int start = Math.min(page.offset(), total);
                files = files.subList(start, start + Math.min(total - start, page.limit()));
            }

            if (resolved.getSceneType() == BrowseSceneTypeEnum.NORMAL && request.getUrlNames() == null
                    && (!request.isFoldersOnly() || page != null)) {
                favoriteStatusEnricher.enrich(resolved.getStorageId(),
                        directory.getAccessRoot(), files);
            }

            Integer userId = resolved.getSceneType() == BrowseSceneTypeEnum.SHARE
                    ? resolved.getOperatorUserId() : ZFileAuthUtil.getCurrentUserId();
            // HLS 播放器同步按名称查找分片，不能省略尚未显示的分片地址。
            boolean deferred = local != null && request.isDeferUrls() && fileContext.isFileContentAllowed()
                    && files.size() > LARGE_DIRECTORY_SIZE
                    && files.stream().noneMatch(item -> item.getName().toLowerCase(Locale.ROOT).endsWith(".m3u8"));
            List<FileItemResult> toIssue = deferred ? files.subList(0, INITIAL_URL_COUNT) : files;
            if (raw.metadataOnly() && fileContext.isFileContentAllowed()) {
                var service = resolved.getFileService();
                if (!rewriteUrls && service instanceof AbstractProxyTransferService<?> proxy && proxy.isProxyDownloadEnabled()) {
                    // 分享附件与 WebDAV 内部转发需要当前读者的原始代理地址。
                    for (FileItemResult item : files) {
                        if (item.getType() == FileTypeEnum.FILE) {
                            item.setUrl(proxy.getDownloadUrl(directory.filePath(item)));
                        }
                    }
                } else {
                    fileUrlRedirectHelper.issueMetadataUrls(toIssue, resolved.getStorageKey(),
                            service, userId, systemConfigService.getAxiosFromDomainOrSetting(), directory);
                }
            } else if (rewriteUrls && !raw.metadataOnly()) {
                String backendAddress = systemConfigService.getAxiosFromDomainOrSetting();
                if (local == null) {
                    fileUrlRedirectHelper.processFileItemUrls(files, resolved.getStorageKey(),
                            resolved.getFileService(), userId, backendAddress, directory);
                } else if (fileContext.isFileContentAllowed()) {
                    fileUrlRedirectHelper.issueLocalListUrls(toIssue, resolved.getStorageKey(),
                            local, userId, backendAddress, directory);
                }
            }
            if (rewriteUrls && resolved.getSceneType() == BrowseSceneTypeEnum.NORMAL) {
                thumbnailUrlIssuer.issueForList(toIssue, resolved.getStorageKey(),
                        resolved.getFileService(), userId, directory);
            }
            return BrowseListCoreResult.builder()
                    .cacheInfo(resolved.getSceneType() == BrowseSceneTypeEnum.NORMAL ? raw.cacheInfo() : null)
                    .storageId(resolved.getStorageId())
                    .storageKey(resolved.getStorageKey())
                    .path(request.getPath())
                    .files(files)
                    .total(total)
                    .deferredUrls(deferred)
                    .passwordPattern(fileContext.getPasswordPattern())
                    .operatorUserId(resolved.getOperatorUserId())
                    .build();
        });

        log.debug("文件列表查询完成, sceneType: {}, storageKey: {}, path: {}, count: {}, costMs: {}",
                resolved.getSceneType(),
                resolved.getStorageKey(),
                result.getPath(),
                result.getFiles() == null ? 0 : result.getFiles().size(),
                System.currentTimeMillis() - startTime);
        return result;
    }

    /**
     * 统一查询单个文件信息。
     *
     * @param   request
     *          单文件查询请求
     *
     * @return  单文件查询结果
     */
    public BrowseItemCoreResult getItem(BrowseItemAppRequest request) throws Exception {
        request.handleDefaultValue();
        long startTime = System.currentTimeMillis();

        BrowseSceneResolved resolved = browseSceneResolver.resolve(request);
        if (resolved.getSceneType() == BrowseSceneTypeEnum.WEBDAV && resolved.getFileService() == null) {
            return BrowseItemCoreResult.empty(resolved.getStorageKey(), request.getPath());
        }

        log.debug("单文件查询开始, sceneType: {}, storageKey: {}, path: {}",
                resolved.getSceneType(),
                resolved.getStorageKey(),
                request.getPath());

        BrowseItemCoreResult result = browseContextRunner.run(resolved, () -> {
            if (resolved.getSceneType() == BrowseSceneTypeEnum.SHARE) {
                shareEntryScopeValidator.validatePath(resolved.getShareItem(), request.getPath());
            }
            fileItemAccessService.verifyParentFolderPassword(resolved, request);
            StoragePath path = StoragePath.resolve(resolved.getFileService().getCurrentUserBasePath(), request.getPath());
            FileItemResult fileItemResult = resolved.getFileService().getFileItem(request.getPath());
            Integer ruleUserId = resolved.getSceneType() == BrowseSceneTypeEnum.SHARE
                    ? resolved.getOperatorUserId() : ZFileAuthUtil.getCurrentUserId();
            if (fileItemResult != null && !fileAccessRules.isViewAllowed(ruleUserId,
                    resolved.getStorageId(),
                    path.value(),
                    fileItemResult.getType())) {
                fileItemResult = null;
            }
            if (fileItemResult != null && fileItemResult.getType() == FileTypeEnum.FILE
                    && !fileAccessRules.isDownloadAllowed(ruleUserId,
                    resolved.getStorageId(),
                    path.value())) {
                FileItemResult restricted = new FileItemResult();
                BeanUtils.copyProperties(fileItemResult, restricted);
                restricted.setUrl(null);
                restricted.setDownloadUrl(null);
                fileItemResult = restricted;
            }
            if (fileItemResult != null && request.isRewriteFileUrl()) {
                fileUrlRedirectHelper.processFileItemUrl(fileItemResult,
                        resolved.getStorageKey(),
                        resolved.getFileService(),
                        ruleUserId, systemConfigService.getAxiosFromDomainOrSetting(), path);
            }

            return BrowseItemCoreResult.builder()
                    .storageId(resolved.getStorageId())
                    .storageKey(resolved.getStorageKey())
                    .path(request.getPath())
                    .fileItem(fileItemResult)
                    .build();
        });

        log.debug("单文件查询完成, sceneType: {}, storageKey: {}, path: {}, found: {}, costMs: {}",
                resolved.getSceneType(),
                resolved.getStorageKey(),
                result.getPath(),
                result.getFileItem() != null,
                System.currentTimeMillis() - startTime);
        return result;
    }

    private DirectoryListCache.Result loadRawFileList(BrowseSceneResolved resolved, BrowseListAppRequest request,
                                                      BrowseDirectory directory, LocalServiceImpl local) throws Exception {
        var service = resolved.getFileService();
        String path = request.getPath();
        boolean share = resolved.getSceneType() == BrowseSceneTypeEnum.SHARE;
        if (share && !StringUtils.isRootPath(path)) {
            shareEntryScopeValidator.validateFolderPath(resolved.getShareItem(), path);
        }
        if (request.getUrlNames() != null) {
            if (local == null || request.isDeferUrls()) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "当前请求不支持按名称补取链接");
            }
            // 子集不可写入目录缓存。后续仍走完整的目录密码、隐藏、访问和下载权限规则。
            return DirectoryListCache.Result.uncached(local.readFileMetadata(directory, request.getUrlNames()));
        }
        DirectoryListCache.Result raw;
        if (request.isFoldersOnly()) {
            raw = directoryListCache.listFolders(service, directory, () -> {
                try (StorageContextFlag.Scope ignored = StorageContextFlag.FOLDERS_ONLY.enter()) {
                    return service.listForBrowse(directory).stream()
                            .filter(item -> item.getType() == FileTypeEnum.FOLDER).toList();
                }
            });
        } else if (service instanceof CloudDrive2ServiceImpl cloudDrive && !cloudDrive.isProxyDownloadEnabled()) {
            // CloudDrive2 直连地址含 API 令牌，列表只签发 ZFile 地址。
            raw = directoryListCache.list(service, directory, () -> cloudDrive.listMetadataForBrowse(directory)).asMetadataOnly();
        } else if (local == null && resolved.getSceneType() == BrowseSceneTypeEnum.NORMAL && request.isRewriteFileUrl()
                && service instanceof AbstractProxyTransferService<?> proxy && proxy.canDeferPresigning()) {
            raw = directoryListCache.list(service, directory, () -> proxy.listMetadataForBrowse(directory)).asMetadataOnly();
        } else {
            raw = directoryListCache.list(service, directory,
                    () -> local == null ? service.listForBrowse(directory) : local.listMetadataForBrowse(directory));
        }
        if (share && StringUtils.isRootPath(path)) {
            var entries = shareEntryScopeValidator.getShareEntries(resolved.getShareItem());
            if (!entries.isEmpty()) {
                return new DirectoryListCache.Result(filterByShareEntries(raw.items(), entries), null, raw.metadataOnly());
            }
        }
        return raw;
    }

    private List<FileItemResult> filterByShareEntries(List<FileItemResult> allFiles, List<ShareEntryDTO> shareEntryList) {
        Set<String> folderNameSet = shareEntryList.stream()
                .filter(entry -> entry.getType() == ShareEntryTypeEnum.FOLDER)
                .map(ShareEntryDTO::getName)
                .collect(Collectors.toSet());

        Set<String> fileNameSet = shareEntryList.stream()
                .filter(entry -> entry.getType() == ShareEntryTypeEnum.FILE)
                .map(ShareEntryDTO::getName)
                .collect(Collectors.toSet());

        return allFiles.stream()
                .filter(file -> {
                    if (file.getType() == FileTypeEnum.FOLDER) {
                        return folderNameSet.contains(file.getName());
                    }
                    return fileNameSet.contains(file.getName());
                })
                .collect(Collectors.toList());
    }

}