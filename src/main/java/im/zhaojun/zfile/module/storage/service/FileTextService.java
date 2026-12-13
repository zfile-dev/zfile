package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.module.filter.service.FilterConfigService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import im.zhaojun.zfile.module.storage.driver.StoragePath;
import im.zhaojun.zfile.module.storage.extension.FileAccessRules;
import im.zhaojun.zfile.module.storage.model.enums.*;
import im.zhaojun.zfile.module.storage.model.request.operator.UploadFileRequest;
import im.zhaojun.zfile.module.storage.model.result.UploadConflictDecision;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class FileTextService {

    public static final int MAX_BYTES = 1024 * 1024;

    private final StorageSourceResolver resolver;

    private final FileOperationPasswordCheckService passwords;

    private final StoragePermissionService permissions;

    private final FileAccessRules rules;

    private final FilterConfigService filters;

    private final FileOperationOrchestrator operations;

    private final AuditLogService audit;

    public String read(String key, String path, String folderPassword, int maxBytes, int startLine, int maxLines) throws Exception {
        FileUtils.checkPathSecurity(path);
        if (maxBytes < 1 || maxBytes > MAX_BYTES || startLine < 1 || maxLines < 1) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "读取字节数或行数无效");
        }
        var service = requireStorage(key);
        permissions.check(service, FileOperatorTypeEnum.DOWNLOAD);
        passwords.verifyDirectoryPassword(service, FileUtils.getParentPath(path), folderPassword);
        String fullPath = StoragePath.resolve(service.getCurrentUserBasePath(), path).value();
        permissions.checkFilePath(service.getStorageId(), fullPath, FileTypeEnum.FILE);
        if (!rules.isDownloadAllowed(permissions.currentOperatorUserId(), service.getStorageId(), fullPath)
                || filters.checkFileIsDisableDownload(service.getStorageId(), fullPath)) {
            throw new BizException(ErrorCode.BIZ_STORAGE_SOURCE_FILE_FORBIDDEN);
        }
        if (!(service instanceof AbstractProxyTransferService<?> proxy)) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION, "此驱动不支持流式读取文本");
        }
        var text = new StringBuilder();
        proxy.consumeDownloadStream(fullPath, stream -> {
            byte[] bytes = stream.readNBytes(maxBytes + 1);
            if (bytes.length > maxBytes) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "文件超过 maxBytes");
            }
            for (byte value : bytes) {
                if (value == 0) {
                    throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "文件含 NUL 字节");
                }
            }
            try {
                text.append(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)));
            } catch (CharacterCodingException e) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "文件不是有效的 UTF-8 文本", e);
            }
        });
        if (startLine == 1 && maxLines == Integer.MAX_VALUE) {
            return text.toString();
        }
        return text.toString().lines().skip(startLine - 1L).limit(maxLines).collect(Collectors.joining("\n"));
    }

    public UploadConflictDecision write(UploadFileRequest request, String text) throws Exception {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        String name = request.getName();
        var detail = AuditValueFormatter.detail("storageKey", request.getStorageKey(), "path", request.getPath(),
                "name", name, "size", bytes.length, "conflictStrategy", request.getConflictStrategy().getValue());
        try {
            if (bytes.length > MAX_BYTES) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "文本超过 1 MB");
            }
            FileUtils.checkPathSecurity(request.getPath());
            FileUtils.checkNameSecurity(name);
            var service = requireStorage(request.getStorageKey());
            permissions.check(service, FileOperatorTypeEnum.UPLOAD);
            passwords.verifyDirectoryPassword(service, request.getPath(), request.getPassword());
            if (!(service instanceof AbstractProxyTransferService<?> proxy)) {
                throw new BizException(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION);
            }
            var decision = operations.uploadFileWithConflictStrategy(proxy, request.getPath(), name,
                    request.getConflictStrategy(), (long) bytes.length, ignored -> new ByteArrayInputStream(bytes));
            audit.success(AuditLogActionEnum.FILE_UPLOAD, "FILE", null, decision.getName(), "上传文本文件成功", detail);
            return decision;
        } catch (Exception e) {
            audit.fail(AuditLogActionEnum.FILE_UPLOAD, "FILE", null, name, "上传文本文件失败",
                    AuditValueFormatter.detailWithMessage(detail, e.getMessage()));
            throw e;
        }
    }

    private AbstractBaseFileService<?> requireStorage(String key) {
        var service = resolver.getByStorageKey(key);
        if (service == null) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_FOUND);
        }
        return service;
    }

}