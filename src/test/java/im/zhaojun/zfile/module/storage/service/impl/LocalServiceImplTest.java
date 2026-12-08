package im.zhaojun.zfile.module.storage.service.impl;

import im.zhaojun.zfile.module.storage.service.query.model.BrowseDirectory;
import im.zhaojun.zfile.core.exception.biz.InitializeStorageSourceBizException;
import im.zhaojun.zfile.core.exception.biz.FilePathSecurityBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.share.context.ShareAccessContext;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.service.upload.UploadConflictStrategyContext;
import im.zhaojun.zfile.module.storage.model.enums.UploadConflictStrategyEnum;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.net.rest.throttle.UnlimitedTransferRateLimiter;
import im.zhaojun.zfile.module.storage.service.ActiveContentSecurityService;
import im.zhaojun.zfile.testutil.SpringUtilTestSupport;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import im.zhaojun.zfile.core.util.container.ContainerEnvDetector;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.LocalParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import im.zhaojun.zfile.module.user.service.UserStorageRootPathResolver;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.NoSuchFileException;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("本地存储 Service")
class LocalServiceImplTest {

    @TempDir
    private Path tempDir;

    @TempDir
    private Path outsideDir;

    private Object previousBeanFactory;

    @BeforeEach
    void setUp() {
        previousBeanFactory = SpringUtilTestSupport.install(new UnlimitedTransferRateLimiter());
    }

    @AfterEach
    void tearDown() {
        ShareAccessContext.clear();
        setStaticField(ZFileAuthUtil.class, "userQueryService", null);
        SpringUtilTestSupport.restore(previousBeanFactory);
    }

    @Test
    @DisplayName("初始化缺失目录时保留文件系统根因")
    void init_missingPath_preservesCause() throws Exception {
        LocalParam param = JsonUtil.convertValue(
                Map.of("filePath", tempDir.resolve("missing").toString()), LocalParam.class);

        var exception = assertThrows(InitializeStorageSourceBizException.class,
                () -> new LocalServiceImpl().init("local", 1, param));

        assertInstanceOf(NoSuchFileException.class, exception.getCause());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("本地文件强制下载时返回禁用类型嗅探的附件响应")
    void downloadToStream_forceDownload_setsNoSniff(boolean enableRange) throws Exception {
        byte[] content = {0x50, 0x4b, 0x03, 0x04};
        Files.write(tempDir.resolve("工作簿.xlsx"), content);
        LocalParam param = new LocalParam();
        setField(param, "filePath", tempDir.toString());
        setField(param, "enableRange", enableRange);
        setFieldInHierarchy(param, "proxyLinkForceDownload", true);
        LocalServiceImpl service = new LocalServiceImpl();
        setFieldInHierarchy(service, "param", param);
        setField(service, "activeContentSecurityService", new ActiveContentSecurityService());

        var response = service.downloadToStream("/工作簿.xlsx");

        assertEquals(MediaType.APPLICATION_OCTET_STREAM, response.getHeaders().getContentType());
        assertEquals("attachment", response.getHeaders().getContentDisposition().getType());
        assertEquals("工作簿.xlsx", response.getHeaders().getContentDisposition().getFilename());
        assertEquals("nosniff", response.getHeaders().getFirst("X-Content-Type-Options"));
        try (var input = response.getBody().getInputStream()) {
            assertArrayEquals(content, input.readAllBytes());
        }
    }

    @Test
    @DisplayName("创建本地目录成功时返回成功且目录实际存在")
    void newFolder_successCreatesDirectory() {
        LocalServiceImpl service = directoryService();
        try (StorageContextFlag.Scope ignored = StorageContextFlag.ROOT_IO.enter()) {
            assertTrue(service.newFolder("/parent", "child"));
        }

        assertTrue(Files.isDirectory(tempDir.resolve("parent/child")));
    }

    @Test
    @DisplayName("创建本地目录失败时抛出异常并保留文件系统原因")
    void newFolder_failedCreationMustNotReportSuccess() throws Exception {
        Files.writeString(tempDir.resolve("blocked"), "existing file");
        LocalServiceImpl service = directoryService();

        try (StorageContextFlag.Scope ignored = StorageContextFlag.ROOT_IO.enter()) {
            BizException error = assertThrows(BizException.class, () -> service.newFolder("/blocked", "child"));
            assertTrue(error.getCause() instanceof java.io.IOException);
        }
        assertEquals("existing file", Files.readString(tempDir.resolve("blocked")));
        assertFalse(Files.exists(tempDir.resolve("blocked/child")));
    }

    private LocalServiceImpl directoryService() {
        LocalServiceImpl service = new LocalServiceImpl();
        service.param = JsonUtil.convertValue(java.util.Map.of("filePath", tempDir.toString()), LocalParam.class);
        return service;
    }

    @Test
    @DisplayName("列出本地目录时转换文件和文件夹信息")
    void fileList_shouldConvertLocalFiles() throws Exception {
        Files.writeString(tempDir.resolve("a.txt"), "hello");
        Files.createDirectory(tempDir.resolve("docs"));
        LocalServiceImpl service = createService("https://cdn.example.com");

        List<FileItemResult> result = service.fileList("/");

        assertEquals(2, result.size());
        assertTrue(result.stream().anyMatch(item -> "a.txt".equals(item.getName()) && item.getType() == FileTypeEnum.FILE));
        assertTrue(result.stream().anyMatch(item -> "docs".equals(item.getName()) && item.getType() == FileTypeEnum.FOLDER));
    }

    @Test
    @DisplayName("本地分享按分享根读取文件，列表路径相对分享根，直链指向存储源内文件")
    void fileListUsesShareRootForDiskAndDownload() throws Exception {
        Files.createDirectories(tempDir.resolve("teams/design/docs"));
        Files.writeString(tempDir.resolve("teams/design/docs/guide.txt"), "shared");
        LocalServiceImpl service = createService("https://cdn.example.com");
        ShareAccessContext.setShareAccess("design", "/teams/design", 7);

        FileItemResult file = service.fileList("/docs/").getFirst();

        assertEquals("/docs/guide.txt", file.getFullPath());
        assertEquals("https://cdn.example.com/teams/design/docs/guide.txt", file.getUrl());
    }

    @Test
    @DisplayName("分享中的写入、复制和读取定位到同一个存储源内文件")
    void writeCopyAndReadUseTheSameShareRoot() throws Exception {
        Files.createDirectories(tempDir.resolve("teams/design/archive"));
        LocalServiceImpl service = createService("https://cdn.example.com");
        ShareAccessContext.setShareAccess("design", "/teams/design", 7);
        byte[] content = "shared".getBytes(StandardCharsets.UTF_8);

        service.uploadFile("/draft.txt", new ByteArrayInputStream(content), (long) content.length);
        service.copyFile("/", "draft.txt", "/archive", "final.txt");
        FileItemResult item = service.getFileItem("/archive/final.txt");

        assertEquals("/archive/final.txt", item.getFullPath());
        assertEquals("https://cdn.example.com/teams/design/archive/final.txt", item.getUrl());
        try (var reader = service.openRangeReader("/teams/design/archive/final.txt")) {
            byte[] bytes = new byte[3];
            assertEquals(3, reader.read(1, bytes, 0, bytes.length));
            assertEquals("har", new String(bytes, StandardCharsets.UTF_8));
        }
    }

    @Test
    @DisplayName("本地浏览仅列元数据，跟随有效链接并保留断链条目")
    void listMetadataForBrowse_preservesLinks() throws Exception {
        Path target = Files.writeString(tempDir.resolve("data.txt"), "hello");
        Files.setLastModifiedTime(target, FileTime.fromMillis(1700000000000L));
        Files.createSymbolicLink(tempDir.resolve("linked"), target);
        Files.createSymbolicLink(tempDir.resolve("dangling"), tempDir.resolve("absent"));

        try (StorageContextFlag.Scope ignored = StorageContextFlag.ROOT_IO.enter()) {
            var items = directoryService().listMetadataForBrowse(new BrowseDirectory("/", "/"));
            var linked = items.stream().filter(item -> item.getName().equals("linked")).findFirst().orElseThrow();
            assertEquals(5L, linked.getSize());
            assertEquals(1700000000000L, linked.getTime().getTime());
            assertNull(linked.getUrl());
            var dangling = items.stream().filter(item -> item.getName().equals("dangling")).findFirst().orElseThrow();
            assertEquals(FileTypeEnum.FILE, dangling.getType());
            assertEquals(0L, dangling.getSize());
            assertEquals(0L, dangling.getTime().getTime());
        }
    }

    @Test
    @DisplayName("文件不存在时返回 null")
    void getFileItem_missingFile_shouldReturnNull() throws Exception {
        LocalServiceImpl service = createService(null);

        assertNull(service.getFileItem("/missing.txt"));
    }

    @Test
    @DisplayName("上传空流时创建 0 字节文件")
    void uploadFile_emptyStream_shouldCreateZeroByteFile() throws Exception {
        LocalServiceImpl service = createService(null);

        service.uploadFile("/empty.bin", InputStream.nullInputStream(), 0L);

        Path uploaded = tempDir.resolve("empty.bin");
        assertTrue(Files.exists(uploaded), "空文件应被创建");
        assertEquals(0L, Files.size(uploaded), "上传空流后文件大小应为 0");
    }

    @Test
    @DisplayName("上传覆盖已有文件时原地写入，保留原文件")
    void uploadFile_existingTarget_shouldOverwriteInPlace() throws Exception {
        LocalServiceImpl service = createService(null);
        Path source = Files.writeString(outsideDir.resolve("data"), "uploaded");
        Path target = Files.writeString(tempDir.resolve("a.txt"), "previous content");
        // 删除后新建的文件可能复用同一 inode 号，用硬链接区分：只有原地写入时硬链接才能读到新内容
        Path hardLink = Files.createLink(tempDir.resolve("a-link.txt"), target);

        try (InputStream inputStream = Files.newInputStream(source)) {
            service.uploadFile("/a.txt", inputStream, 8L);
        }

        assertEquals("uploaded", Files.readString(target));
        assertEquals("uploaded", Files.readString(hardLink));
    }

    @Test
    @DisplayName("非覆盖策略在目标已被其他写入方创建时保留其内容")
    void conditionalUploadKeepsExistingFile() throws Exception {
        Files.writeString(tempDir.resolve("a.txt"), "existing");
        LocalServiceImpl local = createService(null);
        try (var ignored = UploadConflictStrategyContext.use(UploadConflictStrategyEnum.RENAME)) {
            BizException conflict = assertThrows(BizException.class,
                    () -> local.uploadFile("/a.txt", InputStream.nullInputStream(), 0L));
            assertEquals(ErrorCode.BIZ_FILE_ALREADY_EXIST.getCode(), conflict.getCode());
        }
        assertEquals("existing", Files.readString(tempDir.resolve("a.txt")));
    }

    @Test
    @DisplayName("上传结束后输入流保持打开")
    void uploadFile_leavesInputStreamOpen() throws Exception {
        LocalServiceImpl service = createService(null);
        AtomicBoolean closed = new AtomicBoolean();
        InputStream inputStream = new ByteArrayInputStream("uploaded".getBytes(StandardCharsets.UTF_8)) {

            @Override
            public void close() {
                closed.set(true);
            }

        };

        service.uploadFile("/b.txt", inputStream, 8L);

        assertFalse(closed.get());
    }

    @Test
    @DisplayName("配置加速域名时下载地址使用域名并编码路径")
    void getDownloadUrl_domainConfigured_shouldUseDomain() throws Exception {
        LocalServiceImpl service = createService("https://cdn.example.com");

        String result = service.getDownloadUrl("/docs/中文 文件.txt");

        assertEquals("https://cdn.example.com/docs/%E4%B8%AD%E6%96%87%20%E6%96%87%E4%BB%B6.txt", result);
    }

    @Test
    @DisplayName("代理上传隐藏文件时严格编码文件名参数")
    void getUploadUrl_hiddenFileWithSpecialCharacters_shouldEncodeQuery() throws Exception {
        LocalServiceImpl service = createService(null);

        String result = service.getUploadUrl("/docs/", ".a+b&c", 1L);

        assertEquals("https://zfile.example.com/file/upload/local/docs/?filename=.a%2Bb%26c", result);
    }

    @Test
    @DisplayName("复制文件到新目录并使用新名称")
    void copyFile_renameAcrossFolders_shouldCopyAndRename() throws Exception {
        LocalServiceImpl service = createService(null);
        Files.createDirectories(tempDir.resolve("docs"));
        Files.createDirectories(tempDir.resolve("archive"));
        Files.writeString(tempDir.resolve("docs/a.txt"), "hello world");

        boolean success = service.copyFile("/docs", "a.txt", "/archive", "b.txt");

        assertTrue(success);
        assertTrue(Files.exists(tempDir.resolve("docs/a.txt")));
        assertEquals("hello world", Files.readString(tempDir.resolve("docs/a.txt")));
        assertTrue(Files.exists(tempDir.resolve("archive/b.txt")));
        assertEquals("hello world", Files.readString(tempDir.resolve("archive/b.txt")));
    }

    @Test
    @DisplayName("同目录下复制文件副本并重命名")
    void copyFile_sameFolderDuplicate_shouldCreateDuplicate() throws Exception {
        LocalServiceImpl service = createService(null);
        Files.writeString(tempDir.resolve("a.txt"), "copy content");

        boolean success = service.copyFile("/", "a.txt", "/", "a (copy).txt");

        assertTrue(success);
        assertTrue(Files.exists(tempDir.resolve("a.txt")));
        assertTrue(Files.exists(tempDir.resolve("a (copy).txt")));
        assertEquals("copy content", Files.readString(tempDir.resolve("a (copy).txt")));
    }

    @Test
    @DisplayName("复制文件夹到新目录并使用新名称且不产生同名嵌套")
    void copyFolder_renameAcrossFolders_shouldNotNestDirectory() throws Exception {
        LocalServiceImpl service = createService(null);
        Files.createDirectories(tempDir.resolve("docs/sub"));
        Files.createDirectories(tempDir.resolve("archive"));
        Files.writeString(tempDir.resolve("docs/sub/inner.txt"), "nested content");

        boolean success = service.copyFolder("/", "docs", "/archive", "new_docs");

        assertTrue(success);
        assertTrue(Files.exists(tempDir.resolve("docs/sub/inner.txt")));
        assertTrue(Files.exists(tempDir.resolve("archive/new_docs/sub/inner.txt")));
        assertEquals("nested content", Files.readString(tempDir.resolve("archive/new_docs/sub/inner.txt")));
        assertFalse(Files.exists(tempDir.resolve("archive/new_docs/docs")), "不应在目标目录下再嵌套原文件夹");
    }

    @Test
    @DisplayName("同目录下复制文件夹副本并重命名")
    void copyFolder_sameFolderDuplicate_shouldCreateDuplicateFolder() throws Exception {
        LocalServiceImpl service = createService(null);
        Files.createDirectories(tempDir.resolve("docs"));
        Files.writeString(tempDir.resolve("docs/item.txt"), "item");

        boolean success = service.copyFolder("/", "docs", "/", "docs_copy");

        assertTrue(success);
        assertTrue(Files.exists(tempDir.resolve("docs/item.txt")));
        assertTrue(Files.exists(tempDir.resolve("docs_copy/item.txt")));
        assertFalse(Files.exists(tempDir.resolve("docs_copy/docs")));
    }

    @Test
    @DisplayName("列举指向存储根外部目录的符号链接应被拒绝")
    void fileList_symlinkEscapeOutside_shouldThrow() throws Exception {
        Files.writeString(outsideDir.resolve("secret.txt"), "secret");
        Files.createSymbolicLink(tempDir.resolve("escape"), outsideDir);
        LocalServiceImpl service = createService(null);

        assertThrows(FilePathSecurityBizException.class, () -> service.fileList("/escape/"));
    }

    @Test
    @DisplayName("通过符号链接读取存储根外部文件信息应被拒绝")
    void getFileItem_symlinkEscapeOutside_shouldThrow() throws Exception {
        Files.writeString(outsideDir.resolve("secret.txt"), "secret");
        Files.createSymbolicLink(tempDir.resolve("escape"), outsideDir);
        LocalServiceImpl service = createService(null);

        assertThrows(FilePathSecurityBizException.class, () -> service.getFileItem("/escape/secret.txt"));
    }

    @Test
    @DisplayName("通过符号链接下载存储根外部文件应被拒绝")
    void downloadToStream_symlinkEscapeOutside_shouldThrow() throws Exception {
        Files.writeString(outsideDir.resolve("secret.txt"), "secret");
        Files.createSymbolicLink(tempDir.resolve("escape"), outsideDir);
        LocalServiceImpl service = createService(null);

        assertThrows(FilePathSecurityBizException.class, () -> service.downloadToStream("/escape/secret.txt"));
    }

    @Test
    @DisplayName("通过符号链接在存储根外部新建目录应被拒绝")
    void newFolder_symlinkEscapeOutside_shouldThrow() throws Exception {
        Files.createSymbolicLink(tempDir.resolve("escape"), outsideDir);
        LocalServiceImpl service = createService(null);

        assertThrows(FilePathSecurityBizException.class, () -> service.newFolder("/escape", "newdir"));
        assertFalse(Files.exists(outsideDir.resolve("newdir")));
    }

    @Test
    @DisplayName("通过符号链接上传文件到存储根外部应被拒绝")
    void uploadFile_symlinkEscapeOutside_shouldThrow() throws Exception {
        Files.createSymbolicLink(tempDir.resolve("escape"), outsideDir);
        LocalServiceImpl service = createService(null);

        assertThrows(FilePathSecurityBizException.class,
                () -> service.uploadFile("/escape/evil.txt", InputStream.nullInputStream(), 0L));
        assertFalse(Files.exists(outsideDir.resolve("evil.txt")));
    }

    @Test
    @DisplayName("通过符号链接删除存储根外部文件应被拒绝")
    void deleteFile_symlinkEscapeOutside_shouldThrow() throws Exception {
        Files.writeString(outsideDir.resolve("secret.txt"), "secret");
        Files.createSymbolicLink(tempDir.resolve("escape"), outsideDir);
        LocalServiceImpl service = createService(null);

        assertThrows(FilePathSecurityBizException.class, () -> service.deleteFile("/escape", "secret.txt"));
        assertTrue(Files.exists(outsideDir.resolve("secret.txt")));
    }

    @Test
    @DisplayName("通过符号链接把存储根外部文件复制到存储根内应被拒绝")
    void copyFile_symlinkEscapeSource_shouldThrow() throws Exception {
        Files.writeString(outsideDir.resolve("secret.txt"), "secret");
        Files.createSymbolicLink(tempDir.resolve("escape"), outsideDir);
        LocalServiceImpl service = createService(null);

        assertThrows(FilePathSecurityBizException.class,
                () -> service.copyFile("/escape", "secret.txt", "/", "stolen.txt"));
        assertFalse(Files.exists(tempDir.resolve("stolen.txt")));
    }

    @Test
    @DisplayName("通过符号链接把文件移动到存储根外部应被拒绝")
    void moveFile_symlinkEscapeTarget_shouldThrow() throws Exception {
        Files.writeString(tempDir.resolve("a.txt"), "hello");
        Files.createSymbolicLink(tempDir.resolve("escape"), outsideDir);
        LocalServiceImpl service = createService(null);

        assertThrows(FilePathSecurityBizException.class, () -> service.moveFile("/", "a.txt", "/escape", "a.txt"));
        assertTrue(Files.exists(tempDir.resolve("a.txt")));
        assertFalse(Files.exists(outsideDir.resolve("a.txt")));
    }

    @Test
    @DisplayName("指向存储根内部的符号链接应正常列举")
    void fileList_symlinkWithinRoot_shouldPass() throws Exception {
        Files.createDirectories(tempDir.resolve("docs"));
        Files.writeString(tempDir.resolve("docs/inner.txt"), "inner");
        Files.createSymbolicLink(tempDir.resolve("inner-link"), tempDir.resolve("docs"));
        LocalServiceImpl service = createService("https://cdn.example.com");

        List<FileItemResult> result = service.fileList("/inner-link/");

        assertEquals(1, result.size());
        assertEquals("inner.txt", result.get(0).getName());
    }

    private LocalServiceImpl createService(String domain) throws Exception {
        LocalParam param = new LocalParam();
        setField(param, "filePath", tempDir.toString());
        setFieldInHierarchy(param, "domain", domain);

        UserStorageSourceService userStorageSourceService = mock(UserStorageSourceService.class);
        when(userStorageSourceService.getByUserIdAndStorageId(org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt())).thenReturn(null);
        setStaticField(ZFileAuthUtil.class, "userQueryService", mock(UserQueryService.class));

        // 测试场景非容器内运行, 直接返回 false 跳过 bind 挂载检查
        ContainerEnvDetector containerEnvDetector = mock(ContainerEnvDetector.class);
        when(containerEnvDetector.isInContainer()).thenReturn(false);

        LocalServiceImpl service = new LocalServiceImpl();
        setFieldInHierarchy(service, "containerEnvDetector", containerEnvDetector);
        setFieldInHierarchy(service, "userStorageSourceService", userStorageSourceService);
        setFieldInHierarchy(service, "userStorageRootPathResolver", new UserStorageRootPathResolver());
        SystemConfigService systemConfigService = mock(SystemConfigService.class);
        when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.example.com");
        setFieldInHierarchy(service, "systemConfigService", systemConfigService);
        StorageSourceService storageSourceService = mock(StorageSourceService.class);
        when(storageSourceService.findStorageKeyById(1)).thenReturn("local");
        setFieldInHierarchy(service, "storageSourceService", storageSourceService);
        service.init("local", 1, param);
        return service;
    }

    private void setField(Object target, String fieldName, Object value) {
        try {
            Field field = target.getClass().getDeclaredField(fieldName);
            field.setAccessible(true);
            field.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private void setFieldInHierarchy(Object target, String fieldName, Object value) {
        Class<?> current = target.getClass();
        while (current != null) {
            try {
                Field field = current.getDeclaredField(fieldName);
                field.setAccessible(true);
                field.set(target, value);
                return;
            } catch (NoSuchFieldException e) {
                current = current.getSuperclass();
            } catch (IllegalAccessException e) {
                throw new AssertionError(e);
            }
        }
        throw new AssertionError("找不到字段: " + fieldName);
    }

    private void setStaticField(Class<?> clazz, String fieldName, Object value) {
        try {
            Field field = clazz.getDeclaredField(fieldName);
            field.setAccessible(true);
            field.set(null, value);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

}