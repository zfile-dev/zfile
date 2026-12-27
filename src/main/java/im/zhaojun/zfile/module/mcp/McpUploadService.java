package im.zhaojun.zfile.module.mcp;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.storage.model.enums.UploadConflictStrategyEnum;
import im.zhaojun.zfile.module.storage.model.request.operator.UploadFileRequest;
import im.zhaojun.zfile.module.storage.model.result.UploadConflictDecision;
import im.zhaojun.zfile.module.storage.service.FileContentService;
import im.zhaojun.zfile.module.storage.tus.TusUploadConstant;
import im.zhaojun.zfile.module.storage.tus.TusUploadServiceManager;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.util.function.ThrowingFunction;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

import static java.nio.file.StandardOpenOption.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class McpUploadService {

    private final FileContentService files;

    private final SystemConfigService configs;

    private final McpKeyService keys;

    private final Clock clock;

    private final Map<String, Upload> uploads = new ConcurrentHashMap<>();

    public UploadConflictDecision upload(UploadFileRequest request, byte[] data) throws Exception {
        checkSize(configs.getSystemConfig(), data.length);
        return files.write(request, data);
    }

    public ObjectNode start(UploadFileRequest request) {
        var owner = principal();
        var config = configs.getSystemConfig();
        checkSize(config, request.getSize());
        var location = files.prepareUpload(request);
        return register(owner, request, location, config);
    }

    private synchronized ObjectNode register(McpPrincipal owner, UploadFileRequest request,
                                              FileContentService.UploadLocation location, SystemConfigDTO config) {
        // 目标校验可能调用远端存储。与撤销回调串行，避免校验期间已撤销的密钥再占用名额。
        if (!keys.isActive(owner)) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN);
        }
        cleanExpired();
        int limit = config.getMaxFileUploads() == null ? 5 : config.getMaxFileUploads();
        if (uploads.size() >= limit) {
            throw new BizException(ErrorCode.BIZ_ACCESS_TOO_FREQUENT, "已达到并发上传上限，请先完成或取消已有上传");
        }
        String id = UUID.randomUUID().toString();
        var directory = Path.of(TusUploadServiceManager.resolveStoragePath(config.getTusStoragePath()));
        try {
            Files.createDirectories(directory);
            // 缓存只通过持有的句柄访问。关闭、进程退出时由操作系统释放，客户端不能指定缓存路径。
            FileChannel content = FileChannel.open(directory.resolve(".mcp-" + UUID.randomUUID() + ".part"),
                    CREATE_NEW, READ, WRITE, DELETE_ON_CLOSE);
            var upload = new Upload(owner, location, request, content,
                    TusUploadServiceManager.resolveUploadExpiration(config.getTusUploadExpiration()), clock.millis());
            uploads.put(id, upload);
            return upload.status(id);
        } catch (IOException e) {
            throw new BizException(ErrorCode.SYSTEM_TUS_STORAGE_UNAVAILABLE, e);
        }
    }

    public ObjectNode append(String id, long offset, byte[] data) throws Exception {
        return withUpload(id, upload -> {
            if (offset != upload.offset) {
                throw new BizException(ErrorCode.BIZ_CONFLICT, "分块位置不匹配，下一块 offset 应为 " + upload.offset);
            }
            if (data.length == 0 || data.length > FileContentService.MAX_CHUNK_BYTES || data.length > upload.size - offset) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "分块不能为空或超过分块上限及剩余字节数");
            }
            checkSize(configs.getSystemConfig(), upload.size);
            files.checkUploadLocation(upload.storageKey, upload.location);
            var buffer = ByteBuffer.wrap(data);
            upload.content.position(offset);
            while (buffer.hasRemaining()) {
                if (upload.content.write(buffer) == 0) {
                    throw new IOException("无法写入上传缓存");
                }
            }
            upload.offset += data.length;
            upload.lastWrite = clock.millis();
            return upload.status(id);
        });
    }

    public ObjectNode status(String id) throws Exception {
        return withUpload(id, upload -> upload.status(id));
    }

    public UploadConflictDecision complete(String id, String password) throws Exception {
        return withUpload(id, upload -> {
            if (upload.offset != upload.size) {
                throw new BizException(ErrorCode.BIZ_CONFLICT, "文件尚未传完，下一块 offset 应为 " + upload.offset);
            }
            checkSize(configs.getSystemConfig(), upload.size);
            var decision = files.write(upload.request(password), upload.size, upload.location,
                    ignored -> Channels.newInputStream(upload.content.position(0)));
            discard(id, upload);
            return decision;
        });
    }

    public void abort(String id) throws Exception {
        withUpload(id, upload -> {
            discard(id, upload);
            return null;
        });
    }

    private <T> T withUpload(String id, ThrowingFunction<Upload, T> action) throws Exception {
        Upload upload = uploads.get(id);
        if (upload == null || !upload.owner.sameKey(principal())) {
            throw new BizException(ErrorCode.BIZ_UPLOAD_SESSION_EXPIRED);
        }
        if (!upload.lock.tryLock()) {
            throw new BizException(ErrorCode.BIZ_CONFLICT, "上传会话正在使用中，请稍后重试");
        }
        try {
            if (uploads.get(id) != upload || upload.invalid(clock.millis())) {
                discard(id, upload);
                throw new BizException(ErrorCode.BIZ_UPLOAD_SESSION_EXPIRED);
            }
            var target = JsonUtil.createObject().put("storageKey", upload.storageKey).put("path", upload.path)
                    .put("name", upload.name).put("conflictStrategy", upload.strategy.getValue()).put("size", upload.size);
            McpExecutionContext.current().target(McpCallSummary.summary(target));
            McpExecutionContext.requireStorage(upload.location.storage().getStorageId());
            return action.applyWithException(upload);
        } finally {
            // 开始向驱动传输后，即使写入失败，编排服务也会关闭输入流。不可重放不确定的写操作。
            upload.lock.unlock();
            if (!upload.content.isOpen() || upload.revoked) {
                discard(id, upload);
            }
        }
    }

    @TransactionalEventListener
    public synchronized void onKeyRevoked(McpKeyService.KeyRevoked event) {
        if (!event.removed().contains(McpScope.FILE_WRITE)) {
            return;
        }
        // 不在撤销密钥的线程上中断驱动正在读取的流。占用中的会话由持锁请求退出时关闭。
        uploads.values().stream().filter(upload -> upload.owner.keyId() == event.keyId())
                .forEach(upload -> upload.revoked = true);
        cleanExpired();
    }

    @Scheduled(fixedDelay = TusUploadConstant.CLEANUP_INTERVAL_MS, initialDelay = TusUploadConstant.CLEANUP_INITIAL_DELAY_MS)
    public void cleanExpired() {
        long now = clock.millis();
        uploads.forEach((id, upload) -> {
            if (upload.lock.tryLock()) {
                try {
                    if (upload.invalid(now)) {
                        discard(id, upload);
                    }
                } finally {
                    upload.lock.unlock();
                }
            }
        });
    }

    @PreDestroy
    public void close() {
        uploads.forEach(this::discard);
    }

    private void discard(String id, Upload upload) {
        if (uploads.remove(id, upload)) {
            try {
                upload.content.close();
            } catch (IOException e) {
                log.warn("释放 MCP 上传缓存失败", e);
            }
        }
    }

    private static void checkSize(SystemConfigDTO config, long size) {
        if (size > TusUploadServiceManager.resolveMaxUploadSize(config.getTusMaxUploadSize())) {
            throw new BizException(ErrorCode.BIZ_UPLOAD_FILE_SIZE_EXCEED);
        }
    }

    private static McpPrincipal principal() {
        var context = McpExecutionContext.current();
        if (context == null) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN);
        }
        return context.principal();
    }

    private static final class Upload {

        private final ReentrantLock lock = new ReentrantLock();

        private final McpPrincipal owner;

        private final FileContentService.UploadLocation location;

        private final String storageKey;

        private final String path;

        private final String name;

        private final UploadConflictStrategyEnum strategy;

        private final long size;

        private final FileChannel content;

        private final long expiration;

        private volatile boolean revoked;

        private long lastWrite;

        private long offset;

        private Upload(McpPrincipal owner, FileContentService.UploadLocation location, UploadFileRequest request,
                       FileChannel content, long expiration, long now) {
            this.owner = owner;
            this.location = location;
            this.storageKey = request.getStorageKey();
            this.path = request.getPath();
            this.name = request.getName();
            this.strategy = request.getConflictStrategy();
            this.size = request.getSize();
            this.content = content;
            this.expiration = expiration;
            lastWrite = now;
        }

        private boolean invalid(long now) {
            return revoked || !content.isOpen() || now - lastWrite >= expiration;
        }

        private ObjectNode status(String id) {
            return JsonUtil.createObject().put("uploadId", id).put("size", size).put("nextOffset", offset)
                    .put("maxChunkBytes", FileContentService.MAX_CHUNK_BYTES)
                    .put("expiresAt", lastWrite > Long.MAX_VALUE - expiration ? Long.MAX_VALUE : lastWrite + expiration);
        }

        // 不在跨请求的会话内保存目录密码，提交时重新验证。
        private UploadFileRequest request(String password) {
            var request = new UploadFileRequest();
            request.setStorageKey(storageKey);
            request.setPath(path);
            request.setName(name);
            request.setConflictStrategy(strategy);
            request.setSize(size);
            request.setPassword(password);
            return request;
        }

    }

}