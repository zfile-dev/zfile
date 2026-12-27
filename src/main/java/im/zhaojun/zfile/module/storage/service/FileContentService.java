package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.net.rest.throttle.TransferRateLimiter;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.filter.service.FilterConfigService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import im.zhaojun.zfile.module.storage.context.StorageAccessScope;
import im.zhaojun.zfile.module.storage.driver.StoragePath;
import im.zhaojun.zfile.module.storage.extension.FileAccessRules;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.request.operator.UploadConflictCheckRequest;
import im.zhaojun.zfile.module.storage.model.request.operator.UploadFileRequest;
import im.zhaojun.zfile.module.storage.model.result.UploadConflictCheckResult;
import im.zhaojun.zfile.module.storage.model.result.UploadConflictDecision;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
import im.zhaojun.zfile.module.storage.service.upload.UploadConflictCheckService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.function.ThrowingFunction;

import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class FileContentService {

    public static final int MAX_CHUNK_BYTES = 1024 * 1024;

    private final StorageSourceResolver resolver;

    private final FileOperationPasswordCheckService passwords;

    private final StoragePermissionService permissions;

    private final FileAccessRules rules;

    private final FilterConfigService filters;

    private final FileOperationOrchestrator operations;

    private final AuditLogService audit;

    private final TransferRateLimiter rateLimiter;

    private final UploadConflictCheckService conflicts;

    public record Download(AbstractProxyTransferService<?> storage, String fullPath) {
    }

    public record Block(int bytesRead, boolean eof) {
    }

    public record UploadLocation(AbstractProxyTransferService<?> storage, String accessRoot) {
    }

    public Download resolveDownload(String key, String path, String password) {
        FileUtils.checkPathSecurity(path);
        try (var scope = StorageAccessScope.open()) {
            var service = requireStorage(key);
            permissions.check(service, FileOperatorTypeEnum.DOWNLOAD);
            passwords.verifyDirectoryPassword(service, FileUtils.getParentPath(path), password);
            String fullPath = StoragePath.resolve(service.getCurrentUserBasePath(), path).value();
            permissions.checkFilePath(service.getStorageId(), fullPath, FileTypeEnum.FILE);
            if (!rules.isDownloadAllowed(permissions.currentOperatorUserId(), service.getStorageId(), fullPath)
                    || filters.checkFileIsDisableDownload(service.getStorageId(), fullPath)) {
                throw new BizException(ErrorCode.BIZ_STORAGE_SOURCE_FILE_FORBIDDEN);
            }
            return new Download(requireStreaming(service), fullPath);
        }
    }

    public Block readBlock(String key, String path, String password, long offset, int limit, OutputStream output) throws Exception {
        if (limit < 1 || limit > MAX_CHUNK_BYTES || offset < 0 || offset > Long.MAX_VALUE - limit) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "读取区间无效");
        }
        return readBlock(resolveDownload(key, path, password), offset, limit, output);
    }

    public Block readShareBlock(String key, String path, Integer owner, long offset,
                                int limit, OutputStream output) throws Exception {
        if (!im.zhaojun.zfile.module.share.context.ShareAccessContext.isShareAccess()
                || limit < 1 || limit > MAX_CHUNK_BYTES || offset < 0 || offset > Long.MAX_VALUE - limit) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST);
        }
        FileUtils.checkPathSecurity(path);
        var storage = requireStorage(key);
        String full = StringUtils.concat(im.zhaojun.zfile.module.share.context.ShareAccessContext.getShareBasePath(), path);
        if (!rules.isDownloadAllowed(owner, storage.getStorageId(), full)
                || filters.checkFileIsDisableDownload(storage.getStorageId(), full)) {
            throw new BizException(ErrorCode.BIZ_STORAGE_SOURCE_FILE_FORBIDDEN);
        }
        return readBlock(new Download(requireStreaming(storage), full), offset, limit, output);
    }

    private Block readBlock(Download file, long offset, int limit, OutputStream output) throws Exception {
        // 多读一个字节区分刚好读完与仍有下一块，避免依赖可能过期的目录元数据。
        byte[] buffer = new byte[limit + 1];
        int count = readRange(file, offset, buffer);
        int length = Math.min(limit, count);
        Integer speed = rateLimiter.resolveLimit(file.storage()::resolveCurrentProxyLimitSpeed);
        OutputStream target = speed == null ? output : rateLimiter.limit(output, speed);
        target.write(buffer, 0, length);
        return new Block(length, count <= limit);
    }

    private int readRange(Download file, long offset, byte[] buffer) throws Exception {
        try (var reader = file.storage().openRangeReader(file.fullPath())) {
            if (reader != null) {
                int count = 0;
                while (count < buffer.length) {
                    int read = reader.read(offset + count, buffer, count, buffer.length - count);
                    if (read < 0) {
                        break;
                    }
                    if (read == 0) {
                        throw new IOException("区间读取未返回数据");
                    }
                    count += read;
                }
                return count;
            }
        } catch (AbstractProxyTransferService.RangeReadUnsupportedException ignored) {
            // 仅驱动明确不支持区间读取时改用流式读取，连接错误等保留原始异常。
        }
        int[] count = {-1};
        file.storage().consumeDownloadStream(file.fullPath(), stream -> {
            try {
                stream.skipNBytes(offset);
            } catch (EOFException ignored) {
                count[0] = 0;
                return;
            }
            count[0] = stream.readNBytes(buffer, 0, buffer.length);
        });
        if (count[0] < 0) {
            throw new IOException("存储源未提供下载流");
        }
        return count[0];
    }

    public List<UploadConflictCheckResult> checkUploadConflicts(UploadConflictCheckRequest request) {
        try (var scope = StorageAccessScope.open()) {
            var storage = checkUploadLocation(request.getStorageKey(), null);
            return conflicts.checkConflicts(storage, request,
                    (path, name) -> operations.checkUploadTarget(storage, StringUtils.concat(path, name)));
        }
    }

    public UploadLocation prepareUpload(UploadFileRequest request) {
        try (var scope = StorageAccessScope.open()) {
            var storage = authorizeUpload(request, null);
            operations.checkUploadTarget(storage, StringUtils.concat(request.getPath(), request.getName()));
            return new UploadLocation(storage, storage.getCurrentUserBasePath());
        }
    }

    public AbstractProxyTransferService<?> checkUploadLocation(String key, UploadLocation expected) {
        var service = requireStorage(key);
        permissions.check(service, FileOperatorTypeEnum.UPLOAD);
        // 同一别名或 ID 在会话期间可能被重新绑定到不同的物理位置。
        if (expected != null && (expected.storage() != service
                || !Objects.equals(expected.accessRoot(), service.getCurrentUserBasePath()))) {
            throw new BizException(ErrorCode.BIZ_CONFLICT, "存储源或用户授权根已变更，请重新上传");
        }
        return requireStreaming(service);
    }

    private AbstractProxyTransferService<?> authorizeUpload(UploadFileRequest request, UploadLocation expected) {
        FileUtils.checkPathSecurity(request.getPath());
        FileUtils.checkNameSecurity(request.getName());
        var storage = checkUploadLocation(request.getStorageKey(), expected);
        passwords.verifyDirectoryPassword(storage, request.getPath(), request.getPassword());
        return storage;
    }

    UploadConflictDecision writeText(UploadFileRequest request, byte[] data) throws Exception {
        return write(request, data.length, null, decision -> {
            // 在同名处理完成且写锁未释放时检查实际操作，避免按请求的冲突策略猜测文件是否存在。
            if (decision.isOverwriting()) {
                permissions.check(request.getStorageKey(), FileOperatorTypeEnum.TEXT_EDIT);
                permissions.check(request.getStorageKey(), FileOperatorTypeEnum.DOWNLOAD);
            } else {
                permissions.check(request.getStorageKey(), FileOperatorTypeEnum.NEW_FILE);
            }
            return new ByteArrayInputStream(data);
        });
    }

    public UploadConflictDecision write(UploadFileRequest request, byte[] data) throws Exception {
        return write(request, data.length, null, ignored -> new ByteArrayInputStream(data));
    }

    public UploadConflictDecision write(UploadFileRequest request, long size, UploadLocation expected,
                                        ThrowingFunction<UploadConflictDecision, InputStream> content) throws Exception {
        var detail = AuditValueFormatter.detail("storageKey", request.getStorageKey(), "path", request.getPath(),
                "name", request.getName(), "size", size, "conflictStrategy", request.getConflictStrategy().getValue());
        try (var scope = StorageAccessScope.open()) {
            if (expected == null && size > MAX_CHUNK_BYTES) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "单次上传内容超过 1 MiB，请分块上传");
            }
            var storage = authorizeUpload(request, expected);
            var decision = operations.uploadFileWithConflictStrategy(storage, request.getPath(), request.getName(),
                    request.getConflictStrategy(), size, content);
            audit.success(AuditLogActionEnum.FILE_UPLOAD, "FILE", null, decision.getName(),
                    decision.isSkipped() ? "同名文件跳过上传" : "上传文件成功", detail);
            return decision;
        } catch (Exception e) {
            audit.fail(AuditLogActionEnum.FILE_UPLOAD, "FILE", null, request.getName(), "上传文件失败",
                    AuditValueFormatter.detailWithMessage(detail, e.getMessage()));
            throw e;
        }
    }

    private AbstractProxyTransferService<?> requireStreaming(AbstractBaseFileService<?> service) {
        if (!(service instanceof AbstractProxyTransferService<?> proxy)) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION, "此驱动不支持流式传输");
        }
        return proxy;
    }

    private AbstractBaseFileService<?> requireStorage(String key) {
        var service = resolver.getByStorageKey(key);
        if (service == null) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_FOUND);
        }
        return service;
    }

}