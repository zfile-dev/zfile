package im.zhaojun.zfile.module.link.service;

import cn.hutool.core.util.StrUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.link.model.entity.ShortLink;
import im.zhaojun.zfile.module.link.model.request.BatchGenerateLinkRequest;
import im.zhaojun.zfile.module.link.model.result.BatchGenerateLinkResponse;
import im.zhaojun.zfile.module.link.util.LinkKeyUtils;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.service.StoragePermissionService;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class FileLinkCreationService {

    private final StoragePermissionService storagePermissionService;

    private final SystemConfigService systemConfigService;

    private final ShortLinkService shortLinkService;

    private final StorageSourceService storageSourceService;

    private final AuditLogService auditLogService;

    private final StorageSourceResolver storageSourceResolver;

    public List<BatchGenerateLinkResponse> generatorShortLink(BatchGenerateLinkRequest batchGenerateLinkRequest) {
        storagePermissionService.check(batchGenerateLinkRequest.getStorageKey(), FileOperatorTypeEnum.SHORT_LINK);
        FileUtils.checkPathSecurity(batchGenerateLinkRequest.getPaths().toArray(String[]::new));
        Long expireTime = batchGenerateLinkRequest.getExpireTime();
        String storageKey = batchGenerateLinkRequest.getStorageKey();
        String customKey = batchGenerateLinkRequest.getCustomKey();
        Map<String, Object> detail = AuditValueFormatter.detail("storageKey", storageKey,
                "pathCount", batchGenerateLinkRequest.getPaths().size(),
                "expireTime", expireTime,
                "customKeyUsed", StrUtil.isNotBlank(customKey));
        try {
            List<BatchGenerateLinkResponse> result = new ArrayList<>();

            String domain = systemConfigService.getAxiosFromDomainOrSetting();
            Integer storageId = storageSourceService.findIdByKey(storageKey);

            if (StrUtil.isNotBlank(customKey) && batchGenerateLinkRequest.getPaths().size() != 1) {
                throw new BizException(ErrorCode.BIZ_CUSTOM_SHORT_LINK_KEY_ONLY_SUPPORT_SINGLE);
            }

            String currentUserBasePath = StorageSourceContext.getByStorageId(storageId).getCurrentUserBasePath();
            for (String path : batchGenerateLinkRequest.getPaths()) {
                storagePermissionService.checkFilePath(storageId,
                        StringUtils.concat(currentUserBasePath, path), FileTypeEnum.FILE);
            }
            for (String path : batchGenerateLinkRequest.getPaths()) {
                String fullPath = StringUtils.concat(currentUserBasePath, path);
                ShortLink shortLink = shortLinkService.generatorShortLink(storageId, fullPath, expireTime, customKey);
                String shortUrl = LinkKeyUtils.buildShortLinkUrl(domain, shortLink.getShortKey());
                result.add(new BatchGenerateLinkResponse(shortUrl));
            }
            auditLogService.success(AuditLogActionEnum.SHORT_LINK_CREATE, "LINK", null, "短链",
                    "创建短链 " + result.size() + " 条", AuditValueFormatter.detailWithMessage(detail, null, "successCount", result.size()));
            return result;
        } catch (Exception e) {
            auditLogService.fail(AuditLogActionEnum.SHORT_LINK_CREATE, "LINK", null, "短链",
                    "创建短链失败", AuditValueFormatter.detailWithMessage(detail, e.getMessage()));
            throw e;
        }
    }


    public List<BatchGenerateLinkResponse> generatorPathLink(BatchGenerateLinkRequest batchGenerateLinkRequest) {
        storagePermissionService.check(batchGenerateLinkRequest.getStorageKey(), FileOperatorTypeEnum.LINK);
        FileUtils.checkPathSecurity(batchGenerateLinkRequest.getPaths().toArray(String[]::new));
        String storageKey = batchGenerateLinkRequest.getStorageKey();
        Map<String, Object> detail = AuditValueFormatter.detail("storageKey", storageKey,
                "pathCount", batchGenerateLinkRequest.getPaths().size(),
                "expireTime", batchGenerateLinkRequest.getExpireTime(),
                "customKeyUsed", StringUtils.isNotBlank(batchGenerateLinkRequest.getCustomKey()));
        try {
            List<BatchGenerateLinkResponse> result = new ArrayList<>();

            String serverAddress = systemConfigService.getAxiosFromDomainOrSetting();
            String directLinkPrefix = systemConfigService.getSystemConfig().getDirectLinkPrefix();

            AbstractBaseFileService<?> baseFileService = storageSourceResolver.getByStorageKey(storageKey);
            if (baseFileService == null) {
                throw new BizException(ErrorCode.BIZ_STORAGE_NOT_FOUND);
            }
            String currentUserBasePath = baseFileService.getCurrentUserBasePath();

            for (String path : batchGenerateLinkRequest.getPaths()) {
                storagePermissionService.checkFilePath(baseFileService.getStorageId(),
                        StringUtils.concat(currentUserBasePath, path), FileTypeEnum.FILE);
            }
            for (String path : batchGenerateLinkRequest.getPaths()) {
                String fullPath = LinkKeyUtils.buildPathLinkUrl(serverAddress, directLinkPrefix, storageKey,
                        StringUtils.concat(currentUserBasePath, path));
                result.add(new BatchGenerateLinkResponse(fullPath));
            }
            auditLogService.success(AuditLogActionEnum.LINK_GENERATE, "LINK", null, "路径直链",
                    "生成路径直链 " + result.size() + " 条", AuditValueFormatter.detailWithMessage(detail, null, "successCount", result.size()));
            return result;
        } catch (Exception e) {
            auditLogService.fail(AuditLogActionEnum.LINK_GENERATE, "LINK", null, "路径直链",
                    "生成路径直链失败", AuditValueFormatter.detailWithMessage(detail, e.getMessage()));
            throw e;
        }
    }

}