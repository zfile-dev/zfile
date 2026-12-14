package im.zhaojun.zfile.module.onlyoffice.controller;

import cn.hutool.core.util.StrUtil;
import cn.hutool.jwt.JWTUtil;
import tools.jackson.databind.node.ObjectNode;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import im.zhaojun.zfile.module.onlyoffice.context.OnlyOfficeCallbackContext;
import im.zhaojun.zfile.module.onlyoffice.model.OnlyOfficeCallback;
import im.zhaojun.zfile.module.onlyoffice.model.OnlyOfficeCallbackStatus;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.config.ZFileProperties;
import im.zhaojun.zfile.core.exception.biz.InvalidStorageSourceBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.*;
import im.zhaojun.zfile.module.onlyoffice.model.OnlyOfficeFile;
import im.zhaojun.zfile.module.onlyoffice.model.request.OnlyOfficeConfigRequest;
import im.zhaojun.zfile.module.onlyoffice.service.OnlyOfficeCallbackTokenVerifier;
import im.zhaojun.zfile.module.onlyoffice.service.OnlyOfficeConfigService;
import im.zhaojun.zfile.module.onlyoffice.service.OnlyOfficeDownloadService;
import im.zhaojun.zfile.module.onlyoffice.service.OnlyOfficeHistoryRecorder;
import im.zhaojun.zfile.module.onlyoffice.service.OnlyOfficePreviewAvailabilityService;
import im.zhaojun.zfile.module.onlyoffice.util.OnlyOfficeKeyCacheUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.FilePreviewPasswordCheckService;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

@Slf4j
@Tag(name = "OnlyOffice 相关接口")
@RestController
@RequestMapping("/onlyOffice")
public class OnlyOfficeController {

    private final SystemConfigService systemConfigService;

    private final StorageSourceService storageSourceService;

    private final UserStorageSourceService userStorageSourceService;

    private final FilePreviewPasswordCheckService filePreviewPasswordCheckService;

    private final StorageSourceResolver storageSourceResolver;

    private final OnlyOfficeConfigService onlyOfficeConfigService;

    private final OnlyOfficePreviewAvailabilityService onlyOfficePreviewAvailabilityService;

    private final OnlyOfficeDownloadService onlyOfficeDownloadService;

    private final OnlyOfficeHistoryRecorder onlyOfficeHistoryRecorder;

    private final OnlyOfficeCallbackTokenVerifier onlyOfficeCallbackTokenVerifier;

    private final ZFileProperties zFileProperties;

    public OnlyOfficeController(SystemConfigService systemConfigService, StorageSourceService storageSourceService,
                                UserStorageSourceService userStorageSourceService,
                                FilePreviewPasswordCheckService filePreviewPasswordCheckService,
                                StorageSourceResolver storageSourceResolver,
                                OnlyOfficeConfigService onlyOfficeConfigService,
                                OnlyOfficePreviewAvailabilityService onlyOfficePreviewAvailabilityService,
                                OnlyOfficeDownloadService onlyOfficeDownloadService,
                                OnlyOfficeHistoryRecorder onlyOfficeHistoryRecorder,
                                OnlyOfficeCallbackTokenVerifier onlyOfficeCallbackTokenVerifier,
                                ZFileProperties zFileProperties) {
        this.systemConfigService = systemConfigService;
        this.storageSourceService = storageSourceService;
        this.userStorageSourceService = userStorageSourceService;
        this.filePreviewPasswordCheckService = filePreviewPasswordCheckService;
        this.storageSourceResolver = storageSourceResolver;
        this.onlyOfficeConfigService = onlyOfficeConfigService;
        this.onlyOfficePreviewAvailabilityService = onlyOfficePreviewAvailabilityService;
        this.onlyOfficeDownloadService = onlyOfficeDownloadService;
        this.onlyOfficeHistoryRecorder = onlyOfficeHistoryRecorder;
        this.onlyOfficeCallbackTokenVerifier = onlyOfficeCallbackTokenVerifier;
        this.zFileProperties = zFileProperties;
    }

    private static final String CALLBACK_ERROR_MSG = "{\"error\":1}";

    private static final String CALLBACK_SUCCESS_MSG = "{\"error\":0}";

    private static final List<Integer> SAVE_STATUS =
            List.of(OnlyOfficeCallbackStatus.READY_FOR_SAVING, OnlyOfficeCallbackStatus.FORCE_SAVE);

    private static final List<Integer> FAILED_STATUS =
            List.of(OnlyOfficeCallbackStatus.SAVE_ERROR, OnlyOfficeCallbackStatus.FORCE_SAVE_ERROR);

    @ApiOperationSupport(order = 3)
    @Operation(summary = "OnlyOffice 预览文件", description = "根据传入的文件信息, 生成 OnlyOffice 预览所需的 JSON 数据.")
    @PostMapping("/config/token")
    public AjaxJson<ObjectNode> getPreviewFileJSONInfo(@Valid @RequestBody OnlyOfficeConfigRequest fileItemRequest) {
        fileItemRequest.handleDefaultValue();
        String storageKey = fileItemRequest.getStorageKey();
        Integer storageId = storageSourceService.findIdByKey(storageKey);
        if (storageId == null) {
            throw new InvalidStorageSourceBizException(storageKey);
        }

        filePreviewPasswordCheckService.verifyPreviewFileAccess(storageKey,
                fileItemRequest.getPath(),
                fileItemRequest.getPassword());
        onlyOfficePreviewAvailabilityService.verify();

        // 保存原始路径（不含 rootPath）
        String originalPath = fileItemRequest.getPath();

        AbstractBaseFileService<?> fileService = storageSourceResolver.getByStorageId(storageId);
        FileItemResult fileInfo;
        try {
            fileInfo = systemConfigService.withOnlyOfficeDownloadAddress(() -> fileService.getFileItem(originalPath));
            if (fileInfo == null) {
                throw new BizException(ErrorCode.BIZ_FILE_NOT_EXIST);
            }
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.warn("获取 OnlyOffice 预览文件信息失败, storageId={}, exception={}",
                    storageId, e.getClass().getSimpleName());
            throw new BizException(ErrorCode.BIZ_ONLYOFFICE_PREVIEW_UNAVAILABLE);
        }

        OnlyOfficeFile onlyOfficeFile = currentUserFile(fileService, storageKey, originalPath);

        boolean hasDownloadPermission = userStorageSourceService.hasCurrentUserStorageOperatorPermission(storageId, FileOperatorTypeEnum.DOWNLOAD);
        boolean allowEdit = !zFileProperties.isDemoSite()
                && userStorageSourceService.hasOnlyOfficeEditPermission(onlyOfficeFile.getUserId(), storageId);
        // 历史入口仅在历史总开关开启且具备编辑权限下启用。
        boolean allowHistory = onlyOfficeHistoryRecorder.isEnabled(systemConfigService.getSystemConfig())
                && allowEdit;

        // 为 OnlyOffice 获取或生成文件 Key，同时记录路径和用户信息用于回调
        ObjectNode onlyOfficePayload = onlyOfficeConfigService.createConfig(fileInfo,
                onlyOfficeFile,
                allowEdit,
                hasDownloadPermission,
                allowHistory);
        return AjaxJson.getSuccessData(onlyOfficePayload);
    }

    @RequestMapping("/callback")
    public String callBack(@RequestBody OnlyOfficeCallback onlyOfficeCallback,
                           @RequestHeader(value = "Authorization", required = false) String authorization) {
        if (log.isDebugEnabled()) {
            // 仅打安全字段：onlyOfficeCallback 的 toString 会输出 token(JWT)、url/changesurl 直链与完整 history，违反日志脱敏规范
            log.debug("OnlyOffice 回调信息: status={}, key={}", onlyOfficeCallback.getStatus(), onlyOfficeCallback.getKey());
        }
        var systemConfig = systemConfigService.getSystemConfig();
        String onlyOfficeSecret = systemConfig.getOnlyOfficeSecret();
        if (StrUtil.isBlank(onlyOfficeSecret)) {
            log.warn("OnlyOffice 回调被拒绝: 未配置 Secret, key={}, status={}", onlyOfficeCallback.getKey(), onlyOfficeCallback.getStatus());
            return CALLBACK_ERROR_MSG;
        }

        // 兼容 OnlyOffice 两种 token 投递方式：Header 优先（DS 默认 token-in-header 模式），回退 body token（token-in-body 模式）
        String token = onlyOfficeCallbackTokenVerifier.resolveToken(authorization, onlyOfficeCallback.getToken());
        if (StrUtil.isBlank(token)) {
            log.error("OnlyOffice 回调无 token (body 与 Authorization 头均无): 疑似 DS 未启用 JWT(JWT_ENABLED=false) 或 DS 未配置 secret;"
                    + " 若 DS 已签名但 secret 不一致会走验签失败分支. key={}, status={}",
                    onlyOfficeCallback.getKey(), onlyOfficeCallback.getStatus());
            return CALLBACK_ERROR_MSG;
        }

        if (!JWTUtil.verify(token, StrUtil.bytes(onlyOfficeSecret, StandardCharsets.UTF_8))) {
            log.error("OnlyOffice 回调 Token 验证失败: 疑似 DS JWT_SECRET 与 ZFile onlyOfficeSecret 不一致. key={}, status={}",
                    onlyOfficeCallback.getKey(), onlyOfficeCallback.getStatus());
            return CALLBACK_ERROR_MSG;
        }

        OnlyOfficeCallback verifiedCallback = onlyOfficeCallbackTokenVerifier.parseVerifiedCallback(token);
        if (verifiedCallback == null) {
            log.warn("OnlyOffice 回调被拒绝: Token 内没有回调数据. key={}, status={}",
                    onlyOfficeCallback.getKey(), onlyOfficeCallback.getStatus());
            return CALLBACK_ERROR_MSG;
        }

        if (SAVE_STATUS.contains(verifiedCallback.getStatus())) {
            if (zFileProperties.isDemoSite()) {
                log.warn("演示站忽略 OnlyOffice 保存回调: key={}, status={}",
                        verifiedCallback.getKey(), verifiedCallback.getStatus());
                return CALLBACK_SUCCESS_MSG;
            }
            return handleSaveCallback(verifiedCallback, systemConfig);
        }

        if (FAILED_STATUS.contains(verifiedCallback.getStatus())
                && onlyOfficeHistoryRecorder.isEnabled(systemConfig)) {
            onlyOfficeHistoryRecorder.recordFailedCallback(verifiedCallback);
        }
        return CALLBACK_SUCCESS_MSG;
    }

    /**
     * 处理保存回调（status=2/6）：校验、加锁、按历史开关分流保存逻辑.
     *
     * @param   onlyOfficeCallback
     *          已验签 token 内的回调数据
     *
     * @param   systemConfig
     *          系统配置快照
     *
     * @return  回调响应字符串
     */
    private String handleSaveCallback(OnlyOfficeCallback onlyOfficeCallback, SystemConfigDTO systemConfig) {
        String key = onlyOfficeCallback.getKey();
        OnlyOfficeFile lockTarget = OnlyOfficeKeyCacheUtils.peekByKey(key);
        if (lockTarget == null) {
            return CALLBACK_ERROR_MSG;
        }
        ReentrantLock lock = OnlyOfficeKeyCacheUtils.getLock(lockTarget);
        lock.lock();
        if (log.isDebugEnabled()) {
            log.debug("开始处理 OnlyOffice 文件: {}, 加锁", key);
        }
        try {
            // 等锁期间同 key 的回调可能已保存完成并移除 key，因此持锁后再读取或消费 key，取不到时不重复保存。
            // 历史功能需要支持 status=6 续编和失败重试，因此先非消费式读取会话 key，
            // 仅在 status=2 成功保存后移除；未启用历史功能时按一次性会话消费 key。
            boolean historyEnabled = onlyOfficeHistoryRecorder.isEnabled(systemConfig);
            OnlyOfficeFile onlyOfficeFile = historyEnabled
                    ? OnlyOfficeKeyCacheUtils.peekByKey(key)
                    : OnlyOfficeKeyCacheUtils.removeByKey(key);
            if (onlyOfficeFile == null) {
                return CALLBACK_ERROR_MSG;
            }

            // 文件不存在或者存储策略不存在, 直接返回错误信息.
            AbstractBaseFileService<?> storageServiceByKey = storageSourceResolver.getByStorageKey(onlyOfficeFile.getStorageKey());
            if (storageServiceByKey == null) {
                return CALLBACK_ERROR_MSG;
            }
            if (!onlyOfficeFile.isAllowEdit()) {
                log.warn("OnlyOffice 回调保存被拒绝: 预览配置不允许编辑, key={}, storageKey={}, path={}",
                        key, onlyOfficeFile.getStorageKey(), onlyOfficeFile.getPathAndName());
                return CALLBACK_ERROR_MSG;
            }

            // 设置 OnlyOffice 回调上下文，用于传递用户信息
            OnlyOfficeCallbackContext.set(onlyOfficeFile.getUserId(), onlyOfficeFile.getBasePath());

            try {
                Integer storageId = storageServiceByKey.getStorageId();
                if (!userStorageSourceService.hasOnlyOfficeEditPermission(onlyOfficeFile.getUserId(), storageId)) {
                    log.warn("OnlyOffice 回调保存被拒绝: 用户无保存权限, key={}, storageId={}, userId={}",
                            key, storageId, onlyOfficeFile.getUserId());
                    return CALLBACK_ERROR_MSG;
                }

                if (log.isDebugEnabled()) {
                    log.debug("开始保存 OnlyOffice 文件: {}, {}", onlyOfficeFile.getStorageKey(), onlyOfficeFile.getPathAndName());
                }

                AbstractProxyTransferService<?> proxyUploadService = (AbstractProxyTransferService<?>) storageServiceByKey;
                try {
                    if (historyEnabled) {
                        onlyOfficeHistoryRecorder.saveWithHistory(onlyOfficeFile, onlyOfficeCallback,
                                proxyUploadService, systemConfig.getOnlyOfficeUrl());
                    } else {
                        onlyOfficeDownloadService.downloadAndOverwrite(onlyOfficeCallback.getUrl(), systemConfig.getOnlyOfficeUrl(),
                                proxyUploadService, onlyOfficeFile.getOriginalPath());
                    }
                } catch (IOException | URISyntaxException e) {
                    log.warn("OnlyOffice 回调下载地址拒绝或访问失败: key={}, urlHost={}, reason={}",
                            key, onlyOfficeDownloadService.safeHost(onlyOfficeCallback.getUrl()), e.getMessage());
                    return CALLBACK_ERROR_MSG;
                } catch (Exception e) {
                    log.error("回调保存 OnlyOffice 文件失败: key={}, storageKey={}",
                            key, onlyOfficeFile.getStorageKey(), e);
                    return CALLBACK_ERROR_MSG;
                }

                if (log.isDebugEnabled()) {
                    log.debug("完成保存 OnlyOffice 文件: {}, {}", onlyOfficeFile.getStorageKey(), onlyOfficeFile.getPathAndName());
                }
            } finally {
                // 清理回调上下文，防止内存泄漏
                OnlyOfficeCallbackContext.clear();
            }
            // 历史开启时仅成功的终态保存移除 key；强制保存和失败回调保留 key 供续编或重试。
            if (historyEnabled && onlyOfficeCallback.getStatus() == OnlyOfficeCallbackStatus.READY_FOR_SAVING) {
                OnlyOfficeKeyCacheUtils.removeByKey(key);
            }
        } finally {
            if (log.isDebugEnabled()) {
                log.debug("完成处理 OnlyOffice 文件: {}, 解锁", key);
            }
            lock.unlock();
        }
        return CALLBACK_SUCCESS_MSG;
    }

    /**
     * 按当前用户在存储源的授权根目录定位文件。pathAndName 为含用户根目录的完整路径，作为 OnlyOffice key 缓存和历史记录的文件标识；
     * originalPath 保留请求中的相对路径。
     *
     * @param   fileService
     *          存储源服务
     *
     * @param   storageKey
     *          存储源 key
     *
     * @param   path
     *          相对用户根目录的文件路径
     *
     * @return  OnlyOffice 文件信息
     */
    static OnlyOfficeFile currentUserFile(AbstractBaseFileService<?> fileService, String storageKey, String path) {
        String basePath = fileService.getCurrentUserBasePath();
        return new OnlyOfficeFile(storageKey, StringUtils.concat(basePath, path), path, basePath,
                ZFileAuthUtil.getCurrentUserId());
    }

}