package im.zhaojun.zfile.module.storage.controller.file;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.model.enums.AuditLogSceneEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.storage.model.bo.S3MultipartTokenPayload;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.IStorageParam;
import im.zhaojun.zfile.module.storage.model.param.S3BaseParam;
import im.zhaojun.zfile.module.storage.model.request.S3MultipartCompleteRequest;
import im.zhaojun.zfile.module.storage.model.request.S3MultipartSignPartRequest;
import im.zhaojun.zfile.module.storage.model.request.S3MultipartTokenRequest;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.model.result.S3MultipartPartResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.AbstractS3BaseFileService;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
import im.zhaojun.zfile.module.storage.testutil.SignatureKeyTestSupport;
import im.zhaojun.zfile.module.storage.util.S3MultipartTokenUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.s3.model.CompletedPart;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.model.PresignedUploadPartRequest;

import java.io.InputStream;
import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link S3MultipartUploadController} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("S3MultipartUploadController 单元测试")
class S3MultipartUploadControllerTest {

    private final SignatureKeyTestSupport.Restore signatureKey =
            SignatureKeyTestSupport.use(SignatureKeyTestSupport.fixedKeyConfigService());

    private final StubStorageSourceResolver storageSourceResolver = new StubStorageSourceResolver();

    private final AuditLogService auditLogService = mock(AuditLogService.class);

    private final S3MultipartUploadController controller =
            new S3MultipartUploadController(storageSourceResolver, auditLogService);

    @AfterEach
    void tearDown() {
        signatureKey.close();
    }

    @Nested
    @DisplayName("signPart")
    class SignPartTest {

        @Test
        @DisplayName("应返回实际签名头并排除浏览器管理的 Host 和 Content-Length")
        @SuppressWarnings("unchecked")
        void signPart_validToken_shouldReturnUrlAndHeaders() throws Exception {
            StubS3Service fileService = new StubS3Service();
            fileService.presignedPart = mock(PresignedUploadPartRequest.class);
            when(fileService.presignedPart.url()).thenReturn(URI.create("https://s3.example/sign-part").toURL());
            when(fileService.presignedPart.signedHeaders()).thenReturn(Map.of(
                    "content-type", List.of("text/plain"),
                    "Host", List.of("s3.example"),
                    "Content-Length", List.of("1024"),
                    "x-amz-checksum-sha256", List.of("test-checksum")));
            storageSourceResolver.register(1, fileService);
            S3MultipartSignPartRequest request = new S3MultipartSignPartRequest();
            request.setToken(token());
            request.setPartNumber(3);
            request.setContentLength(1024L);

            AjaxJson<Map<String, Object>> result = controller.signPart(request);

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            assertEquals("https://s3.example/sign-part", result.getData().get("url"));
            assertEquals(Map.of("content-type", "text/plain", "x-amz-checksum-sha256", "test-checksum"), result.getData().get("headers"));
            assertEquals(3, fileService.lastSignPartNumber);
            assertEquals(1024L, fileService.lastSignContentLength);
            assertEquals("upload-1", fileService.lastPayload.getUploadId());
        }

    }

    @Nested
    @DisplayName("listParts")
    class ListPartsTest {

        @Test
        @DisplayName("应将 S3 CompletedPart 映射为前端分片结果")
        void listParts_validToken_shouldMapParts() {
            StubS3Service fileService = new StubS3Service();
            fileService.uploadedParts = List.of(
                    CompletedPart.builder().partNumber(1).eTag("etag-1").build(),
                    CompletedPart.builder().partNumber(2).eTag("etag-2").build());
            storageSourceResolver.register(1, fileService);
            S3MultipartTokenRequest request = new S3MultipartTokenRequest();
            request.setToken(token());

            AjaxJson<List<S3MultipartPartResult>> result = controller.listParts(request);

            assertEquals(2, result.getData().size());
            assertEquals(1, result.getData().get(0).getPartNumber());
            assertEquals("etag-1", result.getData().get(0).getEtag());
            assertEquals("upload-1", fileService.lastPayload.getUploadId());
        }

    }

    @Nested
    @DisplayName("complete")
    class CompleteTest {

        @Test
        @DisplayName("完成上传时应按 partNumber 排序后提交并返回下载地址")
        void complete_unsortedParts_shouldSortBeforeSubmit() {
            StubS3Service fileService = new StubS3Service();
            fileService.downloadUrl = "https://download.example/docs/a.txt";
            storageSourceResolver.register(1, fileService);
            S3MultipartCompleteRequest request = new S3MultipartCompleteRequest();
            request.setToken(token());
            S3MultipartCompleteRequest.CompletedPartDto second = completedPart(2, "etag-2");
            S3MultipartCompleteRequest.CompletedPartDto first = completedPart(1, "etag-1");
            request.setParts(List.of(second, first));

            AjaxJson<String> result = controller.complete(request);

            assertEquals("https://download.example/docs/a.txt", result.getData());
            assertEquals(List.of(1, 2), fileService.completedParts.stream().map(CompletedPart::partNumber).toList());
            assertEquals("docs/a.txt", fileService.lastDownloadObjectKey);
            org.mockito.ArgumentCaptor<Object> detailCaptor = org.mockito.ArgumentCaptor.forClass(Object.class);
            verify(auditLogService).success(org.mockito.ArgumentMatchers.eq(AuditLogActionEnum.FILE_UPLOAD),
                    org.mockito.ArgumentMatchers.eq("FILE"),
                    org.mockito.ArgumentMatchers.isNull(),
                    org.mockito.ArgumentMatchers.eq("docs/a.txt"),
                    org.mockito.ArgumentMatchers.eq("上传成功"),
                    detailCaptor.capture());
            @SuppressWarnings("unchecked")
            Map<String, Object> detail = (Map<String, Object>) detailCaptor.getValue();
            assertEquals(1, detail.get("storageId"));
            assertEquals("docs/a.txt", detail.get("pathAndName"));
            assertEquals(2, detail.get("partCount"));
            assertEquals(AuditLogSceneEnum.S3_MULTIPART.getValue(), detail.get("scene"));
            assertFalse(detail.toString().contains(request.getToken()));
        }

        @Test
        @DisplayName("完成上传失败时应原样抛出并记录失败审计且明细不含分片 token")
        void complete_uploadFailed_shouldAuditFailureWithoutToken() {
            StubS3Service fileService = new StubS3Service();
            fileService.completeException = new RuntimeException(
                    "complete failed: https://s3.example/upload?token=raw-token&Signature=secret");
            storageSourceResolver.register(1, fileService);
            S3MultipartCompleteRequest request = new S3MultipartCompleteRequest();
            request.setToken(token());
            request.setParts(List.of(completedPart(1, "etag-1")));

            RuntimeException exception = assertThrows(RuntimeException.class, () -> controller.complete(request));

            assertEquals(fileService.completeException, exception);
            org.mockito.ArgumentCaptor<Object> detailCaptor = org.mockito.ArgumentCaptor.forClass(Object.class);
            verify(auditLogService).fail(org.mockito.ArgumentMatchers.eq(AuditLogActionEnum.FILE_UPLOAD),
                    org.mockito.ArgumentMatchers.eq("FILE"),
                    org.mockito.ArgumentMatchers.isNull(),
                    org.mockito.ArgumentMatchers.eq("docs/a.txt"),
                    org.mockito.ArgumentMatchers.eq("上传失败"),
                    detailCaptor.capture());
            @SuppressWarnings("unchecked")
            Map<String, Object> detail = (Map<String, Object>) detailCaptor.getValue();
            assertFalse(detail.toString().contains(request.getToken()));
        }

        @Test
        @DisplayName("complete 命中 412 前置条件失败时应映射为文件已存在码")
        void complete_preconditionFailed_shouldMapToFileAlreadyExist() {
            StubS3Service fileService = new StubS3Service();
            // ifNoneMatch=* 命中已存在对象时 S3 返回 412 Precondition Failed
            fileService.completeException = S3Exception.builder()
                    .statusCode(412)
                    .message("At least one of the preconditions you specified did not hold")
                    .build();
            storageSourceResolver.register(1, fileService);
            S3MultipartCompleteRequest request = new S3MultipartCompleteRequest();
            request.setToken(token());
            request.setParts(List.of(completedPart(1, "etag-1")));

            BizException exception = assertThrows(BizException.class, () -> controller.complete(request));

            assertEquals(ErrorCode.BIZ_FILE_ALREADY_EXIST.getCode(), exception.getCode());
        }

    }

    @Nested
    @DisplayName("abort")
    class AbortTest {

        @Test
        @DisplayName("终止上传时应委托 S3 服务处理")
        void abort_validToken_shouldDelegate() {
            StubS3Service fileService = new StubS3Service();
            storageSourceResolver.register(1, fileService);
            S3MultipartTokenRequest request = new S3MultipartTokenRequest();
            request.setToken(token());

            AjaxJson<Void> result = controller.abort(request);

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            assertEquals("upload-1", fileService.abortedPayload.getUploadId());
        }

        @Test
        @DisplayName("非 S3 存储源应抛出不支持分片上传异常")
        void abort_nonS3Service_shouldThrowNotSupported() {
            storageSourceResolver.register(1, new DummyBaseFileService());
            S3MultipartTokenRequest request = new S3MultipartTokenRequest();
            request.setToken(token());

            BizException exception = assertThrows(BizException.class, () -> controller.abort(request));

            assertEquals(ErrorCode.BIZ_S3_MULTIPART_NOT_SUPPORTED.getCode(), exception.getCode());
        }

    }

    private String token() {
        return S3MultipartTokenUtils.generateToken(1, "bucket", "docs/a.txt", "upload-1", 1024L, 60, false);
    }

    private S3MultipartCompleteRequest.CompletedPartDto completedPart(Integer partNumber, String etag) {
        S3MultipartCompleteRequest.CompletedPartDto dto = new S3MultipartCompleteRequest.CompletedPartDto();
        dto.setPartNumber(partNumber);
        dto.setEtag(etag);
        return dto;
    }

    private static class StubStorageSourceResolver extends StorageSourceResolver {

        private final Map<Integer, AbstractBaseFileService<?>> serviceMap = new HashMap<>();

        @Override
        public AbstractBaseFileService<?> getByStorageId(Integer storageId) {
            return serviceMap.get(storageId);
        }

        void register(Integer storageId, AbstractBaseFileService<?> fileService) {
            serviceMap.put(storageId, fileService);
        }

    }

    private static class StubS3Service extends AbstractS3BaseFileService<S3BaseParam> {

        private PresignedUploadPartRequest presignedPart;

        private Integer lastSignPartNumber;

        private Long lastSignContentLength;

        private S3MultipartTokenPayload lastPayload;

        private List<CompletedPart> uploadedParts = List.of();

        private List<CompletedPart> completedParts;

        private String downloadUrl;

        private String lastDownloadObjectKey;

        private S3MultipartTokenPayload abortedPayload;

        private RuntimeException completeException;

        /**
         * {@inheritDoc}
         */
        @Override
        public PresignedUploadPartRequest signPart(S3MultipartTokenPayload payload, int partNumber, Long contentLength) {
            this.lastPayload = payload;
            this.lastSignPartNumber = partNumber;
            this.lastSignContentLength = contentLength;
            return presignedPart;
        }

        @Override
        public List<CompletedPart> listUploadedParts(S3MultipartTokenPayload payload) {
            this.lastPayload = payload;
            return uploadedParts;
        }

        @Override
        public void completeMultipartUpload(S3MultipartTokenPayload payload, List<CompletedPart> completedParts) {
            if (completeException != null) {
                throw completeException;
            }
            this.lastPayload = payload;
            this.completedParts = completedParts;
        }

        @Override
        public void abortMultipartUpload(S3MultipartTokenPayload payload) {
            this.abortedPayload = payload;
        }

        @Override
        public String getDownloadUrlByObjectKey(String objectKey) {
            this.lastDownloadObjectKey = objectKey;
            return downloadUrl;
        }

        @Override
        public void uploadFile(String pathAndName, InputStream inputStream, Long size) {
        }

        @Override
        public org.springframework.http.ResponseEntity<org.springframework.core.io.Resource> downloadToStream(String pathAndName) {
            return null;
        }

        @Override
        public void init() {
        }

        @Override
        public StorageSourceMetadata getStorageSourceMetadata() {
            return new StorageSourceMetadata();
        }

        @Override
        public StorageTypeEnum getStorageTypeEnum() {
            return StorageTypeEnum.S3;
        }

    }

    private static class DummyBaseFileService extends AbstractBaseFileService<IStorageParam> {

        @Override
        public void init() {
        }

        @Override
        public StorageSourceMetadata getStorageSourceMetadata() {
            return new StorageSourceMetadata();
        }

        @Override
        public List<FileItemResult> fileList(String folderPath) {
            return List.of();
        }

        @Override
        public FileItemResult getFileItem(String pathAndName) {
            return null;
        }

        @Override
        public boolean newFolder(String path, String name) {
            return false;
        }

        @Override
        public boolean deleteFile(String path, String name) {
            return false;
        }

        @Override
        public boolean deleteFolder(String path, String name) {
            return false;
        }

        @Override
        public boolean copyFile(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean copyFolder(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean moveFile(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean moveFolder(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean renameFile(String path, String name, String newName) {
            return false;
        }

        @Override
        public boolean renameFolder(String path, String name, String newName) {
            return false;
        }

        @Override
        public String getUploadUrl(String path, String name, Long size) {
            return null;
        }

        @Override
        public String getDownloadUrl(String pathAndName) {
            return null;
        }

        @Override
        public StorageTypeEnum getStorageTypeEnum() {
            return StorageTypeEnum.LOCAL;
        }

    }

}