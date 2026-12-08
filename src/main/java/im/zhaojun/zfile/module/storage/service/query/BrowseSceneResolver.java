package im.zhaojun.zfile.module.storage.service.query;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.InvalidStorageSourceBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseItemAppRequest;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseListAppRequest;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseSceneResolved;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseSceneTypeEnum;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseScope;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 浏览场景解析器。
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class BrowseSceneResolver {

    private final StorageSourceResolver storageSourceResolver;

    public BrowseSceneResolver(StorageSourceResolver storageSourceResolver) {
        this.storageSourceResolver = storageSourceResolver;
    }

    public BrowseSceneResolved resolve(BrowseListAppRequest request) {
        BrowseSceneTypeEnum sceneType = request.getSceneType();
        if (sceneType == null) {
            throw new IllegalArgumentException("浏览场景不能为空");
        }

        BrowseSceneResolved resolved = switch (sceneType) {
            case NORMAL -> resolveNormal(request);
            case SHARE -> resolveShare(request);
            case WEBDAV -> resolveWebDav(request);
        };

        log.debug("浏览场景解析完成, sceneType: {}, storageKey: {}, storageId: {}, operatorUserId: {}",
                resolved.getSceneType(),
                resolved.getStorageKey(),
                resolved.getStorageId(),
                resolved.getOperatorUserId());
        return resolved;
    }

    /**
     * 解析单文件查询场景。
     *
     * @param   request
     *          单文件查询请求
     *
     * @return  浏览场景解析结果
     */
    public BrowseSceneResolved resolve(BrowseItemAppRequest request) {
        BrowseSceneTypeEnum sceneType = request.getSceneType();
        if (sceneType == null) {
            throw new IllegalArgumentException("浏览场景不能为空");
        }

        BrowseSceneResolved resolved = switch (sceneType) {
            case NORMAL -> resolveNormal(request.getStorageKey());
            case SHARE -> resolveShare(request.getStorageKey(),
                    request.getShareKey(),
                    request.getShareBasePath(),
                    request.getShareUserId(),
                    request.getShareItem(),
                    request.isIgnoreFolderPassword());
            case WEBDAV -> resolveWebDav(request.getStorageKey());
        };

        log.debug("单文件场景解析完成, sceneType: {}, storageKey: {}, storageId: {}, operatorUserId: {}",
                resolved.getSceneType(),
                resolved.getStorageKey(),
                resolved.getStorageId(),
                resolved.getOperatorUserId());
        return resolved;
    }

    private BrowseSceneResolved resolveNormal(BrowseListAppRequest request) {
        return resolveNormal(request.getStorageKey());
    }

    private BrowseSceneResolved resolveShare(BrowseListAppRequest request) {
        return resolveShare(request.getStorageKey(),
                request.getShareKey(),
                request.getShareBasePath(),
                request.getShareUserId(),
                request.getShareItem(),
                request.isIgnoreFolderPassword());
    }

    private BrowseSceneResolved resolveWebDav(BrowseListAppRequest request) {
        return resolveWebDav(request.getStorageKey());
    }

    private BrowseSceneResolved resolveNormal(String storageKey) {
        AbstractBaseFileService<?> fileService = storageSourceResolver.getByStorageKey(storageKey);
        if (fileService == null) {
            throw new InvalidStorageSourceBizException(storageKey);
        }

        return BrowseSceneResolved.builder()
                .sceneType(BrowseSceneTypeEnum.NORMAL)
                .storageKey(storageKey)
                .storageId(fileService.getStorageId())
                .fileService(fileService)
                .build();
    }

    private BrowseSceneResolved resolveShare(String storageKey,
                                             String shareKey,
                                             String shareBasePath,
                                             Integer shareUserId,
                                             String shareItem,
                                             boolean ignoreFolderPassword) {
        AbstractBaseFileService<?> fileService = storageSourceResolver.getByStorageKey(storageKey);
        if (fileService == null) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_FOUND);
        }

        return BrowseSceneResolved.builder()
                .sceneType(BrowseSceneTypeEnum.SHARE)
                .storageKey(storageKey)
                .storageId(fileService.getStorageId())
                .fileService(fileService)
                .operatorUserId(shareUserId)
                .shareItem(shareItem)
                .scope(BrowseScope.builder()
                        .shareKey(shareKey)
                        .shareBasePath(shareBasePath)
                        .shareUserId(shareUserId)
                        .ignoreFolderPassword(ignoreFolderPassword)
                        .build())
                .build();
    }

    private BrowseSceneResolved resolveWebDav(String storageKey) {
        AbstractBaseFileService<?> fileService = storageSourceResolver.getByStorageKey(storageKey);
        if (fileService == null) {
            return BrowseSceneResolved.builder()
                    .sceneType(BrowseSceneTypeEnum.WEBDAV)
                    .storageKey(storageKey)
                    .build();
        }

        return BrowseSceneResolved.builder()
                .sceneType(BrowseSceneTypeEnum.WEBDAV)
                .storageKey(storageKey)
                .storageId(fileService.getStorageId())
                .fileService(fileService)
                .build();
    }

}