package im.zhaojun.zfile.module.storage.driver.clouddrive2;

import com.google.protobuf.ByteString;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.driver.StorageBrowser;
import im.zhaojun.zfile.module.storage.driver.StorageContentWriter;
import im.zhaojun.zfile.module.storage.driver.StoragePath;
import im.zhaojun.zfile.module.storage.driver.clouddrive2.rpc.*;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.okhttp.OkHttpChannelBuilder;
import io.grpc.stub.MetadataUtils;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class CloudDrive2Driver implements StorageBrowser, StorageContentWriter, AutoCloseable {

    private static final int CHUNK_SIZE = 1024 * 1024;

    private final String root;

    private final URI endpoint;

    private final URI publicEndpoint;

    private final ManagedChannel channel;

    private final CloudDriveFileSrvGrpc.CloudDriveFileSrvBlockingStub client;

    public CloudDrive2Driver(String url, String token, String basePath) {
        this(url, token, basePath, null);
    }

    public CloudDrive2Driver(String url, String token, String basePath, String publicUrl) {
        endpoint = parseEndpoint(url);
        publicEndpoint = StringUtils.isBlank(publicUrl) ? endpoint : parseEndpoint(publicUrl);
        if (token == null || !token.matches("[!-~]+")) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "请填写有效的 CloudDrive2 API 令牌，无需 Bearer 前缀");
        }
        root = StringUtils.trimEndSlashes(new StoragePath(basePath == null ? "/" : basePath).value());
        boolean tls = "https".equalsIgnoreCase(endpoint.getScheme());
        int port = endpoint.getPort() == -1 ? (tls ? 443 : 80) : endpoint.getPort();
        Metadata headers = new Metadata();
        headers.put(Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER), "Bearer " + token);
        OkHttpChannelBuilder builder = OkHttpChannelBuilder.forAddress(endpoint.getHost(), port)
                .intercept(MetadataUtils.newAttachHeadersInterceptor(headers))
                .maxInboundMessageSize(32 * 1024 * 1024);
        channel = (tls ? builder.useTransportSecurity() : builder.usePlaintext()).build();
        client = CloudDriveFileSrvGrpc.newBlockingStub(channel);
    }

    private static URI parseEndpoint(String url) {
        URI uri;
        try {
            uri = URI.create(url == null ? "" : url.trim());
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "CloudDrive2 服务地址格式无效");
        }
        if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                || uri.getHost() == null || uri.getUserInfo() != null || uri.getPort() == 0 || uri.getPort() > 65535
                || uri.getQuery() != null || uri.getFragment() != null || !uri.getRawPath().matches("/?")) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "请填写 CloudDrive2 的 HTTP 或 HTTPS 服务地址，不含路径和认证信息");
        }
        return uri;
    }

    private CloudDriveFileSrvGrpc.CloudDriveFileSrvBlockingStub rpc() {
        return client.withDeadlineAfter(60, TimeUnit.SECONDS);
    }

    private String remote(StoragePath path) {
        String full = root + StringUtils.trimEndSlashes(path.value());
        return full.isEmpty() ? "/" : full;
    }

    @Override
    public List<Entry> list(StoragePath directory, boolean foldersOnly) {
        String parent = remote(directory);
        var replies = rpc().getSubFiles(ListSubFileRequest.newBuilder().setPath(parent).build());
        List<Entry> entries = new ArrayList<>();
        replies.forEachRemaining(reply -> {
            for (CloudDriveFile file : reply.getSubFilesList()) {
                if (!foldersOnly || file.getIsDirectory()) {
                    entries.add(entry(file));
                }
            }
        });
        return entries;
    }

    @Override
    public Entry stat(StoragePath path) {
        try {
            return entry(rpc().findFileByPath(FindFileByPathRequest.newBuilder()
                    .setParentPath("/").setPath(remote(path)).build()));
        } catch (StatusRuntimeException e) {
            if (e.getStatus().getCode() == Status.Code.NOT_FOUND) {
                return null;
            }
            throw e;
        }
    }

    private static Entry entry(CloudDriveFile file) {
        FileUtils.checkNameSecurity(file.getName());
        Instant modified = file.hasWriteTime()
                ? Instant.ofEpochSecond(file.getWriteTime().getSeconds(), file.getWriteTime().getNanos()) : null;
        return new Entry(file.getName(), file.getIsDirectory() ? FileTypeEnum.FOLDER : FileTypeEnum.FILE,
                file.getIsDirectory() ? null : file.getSize(), modified);
    }

    public URI downloadUri(StoragePath path) {
        return downloadUri(path, endpoint);
    }

    public URI directDownloadUri(StoragePath path) {
        return downloadUri(path, publicEndpoint);
    }

    private URI downloadUri(StoragePath path, URI origin) {
        String link = rpc().getDownloadUrlPath(GetDownloadUrlPathRequest.newBuilder().setPath(remote(path)).build())
                .getDownloadUrlPath();
        // 只接受相对下载路径，保留原始编码和查询参数，主机由管理员配置决定。
        if (link.startsWith("/static/")) {
            try {
                URI uri = origin.resolve(link.replace("{SCHEME}", origin.getScheme())
                        .replace("{HOST}", origin.getRawAuthority()).replace("{PREVIEW}", "false"));
                if (uri.getFragment() == null) {
                    return uri;
                }
            } catch (IllegalArgumentException ignored) {
                // URI 解析异常会包含完整的令牌链接。
            }
        }
        throw new SystemException("CloudDrive2 返回的下载地址无效");
    }

    public void createDirectory(StoragePath path) {
        String full = remote(path);
        check("新建目录", rpc().createFolder(CreateFolderRequest.newBuilder()
                .setParentPath(FileUtils.getParentPath(full)).setFolderName(FileUtils.getName(full)).build()).getResult());
    }

    public void delete(StoragePath path) {
        check("删除", rpc().deleteFile(FileRequest.newBuilder().setPath(remote(path)).build()));
    }

    public void rename(StoragePath source, String newName, boolean createOnly) {
        FileUtils.checkNameSecurity(newName);
        if (FileUtils.getName(source.value()).equals(newName)) {
            return;
        }
        if (createOnly) {
            requireAbsent(StoragePath.resolve(FileUtils.getParentPath(source.value()), newName));
        }
        check("重命名", rpc().renameFile(RenameFileRequest.newBuilder()
                .setTheFilePath(remote(source)).setNewName(newName).build()));
    }

    public void transfer(StoragePath source, StoragePath target, boolean copy, boolean createOnly) {
        String from = remote(source);
        String to = remote(target);
        String directory = FileUtils.getParentPath(to);
        if (from.equals(to)) {
            return;
        }
        if (!copy && FileUtils.getParentPath(from).equals(directory)) {
            rename(source, FileUtils.getName(to), createOnly);
            return;
        }
        // 远端只接收目标目录，先按原名写入再改名可能覆盖无关文件。
        if (!FileUtils.getName(from).equals(FileUtils.getName(to))) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION,
                    "CloudDrive2 跨目录移动或复制时需保留原名，请先处理目标目录中的同名项");
        }
        if (createOnly) {
            requireAbsent(target);
        }
        ConflictPolicy policy = createOnly ? ConflictPolicy.SKIP : ConflictPolicy.OVERWRITE;
        FileOperationResult result = copy
                ? rpc().copyFile(CopyFileRequest.newBuilder().addTheFilePaths(from).setDestPath(directory)
                        .setConflictPolicy(policy).build())
                : rpc().moveFile(MoveFileRequest.newBuilder().addTheFilePaths(from).setDestPath(directory)
                        .setConflictPolicy(policy).build());
        check(copy ? "复制" : "移动", result);
    }

    private void requireAbsent(StoragePath target) {
        if (stat(target) != null) {
            throw new BizException(ErrorCode.BIZ_FILE_ALREADY_EXIST);
        }
    }

    @Override
    public void write(StoragePath target, InputStream content, Long size, boolean createOnly) throws IOException {
        if (target.value().endsWith("/")) {
            throw new BizException(ErrorCode.BIZ_INVALID_FILE_NAME);
        }
        if (size != null && size < 0) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "上传大小不能为负数");
        }
        if (createOnly) {
            requireAbsent(target);
        }
        String full = remote(target);
        long handle = rpc().createFile(CreateFileRequest.newBuilder().setParentPath(FileUtils.getParentPath(full))
                .setFileName(FileUtils.getName(full)).build()).getFileHandle();
        try (Closeable ignored = () -> check("关闭文件", rpc().closeFile(
                CloseFileRequest.newBuilder().setFileHandle(handle).build()))) {
            byte[] buffer = new byte[CHUNK_SIZE];
            long position = 0;
            int count;
            while ((count = content.readNBytes(buffer, 0, buffer.length)) > 0) {
                if (size != null && position + count > size) {
                    throw new IOException("CloudDrive2 上传内容超出声明大小");
                }
                long written = rpc().writeToFile(WriteFileRequest.newBuilder().setFileHandle(handle)
                        .setStartPos(position).setLength(count).setBuffer(ByteString.copyFrom(buffer, 0, count))
                        .build()).getBytesWritten();
                if (written != count) {
                    throw new IOException("CloudDrive2 写入不完整，预期 " + count + " 字节，实际 " + written + " 字节");
                }
                position += written;
            }
            if (size != null && position != size) {
                throw new IOException("CloudDrive2 上传内容小于声明大小");
            }
        }
    }

    private static void check(String operation, FileOperationResult result) {
        if (!result.getSuccess()) {
            throw new SystemException("CloudDrive2 " + operation + "失败，" + LogSanitizer.sanitizeUrlQuery(result.getErrorMessage()));
        }
    }

    @Override
    public void close() {
        channel.shutdownNow();
    }

}