package im.zhaojun.zfile.module.storage.service.base;

import tools.jackson.databind.JsonNode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.CorsBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.storage.constant.S3MultipartConstants;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.model.bo.S3MultipartTokenPayload;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.UploadConflictStrategyEnum;
import im.zhaojun.zfile.module.storage.model.param.S3Param;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.impl.S3ServiceImpl;
import im.zhaojun.zfile.module.storage.service.upload.UploadConflictStrategyContext;
import im.zhaojun.zfile.module.storage.support.S3PutBucketCorsContentMd5Interceptor;
import im.zhaojun.zfile.module.storage.util.S3MultipartTokenUtils;
import im.zhaojun.zfile.module.user.context.UserExecutionContext;
import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import im.zhaojun.zfile.module.user.service.UserStorageRootPathResolver;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.SdkHttpResponse;
import software.amazon.awssdk.http.apache.ApacheHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CORSRule;
import software.amazon.awssdk.services.s3.model.CommonPrefix;
import software.amazon.awssdk.services.s3.model.CompleteMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompletedPart;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.CopyObjectResponse;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadResponse;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectResponse;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.ListPartsRequest;
import software.amazon.awssdk.services.s3.model.ListPartsResponse;
import software.amazon.awssdk.services.s3.model.Part;
import software.amazon.awssdk.services.s3.model.PutBucketCorsRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.paginators.ListObjectsV2Iterable;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.time.Instant;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("AbstractS3BaseFileService 对象键、列表、文件操作与分片")
class AbstractS3BaseFileServiceOperationsTest {

    private static final String AES_HEX_KEY = "00112233445566778899aabbccddeeff";

    @Mock
    private S3Client s3;

    private FakeParam param;

    @Mock
    private UserStorageSourceService userStorageSourceService;

    @Spy
    private UserStorageRootPathResolver userStorageRootPathResolver = new UserStorageRootPathResolver();

    @InjectMocks
    private S3ServiceImpl service;

    private StorageContextFlag.Scope rootIoScope;

    @BeforeEach
    void setUp() {
        param = new FakeParam();
        service.param = param;
        service.s3ClientNew = s3;
        service.storageId = 7;
        rootIoScope = StorageContextFlag.ROOT_IO.enter();
    }

    @AfterEach
    void tearDown() {
        rootIoScope.close();
    }

    private static SdkHttpResponse http(int status) {
        return SdkHttpResponse.builder().statusCode(status).build();
    }

    private static PutObjectResponse putResponse(int status) {
        return (PutObjectResponse) PutObjectResponse.builder().sdkHttpResponse(http(status)).build();
    }

    private static DeleteObjectResponse deleteResponse(int status) {
        return (DeleteObjectResponse) DeleteObjectResponse.builder().sdkHttpResponse(http(status)).build();
    }

    private static CopyObjectResponse copyResponse(int status) {
        return (CopyObjectResponse) CopyObjectResponse.builder().sdkHttpResponse(http(status)).build();
    }

    private S3Presigner presigner(String endpoint, boolean pathStyle) {
        return service.buildS3Presigner(URI.create(endpoint), Region.of("main"),
                StaticCredentialsProvider.create(AwsBasicCredentials.create("ak", "sk")), pathStyle);
    }

    @Test
    @DisplayName("用户根目录查询按实际前缀读取，并返回可见根目录")
    void statUserRootUsesStoragePrefixAndVisibleName() {
        rootIoScope.close();
        service.isInitialized = true;
        param.basePath = "/data";
        UserStorageSource permission = new UserStorageSource();
        permission.setRootPath("/team");
        when(userStorageSourceService.getByUserIdAndStorageId(42, 7)).thenReturn(permission);
        when(s3.headObject(any(HeadObjectRequest.class))).thenThrow(NoSuchKeyException.builder().build());
        when(s3.listObjectsV2(any(ListObjectsV2Request.class))).thenReturn(ListObjectsV2Response.builder()
                .contents(S3Object.builder().key("data/team/guide.txt").build()).build());

        FileItemResult root = UserExecutionContext.runAs(42, () -> service.getFileItem("/"));

        ArgumentCaptor<ListObjectsV2Request> request = ArgumentCaptor.forClass(ListObjectsV2Request.class);
        verify(s3).listObjectsV2(request.capture());
        assertEquals("data/team/", request.getValue().prefix());
        assertEquals("/", root.getFullPath());
    }

    @Nested
    @DisplayName("fileList")
    class ListTest {

        private void stubPaginator() {
            when(s3.listObjectsV2Paginator(any(ListObjectsV2Request.class)))
                    .thenAnswer(invocation -> new ListObjectsV2Iterable(s3, invocation.getArgument(0)));
        }

        private ListObjectsV2Response page(String nextToken, List<S3Object> contents, List<String> prefixes) {
            return ListObjectsV2Response.builder()
                    .contents(contents)
                    .commonPrefixes(prefixes.stream().map(p -> CommonPrefix.builder().prefix(p).build()).toList())
                    .isTruncated(nextToken != null)
                    .nextContinuationToken(nextToken)
                    .build();
        }

        private S3Object object(String key, long size) {
            return S3Object.builder().key(key).size(size).lastModified(Instant.parse("2024-05-06T07:08:09Z")).build();
        }

        @Test
        @DisplayName("按基路径与目录拼出以斜杠结尾的前缀，并以斜杠为分隔符请求")
        void shouldListWithPrefixAndDelimiter() {
            param.basePath = "/data";
            stubPaginator();
            when(s3.listObjectsV2(any(ListObjectsV2Request.class))).thenReturn(page(null, List.of(), List.of()));

            service.fileList("/docs");

            ArgumentCaptor<ListObjectsV2Request> captor = ArgumentCaptor.forClass(ListObjectsV2Request.class);
            verify(s3).listObjectsV2Paginator(captor.capture());
            assertEquals("test-bucket", captor.getValue().bucket());
            assertEquals("data/docs/", captor.getValue().prefix());
            assertEquals("/", captor.getValue().delimiter());
        }

        @Test
        @DisplayName("文件取去掉前缀的名称、大小与修改时间，目录占位对象与空名称前缀被忽略")
        void shouldMapFilesAndFolders() {
            param.basePath = "/data";
            param.domain = "https://cdn.example.com";
            stubPaginator();
            when(s3.listObjectsV2(any(ListObjectsV2Request.class))).thenReturn(page(null,
                    List.of(object("data/docs/", 0), object("data/docs/a b.txt", 12)),
                    List.of("data/docs/sub/", "data/docs//")));

            List<FileItemResult> items = service.fileList("/docs");

            assertEquals(2, items.size());
            FileItemResult file = items.get(0);
            assertEquals("a b.txt", file.getName());
            assertEquals(12L, file.getSize());
            assertEquals(FileTypeEnum.FILE, file.getType());
            assertEquals("/docs", file.getPath());
            assertEquals(Date.from(Instant.parse("2024-05-06T07:08:09Z")), file.getTime());
            assertEquals("https://cdn.example.com/data/docs/a%20b.txt", file.getUrl());
            FileItemResult folder = items.get(1);
            assertEquals("sub", folder.getName());
            assertEquals(FileTypeEnum.FOLDER, folder.getType());
            assertEquals("/docs", folder.getPath());
            assertNull(folder.getUrl());
        }

        @Test
        @DisplayName("用户根目录变化后，本次列表的链接仍指向刚读取的目录，下次浏览使用新根目录")
        void listUsesSameRootForObjectPrefixAndDownloadUrls() {
            rootIoScope.close();
            service.isInitialized = true;
            param.basePath = "/data";
            param.domain = "https://cdn.example.com";
            UserStorageSource original = new UserStorageSource();
            original.setRootPath("/team-a");
            UserStorageSource updated = new UserStorageSource();
            updated.setRootPath("/team-b");
            when(userStorageSourceService.getByUserIdAndStorageId(42, 7)).thenReturn(original, updated);
            stubPaginator();
            when(s3.listObjectsV2(any(ListObjectsV2Request.class))).thenAnswer(call -> {
                ListObjectsV2Request request = call.getArgument(0);
                return page(null, List.of(object(request.prefix() + "guide.txt", 12)), List.of());
            });

            FileItemResult first = UserExecutionContext.runAs(42, () -> service.fileList("/docs")).getFirst();
            FileItemResult second = UserExecutionContext.runAs(42, () -> service.fileList("/docs")).getFirst();

            ArgumentCaptor<ListObjectsV2Request> requests = ArgumentCaptor.forClass(ListObjectsV2Request.class);
            verify(s3, times(2)).listObjectsV2Paginator(requests.capture());
            assertEquals(List.of("data/team-a/docs/", "data/team-b/docs/"),
                    requests.getAllValues().stream().map(ListObjectsV2Request::prefix).toList());
            assertEquals("https://cdn.example.com/data/team-a/docs/guide.txt", first.getUrl());
            assertEquals("https://cdn.example.com/data/team-b/docs/guide.txt", second.getUrl());
        }

        @Test
        @DisplayName("存储源根目录浏览不生成文件下载地址")
        void storageRootBrowse_shouldSkipDownloadUrl() {
            stubPaginator();
            when(s3.listObjectsV2(any(ListObjectsV2Request.class)))
                    .thenReturn(page(null, List.of(object("a.txt", 1)), List.of()));

            List<FileItemResult> items;
            try (StorageContextFlag.Scope ignored = StorageContextFlag.ROOT_BROWSE.enter()) {
                items = service.fileList("/");
            }

            assertNull(items.getFirst().getUrl());
        }

        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        @DisplayName("跨页收集子目录，仅普通列表返回对象")
        void shouldCombineAllPages(boolean foldersOnly) {
            stubPaginator();
            when(s3.listObjectsV2(any(ListObjectsV2Request.class))).thenAnswer(invocation -> {
                ListObjectsV2Request request = invocation.getArgument(0);
                if (request.continuationToken() == null) {
                    return page("t2", List.of(object("a.txt", 1)), List.of("d1/"));
                }
                return page(null, List.of(object("b.txt", 2)), List.of("d2/"));
            });
            param.domain = "https://cdn.example.com";

            List<FileItemResult> items;
            if (foldersOnly) {
                try (StorageContextFlag.Scope ignored = StorageContextFlag.FOLDERS_ONLY.enter()) {
                    items = service.fileList("/");
                }
            } else {
                items = service.fileList("/");
            }
            assertEquals(foldersOnly ? List.of("d1", "d2") : List.of("a.txt", "b.txt", "d1", "d2"),
                    items.stream().map(FileItemResult::getName).toList());
        }

        @Test
        @DisplayName("每页只请求一次")
        void shouldRequestEachPageOnce() {
            param.domain = "https://cdn.example.com";
            stubPaginator();
            when(s3.listObjectsV2(any(ListObjectsV2Request.class))).thenAnswer(invocation -> {
                ListObjectsV2Request request = invocation.getArgument(0);
                if (request.continuationToken() == null) {
                    return page("t2", List.of(object("a.txt", 1)), List.of());
                }
                return page(null, List.of(object("b.txt", 2)), List.of());
            });

            service.fileList("/");

            verify(s3, times(2)).listObjectsV2(any(ListObjectsV2Request.class));
        }

    }

    @Nested
    @DisplayName("下载地址")
    class DownloadUrlTest {

        @Test
        @DisplayName("公开空间且配置域名时直接拼接域名与编码后的对象键，不签名")
        void publicWithDomain_shouldConcatDomain() {
            param.basePath = "/data";
            param.domain = "https://cdn.example.com";
            param.isPrivate = false;

            assertEquals("https://cdn.example.com/data/dir/a%20b.txt", service.getDownloadUrl("/dir/a b.txt"));
        }

        @ParameterizedTest
        @CsvSource({",1800", "60,60"})
        @DisplayName("私有空间生成预签名链接，有效期取存储源配置，未配置时为 1800 秒")
        void privateSpace_shouldPresignWithExpiry(Integer tokenTime, int expectedSeconds) {
            param.basePath = "/data";
            param.isPrivate = true;
            param.tokenTime = tokenTime;
            service.s3Presigner = presigner("https://s3.example.test", false);

            String url = service.getDownloadUrl("/dir/a.txt");

            URI uri = URI.create(url);
            assertEquals("test-bucket.s3.example.test", uri.getHost());
            assertEquals("/data/dir/a.txt", uri.getPath());
            assertTrue(uri.getQuery().contains("X-Amz-Expires=" + expectedSeconds));
            assertTrue(uri.getQuery().contains("X-Amz-Signature="));
        }

        @Test
        @DisplayName("存在下载专用签名器时优先使用")
        void downloadPresigner_shouldTakePrecedence() {
            param.isPrivate = true;
            service.s3Presigner = presigner("https://upload.example.test", false);
            service.s3PresignerDownload = presigner("https://download.example.test", false);

            assertEquals("test-bucket.download.example.test", URI.create(service.getDownloadUrl("/a.txt")).getHost());
        }

        @Test
        @DisplayName("私有空间配置域名时把签名链接的主机换成域名，并去掉路径风格下的桶名")
        void privateWithDomain_shouldReplaceHostAndStripBucket() {
            param.isPrivate = true;
            param.domain = "https://cdn.example.com";
            service.s3Presigner = presigner("https://s3.example.test", true);

            String url = service.getDownloadUrl("/dir/a.txt");

            URI uri = URI.create(url);
            assertEquals("cdn.example.com", uri.getHost());
            assertEquals("/dir/a.txt", uri.getPath());
            assertTrue(uri.getQuery().contains("X-Amz-Signature="));
        }

        @Test
        @DisplayName("公开空间未配置域名时同样走预签名")
        void publicWithoutDomain_shouldPresign() {
            param.isPrivate = false;
            service.s3Presigner = presigner("https://s3.example.test", false);

            assertTrue(URI.create(service.getDownloadUrl("/a.txt")).getQuery().contains("X-Amz-Signature="));
        }

        @ParameterizedTest
        @CsvSource({
                "false,https://cdn.example.com,true",
                "true,https://cdn.example.com,false",
                "false,,false",
                "true,,false"
        })
        @DisplayName("仅公开空间配置域名时下载链接是永久的")
        void isDownloadUrlPermanent(boolean isPrivate, String domain, boolean expected) {
            param.isPrivate = isPrivate;
            param.domain = domain;

            assertEquals(expected, service.isDownloadUrlPermanent());
        }

        @Test
        @DisplayName("使用代理下载且需要签名时链接不是永久的")
        void signedProxyDownload_isNotPermanent() {
            param.enableProxyDownload = true;
            param.proxyPrivate = true;

            assertFalse(service.isDownloadUrlPermanent());
        }

        @ParameterizedTest
        @CsvSource({
                "/data,data/x/a.txt,https://cdn.example.com/data/x/a.txt",
                "/data,/data/x/a.txt,https://cdn.example.com/data/x/a.txt",
                "/data,other/a.txt,https://cdn.example.com/data/other/a.txt",
                "/,x/a.txt,https://cdn.example.com/x/a.txt"
        })
        @DisplayName("按对象键取下载地址时去掉键中已含的基路径")
        void getDownloadUrlByObjectKey(String basePath, String objectKey, String expected) {
            param.basePath = basePath;
            param.domain = "https://cdn.example.com";

            assertEquals(expected, service.getDownloadUrlByObjectKey(objectKey));
        }

    }

    @Nested
    @DisplayName("文件与文件夹操作")
    class FileOperationTest {

        private ArgumentCaptor<DeleteObjectRequest> captureDelete() {
            ArgumentCaptor<DeleteObjectRequest> captor = ArgumentCaptor.forClass(DeleteObjectRequest.class);
            verify(s3).deleteObject(captor.capture());
            return captor;
        }

        private ArgumentCaptor<CopyObjectRequest> captureCopy(int times) {
            ArgumentCaptor<CopyObjectRequest> captor = ArgumentCaptor.forClass(CopyObjectRequest.class);
            verify(s3, times(times)).copyObject(captor.capture());
            return captor;
        }

        @Test
        @DisplayName("新建文件夹写入以斜杠结尾的空对象，名称两端斜杠被去除")
        void newFolder_shouldPutEmptyKeyWithTrailingSlash() {
            param.basePath = "/data";
            when(s3.putObject(any(PutObjectRequest.class), any(RequestBody.class))).thenReturn(putResponse(200));

            assertTrue(service.newFolder("/dir", "/sub/"));

            ArgumentCaptor<PutObjectRequest> captor = ArgumentCaptor.forClass(PutObjectRequest.class);
            ArgumentCaptor<RequestBody> body = ArgumentCaptor.forClass(RequestBody.class);
            verify(s3).putObject(captor.capture(), body.capture());
            assertEquals("test-bucket", captor.getValue().bucket());
            assertEquals("data/dir/sub/", captor.getValue().key());
            assertEquals(0L, body.getValue().optionalContentLength().orElseThrow());
        }

        @Test
        @DisplayName("新建文件夹在服务端返回失败状态时返回 false")
        void newFolder_failedStatus_shouldReturnFalse() {
            when(s3.putObject(any(PutObjectRequest.class), any(RequestBody.class))).thenReturn(putResponse(500));

            assertFalse(service.newFolder("/", "sub"));
        }

        @ParameterizedTest
        @CsvSource({"200,true", "204,true", "403,false"})
        @DisplayName("删除文件按状态码判断成功")
        void deleteFile_shouldFollowStatus(int status, boolean expected) {
            param.basePath = "/data";
            when(s3.deleteObject(any(DeleteObjectRequest.class))).thenReturn(deleteResponse(status));

            assertEquals(expected, service.deleteFile("/dir", "a.txt"));

            assertEquals("data/dir/a.txt", captureDelete().getValue().key());
        }

        @Test
        @DisplayName("删除文件夹删除以斜杠结尾的占位对象")
        void deleteFolder_shouldDeleteMarkerKey() {
            when(s3.deleteObject(any(DeleteObjectRequest.class))).thenReturn(deleteResponse(204));

            assertTrue(service.deleteFolder("/dir", "sub"));

            assertEquals("dir/sub/", captureDelete().getValue().key());
        }

        @Test
        @DisplayName("复制文件使用同桶的源键与目标键")
        void copyFile_shouldCopyWithinBucket() {
            param.basePath = "/data";
            when(s3.copyObject(any(CopyObjectRequest.class))).thenReturn(copyResponse(200));

            assertTrue(service.copyFile("/dir", "a.txt", "/other", "b.txt"));

            CopyObjectRequest request = captureCopy(1).getValue();
            assertEquals("test-bucket", request.sourceBucket());
            assertEquals("data/dir/a.txt", request.sourceKey());
            assertEquals("test-bucket", request.destinationBucket());
            assertEquals("data/other/b.txt", request.destinationKey());
        }

        @Test
        @DisplayName("重命名先复制再删除原文件")
        void renameFile_shouldCopyThenDeleteOriginal() {
            when(s3.copyObject(any(CopyObjectRequest.class))).thenReturn(copyResponse(200));
            when(s3.deleteObject(any(DeleteObjectRequest.class))).thenReturn(deleteResponse(204));

            assertTrue(service.renameFile("/dir", "a.txt", "b.txt"));

            assertEquals("dir/b.txt", captureCopy(1).getValue().destinationKey());
            assertEquals("dir/a.txt", captureDelete().getValue().key());
        }

        @Test
        @DisplayName("重命名复制失败时返回 false 且不删除原文件")
        void renameFile_copyFails_shouldKeepOriginal() {
            when(s3.copyObject(any(CopyObjectRequest.class))).thenReturn(copyResponse(500));

            assertFalse(service.renameFile("/dir", "a.txt", "b.txt"));

            verify(s3, never()).deleteObject(any(DeleteObjectRequest.class));
        }

        @Test
        @DisplayName("重命名复制成功但删除原文件失败时抛出带原路径的异常")
        void renameFile_deleteFails_shouldThrowWithSourcePath() {
            when(s3.copyObject(any(CopyObjectRequest.class))).thenReturn(copyResponse(200));
            when(s3.deleteObject(any(DeleteObjectRequest.class))).thenReturn(deleteResponse(403));

            BizException ex = assertThrows(BizException.class, () -> service.renameFile("/dir", "a.txt", "b.txt"));

            assertEquals(ErrorCode.BIZ_ERROR.getCode(), ex.getCode());
            assertTrue(ex.getMessage().contains("/dir/a.txt"), ex.getMessage());
        }

        @Test
        @DisplayName("重命名复制成功但删除抛出异常时抛出带原路径和原因的异常")
        void renameFile_deleteThrows_shouldThrowWithCause() {
            when(s3.copyObject(any(CopyObjectRequest.class))).thenReturn(copyResponse(200));
            S3Exception failure = (S3Exception) S3Exception.builder().statusCode(500).build();
            when(s3.deleteObject(any(DeleteObjectRequest.class))).thenThrow(failure);

            BizException ex = assertThrows(BizException.class, () -> service.renameFile("/dir", "a.txt", "b.txt"));

            assertEquals(ErrorCode.BIZ_ERROR.getCode(), ex.getCode());
            assertTrue(ex.getMessage().contains("/dir/a.txt"), ex.getMessage());
            assertSame(failure, ex.getCause());
        }

        @Test
        @DisplayName("移动文件复制到目标目录后删除原文件")
        void moveFile_shouldCopyToTargetThenDeleteOriginal() {
            when(s3.copyObject(any(CopyObjectRequest.class))).thenReturn(copyResponse(200));
            when(s3.deleteObject(any(DeleteObjectRequest.class))).thenReturn(deleteResponse(204));

            assertTrue(service.moveFile("/dir", "a.txt", "/other", "c.txt"));

            CopyObjectRequest copy = captureCopy(1).getValue();
            assertEquals("dir/a.txt", copy.sourceKey());
            assertEquals("other/c.txt", copy.destinationKey());
            assertEquals("dir/a.txt", captureDelete().getValue().key());
        }

        @Test
        @DisplayName("移动文件复制失败时返回 false 且不删除原文件")
        void moveFile_copyFails_shouldKeepOriginal() {
            when(s3.copyObject(any(CopyObjectRequest.class))).thenReturn(copyResponse(500));

            assertFalse(service.moveFile("/dir", "a.txt", "/other", "c.txt"));

            verify(s3, never()).deleteObject(any(DeleteObjectRequest.class));
        }

        @Test
        @DisplayName("移动文件复制成功但删除原文件失败时抛出带原路径的异常")
        void moveFile_deleteFails_shouldThrowWithSourcePath() {
            when(s3.copyObject(any(CopyObjectRequest.class))).thenReturn(copyResponse(200));
            when(s3.deleteObject(any(DeleteObjectRequest.class))).thenReturn(deleteResponse(403));

            BizException ex = assertThrows(BizException.class,
                    () -> service.moveFile("/dir", "a.txt", "/other", "c.txt"));

            assertEquals(ErrorCode.BIZ_ERROR.getCode(), ex.getCode());
            assertTrue(ex.getMessage().contains("/dir/a.txt"), ex.getMessage());
        }

        @Test
        @DisplayName("文件夹的重命名、复制与移动不受支持")
        void folderRenameCopyMove_shouldBeUnsupported() {
            for (Runnable call : List.<Runnable>of(
                    () -> service.renameFolder("/", "a", "b"),
                    () -> service.copyFolder("/", "a", "/x", "b"),
                    () -> service.moveFolder("/", "a", "/x", "b"))) {
                BizException ex = assertThrows(BizException.class, call::run);
                assertEquals(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION.getCode(), ex.getCode());
            }
            verifyNoInteractions(s3);
        }

        @Test
        @DisplayName("上传文件携带按文件名推断的类型与 30 天调用超时，默认不带条件头")
        void uploadFile_shouldPutWithContentType() throws Exception {
            param.basePath = "/data";

            service.uploadFile("/dir/a.txt", new ByteArrayInputStream(new byte[3]), 3L);

            ArgumentCaptor<PutObjectRequest> captor = ArgumentCaptor.forClass(PutObjectRequest.class);
            verify(s3).putObject(captor.capture(), any(RequestBody.class));
            PutObjectRequest request = captor.getValue();
            assertEquals("data/dir/a.txt", request.key());
            assertEquals("text/plain", request.contentType());
            assertNull(request.ifNoneMatch());
            assertEquals(java.time.Duration.ofDays(30),
                    request.overrideConfiguration().orElseThrow().apiCallTimeout().orElseThrow());
        }

        @Test
        @DisplayName("冲突策略要求条件创建时上传带 If-None-Match")
        void uploadFile_conditionalCreate_shouldSendIfNoneMatch() throws Exception {
            try (var ignored = UploadConflictStrategyContext.use(UploadConflictStrategyEnum.FAIL_ON_EXIST)) {
                service.uploadFile("/a.bin", new ByteArrayInputStream(new byte[1]), 1L);
            }

            ArgumentCaptor<PutObjectRequest> captor = ArgumentCaptor.forClass(PutObjectRequest.class);
            verify(s3).putObject(captor.capture(), any(RequestBody.class));
            assertEquals(List.of("*"), captor.getValue().overrideConfiguration().orElseThrow().headers().get("If-None-Match"));
            assertEquals("application/octet-stream", captor.getValue().contentType());
            assertEquals(java.time.Duration.ofDays(30),
                    captor.getValue().overrideConfiguration().orElseThrow().apiCallTimeout().orElseThrow());
        }

    }

    @Nested
    @DisplayName("分片上传")
    class MultipartTest {

        private SystemConfigService systemConfigService;

        @BeforeEach
        void setUpToken() {
            systemConfigService = mock(SystemConfigService.class);
            ReflectionTestUtils.setField(S3MultipartTokenUtils.class, "systemConfigService", systemConfigService);
        }

        @AfterEach
        void tearDownToken() {
            ReflectionTestUtils.setField(S3MultipartTokenUtils.class, "systemConfigService", null);
        }

        private S3MultipartTokenPayload payload() {
            S3MultipartTokenPayload payload = new S3MultipartTokenPayload();
            payload.setStorageId(7);
            payload.setBucket("test-bucket");
            payload.setKey("data/a.bin");
            payload.setUploadId("upload-1");
            return payload;
        }

        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        @DisplayName("创建分片上传会话，令牌可还原桶、键、上传 ID 与冲突策略")
        void getUploadUrl_shouldCreateMultipartSession(boolean failIfExists) {
            param.basePath = "/data";
            when(systemConfigService.getAesHexKeyOrGenerate()).thenReturn(AES_HEX_KEY);
            when(s3.createMultipartUpload(any(CreateMultipartUploadRequest.class)))
                    .thenReturn(CreateMultipartUploadResponse.builder().uploadId("upload-1").build());

            String config;
            if (failIfExists) {
                try (var ignored = UploadConflictStrategyContext.use(UploadConflictStrategyEnum.FAIL_ON_EXIST)) {
                    config = service.getUploadUrl("/dir", "a.png", 20L);
                }
            } else {
                config = service.getUploadUrl("/dir", "a.png", 20L);
            }

            ArgumentCaptor<CreateMultipartUploadRequest> captor = ArgumentCaptor.forClass(CreateMultipartUploadRequest.class);
            verify(s3).createMultipartUpload(captor.capture());
            assertEquals("data/dir/a.png", captor.getValue().key());
            assertEquals("image/png", captor.getValue().contentType());
            JsonNode json = JsonUtil.parseObject(config, JsonNode.class);
            assertEquals("s3-multipart", json.path("mode").asText());
            assertEquals("upload-1", json.path("uploadId").asText());
            assertEquals(S3MultipartConstants.DEFAULT_PART_SIZE, json.path("partSize").asLong());
            assertEquals(failIfExists, json.path("failIfExists").asBoolean());
            assertTrue(json.path("expireAt").asLong() > System.currentTimeMillis());
            S3MultipartTokenPayload parsed = S3MultipartTokenUtils.parseAndValidate(json.path("token").asText());
            assertEquals(7, parsed.getStorageId());
            assertEquals("test-bucket", parsed.getBucket());
            assertEquals("data/dir/a.png", parsed.getKey());
            assertEquals("upload-1", parsed.getUploadId());
            assertEquals(failIfExists, parsed.getFailIfExists());
        }

        @Test
        @DisplayName("已上传分片按序号升序返回")
        void listUploadedParts_shouldSortByPartNumber() {
            when(s3.listParts(any(ListPartsRequest.class))).thenReturn(ListPartsResponse.builder().parts(
                    Part.builder().partNumber(3).eTag("c").build(),
                    Part.builder().partNumber(1).eTag("a").build(),
                    Part.builder().partNumber(2).eTag("b").build()).build());

            List<CompletedPart> parts = service.listUploadedParts(payload());

            assertEquals(List.of(1, 2, 3), parts.stream().map(CompletedPart::partNumber).toList());
            assertEquals(List.of("a", "b", "c"), parts.stream().map(CompletedPart::eTag).toList());
            ArgumentCaptor<ListPartsRequest> captor = ArgumentCaptor.forClass(ListPartsRequest.class);
            verify(s3).listParts(captor.capture());
            assertEquals("upload-1", captor.getValue().uploadId());
            assertEquals("data/a.bin", captor.getValue().key());
        }

        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        @DisplayName("完成分片上传仅在要求目标不存在时带 If-None-Match")
        void completeMultipartUpload_shouldSendConditionOnlyWhenRequired(boolean failIfExists) {
            S3MultipartTokenPayload payload = payload();
            payload.setFailIfExists(failIfExists);
            List<CompletedPart> parts = List.of(CompletedPart.builder().partNumber(1).eTag("a").build());

            service.completeMultipartUpload(payload, parts);

            ArgumentCaptor<CompleteMultipartUploadRequest> captor = ArgumentCaptor.forClass(CompleteMultipartUploadRequest.class);
            verify(s3).completeMultipartUpload(captor.capture());
            assertEquals(failIfExists ? List.of("*") : null, captor.getValue().overrideConfiguration()
                    .map(config -> config.headers().get("If-None-Match")).orElse(null));
            assertEquals(parts, captor.getValue().multipartUpload().parts());
            assertEquals("upload-1", captor.getValue().uploadId());
        }

        @Test
        @DisplayName("未带冲突策略的旧令牌完成上传时不带条件头")
        void completeMultipartUpload_nullFailIfExists_shouldNotSendCondition() {
            service.completeMultipartUpload(payload(), List.of());

            ArgumentCaptor<CompleteMultipartUploadRequest> captor = ArgumentCaptor.forClass(CompleteMultipartUploadRequest.class);
            verify(s3).completeMultipartUpload(captor.capture());
            assertNull(captor.getValue().ifNoneMatch());
        }

    }

    @Nested
    @DisplayName("跨域配置与分片前置条件")
    class CorsTest {

        private ArgumentCaptor<PutBucketCorsRequest> captureCors() {
            ArgumentCaptor<PutBucketCorsRequest> captor = ArgumentCaptor.forClass(PutBucketCorsRequest.class);
            verify(s3).putBucketCors(captor.capture());
            return captor;
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"[]"})
        @DisplayName("没有跨域规则时分片上传降级且不写入桶")
        void noRules_shouldDisableMultipart(String json) {
            param.corsConfigList = json;

            service.setUploadCors();

            assertFalse(service.multipartUploadReady);
            verifyNoInteractions(s3);
        }

        @Test
        @DisplayName("规则允许 PUT 与来源时自动补暴露 ETag 并允许 If-None-Match，分片可用")
        void putRule_shouldEnhanceAndEnableMultipart() {
            param.corsConfigList = "[{\"id\":\"r\",\"allowedMethods\":[\"PUT\",\"GET\"],"
                    + "\"allowedOrigins\":[\"*\"],\"allowedHeaders\":[\"Content-Type\"],\"maxAgeSeconds\":600}]";
            service.multipartUploadReady = false;

            service.setUploadCors();

            assertTrue(service.multipartUploadReady);
            CORSRule rule = captureCors().getValue().corsConfiguration().corsRules().getFirst();
            assertEquals("test-bucket", captureCors().getValue().bucket());
            assertEquals(List.of("ETag"), rule.exposeHeaders());
            assertTrue(rule.allowedHeaders().contains("If-None-Match"));
            assertTrue(rule.allowedHeaders().contains("Content-Type"));
            assertEquals(List.of("GET", "PUT"), rule.allowedMethods());
        }

        @ParameterizedTest
        @ValueSource(strings = {"\"*\"", "\"if-none-match\""})
        @DisplayName("已允许任意请求头或 If-None-Match 时不重复追加")
        void headerAlreadyAllowed_shouldNotAppend(String allowedHeader) {
            param.corsConfigList = "[{\"allowedMethods\":[\"PUT\"],\"allowedOrigins\":[\"*\"],"
                    + "\"allowedHeaders\":[" + allowedHeader + "],\"exposedHeaders\":[\"etag\"]}]";

            service.setUploadCors();

            CORSRule rule = captureCors().getValue().corsConfiguration().corsRules().getFirst();
            assertEquals(1, rule.allowedHeaders().size());
            assertEquals(List.of("etag"), rule.exposeHeaders());
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "[{\"allowedMethods\":[\"GET\"],\"allowedOrigins\":[\"*\"]}]",
                "[{\"allowedMethods\":[\"PUT\"],\"allowedOrigins\":[]}]",
                "[{\"allowedOrigins\":[\"*\"]}]"
        })
        @DisplayName("规则缺少 PUT 方法或来源时仍写入桶，但分片上传不可用")
        void insufficientRule_shouldWriteButDisableMultipart(String json) {
            param.corsConfigList = json;

            service.setUploadCors();

            assertFalse(service.multipartUploadReady);
            captureCors();
        }

        @Test
        @DisplayName("任一规则满足条件即可启用分片上传")
        void anyQualifiedRule_shouldEnableMultipart() {
            param.corsConfigList = "[{\"id\":\"a\",\"allowedMethods\":[\"GET\"],\"allowedOrigins\":[\"*\"]},"
                    + "{\"id\":\"b\",\"allowedMethods\":[\"put\"],\"allowedOrigins\":[\"https://x.example.com\"]}]";
            service.multipartUploadReady = false;

            service.setUploadCors();

            assertTrue(service.multipartUploadReady);
        }

        @Test
        @DisplayName("写入跨域失败时抛出跨域异常，带原始错误信息与原因")
        void putFails_shouldThrowCorsException() {
            param.corsConfigList = "[{\"allowedMethods\":[\"PUT\"],\"allowedOrigins\":[\"*\"]}]";
            S3Exception failure = (S3Exception) S3Exception.builder().message("AccessDenied").statusCode(403).build();
            when(s3.putBucketCors(any(PutBucketCorsRequest.class))).thenThrow(failure);

            CorsBizException ex = assertThrows(CorsBizException.class, () -> service.setUploadCors());

            assertTrue(ex.getMessage().contains("AccessDenied"));
            assertSame(failure, ex.getCause());
        }

        @Test
        @DisplayName("跨域配置不是合法 JSON 时抛出跨域异常")
        void invalidJson_shouldThrowCorsException() {
            param.corsConfigList = "not-json";

            assertThrows(CorsBizException.class, () -> service.setUploadCors());
        }

    }

    @Nested
    @DisplayName("连接参数与元数据")
    class ConfigTest {

        @ParameterizedTest
        @CsvSource({
                "s3.example.com,https,https://s3.example.com",
                "s3.example.com,http,http://s3.example.com",
                "https://s3.example.com,http,https://s3.example.com",
                "s3.example.com,,s3.example.com"
        })
        @DisplayName("接入点缺少协议时用配置的协议补全")
        void resolveEndpointWithScheme(String endPoint, String scheme, String expected) {
            param.endPoint = endPoint;
            param.endPointScheme = scheme;

            assertEquals(expected, service.resolveEndpointWithScheme());
        }

        @Test
        @DisplayName("S3 客户端补充 PutBucketCors 的 Content-MD5 拦截器")
        void s3ClientBuilder_shouldAddContentMd5Interceptor() {
            try (S3Client client = AbstractS3BaseFileService.s3ClientBuilder(ApacheHttpClient.builder())
                    .region(Region.of("main"))
                    .build()) {
                assertTrue(client.serviceClientConfiguration().overrideConfiguration().executionInterceptors().stream()
                        .anyMatch(S3PutBucketCorsContentMd5Interceptor.class::isInstance));
            }
        }

        @Test
        @DisplayName("凭证使用存储源配置的密钥")
        void credentials_shouldUseConfiguredKeys() {
            param.accessKey = "my-ak";
            param.secretKey = "my-sk";

            var credentials = service.createCredentialsProvider().resolveCredentials();

            assertEquals("my-ak", credentials.accessKeyId());
            assertEquals("my-sk", credentials.secretAccessKey());
        }

        @ParameterizedTest
        @CsvSource({
                "true,true,PROXY,true",
                "true,false,PROXY,true",
                "false,true,S3,true",
                "false,false,S3,false"
        })
        @DisplayName("上传方式与断点续传能力随代理上传和分片前置条件变化，文件夹操作均不支持")
        void storageSourceMetadata(boolean proxyUpload, boolean multipartReady, StorageSourceMetadata.UploadType type,
                                   boolean resumable) {
            param.enableProxyUpload = proxyUpload;
            service.multipartUploadReady = multipartReady;

            StorageSourceMetadata metadata = service.getStorageSourceMetadata();

            assertEquals(type, metadata.getUploadType());
            assertEquals(resumable, metadata.isResumableUpload());
            assertFalse(metadata.isSupportRenameFolder());
            assertFalse(metadata.isSupportMoveFolder());
            assertFalse(metadata.isSupportCopyFolder());
            assertFalse(metadata.isSupportDeleteNotEmptyFolder());
            assertFalse(metadata.isNeedCreateFolderBeforeUpload());
        }

        @Test
        @DisplayName("销毁时关闭客户端与全部签名器")
        void destroy_shouldCloseAllClients() {
            S3Presigner upload = mock(S3Presigner.class);
            S3Presigner download = mock(S3Presigner.class);
            service.s3Presigner = upload;
            service.s3PresignerDownload = download;

            service.destroy();

            verify(s3).close();
            verify(upload).close();
            verify(download).close();
        }

        @Test
        @DisplayName("未创建签名器时销毁只关闭客户端")
        void destroy_withoutPresigners_shouldCloseClientOnly() {
            service.destroy();

            verify(s3).close();
            assertNotNull(service.s3ClientNew);
        }

    }

    static class FakeParam extends S3Param {

        String basePath = "";

        String domain;

        boolean isPrivate;

        Integer tokenTime;

        String corsConfigList;

        String endPoint;

        String endPointScheme;

        String accessKey;

        String secretKey;

        boolean enableProxyUpload;

        boolean enableProxyDownload;

        boolean proxyPrivate;

        @Override
        public String getBucketName() {
            return "test-bucket";
        }

        @Override
        public String getBasePath() {
            return basePath;
        }

        @Override
        public String getDomain() {
            return domain;
        }

        @Override
        public boolean isPrivate() {
            return isPrivate;
        }

        @Override
        public Integer getTokenTime() {
            return tokenTime;
        }

        @Override
        public String getCorsConfigList() {
            return corsConfigList;
        }

        @Override
        public String getEndPoint() {
            return endPoint;
        }

        @Override
        public String getEndPointScheme() {
            return endPointScheme;
        }

        @Override
        public String getAccessKey() {
            return accessKey;
        }

        @Override
        public String getSecretKey() {
            return secretKey;
        }

        @Override
        public boolean isEnableProxyUpload() {
            return enableProxyUpload;
        }

        @Override
        public boolean isEnableProxyDownload() {
            return enableProxyDownload;
        }

        @Override
        public boolean isProxyPrivate() {
            return proxyPrivate;
        }

    }

}