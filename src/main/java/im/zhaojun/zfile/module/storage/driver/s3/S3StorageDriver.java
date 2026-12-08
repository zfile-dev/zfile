package im.zhaojun.zfile.module.storage.driver.s3;

import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.driver.StorageBrowser;
import im.zhaojun.zfile.module.storage.driver.StorageContentWriter;
import im.zhaojun.zfile.module.storage.driver.StoragePath;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import lombok.RequiredArgsConstructor;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;

import software.amazon.awssdk.core.sync.RequestBody;

import java.io.InputStream;
import java.net.URLConnection;
import java.time.Duration;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;

@RequiredArgsConstructor
public class S3StorageDriver implements StorageBrowser, StorageContentWriter {

    /** 大文件传输使用的 SDK 调用时限。 */
    public static final Duration TRANSFER_TIMEOUT = Duration.ofDays(30);

    private final S3Client client;

    private final String bucket;

    private final String basePath;

    private final Map<String, List<String>> createOnlyHeaders;

    public String objectKey(StoragePath path) {
        return StringUtils.concatTrimStartSlashes(basePath, path.value());
    }

    private String directoryPrefix(StoragePath directory) {
        return StringUtils.concatTrimStartSlashes(basePath, directory.value(), "/");
    }

    public boolean createDirectory(StoragePath directory) {
        PutObjectResponse response = client.putObject(PutObjectRequest.builder()
                .bucket(bucket).key(directoryPrefix(directory)).build(), RequestBody.empty());
        return response != null && response.sdkHttpResponse().isSuccessful();
    }

    public boolean delete(StoragePath path) {
        DeleteObjectResponse response = client.deleteObject(DeleteObjectRequest.builder()
                .bucket(bucket).key(objectKey(path)).build());
        return response != null && response.sdkHttpResponse().isSuccessful();
    }

    public boolean copy(StoragePath source, StoragePath target) {
        CopyObjectResponse response = client.copyObject(CopyObjectRequest.builder()
                .sourceBucket(bucket).sourceKey(objectKey(source))
                .destinationBucket(bucket).destinationKey(objectKey(target)).build());
        return response != null && response.sdkHttpResponse().isSuccessful();
    }

    public static String contentType(String name) {
        String type = URLConnection.guessContentTypeFromName(name);
        return StringUtils.isBlank(type) ? "application/octet-stream" : type;
    }

    @Override
    public void write(StoragePath target, InputStream content, Long size, boolean createOnly) {
        PutObjectRequest request = PutObjectRequest.builder().bucket(bucket).key(objectKey(target))
                .contentType(contentType(target.value()))
                .overrideConfiguration(config -> {
                    config.apiCallTimeout(TRANSFER_TIMEOUT);
                    if (createOnly) {
                        config.headers(createOnlyHeaders);
                    }
                }).build();
        client.putObject(request, RequestBody.fromInputStream(content, size));
    }

    @Override
    public List<Entry> list(StoragePath directory, boolean foldersOnly) {
        String prefix = directoryPrefix(directory);
        ListObjectsV2Request request = ListObjectsV2Request.builder().bucket(bucket)
                .prefix(prefix).maxKeys(1000).delimiter("/").build();
        List<Entry> entries = new ArrayList<>();
        List<Entry> folders = new ArrayList<>();
        // 分页器只遍历一次，各页的文件排在所有目录之前。
        for (ListObjectsV2Response page : client.listObjectsV2Paginator(request)) {
            if (!foldersOnly) {
                for (S3Object object : page.contents()) {
                    if (!object.key().equals(prefix)) {
                        entries.add(new Entry(object.key().substring(prefix.length()), FileTypeEnum.FILE,
                                object.size(), object.lastModified()));
                    }
                }
            }
            for (CommonPrefix folder : page.commonPrefixes()) {
                String name = folder.prefix().substring(prefix.length(), folder.prefix().length() - 1);
                if (!name.isEmpty() && !name.equals("/")) {
                    folders.add(new Entry(name, FileTypeEnum.FOLDER, null, null));
                }
            }
        }
        entries.addAll(folders);
        return entries;
    }

    @Override
    public Entry stat(StoragePath path) {
        String key = objectKey(path);
        String name = FileUtils.getName(StringUtils.trimEndSlashes(path.value()));
        try {
            HeadObjectResponse head = client.headObject(HeadObjectRequest.builder().bucket(bucket).key(key).build());
            return new Entry(name, FileTypeEnum.FILE, head.contentLength(), head.lastModified());
        } catch (S3Exception e) {
            // 只有对象不存在时才按目录前缀探测，权限和连接错误保留原始原因。
            if (!(e instanceof NoSuchKeyException) && e.statusCode() != 404) {
                throw e;
            }
            String prefix = key.isEmpty() || key.endsWith("/") ? key : key + "/";
            ListObjectsV2Response listing = client.listObjectsV2(ListObjectsV2Request.builder()
                    .bucket(bucket).prefix(prefix).maxKeys(1).build());
            return listing.contents().isEmpty() ? null : new Entry(name, FileTypeEnum.FOLDER, null, null);
        }
    }

}