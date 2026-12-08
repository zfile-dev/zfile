package im.zhaojun.zfile.module.storage.controller.file;

import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.model.enums.AuditLogSceneEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import im.zhaojun.zfile.module.storage.model.bo.S3MultipartTokenPayload;
import im.zhaojun.zfile.module.storage.model.request.S3MultipartCompleteRequest;
import im.zhaojun.zfile.module.storage.model.request.S3MultipartSignPartRequest;
import im.zhaojun.zfile.module.storage.model.request.S3MultipartTokenRequest;
import im.zhaojun.zfile.module.storage.model.result.S3MultipartPartResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.AbstractS3BaseFileService;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
import im.zhaojun.zfile.module.storage.util.S3MultipartTokenUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import software.amazon.awssdk.awscore.exception.AwsServiceException;
import software.amazon.awssdk.services.s3.model.CompletedPart;
import software.amazon.awssdk.services.s3.presigner.model.PresignedUploadPartRequest;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * S3 分片上传辅助接口，以上传 token 作为凭证，token 限定存储源、对象 Key、上传会话与有效期。
 */
@RestController
@RequestMapping("/api/file/operator/upload/s3/multipart")
@Slf4j
@Tag(name = "S3 分片上传", description = "S3 分片签名、查询、完成与终止上传接口")
@RequiredArgsConstructor
public class S3MultipartUploadController {

    private final StorageSourceResolver storageSourceResolver;

    private final AuditLogService auditLogService;

    /**
     * 返回分片预签名 URL 及浏览器需发送的签名请求头。
     *
     * @param   request
     *      分片签名参数
     * @return  分片预签名结果
     */
    @PostMapping("/sign-part")
    @Operation(summary = "S3 分片签名")
    @DemoDisable
    public AjaxJson<Map<String, Object>> signPart(@Valid @RequestBody S3MultipartSignPartRequest request) {
        S3MultipartTokenPayload payload = S3MultipartTokenUtils.parseAndValidate(request.getToken());
        AbstractS3BaseFileService<?> fileService = getS3Service(payload.getStorageId());

        PresignedUploadPartRequest presignedRequest = fileService.signPart(payload, request.getPartNumber(), request.getContentLength());
        log.info("S3 multipart sign, storageId={}, uploadId={}, partNumber={}", payload.getStorageId(), payload.getUploadId(), request.getPartNumber());
        Map<String, String> headers = new HashMap<>();
        // Host 与 Content-Length 由浏览器管理，其余签名头按 SDK 结果发送。
        presignedRequest.signedHeaders().forEach((header, values) -> {
            if (!"host".equalsIgnoreCase(header) && !"content-length".equalsIgnoreCase(header)) {
                headers.put(header, String.join(",", values));
            }
        });
        Map<String, Object> result = new HashMap<>();
        result.put("url", presignedRequest.url().toExternalForm());
        result.put("headers", headers);
        return AjaxJson.getSuccessData(result);
    }

    @PostMapping("/list-parts")
    @Operation(summary = "S3 查询已上传分片")
    @DemoDisable
    public AjaxJson<List<S3MultipartPartResult>> listParts(@Valid @RequestBody S3MultipartTokenRequest request) {
        S3MultipartTokenPayload payload = S3MultipartTokenUtils.parseAndValidate(request.getToken());
        AbstractS3BaseFileService<?> fileService = getS3Service(payload.getStorageId());
        List<CompletedPart> parts = fileService.listUploadedParts(payload);
        List<S3MultipartPartResult> result = parts.stream()
                .map(item -> new S3MultipartPartResult(item.partNumber(), item.eTag()))
                .collect(Collectors.toList());
        log.info("S3 multipart list parts, storageId={}, uploadId={}, size={}, partNumbers={}",
                payload.getStorageId(), payload.getUploadId(), parts.size(),
                result.stream().map(S3MultipartPartResult::getPartNumber).collect(Collectors.toList()));
        return AjaxJson.getSuccessData(result);
    }

    @PostMapping("/complete")
    @Operation(summary = "S3 完成分片上传")
    @DemoDisable
    public AjaxJson<String> complete(@Valid @RequestBody S3MultipartCompleteRequest request) {
        S3MultipartTokenPayload payload = S3MultipartTokenUtils.parseAndValidate(request.getToken());
        AbstractS3BaseFileService<?> fileService = getS3Service(payload.getStorageId());

        List<CompletedPart> completedParts = request.getParts().stream()
                .map(item -> CompletedPart.builder()
                        .partNumber(item.getPartNumber())
                        .eTag(item.getEtag())
                        .build())
                .collect(Collectors.toList());

        completedParts.sort((o1, o2) -> Integer.compare(o1.partNumber(), o2.partNumber()));

        Map<String, Object> detail = multipartAuditDetail(payload, completedParts.size());
        try {
            fileService.completeMultipartUpload(payload, completedParts);
        } catch (Exception e) {
            Map<String, Object> failDetail = new LinkedHashMap<>(detail);
            failDetail.put("message", LogSanitizer.sanitizeAuditMessage(e.getMessage()));
            auditLogService.fail(AuditLogActionEnum.FILE_UPLOAD, "FILE", null, payload.getKey(),
                    "上传失败", failDetail);
            // ifNoneMatch=* 条件写入: 目标已存在时 S3 返回 412 Precondition Failed,
            // 统一映射为"文件已存在"码, 让 failOnExist 在直传链路也能触发前端冲突回弹
            if (isPreconditionFailed(e)) {
                throw new BizException(ErrorCode.BIZ_FILE_ALREADY_EXIST);
            }
            throw e;
        }
        log.info("S3 multipart complete, storageId={}, uploadId={}, parts={}", payload.getStorageId(), payload.getUploadId(), completedParts.size());
        auditLogService.success(AuditLogActionEnum.FILE_UPLOAD, "FILE", null, payload.getKey(),
                "上传成功", detail);

        // 返回最终访问地址，保持与 getDownloadUrl 结果一致
        String downloadUrl = fileService.getDownloadUrlByObjectKey(payload.getKey());
        return AjaxJson.getSuccessData(downloadUrl);
    }

    /**
     * 判断异常链中是否存在 S3 返回的 412 Precondition Failed(ifNoneMatch 条件写入命中已存在对象).
     *
     * @param   throwable
     *          捕获的异常
     * @return  是否为前置条件失败(目标已存在)
     */
    private boolean isPreconditionFailed(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof AwsServiceException awsEx && awsEx.statusCode() == 412) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    @PostMapping("/abort")
    @Operation(summary = "S3 终止分片上传")
    @DemoDisable
    public AjaxJson<Void> abort(@Valid @RequestBody S3MultipartTokenRequest request) {
        S3MultipartTokenPayload payload = S3MultipartTokenUtils.parseAndValidate(request.getToken());
        AbstractS3BaseFileService<?> fileService = getS3Service(payload.getStorageId());
        Map<String, Object> detail = multipartAuditDetail(payload, 0);
        try {
            fileService.abortMultipartUpload(payload);
        } catch (RuntimeException e) {
            detail.put("message", LogSanitizer.sanitizeAuditMessage(e.getMessage()));
            auditLogService.fail(AuditLogActionEnum.FILE_UPLOAD_ABORT, "FILE", null, payload.getKey(),
                    "终止分片上传失败", detail);
            throw e;
        }
        log.info("S3 multipart abort, storageId={}, uploadId={}", payload.getStorageId(), payload.getUploadId());
        auditLogService.success(AuditLogActionEnum.FILE_UPLOAD_ABORT, "FILE", null, payload.getKey(),
                "终止分片上传", detail);
        return AjaxJson.getSuccess();
    }

    private AbstractS3BaseFileService<?> getS3Service(Integer storageId) {
        AbstractBaseFileService<?> baseFileService = storageSourceResolver.getByStorageId(storageId);
        if (baseFileService instanceof AbstractS3BaseFileService) {
            return (AbstractS3BaseFileService<?>) baseFileService;
        }
        throw new BizException(ErrorCode.BIZ_S3_MULTIPART_NOT_SUPPORTED);
    }

    private Map<String, Object> multipartAuditDetail(S3MultipartTokenPayload payload, int partCount) {
        return AuditValueFormatter.detail("storageId", payload.getStorageId(),
                "pathAndName", payload.getKey(),
                "partSize", payload.getPartSize(),
                "partCount", partCount,
                "scene", AuditLogSceneEnum.S3_MULTIPART.getValue());
    }

}