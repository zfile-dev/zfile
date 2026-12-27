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
import jakarta.servlet.http.HttpServletResponse;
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
        return handleDownload(storageKey, filePath, null, systemConfigDTO.getRecordDirectLinkDownloadLog());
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
        return handleDownload(storageKey, filePath, shortKey, systemConfigDTO.getRecordShortLinkDownloadLog());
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
     *          短链接 key，路径直链传 null
     *
     * @param   recordDownloadLog
     *          当前入口的下载日志开关
     */
    private ResponseEntity<?> handleDownload(String storageKey, String filePath, String shortKey, Boolean recordDownloadLog) {
        FileUtils.checkPathSecurity(filePath);
        String fileAlias = shortKey == null ? filePath : shortKey;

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
            downloadUrl = fileService.resolveLinkDownloadUrl(filePath);
        } catch (NotFoundAccessException e) {
            throw e;
        } catch (BizException e) {
            throw new ErrorPageBizException(e, "获取" + fileReference(storageKey, fileAlias) + " 下载链接异常: " + e.getMessage());
        } catch (Exception e) {
            throw new ErrorPageBizException(ErrorCode.SYSTEM_ERROR, cannotDownloadMessage("获取", storageKey, fileAlias), e);
        }

        if (StringUtils.isBlank(downloadUrl)) {
            throw new ErrorPageBizException(ErrorCode.BIZ_FILE_NOT_EXIST, "获取" + fileReference(storageKey, fileAlias) + " 下载链接为空, 无法下载.");
        }

        String backendUrl = systemConfigService.getAxiosFromDomainOrSetting();
        String proxyDispatchPath = LocalProxyDownloadUtils.resolveDispatchPath(downloadUrl, backendUrl);
        ResponseEntity<?> response;
        if (StringUtils.equalsIgnoreCase(FileUtil.extName(filePath), "m3u8")) {
            boolean localProxy = proxyDispatchPath != null;
            String url = localProxy ? suppressProxyLog(downloadUrl) : downloadUrl;
            String content = HttpUtil.getTextContent(url, localProxy);
            response = ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType("application/vnd.apple.mpegurl;charset=utf-8"))
                    .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                            .filename(FileUtils.getName(filePath), StandardCharsets.UTF_8).build().toString())
                    .body(content);
        } else if (proxyDispatchPath != null) {
            if (!forwardProxyDownload(suppressProxyLog(proxyDispatchPath))) {
                return null;
            }
            response = null;
        } else {
            response = redirectWithoutCache(downloadUrl);
        }

        if (BooleanUtils.isTrue(recordDownloadLog)) {
            String downloadType = shortKey == null ? DownloadLog.DOWNLOAD_TYPE_DIRECT_LINK : DownloadLog.DOWNLOAD_TYPE_SHORT_LINK;
            DownloadLog downloadLog = new DownloadLog(downloadType, filePath, storageKey, shortKey);
            eventPublisher.publishEvent(new DownloadLogEvent(downloadLog));
        }
        return response;
    }

    private static String suppressProxyLog(String url) {
        return LocalProxyDownloadUtils.appendQueryParamIfAbsent(url,
                ProxyDownloadController.LOGGED_PARAM, ProxyDownloadController.LOGGED_PARAM_VALUE);
    }

    private static boolean forwardProxyDownload(String dispatchPath) {
        var request = RequestHolder.getRequest();
        var response = RequestHolder.getResponse();
        try {
            request.getRequestDispatcher(dispatchPath).forward(request, response);
        } catch (Exception e) {
            throw new SystemException("内部转发代理下载请求失败", e);
        }
        // 转发时异常可能已被 MVC 处理为错误响应或跳转到错误页。
        return response.getStatus() == HttpServletResponse.SC_OK
                || response.getStatus() == HttpServletResponse.SC_PARTIAL_CONTENT;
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