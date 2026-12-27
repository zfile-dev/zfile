package im.zhaojun.zfile.module.storage.driver.s3;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.FileUtils;
import lombok.RequiredArgsConstructor;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import software.amazon.awssdk.utils.http.SdkHttpUtils;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

@RequiredArgsConstructor
public class BitifulMove {

    private record FileEntry(String key, String eTag) {

    }

    private final S3Client client;

    private final String bucket;

    public static boolean matches(String endpoint) {
        return endpoint != null && "s3.bitiful.net".equalsIgnoreCase(URI.create(endpoint).getHost());
    }

    // sourceKey 会把扩展参数也编码进文件名，必须先单独编码对象键。
    @SuppressWarnings("deprecation")
    public void moveFile(String source, String target, String eTag, boolean createOnly) {
        if (source.equals(target)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "源文件和目标文件不能相同");
        }
        CopyObjectRequest.Builder request = CopyObjectRequest.builder()
                .destinationBucket(bucket).destinationKey(target).copySourceIfMatch(eTag);
        if (createOnly) {
            request.ifNoneMatch("*");
        }
        if (!source.contains("?")) {
            String copySource = "/" + bucket + "/" + SdkHttpUtils.urlEncodeIgnoreSlashes(source) + "?move=true";
            try {
                check(client.copyObject(request.copySource(copySource).build()));
                return;
            } catch (S3Exception e) {
                // 开启过多版本的桶会明确拒绝 Move。超时等结果不明的错误不能重试为复制加删除。
                if (e.statusCode() != 501) {
                    throw e;
                }
            }
        }
        check(client.copyObject(request.copySource(null).sourceBucket(bucket).sourceKey(source).build()));
        try {
            check(client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(source).ifMatch(eTag).build()));
        } catch (RuntimeException e) {
            throw new BizException(ErrorCode.BIZ_ERROR, "文件已复制到目标，但删除源文件失败，请检查两处文件", e);
        }
    }

    private static void check(S3Response response) {
        if (!response.sdkHttpResponse().isSuccessful()) {
            throw new BizException(ErrorCode.BIZ_ERROR, "缤纷云请求失败，HTTP " + response.sdkHttpResponse().statusCode());
        }
    }

    private boolean hasObjects(String prefix) {
        return !client.listObjectsV2(ListObjectsV2Request.builder().bucket(bucket).prefix(prefix)
                .maxKeys(1).build()).contents().isEmpty();
    }

    public void moveFolder(String source, String target) {
        if (source.isEmpty() || target.isEmpty() || target.startsWith(source) || source.startsWith(target)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "源目录和目标目录不能相同或互相包含");
        }
        if (hasObjects(target)) {
            throw new BizException(ErrorCode.BIZ_FILE_ALREADY_EXIST);
        }

        // 先完成所有分页，边列举边移动会改变后续页。目录对象只代表显式创建的目录。
        List<String> directories = new ArrayList<>();
        List<FileEntry> files = new ArrayList<>();
        ListObjectsV2Request request = ListObjectsV2Request.builder().bucket(bucket).prefix(source).build();
        for (S3Object object : client.listObjectsV2Paginator(request).contents()) {
            String key = object.key();
            if (!key.startsWith(source)) {
                throw new BizException(ErrorCode.BIZ_FILE_PATH_ILLEGAL);
            }
            FileUtils.checkPathSecurity(key);
            if (key.endsWith("/")) {
                directories.add(key);
            } else {
                files.add(new FileEntry(key, object.eTag()));
            }
        }
        if (directories.isEmpty() && files.isEmpty()) {
            throw new BizException(ErrorCode.BIZ_FOLDER_NOT_EXIST);
        }

        int moved = 0;
        int created = 0;
        String step = "";
        try {
            for (String directory : directories) {
                String relative = directory.substring(source.length());
                step = "创建目标目录 " + display(relative);
                check(client.putObject(PutObjectRequest.builder().bucket(bucket).key(target + relative)
                        .ifNoneMatch("*").build(), RequestBody.empty()));
                created++;
            }
            for (FileEntry file : files) {
                String relative = file.key().substring(source.length());
                step = "移动文件 " + relative;
                moveFile(file.key(), target + relative, file.eTag(), true);
                moved++;
            }
            for (String directory : directories.reversed()) {
                step = "删除源目录标记 " + display(directory.substring(source.length()));
                check(client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(directory).build()));
            }
            step = "检查源目录";
            if (hasObjects(source)) {
                throw new BizException(ErrorCode.BIZ_CONFLICT, "源目录仍有对象");
            }
        } catch (RuntimeException e) {
            String message = "文件夹操作未完成，已移动 " + moved + "/" + files.size() + " 个文件，已创建 "
                    + created + " 个目录，失败步骤：" + step + "。请检查源目录和目标目录";
            if (e instanceof BizException cause) {
                throw new BizException(cause, message + "。" + cause.getMessage());
            }
            if (e instanceof S3Exception cause) {
                message += "（HTTP " + cause.statusCode() + "）";
                if (cause.statusCode() == 409 || cause.statusCode() == 412) {
                    throw new BizException(ErrorCode.BIZ_CONFLICT, message, cause);
                }
            }
            throw new BizException(ErrorCode.BIZ_ERROR, message, e);
        }
    }

    private static String display(String relative) {
        return relative.isEmpty() ? "./" : relative;
    }

}