package im.zhaojun.zfile.module.storage.controller.proxy;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.SpringMvcUtils;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.model.enums.AuditLogSceneEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import im.zhaojun.zfile.module.storage.model.enums.UploadConflictStrategyEnum;
import im.zhaojun.zfile.module.storage.model.result.UploadConflictDecision;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.service.FileOperationOrchestrator;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
import jakarta.servlet.http.HttpServletRequest;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 服务端代理上传 Controller
 *
 * @author zhaojun
 */
@Tag(name = "服务端代理上传")
@Slf4j
@RestController
@RequiredArgsConstructor
public class ProxyUploadController {

    private final StorageSourceResolver storageSourceResolver;

    private final AuditLogService auditLogService;

    private final FileOperationOrchestrator fileOperationOrchestrator;

    @PutMapping("/file/upload/{storageKey}/**")
    @DemoDisable
    @ResponseBody
    public AjaxJson<?> upload(HttpServletRequest request, @PathVariable("storageKey") String storageKey,
                              @RequestParam(value = "filename", required = false) String filename,
                              @RequestParam(value = "conflictStrategy", required = false) String conflictStrategy) throws Exception {
        long contentLength = request.getContentLengthLong();
        String filePath = SpringMvcUtils.getExtractPathWithinPattern();
        filePath = filename != null ? filePath + StringUtils.SLASH + filename : filePath;
        Map<String, Object> detail = AuditValueFormatter.detail("storageKey", storageKey,
                "pathAndName", filePath,
                "contentLength", contentLength,
                "scene", AuditLogSceneEnum.PROXY_UPLOAD.getValue());
        if (isMultipartUpload(request)) {
            String message = "代理上传入口不再支持 multipart/form-data，请使用 tus 或 application/octet-stream 上传.";
            recordProxyUploadAudit(false, storageKey, filePath, detail, message);
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, message);
        }
        if (contentLength <= 0) {
            String message = "代理上传请求体不能为空，且必须携带 Content-Length.";
            recordProxyUploadAudit(false, storageKey, filePath, detail, message);
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, message);
        }

        AbstractBaseFileService<?> storageServiceByKey = storageSourceResolver.getByStorageKey(storageKey);

        if (!(storageServiceByKey instanceof AbstractProxyTransferService<?> proxyUploadService)) {
            recordProxyUploadAudit(false, storageKey, filePath, detail, "存储类型异常，不支持上传.");
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION, "存储类型异常，不支持上传.");
        }

        UploadConflictStrategyEnum strategy;
        try {
            strategy = UploadConflictStrategyEnum.from(conflictStrategy);
        } catch (IllegalArgumentException e) {
            recordProxyUploadAudit(false, storageKey, filePath, detail, "上传冲突策略不支持: " + conflictStrategy);
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST);
        }
        // 冲突决策确定写入目标后，审计资源名改用最终写入路径；跳过或决策前失败时仍为请求路径
        AtomicReference<String> auditPath = new AtomicReference<>(filePath);
        try {
            UploadConflictDecision decision = fileOperationOrchestrator.uploadFileWithConflictStrategy(proxyUploadService, FileUtils.getParentPath(filePath), FileUtils.getName(filePath), strategy, contentLength,
                    target -> {
                        auditPath.set(StringUtils.concatTrimStartSlashes(target.getPath(), target.getName()));
                        InputStream inputStream = proxyUploadService.wrapProxyUploadInputStream(request.getInputStream());
                        request.setAttribute(AbstractProxyTransferService.REQUEST_ATTRIBUTE_PROXY_UPLOAD_LIMITED, true);
                        return inputStream;
                    });
            if (decision.isSkipped()) {
                log.info("代理上传文件跳过, storageKey: {}, 路径: {}, 策略: {}", storageKey, filePath, strategy.getValue());
                recordProxyUploadAudit(true, storageKey, filePath, detail, null);
                return AjaxJson.getSuccessData(decision);
            }
            log.info("代理上传文件完成, storageKey: {}, 路径: {}, 大小: {}", storageKey, auditPath.get(), contentLength);
            recordProxyUploadAudit(true, storageKey, auditPath.get(), detail, null);
            return AjaxJson.getSuccessData(decision);
        } catch (Exception e) {
            recordProxyUploadAudit(false, storageKey, auditPath.get(), detail, e.getMessage());
            throw e;
        }
    }

    private boolean isMultipartUpload(HttpServletRequest request) {
        String contentType = request.getHeader(HttpHeaders.CONTENT_TYPE);
        return StringUtils.isNotBlank(contentType)
                && contentType.toLowerCase().startsWith(MediaType.MULTIPART_FORM_DATA_VALUE);
    }

    private void recordProxyUploadAudit(boolean success, String storageKey, String pathAndName,
                                        Map<String, Object> detail, String message) {
        Map<String, Object> auditDetail = new LinkedHashMap<>(detail);
        if (StringUtils.isNotBlank(message)) {
            auditDetail.put("message", LogSanitizer.sanitizeAuditMessage(message));
        }
        String resourceName = StringUtils.isNotBlank(pathAndName) ? pathAndName : storageKey;
        if (success) {
            auditLogService.success(AuditLogActionEnum.FILE_UPLOAD, "FILE", null, resourceName,
                    "代理上传文件成功", auditDetail);
        } else {
            auditLogService.fail(AuditLogActionEnum.FILE_UPLOAD, "FILE", null, resourceName,
                    "代理上传文件失败", auditDetail);
        }
    }

}