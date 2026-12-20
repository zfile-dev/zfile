package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.module.storage.service.query.model.BrowseDirectory;
import java.util.function.Function;
import im.zhaojun.zfile.module.storage.driver.StoragePath;
import cn.hutool.crypto.symmetric.SymmetricCrypto;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.NumberUtils;
import im.zhaojun.zfile.core.util.LocalProxyDownloadUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.crypto.SystemKeySigner;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.storage.extension.FileAccessRules;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.bo.FileRedirectSignPayload;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.service.impl.LocalServiceImpl;
import im.zhaojun.zfile.module.storage.util.ProxyDownloadUrlUtils;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 将临时下载地址替换为动态获取目标地址的重定向链接，永久地址保持不变。
 *
 * @author zhaojun
 */
@Component
public class FileUrlRedirectHelper {

    private static final int CURRENT_SIGN_VERSION = 3;

    private final SystemConfigService systemConfigService;

    private final FileAccessRules fileAccessRules;

    public FileUrlRedirectHelper(SystemConfigService systemConfigService, FileAccessRules fileAccessRules) {
        this.systemConfigService = systemConfigService;
        this.fileAccessRules = fileAccessRules;
    }

    /**
     * 对文件列表中的临时 URL 替换为虚拟重定向地址。
     *
     * @param   items
     *          文件列表
     * @param   storageKey
     *          存储源 key
     * @param   fileService
     *          存储源 Service
     * @param   ruleUserId
     *          写入签名的规则用户 ID，分享场景为分享人，其余场景为当前用户
     * @param   backendAddress
     *          后端站点地址，异步任务须使用任务创建时捕获的地址
     */
    public void processFileItemUrls(List<FileItemResult> items, String storageKey, AbstractBaseFileService<?> fileService,
                                    Integer ruleUserId, String backendAddress, BrowseDirectory directory) {
        processUrls(items, storageKey, fileService, ruleUserId, backendAddress, directory::filePath);
    }

    private void processUrls(List<FileItemResult> items, String storageKey, AbstractBaseFileService<?> fileService,
                                    Integer ruleUserId, String backendAddress, Function<FileItemResult, String> pathOf) {
        boolean keepOriginal = keepOriginalUrl(fileService);
        SymmetricCrypto aes = null;
        Integer limit = null;
        for (FileItemResult item : items) {
            item.setDownloadUrl(null);
            if (item.getType() == FileTypeEnum.FILE && item.getUrl() != null) {
                String sourceUrl = item.getUrl();
                if (!keepOriginal) {
                    if (aes == null) {
                        limit = resolveRedirectLimitSpeed(fileService);
                        aes = signingAes(items);
                    }
                    item.setUrl(buildRedirectUrl(backendAddress, storageKey, pathOf.apply(item), limit, ruleUserId, aes));
                }
                item.setDownloadUrl(LocalProxyDownloadUtils.buildAttachmentUrl(item.getUrl(), sourceUrl, backendAddress));
            }
        }
    }

    /** 本地列表先过滤不可见项，仅在允许预览或下载时签发最终地址。 */
    public void issueLocalListUrls(List<FileItemResult> items, String storageKey, LocalServiceImpl local,
                                   Integer userId, String backendAddress, BrowseDirectory directory) {
        if (items.stream().noneMatch(item -> item.getType() == FileTypeEnum.FILE)) {
            return;
        }
        boolean proxy = local.isProxyDownloadEnabled();
        boolean redirect = !keepOriginalUrl(local);
        String prefix = proxy ? StringUtils.concat(backendAddress, AbstractProxyTransferService.PROXY_DOWNLOAD_LINK_PREFIX,
                storageKey) : local.getParam().getDomain();
        Integer storageId = local.getStorageId();
        boolean proxyAttachment = proxy && LocalProxyDownloadUtils.resolveDispatchPath(prefix + "/", backendAddress) != null;
        SymmetricCrypto aes = proxy || redirect ? signingAes(items) : null;
        Integer limit = proxy || redirect ? local.resolveCurrentProxyLimitSpeed() : null;
        for (FileItemResult item : items) {
            if (item.getType() != FileTypeEnum.FILE) {
                continue;
            }
            String fullPath = directory.filePath(item);
            String sourceUrl = proxy ? null : StringUtils.concat(prefix, StringUtils.encodeAllIgnoreSlashes(fullPath));
            String url;
            if (redirect) {
                url = buildRedirectUrl(backendAddress, storageKey, fullPath, limit, userId, aes);
            } else if (proxy) {
                String signature = ProxyDownloadUrlUtils.generatorPermanentSignature(aes, storageId, fullPath,
                        limit, userId);
                url = ProxyDownloadUrlUtils.buildSignedUrl(prefix, fullPath, signature);
            } else {
                url = sourceUrl;
            }
            item.setUrl(url);
            if (proxyAttachment) {
                item.setDownloadUrl(LocalProxyDownloadUtils.appendQueryParamIfAbsent(url, "download", "true"));
            } else if (!proxy) {
                item.setDownloadUrl(LocalProxyDownloadUtils.buildAttachmentUrl(url, sourceUrl, backendAddress));
            }
        }
    }

    /** 目录缓存只保存元数据。按当前身份签发永久地址或临时文件的重定向地址。 */
    public void issueMetadataUrls(List<FileItemResult> items, String storageKey, AbstractBaseFileService<?> fileService,
                                  Integer ruleUserId, String backendAddress, BrowseDirectory directory) {
        if (fileService instanceof LocalServiceImpl local) {
            issueLocalListUrls(items, storageKey, local, ruleUserId, backendAddress, directory);
            return;
        }
        if (fileService.canBuildPermanentUrlFromPath() && !fileAccessRules.isEnforced()) {
            for (FileItemResult item : items) {
                if (item.getType() == FileTypeEnum.FILE) {
                    item.setUrl(fileService.getDownloadUrl(directory.filePath(item)));
                }
            }
            processFileItemUrls(items, storageKey, fileService, ruleUserId, backendAddress, directory);
            return;
        }
        if (items.stream().noneMatch(item -> item.getType() == FileTypeEnum.FILE)) {
            items.forEach(item -> item.setDownloadUrl(null));
            return;
        }
        Integer limit = resolveRedirectLimitSpeed(fileService);
        SymmetricCrypto aes = signingAes(items);
        boolean proxyDownload = fileService instanceof AbstractProxyTransferService<?> proxy && proxy.isProxyDownloadEnabled();
        for (FileItemResult item : items) {
            item.setDownloadUrl(null);
            if (item.getType() == FileTypeEnum.FILE) {
                String fullPath = directory.filePath(item);
                if (proxyDownload) {
                    // 元数据列表跳过了 getProxyDownloadUrl 中的路径校验。
                    FileUtils.checkPathSecurity(fullPath);
                }
                item.setUrl(buildRedirectUrl(backendAddress, storageKey, fullPath, limit, ruleUserId, aes));
                if (proxyDownload) {
                    item.setDownloadUrl(LocalProxyDownloadUtils.appendQueryParamIfAbsent(item.getUrl(), "download", "true"));
                }
            }
        }
    }

    /**
     * 对单个文件的临时 URL 替换为虚拟重定向地址。
     *
     * @param   item
     *          文件信息
     * @param   storageKey
     *          存储源 key
     * @param   fileService
     *          存储源 Service
     * @param   ruleUserId
     *          写入签名的规则用户 ID
     * @param   backendAddress
     *          后端站点地址
     */
    public void processFileItemUrl(FileItemResult item, String storageKey, AbstractBaseFileService<?> fileService,
                                   Integer ruleUserId, String backendAddress, StoragePath path) {
        processUrls(List.of(item), storageKey, fileService, ruleUserId, backendAddress, ignored -> path.value());
    }

    /**
     * 校验并解析 redirect URL 的签名。
     *
     * @param   storageKey
     *          存储源 key
     * @param   filePath
     *          文件路径（含 userBasePath）
     * @param   sign
     *          客户端传入的签名
     * @return  校验通过后的签名载荷；校验失败返回 null
     */
    public FileRedirectSignPayload validateAndGetPayload(String storageKey, String filePath, String sign) {
        if (StringUtils.isEmpty(sign)) {
            return null;
        }

        FileRedirectSignPayload payload = parseNewSign(storageKey, filePath, sign);
        if (payload != null) {
            return payload;
        }

        if (!SystemKeySigner.verifyHmac(systemConfigService.getAesHexKeyOrGenerate(), storageKey + ":" + filePath,
                sign)) {
            return null;
        }

        FileRedirectSignPayload legacyPayload = new FileRedirectSignPayload();
        legacyPayload.setVersion(1);
        legacyPayload.setStorageKey(storageKey);
        legacyPayload.setFilePath(StringUtils.concat(filePath));
        legacyPayload.setEffectiveProxyLimitSpeed(0);
        return legacyPayload;
    }

    private String buildRedirectUrl(String domain, String storageKey, String fullPath, Integer effectiveProxyLimitSpeed,
                                    Integer ruleUserId, SymmetricCrypto aes) {
        String encodedPath = StringUtils.encodeAllIgnoreSlashes(fullPath);
        String sign = generateSign(storageKey, fullPath, effectiveProxyLimitSpeed, ruleUserId, aes);
        return StringUtils.concat(domain, "/api/file/redirect/", storageKey, encodedPath) + "?sign=" + sign;
    }

    private Integer resolveRedirectLimitSpeed(AbstractBaseFileService<?> fileService) {
        if (!(fileService instanceof AbstractProxyTransferService<?> proxyTransferService)) {
            return null;
        }
        return proxyTransferService.resolveCurrentProxyLimitSpeed();
    }

    private FileRedirectSignPayload parseNewSign(String expectedStorageKey, String expectedFilePath, String sign) {
        try {
            String json = getAes().decryptStr(sign);
            FileRedirectSignPayload payload = JsonUtil.parseObject(json, FileRedirectSignPayload.class);
            if (payload == null || payload.getVersion() == null) {
                return null;
            }
            if (!StringUtils.equals(payload.getStorageKey(), expectedStorageKey)
                    || !StringUtils.equals(StringUtils.concat(payload.getFilePath()), StringUtils.concat(expectedFilePath))) {
                return null;
            }
            payload.setEffectiveProxyLimitSpeed(NumberUtils.positiveOrZero(payload.getEffectiveProxyLimitSpeed()));
            return payload;
        } catch (Exception e) {
            return null;
        }
    }

    private String generateSign(String storageKey, String filePath, Integer effectiveProxyLimitSpeed,
                                Integer ruleUserId, SymmetricCrypto aes) {
        FileRedirectSignPayload payload = new FileRedirectSignPayload();
        payload.setVersion(CURRENT_SIGN_VERSION);
        payload.setStorageKey(storageKey);
        payload.setFilePath(StringUtils.concat(filePath));
        payload.setUserId(ruleUserId);
        payload.setEffectiveProxyLimitSpeed(NumberUtils.positiveOrZero(effectiveProxyLimitSpeed));
        return aes.encryptHex(JsonUtil.toJson(payload));
    }

    private SymmetricCrypto signingAes(List<FileItemResult> items) {
        return items.size() > 1 ? SystemKeySigner.newAes(systemConfigService.getAesHexKeyOrGenerate()) : getAes();
    }

    private SymmetricCrypto getAes() {
        return SystemKeySigner.aes(systemConfigService.getAesHexKeyOrGenerate());
    }

    private boolean keepOriginalUrl(AbstractBaseFileService<?> fileService) {
        return fileService.isDownloadUrlPermanent() && !fileAccessRules.isEnforced();
    }

}