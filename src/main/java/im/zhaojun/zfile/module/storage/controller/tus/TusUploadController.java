package im.zhaojun.zfile.module.storage.controller.tus;

import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.FilePathSecurityBizException;
import im.zhaojun.zfile.core.exception.biz.StorageSourceIllegalOperationBizException;
import im.zhaojun.zfile.core.exception.biz.StorageSourceUploadFileNotAllowedBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.io.ResettableFileInputStream;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.extension.UploadRules;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.model.enums.AuditLogSceneEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.UploadConflictStrategyEnum;
import im.zhaojun.zfile.module.storage.model.result.TusUploadCompletionResult;
import im.zhaojun.zfile.module.storage.model.result.UploadConflictDecision;
import im.zhaojun.zfile.module.storage.service.ActiveContentSecurityService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.service.FileOperationOrchestrator;
import im.zhaojun.zfile.module.storage.tus.TusUploadConstant;
import im.zhaojun.zfile.module.storage.tus.TusUploadServiceManager;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.desair.tus.server.HttpHeader;
import me.desair.tus.server.TusFileUploadService;
import me.desair.tus.server.exception.TusException;
import me.desair.tus.server.upload.UploadInfo;
import me.desair.tus.server.upload.disk.StoragePathNotAvailableException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.concurrent.CompletableFuture;

/**
 * tus 上传端点
 *
 * @author zhaojun
 */
@Slf4j
@RestController
@RequestMapping(TusUploadConstant.DEFAULT_UPLOAD_URI)
@Tag(name = "tus 断点续传上传", description = "tus 协议上传会话创建、续传、查询与终止接口")
@RequiredArgsConstructor
public class TusUploadController {

    private final TusUploadServiceManager tusUploadServiceManager;

    private final FileOperationOrchestrator fileOperationOrchestrator;

    private final UserStorageSourceService userStorageSourceService;

    private final ActiveContentSecurityService activeContentSecurityService;

    private final UploadRules uploadRules;

    private final AuditLogService auditLogService;

    private final TusUploadCompletions uploadCompletions = new TusUploadCompletions();

    @RequestMapping(value = {"", "/**"}, method = {
            RequestMethod.POST,
            RequestMethod.HEAD,
            RequestMethod.PATCH,
            RequestMethod.OPTIONS,
            RequestMethod.DELETE
    })
    @DemoDisable
    @Operation(summary = "处理 tus 上传协议请求",
            description = "按 tus 协议处理 POST、HEAD、PATCH、OPTIONS 和 DELETE 请求.")
    public void handle(HttpServletRequest request, HttpServletResponse response) throws Exception {
        String ownerKey = String.valueOf(ZFileAuthUtil.getCurrentUserId());

        TusFileUploadService tusFileUploadService = tusUploadServiceManager.currentService();
        if (tusFileUploadService == null) {
            log.error("tus 服务未初始化");
            response.sendError(HttpStatus.SERVICE_UNAVAILABLE.value(), "tus 服务未初始化");
            return;
        }

        String method = request.getMethod();

        // POST 请求：创建上传会话，需要前置校验权限
        if (RequestMethod.POST.name().equalsIgnoreCase(method)) {
            if (!preCheckMetadataAndPermission(request, response)) {
                return;
            }
        }

        HttpServletRequest processingRequest = request;

        // PATCH 请求：续传数据，需要校验权限（从已有会话中获取 metadata）
        if (RequestMethod.PATCH.name().equalsIgnoreCase(method)) {
            if (!preCheckPatchPermission(request, response, ownerKey, tusFileUploadService)) {
                return;
            }
            processingRequest = wrapPatchRequestIfNecessary(request, ownerKey, tusFileUploadService);
        }

        try {
            tusFileUploadService.process(processingRequest, response, ownerKey);
        } catch (Exception e) {
            if (RequestMethod.DELETE.name().equalsIgnoreCase(method)) {
                auditLogService.fail(AuditLogActionEnum.FILE_UPLOAD_ABORT, "FILE", null,
                        request.getRequestURI(), "取消 TUS 上传失败",
                        Map.of("scene", AuditLogSceneEnum.TUS.getValue(),
                                "message", LogSanitizer.sanitizeAuditMessage(e.getMessage())));
            }
            throw e;
        }

        if (RequestMethod.DELETE.name().equalsIgnoreCase(method)) {
            // 会话不存在或等待上传锁超时时，tus 只写入 404/423 等错误状态码而不抛出异常，只有 204 表示已删除。
            if (response.getStatus() == HttpStatus.NO_CONTENT.value()) {
                auditLogService.success(AuditLogActionEnum.FILE_UPLOAD_ABORT, "FILE", null,
                        request.getRequestURI(), "取消 TUS 上传",
                        Map.of("scene", AuditLogSceneEnum.TUS.getValue()));
            } else {
                auditLogService.fail(AuditLogActionEnum.FILE_UPLOAD_ABORT, "FILE", null,
                        request.getRequestURI(), "取消 TUS 上传失败",
                        Map.of("scene", AuditLogSceneEnum.TUS.getValue(), "status", response.getStatus()));
            }
        }

        if (isCompleteCandidate(method)) {
            handleUploadComplete(processingRequest, response, ownerKey, tusFileUploadService);
        }
    }

    /**
     * tus 缓存目录不可用时只向上传者返回通用提示；目录路径和原因记录在日志中，
     * 管理员可在上传设置页或系统诊断中查看。
     *
     * @param   e
     *          tus 创建缓存目录失败的异常
     * @return  不含服务器路径的错误响应
     */
    @ExceptionHandler(StoragePathNotAvailableException.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public AjaxJson<?> handleStoragePathNotAvailable(StoragePathNotAvailableException e) {
        log.error("tus 上传缓存目录不可用", e);
        return AjaxJson.getError(ErrorCode.SYSTEM_TUS_STORAGE_UNAVAILABLE.getCode(),
                ErrorCode.SYSTEM_TUS_STORAGE_UNAVAILABLE.getMessage());
    }

    /**
     * 控制器在 tus 处理请求之外读取会话时，会话被其他请求锁定超过等待时间会抛出 TusException。
     * 按其状态码返回，客户端对 423 按 tus 协议重试.
     *
     * @param   e
     *          tus 会话访问异常
     * @param   response
     *          HTTP 响应
     */
    @ExceptionHandler(TusException.class)
    public void handleTusException(TusException e, HttpServletResponse response) throws IOException {
        log.warn("tus 上传会话暂时无法访问: status={}, message={}", e.getStatus(), e.getMessage());
        response.sendError(e.getStatus(), e.getMessage());
    }

    /**
     * POST 请求前置校验：解析 metadata 并校验权限、路径安全性
     */
    private boolean preCheckMetadataAndPermission(HttpServletRequest request, HttpServletResponse response) throws Exception {
        String uploadMetadata = request.getHeader(HttpHeader.UPLOAD_METADATA);

        Map<String, String> metadata;
        try {
            UploadInfo uploadInfo = new UploadInfo();
            uploadInfo.setEncodedMetadata(uploadMetadata);
            metadata = uploadInfo.getMetadata();
        } catch (Exception e) {
            log.warn("tus metadata 解析失败: {}", uploadMetadata, e);
            response.sendError(HttpStatus.BAD_REQUEST.value(), "元数据格式错误");
            return false;
        }

        String storageKey = metadata.get(TusUploadConstant.META_STORAGE_KEY);
        String path = metadata.getOrDefault(TusUploadConstant.META_PATH, "");
        String filename = metadata.get(TusUploadConstant.META_FILENAME);

        if (StringUtils.isBlank(storageKey) || StringUtils.isBlank(filename)) {
            response.sendError(HttpStatus.BAD_REQUEST.value(), "缺少存储源或文件名元数据");
            return false;
        }

        try {
            FileUtils.checkPathSecurity(path);
            FileUtils.checkNameSecurity(filename);
        } catch (FilePathSecurityBizException e) {
            log.warn("tus 上传路径安全校验失败: path={}, filename={}", path, filename);
            response.sendError(HttpStatus.BAD_REQUEST.value(), "路径或文件名包含非法字符");
            return false;
        }

        AbstractBaseFileService<?> storageService = StorageSourceContext.getByStorageKey(storageKey);
        if (storageService == null) {
            response.sendError(HttpStatus.BAD_REQUEST.value(), "存储源不存在: " + storageKey);
            return false;
        }

        if (!(storageService instanceof AbstractProxyTransferService)) {
            response.sendError(HttpStatus.BAD_REQUEST.value(), "存储源不支持代理上传: " + storageKey);
            return false;
        }

        Integer storageId = storageService.getStorageId();
        if (!checkUploadPermission(storageId)) {
            log.warn("tus 上传权限校验失败: storageKey={}, userId={}", storageKey, ZFileAuthUtil.getCurrentUserId());
            response.sendError(HttpStatus.FORBIDDEN.value(), "无上传权限");
            return false;
        }

        // 可执行内容文件需要单独权限，创建会话时即拒绝，避免传输完成后才失败
        if (!activeContentSecurityService.canUploadActiveContent(storageId, filename)) {
            log.warn("tus 上传可执行内容文件被拒绝: storageKey={}, filename={}, userId={}", storageKey, filename, ZFileAuthUtil.getCurrentUserId());
            response.sendError(HttpStatus.FORBIDDEN.value(), "缺少「上传可执行内容」权限");
            return false;
        }

        String currentUserBasePath = storageService.getCurrentUserBasePath();
        String fullPath = StringUtils.concat(currentUserBasePath, path, filename);
        uploadRules.checkUpload(storageId, fullPath, FileTypeEnum.FILE);

        // 提前校验冲突策略合法性, 非法策略直接拒绝创建会话
        try {
            UploadConflictStrategyEnum.from(metadata.get(TusUploadConstant.META_CONFLICT_STRATEGY));
        } catch (IllegalArgumentException e) {
            response.sendError(HttpStatus.BAD_REQUEST.value(), "上传冲突策略不支持");
            return false;
        }

        return true;
    }

    /**
     * PATCH 请求前置校验：从已有会话获取 metadata 并校验权限
     */
    private boolean preCheckPatchPermission(HttpServletRequest request, HttpServletResponse response,
                                            String ownerKey, TusFileUploadService tusFileUploadService) throws Exception {
        UploadInfo uploadInfo = tusFileUploadService.getUploadInfo(request.getRequestURI(), ownerKey);
        if (uploadInfo == null) {
            // 会话不存在，让 tus 库处理返回 404
            return true;
        }

        Map<String, String> metadata = uploadInfo.getMetadata();
        if (metadata == null) {
            return true;
        }

        String storageKey = metadata.get(TusUploadConstant.META_STORAGE_KEY);
        if (StringUtils.isBlank(storageKey)) {
            return true;
        }

        AbstractBaseFileService<?> storageService = StorageSourceContext.getByStorageKey(storageKey);
        if (storageService == null) {
            response.sendError(HttpStatus.BAD_REQUEST.value(), "存储源不存在: " + storageKey);
            return false;
        }

        Integer storageId = storageService.getStorageId();
        if (!checkUploadPermission(storageId)) {
            log.warn("tus PATCH 权限校验失败: storageKey={}, userId={}", storageKey, ZFileAuthUtil.getCurrentUserId());
            response.sendError(HttpStatus.FORBIDDEN.value(), "无上传权限");
            return false;
        }

        return true;
    }

    private HttpServletRequest wrapPatchRequestIfNecessary(HttpServletRequest request, String ownerKey,
                                                           TusFileUploadService tusFileUploadService) throws Exception {
        UploadInfo uploadInfo = tusFileUploadService.getUploadInfo(request.getRequestURI(), ownerKey);
        if (uploadInfo == null || uploadInfo.getMetadata() == null) {
            return request;
        }

        String storageKey = uploadInfo.getMetadata().get(TusUploadConstant.META_STORAGE_KEY);
        if (StringUtils.isBlank(storageKey)) {
            return request;
        }

        AbstractBaseFileService<?> storageService = StorageSourceContext.getByStorageKey(storageKey);
        if (!(storageService instanceof AbstractProxyTransferService<?> proxyTransferService)) {
            return request;
        }

        Integer effectiveLimitSpeed = proxyTransferService.resolveCurrentProxyUploadLimitSpeed();
        if (effectiveLimitSpeed == null || effectiveLimitSpeed <= 0) {
            return request;
        }

        if (log.isDebugEnabled()) {
            log.debug("tus PATCH 上传启用限速, storageKey={}, userId={}, limit={}KB/s",
                    storageKey, ZFileAuthUtil.getCurrentUserId(), effectiveLimitSpeed);
        }
        request.setAttribute(AbstractProxyTransferService.REQUEST_ATTRIBUTE_PROXY_UPLOAD_LIMITED, true);
        return new ProxyUploadLimitRequestWrapper(request, proxyTransferService);
    }

    /**
     * 校验当前用户是否有指定存储源的上传权限
     */
    private boolean checkUploadPermission(Integer storageId) {
        return userStorageSourceService.checkCurrentUserPermission(storageId, FileOperatorTypeEnum.UPLOAD);
    }

    /**
     * 写完最后的数据后在同一请求中转存会话；创建时声明由完成请求转存的会话交给 {@link #complete} 处理.
     */
    private void handleUploadComplete(HttpServletRequest request, HttpServletResponse response,
                                      String ownerKey, TusFileUploadService tusFileUploadService) throws Exception {
        String requestURI = request.getRequestURI();

        UploadInfo uploadInfo = tusFileUploadService.getUploadInfo(requestURI, ownerKey);
        if (uploadInfo == null || uploadInfo.isUploadInProgress() || isCompletedByRequest(uploadInfo)) {
            return;
        }

        TusUploadCompletions.Submission submission = uploadCompletions.submit(
                completionKey(requestURI.substring(requestURI.lastIndexOf('/') + 1), ownerKey),
                () -> transferToStorage(tusFileUploadService, requestURI, ownerKey));
        if (!submission.executed()) {
            if (log.isDebugEnabled()) {
                log.debug("tus 上传完成回调正在处理中，跳过重复调用: {}", requestURI);
            }
            return;
        }

        TusUploadCompletionOutcome result = submission.result().join();
        if (result.success()) {
            if (result.skipped()) {
                response.addHeader("X-Zfile-Upload-Skipped", "true");
            } else {
                // URL 编码后返回最终文件名，供客户端识别完成阶段的重命名。
                response.addHeader("X-Zfile-Upload-Final-Name",
                        URLEncoder.encode(result.finalName(), StandardCharsets.UTF_8));
            }
        } else if (!response.isCommitted()) {
            response.sendError(result.httpStatus(), result.message());
        }
    }

    /**
     * 转存已传完全部数据的 tus 会话。转存可能超过反向代理的读超时，因此响应立即以 200 提交，
     * 转存期间定期写入空白字符，结束后写入 JSON 结果；同一会话的重复请求等待并返回同一结果.
     *
     * @param   uploadId
     *          tus 上传会话 ID
     */
    @PostMapping("/{uploadId}/completion")
    @DemoDisable
    @Operation(summary = "完成 tus 上传",
            description = "将已传完全部数据的 tus 会话写入目标存储源。写入期间响应中会先出现空白字符，最终内容为 JSON 结果.")
    public void complete(@PathVariable String uploadId, HttpServletRequest request,
                         HttpServletResponse response) throws IOException {
        String ownerKey = String.valueOf(ZFileAuthUtil.getCurrentUserId());
        response.setStatus(HttpStatus.OK.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());

        AjaxJson<?> body;
        TusFileUploadService tusFileUploadService = tusUploadServiceManager.currentService();
        if (tusFileUploadService == null) {
            log.error("tus 服务未初始化");
            body = AjaxJson.getError(ErrorCode.BIZ_UPLOAD_FILE_ERROR.getCode(), "tus 服务未初始化");
        } else {
            // 数据已在各个 PATCH 请求中按用户上传限速接收，写入存储源时不再限速。
            request.setAttribute(AbstractProxyTransferService.REQUEST_ATTRIBUTE_PROXY_UPLOAD_LIMITED, true);
            TusUploadCompletionOutcome result;
            try (TusUploadCompletions.KeepAlive ignored = uploadCompletions.keepAlive(response)) {
                result = completeByRequest(tusFileUploadService, uploadId, ownerKey);
            } catch (RuntimeException e) {
                // 响应已提交为 200，异常无法再改写状态码，只能以 JSON 结果告知客户端。
                log.error("tus 完成请求处理失败: uploadId={}", uploadId, e);
                result = TusUploadCompletionOutcome.failed(HttpStatus.INTERNAL_SERVER_ERROR.value(),
                        ErrorCode.BIZ_UPLOAD_FILE_ERROR, "上传写入失败");
            }
            body = result.success()
                    ? AjaxJson.getSuccessData(new TusUploadCompletionResult(result.finalName(), result.skipped()))
                    : AjaxJson.getError(result.errorCode(), result.message());
        }
        try {
            response.getOutputStream().write(JsonUtil.toJson(body).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            // 客户端在转存期间断开连接时转存照常完成，结果在保留期内由重试的完成请求取得。
            log.info("tus 完成请求的客户端已断开，未写出结果: uploadId={}, message={}", uploadId, e.getMessage());
        }
    }

    private TusUploadCompletionOutcome completeByRequest(TusFileUploadService tusFileUploadService,
                                                        String uploadId, String ownerKey) {
        String key = completionKey(uploadId, ownerKey);
        String uploadUri = TusUploadConstant.DEFAULT_UPLOAD_URI + "/" + uploadId;
        UploadInfo uploadInfo;
        try {
            uploadInfo = tusFileUploadService.getUploadInfo(uploadUri, ownerKey);
        } catch (TusException e) {
            log.warn("读取 tus 上传会话失败: uri={}, status={}, message={}", uploadUri, e.getStatus(), e.getMessage());
            return TusUploadCompletionOutcome.failed(e.getStatus(), ErrorCode.BIZ_UPLOAD_FILE_ERROR,
                    "上传会话暂时无法访问，请稍后重试");
        } catch (IOException e) {
            log.error("读取 tus 上传会话失败: uri={}", uploadUri, e);
            return TusUploadCompletionOutcome.failed(HttpStatus.INTERNAL_SERVER_ERROR.value(),
                    ErrorCode.BIZ_UPLOAD_FILE_ERROR, "读取上传会话失败");
        }
        if (uploadInfo == null) {
            // 会话可能刚由另一个请求转存后删除，此时其结果仍在保留期内。
            CompletableFuture<TusUploadCompletionOutcome> existing = uploadCompletions.find(key);
            return existing != null ? existing.join() : TusUploadCompletionOutcome.failed(
                    HttpStatus.NOT_FOUND.value(), ErrorCode.BIZ_UPLOAD_SESSION_EXPIRED,
                    ErrorCode.BIZ_UPLOAD_SESSION_EXPIRED.getMessage());
        }
        if (uploadInfo.isUploadInProgress()) {
            return TusUploadCompletionOutcome.failed(HttpStatus.CONFLICT.value(), ErrorCode.BIZ_UPLOAD_FILE_ERROR,
                    "文件数据尚未全部上传");
        }
        // 转存中或转存失败未能删除的会话由已有记录返回结果，不再重复写入。
        return uploadCompletions.submit(key, () -> transferToStorage(tusFileUploadService, uploadUri, ownerKey))
                .result().join();
    }

    /**
     * 按会话元数据把已传完的数据写入存储源，并删除 tus 会话；失败时同样删除会话，客户端需重新上传.
     */
    private TusUploadCompletionOutcome transferToStorage(TusFileUploadService tusFileUploadService,
                                                        String requestURI, String ownerKey) {
        UploadInfo uploadInfo;
        try {
            uploadInfo = tusFileUploadService.getUploadInfo(requestURI, ownerKey);
        } catch (Exception e) {
            log.error("读取 tus 上传会话失败: uri={}", requestURI, e);
            return TusUploadCompletionOutcome.failed(HttpStatus.INTERNAL_SERVER_ERROR.value(),
                    ErrorCode.BIZ_UPLOAD_FILE_ERROR, "读取上传会话失败");
        }
        if (uploadInfo == null) {
            return TusUploadCompletionOutcome.failed(HttpStatus.NOT_FOUND.value(), ErrorCode.BIZ_UPLOAD_SESSION_EXPIRED,
                    ErrorCode.BIZ_UPLOAD_SESSION_EXPIRED.getMessage());
        }

        Map<String, String> metadata = uploadInfo.getMetadata();
        String storageKey = metadata.get(TusUploadConstant.META_STORAGE_KEY);
        String path = metadata.getOrDefault(TusUploadConstant.META_PATH, "");
        String filename = metadata.get(TusUploadConstant.META_FILENAME);

        if (StringUtils.isBlank(storageKey) || StringUtils.isBlank(filename)) {
            log.error("tus 元数据缺少必要字段，storageKey={}, filename={}", storageKey, filename);
            return abortUpload(tusFileUploadService, requestURI, ownerKey, TusUploadCompletionOutcome.failed(
                    HttpStatus.BAD_REQUEST.value(), ErrorCode.BIZ_UPLOAD_FILE_ERROR, "tus 元数据缺少必要字段"));
        }

        AbstractBaseFileService<?> storageService = StorageSourceContext.getByStorageKey(storageKey);
        if (!(storageService instanceof AbstractProxyTransferService<?> proxyTransferService)) {
            log.error("存储源 {} 不支持代理上传，跳过 tus 完成写入", storageKey);
            return abortUpload(tusFileUploadService, requestURI, ownerKey, TusUploadCompletionOutcome.failed(
                    HttpStatus.BAD_REQUEST.value(), ErrorCode.BIZ_UPLOAD_FILE_ERROR, "存储源不支持代理上传"));
        }

        String pathAndName = StringUtils.concat(path, filename);
        long size = uploadInfo.hasLength() ? uploadInfo.getLength() : uploadInfo.getOffset();
        Map<String, Object> detail = AuditValueFormatter.detail("storageKey", storageKey,
                "path", path,
                "name", filename,
                "pathAndName", pathAndName,
                "contentLength", size,
                "scene", AuditLogSceneEnum.TUS.getValue());
        UploadConflictStrategyEnum strategy = UploadConflictStrategyEnum.from(
                metadata.get(TusUploadConstant.META_CONFLICT_STRATEGY));

        UploadConflictDecision decision;
        try {
            decision = fileOperationOrchestrator.uploadFileWithConflictStrategy(proxyTransferService,
                    path, filename, strategy, size, target -> openUploadedContent(tusFileUploadService, requestURI, ownerKey));
        } catch (StorageSourceIllegalOperationBizException e) {
            log.warn("tus 上传权限不足: storageKey={}, path={}", storageKey, pathAndName);
            recordTusUploadAudit(false, filename, "上传权限不足", detail, e.getMessage());
            return abortUpload(tusFileUploadService, requestURI, ownerKey, TusUploadCompletionOutcome.failed(
                    HttpStatus.FORBIDDEN.value(), e.getCode(), "无上传权限"));
        } catch (StorageSourceUploadFileNotAllowedBizException e) {
            log.warn("tus 上传规则不允许: storageKey={}, path={}", storageKey, pathAndName);
            recordTusUploadAudit(false, filename, "上传被规则拦截", detail, e.getMessage());
            return abortUpload(tusFileUploadService, requestURI, ownerKey, TusUploadCompletionOutcome.failed(
                    HttpStatus.FORBIDDEN.value(), e.getCode(), "上传规则不允许"));
        } catch (BizException e) {
            log.warn("tus 上传冲突: storageKey={}, path={}, code={}", storageKey, pathAndName, e.getCode());
            recordTusUploadAudit(false, filename, "上传文件名冲突", detail, e.getMessage());
            return abortUpload(tusFileUploadService, requestURI, ownerKey,
                    TusUploadCompletionOutcome.failed(e.getHttpStatus(), e.getCode(), e.getMessage()));
        } catch (Exception e) {
            log.error("tus 上传完成写入存储源失败，storageKey={}, path={}, errorType={}, message={}",
                    storageKey, pathAndName, e.getClass().getSimpleName(),
                    LogSanitizer.sanitizeAuditMessage(e.getMessage()));
            recordTusUploadAudit(false, filename, "上传失败", detail, e.getMessage());
            return abortUpload(tusFileUploadService, requestURI, ownerKey, TusUploadCompletionOutcome.failed(
                    HttpStatus.INTERNAL_SERVER_ERROR.value(), ErrorCode.BIZ_UPLOAD_FILE_ERROR, "上传写入失败"));
        }

        if (decision.isSkipped()) {
            recordTusUploadAudit(true, filename, "上传跳过", detail, null);
            deleteUploadQuietly(tusFileUploadService, requestURI, ownerKey);
            return TusUploadCompletionOutcome.skippedWrite();
        }
        recordTusUploadAudit(true, filename, "上传成功", detail, null);
        deleteUploadQuietly(tusFileUploadService, requestURI, ownerKey);
        return TusUploadCompletionOutcome.written(decision.getName());
    }

    /**
     * 完整缓存文件以可回读的文件通道流交给存储源，支持 SDK 的重复读取；会话清理时一并删除数据文件.
     */
    private InputStream openUploadedContent(TusFileUploadService tusFileUploadService, String requestURI,
                                            String ownerKey) throws IOException, TusException {
        Path uploadedFile = tusFileUploadService.getUploadedFile(requestURI, ownerKey);
        return uploadedFile != null
                ? new ResettableFileInputStream(uploadedFile)
                : tusFileUploadService.getUploadedBytes(requestURI, ownerKey);
    }

    /**
     * 完成阶段失败时删除 tus 上传会话.
     */
    private TusUploadCompletionOutcome abortUpload(TusFileUploadService tusFileUploadService, String requestURI,
                                                  String ownerKey, TusUploadCompletionOutcome result) {
        deleteUploadQuietly(tusFileUploadService, requestURI, ownerKey);
        return result;
    }

    /**
     * 静默删除 tus 上传会话，失败仅记录日志
     */
    private void deleteUploadQuietly(TusFileUploadService tusFileUploadService, String requestURI, String ownerKey) {
        try {
            tusFileUploadService.deleteUpload(requestURI, ownerKey);
        } catch (Exception e) {
            log.warn("删除 tus 上传会话失败: uri={}, ownerKey={}", requestURI, ownerKey, e);
        }
    }

    private boolean isCompletedByRequest(UploadInfo uploadInfo) {
        Map<String, String> metadata = uploadInfo.getMetadata();
        return metadata != null && TusUploadConstant.COMPLETION_BY_REQUEST.equals(
                metadata.get(TusUploadConstant.META_COMPLETION));
    }

    /**
     * tus 会话地址的最后一段为会话 ID，PATCH 请求与完成请求据此对应到同一会话.
     */
    private String completionKey(String uploadId, String ownerKey) {
        return uploadId + ":" + ownerKey;
    }

    /**
     * 是否为 tus 协议上传完成的候选请求方法
     */
    private boolean isCompleteCandidate(String method) {
        return RequestMethod.PATCH.name().equalsIgnoreCase(method) ||
               RequestMethod.POST.name().equalsIgnoreCase(method);
    }

    private void recordTusUploadAudit(boolean success, String filename, String summary,
                                      Map<String, Object> detail, String message) {
        Map<String, Object> auditDetail = new LinkedHashMap<>(detail);
        if (StringUtils.isNotBlank(message)) {
            auditDetail.put("message", LogSanitizer.sanitizeAuditMessage(message));
        }
        if (success) {
            auditLogService.success(AuditLogActionEnum.FILE_UPLOAD, "FILE", null, filename, summary, auditDetail);
        } else {
            auditLogService.fail(AuditLogActionEnum.FILE_UPLOAD, "FILE", null, filename, summary, auditDetail);
        }
    }

    private static class ProxyUploadLimitRequestWrapper extends HttpServletRequestWrapper {

        private final AbstractProxyTransferService<?> proxyTransferService;

        private ServletInputStream inputStream;

        private BufferedReader reader;

        private ProxyUploadLimitRequestWrapper(HttpServletRequest request,
                                               AbstractProxyTransferService<?> proxyTransferService) {
            super(request);
            this.proxyTransferService = proxyTransferService;
        }

        @Override
        public ServletInputStream getInputStream() throws IOException {
            if (inputStream == null) {
                InputStream rawInputStream = super.getInputStream();
                InputStream throttledInputStream = proxyTransferService.wrapProxyUploadInputStream(rawInputStream);
                inputStream = new ProxyUploadLimitServletInputStream(throttledInputStream);
            }
            return inputStream;
        }

        @Override
        public BufferedReader getReader() throws IOException {
            if (reader == null) {
                String encoding = getCharacterEncoding();
                if (StringUtils.isBlank(encoding)) {
                    encoding = "UTF-8";
                }
                reader = new BufferedReader(new InputStreamReader(getInputStream(), encoding));
            }
            return reader;
        }

    }

    private static class ProxyUploadLimitServletInputStream extends ServletInputStream {

        private final InputStream inputStream;

        private boolean finished;

        private ProxyUploadLimitServletInputStream(InputStream inputStream) {
            this.inputStream = inputStream;
        }

        @Override
        public int read() throws IOException {
            int data = inputStream.read();
            if (data == -1) {
                finished = true;
            }
            return data;
        }

        @Override
        public int read(byte[] bytes, int offset, int length) throws IOException {
            int readLength = inputStream.read(bytes, offset, length);
            if (readLength == -1) {
                finished = true;
            }
            return readLength;
        }

        @Override
        public void close() throws IOException {
            inputStream.close();
        }

        @Override
        public boolean isFinished() {
            return finished;
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setReadListener(ReadListener readListener) {
            if (readListener == null) {
                return;
            }
            try {
                if (finished) {
                    readListener.onAllDataRead();
                } else {
                    readListener.onDataAvailable();
                }
            } catch (IOException e) {
                readListener.onError(e);
            }
        }

    }

}