package im.zhaojun.zfile.module.link.service;

import cn.hutool.core.io.FileUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.InvalidStorageSourceBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.ErrorPageBizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.exception.status.ForbiddenAccessException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.core.util.DateUtils;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.HttpUtil;
import im.zhaojun.zfile.core.util.LocalProxyDownloadUtils;
import im.zhaojun.zfile.core.util.RequestHolder;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.filter.service.FilterConfigService;
import im.zhaojun.zfile.module.link.model.entity.ShortLink;
import im.zhaojun.zfile.module.log.event.DownloadLogEvent;
import im.zhaojun.zfile.module.log.model.entity.DownloadLog;
import im.zhaojun.zfile.module.storage.annotation.LinkRateLimiter;
import im.zhaojun.zfile.module.storage.annotation.RefererCheck;
import im.zhaojun.zfile.module.storage.controller.proxy.ProxyDownloadController;
import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.extension.FileAccessRules;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * @author zhaojun
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LinkDownloadService {

    private final StorageSourceService storageSourceService;

    private final ApplicationEventPublisher eventPublisher;

    private final SystemConfigService systemConfigService;

    private final ShortLinkService shortLinkService;

    private final FilterConfigService filterConfigService;

    private final FileAccessRules fileAccessRules;

    @RefererCheck
    @LinkRateLimiter
    public ResponseEntity<?> handleDirectLink(String storageKey, String filePath) {
        if (log.isDebugEnabled()) {
            log.debug("处理直链下载请求, storageKey: {}, 文件路径: {}", storageKey, filePath);
        }
        SystemConfigDTO systemConfigDTO = systemConfigService.getSystemConfig();
        if (BooleanUtils.isNotTrue(systemConfigDTO.getShowPathLink())) {
            throw new ForbiddenAccessException(ErrorCode.BIZ_DIRECT_LINK_NOT_ALLOWED);
        }
        return handleDownload(storageKey, filePath, null, DownloadLog.DOWNLOAD_TYPE_DIRECT_LINK);
    }

    @RefererCheck
    @LinkRateLimiter
    public ResponseEntity<?> handleShortLink(String shortKey) throws IOException {
        if (log.isDebugEnabled()) {
            log.debug("处理短链下载请求, shortKey: {}", shortKey);
        }
        SystemConfigDTO systemConfigDTO = systemConfigService.getSystemConfig();
        if (BooleanUtils.isNotTrue(systemConfigDTO.getShowShortLink())) {
            throw new ForbiddenAccessException(ErrorCode.BIZ_SHORT_LINK_NOT_ALLOWED);
        }

        ShortLink shortLink = shortLinkService.findByKey(shortKey);
        if (shortLink == null) {
            if (log.isDebugEnabled()) {
                log.debug("短链不存在, shortKey: {}", shortKey);
            }
            throw new NotFoundAccessException(ErrorCode.BIZ_SHORT_LINK_NOT_FOUND);
        }

        if (DateUtils.isExpired(shortLink.getExpireDate())) {
            if (log.isDebugEnabled()) {
                log.debug("短链已过期, shortKey: {}, 过期时间: {}", shortKey, shortLink.getExpireDate());
            }
            throw new ForbiddenAccessException(ErrorCode.BIZ_SHORT_LINK_EXPIRED);
        }

        Integer storageId = shortLink.getStorageId();
        String storageKey = storageSourceService.findStorageKeyById(storageId);
        String filePath = shortLink.getUrl();
        fileAccessRules.requireOperationAllowed(
                shortLink.getUserId(), storageId, filePath, FileTypeEnum.FILE);
        return handleDownload(storageKey, filePath, shortKey, DownloadLog.DOWNLOAD_TYPE_SHORT_LINK);
    }

    /**
     * 处理指定存储源的下载请求
     *
     * @param   storageKey
     *          存储源 key
     *
     * @param   filePath
     *          文件路径
     *
     * @param   shortKey
     *          短链接 key
     *
     * @param   downloadType
     *          下载类型, 直链下载(directLink)或短链下载(shortLink)
     */
    private ResponseEntity<?> handleDownload(String storageKey, String filePath, String shortKey, String downloadType) {
        FileUtils.checkPathSecurity(filePath);
        String fileAlias = StringUtils.equals(downloadType, DownloadLog.DOWNLOAD_TYPE_DIRECT_LINK) ? filePath : shortKey;

        AbstractBaseFileService<?> fileService;
        try {
            fileService = StorageSourceContext.getByStorageKey(storageKey);
        } catch (InvalidStorageSourceBizException e) {
            throw new ErrorPageBizException(ErrorCode.INVALID_STORAGE_SOURCE, cannotDownloadMessage("无效的或初始化失败的", storageKey, fileAlias), e);
        }

        if (fileService == null) {
            throw new ErrorPageBizException(ErrorCode.BIZ_STORAGE_NOT_FOUND, cannotDownloadMessage("未找到", storageKey, fileAlias));
        }

        StorageSource storageSource = storageSourceService.findByStorageKey(storageKey);
        Boolean enable = storageSource.getEnable();
        if (!enable) {
            throw new ErrorPageBizException(ErrorCode.BIZ_STORAGE_NOT_FOUND, cannotDownloadMessage("未启用的", storageKey, fileAlias));
        }

        // 检查是否访问了禁止下载的目录
        if (filterConfigService.checkFileIsDisableDownload(storageSource.getId(), filePath)) {
            return redirectWithoutCache(systemConfigService.getForbiddenUrl());
        }

        String downloadUrl;
        try {
            downloadUrl = fileService.getDownloadUrl(filePath);
        } catch (NotFoundAccessException e) {
            throw e;
        } catch (BizException e) {
            throw new ErrorPageBizException(e, "获取" + fileReference(storageKey, fileAlias) + " 下载链接异常: " + e.getMessage());
        } catch (Exception e) {
            throw new ErrorPageBizException(ErrorCode.SYSTEM_ERROR, cannotDownloadMessage("获取", storageKey, fileAlias), e);
        }

        if (StringUtils.isEmpty(downloadUrl)) {
            throw new ErrorPageBizException(ErrorCode.BIZ_FILE_NOT_EXIST, "获取" + fileReference(storageKey, fileAlias) + " 下载链接为空, 无法下载.");
        }

        String backendUrl = systemConfigService.getAxiosFromDomainOrSetting();
        String proxyDispatchPath = LocalProxyDownloadUtils.resolveDispatchPath(downloadUrl, backendUrl);
        String loggedDownloadUrl = proxyDispatchPath == null
                ? downloadUrl
                : LocalProxyDownloadUtils.appendQueryParamIfAbsent(downloadUrl,
                        ProxyDownloadController.LOGGED_PARAM, ProxyDownloadController.LOGGED_PARAM_VALUE);

        // 异步记录下载日志（通过事件发布，避免阻塞下载请求）
        // 直链、短链分别由各自的记录开关控制
        SystemConfigDTO systemConfig = systemConfigService.getSystemConfig();
        Boolean recordDownloadLog = StringUtils.equals(downloadType, DownloadLog.DOWNLOAD_TYPE_DIRECT_LINK)
                ? systemConfig.getRecordDirectLinkDownloadLog()
                : systemConfig.getRecordShortLinkDownloadLog();
        if (BooleanUtils.isTrue(recordDownloadLog)) {
            DownloadLog downloadLog = new DownloadLog(downloadType, filePath, storageKey, shortKey);
            eventPublisher.publishEvent(new DownloadLogEvent(downloadLog));
        }

        // 判断下载链接是否为 m3u8 格式, 如果是则返回 m3u8 内容.
        if (StringUtils.equalsIgnoreCase(FileUtil.extName(filePath), "m3u8")) {
            String textContent = HttpUtil.getTextContent(loggedDownloadUrl);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.parseMediaType("application/vnd.apple.mpegurl;charset=utf-8"));
            ContentDisposition contentDisposition = ContentDisposition
                    .builder("attachment")
                    .filename(FileUtils.getName(filePath), StandardCharsets.UTF_8)
                    .build();
            headers.setContentDisposition(contentDisposition);

            return ResponseEntity.ok()
                    .headers(headers)
                    .body(textContent);
        }

        if (proxyDispatchPath != null) {
            try {
                String dispatchPath = LocalProxyDownloadUtils.appendQueryParamIfAbsent(proxyDispatchPath,
                        ProxyDownloadController.LOGGED_PARAM, ProxyDownloadController.LOGGED_PARAM_VALUE);
                RequestHolder.getRequest().getRequestDispatcher(dispatchPath)
                             .forward(RequestHolder.getRequest(), RequestHolder.getResponse());
                return null;
            } catch (Exception e) {
                throw new SystemException("内部转发代理下载请求失败", e);
            }
        }

        return redirectWithoutCache(loggedDownloadUrl);
    }

    /**
     * 302 跳转到下载地址，并禁止浏览器和中间代理缓存，避免过期的临时下载地址被复用。
     */
    private static ResponseEntity<?> redirectWithoutCache(String location) {
        return ResponseEntity.status(HttpStatus.FOUND)
                .header(HttpHeaders.CACHE_CONTROL, "no-cache, no-store, must-revalidate, private")
                .header(HttpHeaders.PRAGMA, "no-cache")
                .header(HttpHeaders.EXPIRES, "0")
                .header(HttpHeaders.LOCATION, location)
                .build();
    }

    private static String fileReference(String storageKey, String fileAlias) {
        return "存储源 [" + storageKey + "] 文件 [" + fileAlias + "]";
    }

    private static String cannotDownloadMessage(String reason, String storageKey, String fileAlias) {
        return reason + fileReference(storageKey, fileAlias) + " 下载链接异常, 无法下载.";
    }

}