package im.zhaojun.zfile.module.storage.service.impl;

import com.hierynomus.msdtyp.AccessMask;
import com.hierynomus.msdtyp.FileTime;
import com.hierynomus.mserref.NtStatus;
import com.hierynomus.msfscc.FileAttributes;
import com.hierynomus.msfscc.fileinformation.FileAllInformation;
import com.hierynomus.msfscc.fileinformation.FileBasicInformation;
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation;
import com.hierynomus.msfscc.fileinformation.FileStandardInformation;
import com.hierynomus.mssmb2.SMB2CreateDisposition;
import com.hierynomus.mssmb2.SMB2MessageCommandCode;
import com.hierynomus.mssmb2.SMBApiException;
import com.hierynomus.smbj.common.SMBRuntimeException;
import com.hierynomus.smbj.share.Directory;
import com.hierynomus.smbj.share.DiskShare;
import com.hierynomus.smbj.share.File;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.module.share.context.ShareAccessContext;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.SmbParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService.RangeReader;
import im.zhaojun.zfile.module.storage.support.smb.SmbShareConnection;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("SMB 存储服务")
class SmbServiceImplTest {

    private static final long DIRECTORY = FileAttributes.FILE_ATTRIBUTE_DIRECTORY.getValue();

    private static final long NORMAL = FileAttributes.FILE_ATTRIBUTE_NORMAL.getValue();

    @Mock
    private SmbShareConnection connection;

    @Mock
    private DiskShare share;

    private SmbParam param;

    private SmbServiceImpl service;

    private AtomicInteger connectionsCreated;

    @BeforeEach
    void setUp() {
        param = validParam();
        connectionsCreated = new AtomicInteger();
        service = new SmbServiceImpl(p -> {
            connectionsCreated.incrementAndGet();
            return connection;
        });
        ShareAccessContext.setShareAccess("share-key", "/users/alice", 1);
    }

    @AfterEach
    void tearDown() {
        ShareAccessContext.clear();
    }

    private static SmbParam validParam() {
        SmbParam param = new SmbParam();
        ReflectionTestUtils.setField(param, "host", "nas.local");
        ReflectionTestUtils.setField(param, "port", 445);
        ReflectionTestUtils.setField(param, "shareName", "public");
        ReflectionTestUtils.setField(param, "authType", SmbParam.AUTH_TYPE_PASSWORD);
        ReflectionTestUtils.setField(param, "username", "alice");
        ReflectionTestUtils.setField(param, "basePath", "/base");
        return param;
    }

    private void initService() {
        service.init("smb", 1, param);
    }

    private void firstRequestRunsOnShare() throws IOException {
        when(connection.firstRequest(any())).thenAnswer(invocation ->
                invocation.<SmbShareConnection.SmbRequest<?>>getArgument(0).execute(share));
    }

    private static SMBApiException apiException(NtStatus status) {
        return new SMBApiException(status.getValue(), SMB2MessageCommandCode.SMB2_CREATE, null);
    }

    private static FileIdBothDirectoryInformation entry(String name, long attributes) {
        FileIdBothDirectoryInformation entry = mock(FileIdBothDirectoryInformation.class);
        when(entry.getFileName()).thenReturn(name);
        if (!".".equals(name) && !"..".equals(name)) {
            when(entry.getFileAttributes()).thenReturn(attributes);
        }
        return entry;
    }

    private static FileIdBothDirectoryInformation listedEntry(String name, long attributes, long size, long lastWriteMillis) {
        FileIdBothDirectoryInformation entry = entry(name, attributes);
        when(entry.getEndOfFile()).thenReturn(size);
        when(entry.getLastWriteTime()).thenReturn(FileTime.ofEpochMillis(lastWriteMillis));
        return entry;
    }

    private static FileAllInformation information(boolean directory) {
        FileAllInformation information = mock(FileAllInformation.class);
        FileStandardInformation standard = mock(FileStandardInformation.class);
        when(information.getStandardInformation()).thenReturn(standard);
        when(standard.isDirectory()).thenReturn(directory);
        return information;
    }

    @Nested
    @DisplayName("参数校验")
    class ParamValidation {

        static Stream<Arguments> invalidParams() {
            return Stream.of(
                    Arguments.of("未知认证方式", (Consumer<SmbParam>) p -> ReflectionTestUtils.setField(p, "authType", "kerberos")),
                    Arguments.of("账号密码方式缺少用户名", (Consumer<SmbParam>) p -> ReflectionTestUtils.setField(p, "username", " ")),
                    Arguments.of("匿名认证要求签名", (Consumer<SmbParam>) p -> {
                        ReflectionTestUtils.setField(p, "authType", SmbParam.AUTH_TYPE_ANONYMOUS);
                        ReflectionTestUtils.setField(p, "requireSigning", true);
                    }),
                    Arguments.of("匿名认证要求加密", (Consumer<SmbParam>) p -> {
                        ReflectionTestUtils.setField(p, "authType", SmbParam.AUTH_TYPE_ANONYMOUS);
                        ReflectionTestUtils.setField(p, "requireEncryption", true);
                    }),
                    Arguments.of("共享名含正斜杠", (Consumer<SmbParam>) p -> ReflectionTestUtils.setField(p, "shareName", "public/sub")),
                    Arguments.of("共享名含反斜杠", (Consumer<SmbParam>) p -> ReflectionTestUtils.setField(p, "shareName", "public\\sub")));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("invalidParams")
        @DisplayName("参数组合无效时拒绝初始化且不创建连接")
        void init_invalidParam_throwsParamInvalid(String ignored, Consumer<SmbParam> mutation) {
            mutation.accept(param);

            BizException e = assertThrows(BizException.class, SmbServiceImplTest.this::initService);

            assertEquals(ErrorCode.BIZ_SMB_PARAM_INVALID.getCode(), e.getCode());
            assertEquals(0, connectionsCreated.get());
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {SmbParam.AUTH_TYPE_GUEST, SmbParam.AUTH_TYPE_ANONYMOUS})
        @DisplayName("访客和匿名认证不要求用户名")
        void init_guestOrAnonymousWithoutUsername_createsConnection(String authType) {
            ReflectionTestUtils.setField(param, "authType", authType);
            ReflectionTestUtils.setField(param, "username", null);

            initService();

            assertEquals(1, connectionsCreated.get());
        }

    }

    @Nested
    @DisplayName("路径转换")
    class Paths {

        @BeforeEach
        void setUp() {
            initService();
        }

        @ParameterizedTest(name = "基路径 {0}，用户根目录 {1}，{2} → {3}")
        @CsvSource({
                "/, /, /a.txt, a.txt",
                "/base/, /users/alice, /docs/a.txt, base\\users\\alice\\docs\\a.txt",
                "/base, /, /, base"
        })
        @DisplayName("相对路径拼接基路径和用户根目录，转为不以分隔符开头的共享内路径")
        void getFileItem_concatsBaseAndUserRoot(String basePath, String userRoot, String path, String expectedSmbPath) throws IOException {
            ReflectionTestUtils.setField(param, "basePath", basePath);
            ShareAccessContext.setShareAccess("share-key", userRoot, 1);
            firstRequestRunsOnShare();
            when(share.getFileInformation(expectedSmbPath)).thenThrow(apiException(NtStatus.STATUS_OBJECT_NAME_NOT_FOUND));

            assertNull(service.getFileItem(path));
        }

        static Stream<Arguments> downloadEntries() {
            return Stream.of(
                    Arguments.of("downloadToStream", (DownloadEntry) (s, p) -> s.downloadToStream(p)),
                    Arguments.of("consumeDownloadStream", (DownloadEntry) (s, p) -> s.consumeDownloadStream(p, in -> {
                    })),
                    Arguments.of("openRangeReader", (DownloadEntry) SmbServiceImpl::openRangeReader));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("downloadEntries")
        @DisplayName("下载入口的入参已含用户根目录，只拼接基路径；文件不存在时返回 404")
        void downloadEntries_onlyPrependBasePath(String ignored, DownloadEntry entry) throws IOException {
            firstRequestRunsOnShare();
            when(share.openFile(eq("base\\users\\alice\\a.txt"), any(), any(), any(), any(), any()))
                    .thenThrow(apiException(NtStatus.STATUS_OBJECT_NAME_NOT_FOUND));

            NotFoundAccessException e = assertThrows(NotFoundAccessException.class, () -> entry.run(service, "/users/alice/a.txt"));

            assertEquals(ErrorCode.BIZ_FILE_NOT_EXIST.getCode(), e.getCode());
        }

        @ParameterizedTest(name = "{0} 复制到 {1}")
        @CsvSource({"docs, /, docs", "docs, /docs, sub", "docs, /DOCS/sub, deep"})
        @DisplayName("文件夹不能复制到其自身或子目录，按大小写不敏感比较")
        void copyFolder_intoItself_rejectsWithoutRequest(String name, String targetPath, String targetName) {
            BizException e = assertThrows(BizException.class, () -> service.copyFolder("/", name, targetPath, targetName));

            assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), e.getCode());
            verifyNoInteractions(connection);
        }

    }

    @FunctionalInterface
    interface DownloadEntry {

        void run(SmbServiceImpl service, String pathAndName) throws Exception;

    }

    @Nested
    @DisplayName("列表与元数据")
    class Listing {

        @BeforeEach
        void setUp() throws IOException {
            initService();
            firstRequestRunsOnShare();
        }

        @Test
        @DisplayName("共享根目录被拒绝访问时错误信息指明共享根目录")
        void fileList_shareRootAccessDenied_namesShareRoot() {
            ReflectionTestUtils.setField(param, "basePath", "/");
            ShareAccessContext.setShareAccess("share-key", "/", 1);
            when(share.list("")).thenThrow(apiException(NtStatus.STATUS_ACCESS_DENIED));

            BizException e;
            try (StorageContextFlag.Scope ignored = StorageContextFlag.ROOT_BROWSE.enter()) {
                e = assertThrows(BizException.class, () -> service.fileList("/"));
            }

            assertEquals(ErrorCode.BIZ_SMB_ACCESS_DENIED.getCode(), e.getCode());
            assertTrue(e.getMessage().endsWith(": 共享根目录"), e.getMessage());
        }

        @Test
        @DisplayName("列目录跳过 . 和 ..，按属性区分文件夹与文件")
        void fileList_mapsEntries() {
            List<FileIdBothDirectoryInformation> entries = List.of(
                    entry(".", DIRECTORY),
                    entry("..", DIRECTORY),
                    listedEntry("sub", DIRECTORY, 0, 100_000L),
                    listedEntry("a b.txt", NORMAL | FileAttributes.FILE_ATTRIBUTE_ARCHIVE.getValue(), 123, 1_700_000_000_000L));
            when(share.list("base\\users\\alice\\docs")).thenReturn(entries);

            List<FileItemResult> result;
            try (StorageContextFlag.Scope ignored = StorageContextFlag.ROOT_BROWSE.enter()) {
                result = service.fileList("/docs");
            }

            assertEquals(2, result.size());
            FileItemResult folder = result.get(0);
            assertEquals("sub", folder.getName());
            assertEquals(FileTypeEnum.FOLDER, folder.getType());
            assertNull(folder.getSize());
            assertEquals("/docs", folder.getPath());
            FileItemResult file = result.get(1);
            assertEquals("a b.txt", file.getName());
            assertEquals(FileTypeEnum.FILE, file.getType());
            assertEquals(123L, file.getSize());
            assertEquals(1_700_000_000_000L, file.getTime().getTime());
        }

        @Test
        @DisplayName("目录不存在时报文件夹不存在")
        void fileList_missingFolder_throwsFolderNotExist() {
            SMBApiException cause = apiException(NtStatus.STATUS_OBJECT_PATH_NOT_FOUND);
            when(share.list("base\\users\\alice\\missing")).thenThrow(cause);

            BizException e = assertThrows(BizException.class, () -> service.fileList("/missing"));

            assertEquals(ErrorCode.BIZ_FOLDER_NOT_EXIST.getCode(), e.getCode());
            assertSame(cause, e.getCause());
        }

        @Test
        @DisplayName("读取文件信息时被拒绝访问映射为 403 并保留原因")
        void getFileItem_accessDenied_throwsAccessDenied() {
            SMBApiException cause = apiException(NtStatus.STATUS_ACCESS_DENIED);
            when(share.getFileInformation("base\\users\\alice\\a.txt")).thenThrow(cause);

            BizException e = assertThrows(BizException.class, () -> service.getFileItem("/a.txt"));

            assertEquals(ErrorCode.BIZ_SMB_ACCESS_DENIED.getCode(), e.getCode());
            assertEquals(403, e.getHttpStatus());
            assertSame(cause, e.getCause());
        }

        @Test
        @DisplayName("文件信息映射名称、所在目录、大小和修改时间")
        void getFileItem_mapsInformation() {
            FileAllInformation information = information(false);
            FileBasicInformation basic = mock(FileBasicInformation.class);
            when(information.getBasicInformation()).thenReturn(basic);
            when(basic.getLastWriteTime()).thenReturn(FileTime.ofEpochMillis(1_700_000_000_000L));
            when(information.getStandardInformation().getEndOfFile()).thenReturn(42L);
            when(share.getFileInformation("base\\users\\alice\\docs\\a.txt")).thenReturn(information);

            FileItemResult item;
            try (StorageContextFlag.Scope ignored = StorageContextFlag.ROOT_BROWSE.enter()) {
                item = service.getFileItem("/docs/a.txt");
            }

            assertEquals("a.txt", item.getName());
            assertEquals("/docs", item.getPath());
            assertEquals(42L, item.getSize());
            assertEquals(FileTypeEnum.FILE, item.getType());
            assertEquals(1_700_000_000_000L, item.getTime().getTime());
        }

    }

    @Nested
    @DisplayName("写操作")
    class Writes {

        @Mock
        private File file;

        @Mock
        private Directory directory;

        @BeforeEach
        void setUp() throws IOException {
            initService();
            firstRequestRunsOnShare();
        }

        @Test
        @DisplayName("新建文件夹以 FILE_CREATE 打开目录后关闭")
        void newFolder_createsDirectory() {
            when(share.openDirectory(eq("base\\users\\alice\\docs\\new"), any(), any(), any(), eq(SMB2CreateDisposition.FILE_CREATE), any()))
                    .thenReturn(directory);

            assertTrue(service.newFolder("/docs", "new"));

            verify(directory).close();
        }

        @Test
        @DisplayName("新建的文件夹已存在时报目标已存在")
        void newFolder_collision_throwsAlreadyExist() {
            when(share.openDirectory(eq("base\\users\\alice\\new"), any(), any(), any(), eq(SMB2CreateDisposition.FILE_CREATE), any()))
                    .thenThrow(apiException(NtStatus.STATUS_OBJECT_NAME_COLLISION));

            BizException e = assertThrows(BizException.class, () -> service.newFolder("/", "new"));

            assertEquals(ErrorCode.BIZ_FILE_ALREADY_EXIST.getCode(), e.getCode());
        }

        @Test
        @DisplayName("删除文件以 DELETE 权限打开，标记关闭时删除后关闭")
        void deleteFile_marksDeleteOnClose() {
            when(share.openFile(eq("base\\users\\alice\\a.txt"), eq(EnumSet.of(AccessMask.DELETE, AccessMask.FILE_READ_ATTRIBUTES)),
                    any(), any(), eq(SMB2CreateDisposition.FILE_OPEN), any())).thenReturn(file);

            assertTrue(service.deleteFile("/", "a.txt"));

            InOrder order = inOrder(file);
            order.verify(file).deleteOnClose();
            order.verify(file).close();
        }

        @Test
        @DisplayName("重命名文件以 openFile 打开并不覆盖已存在的目标")
        void renameFile_opensFileAndRenames() {
            when(share.openFile(eq("base\\users\\alice\\docs\\a.txt"), any(), any(), any(), eq(SMB2CreateDisposition.FILE_OPEN), any()))
                    .thenReturn(file);

            assertTrue(service.renameFile("/docs", "a.txt", "b.txt"));

            verify(file).rename("base\\users\\alice\\docs\\b.txt", false);
            verify(file).close();
        }

        @Test
        @DisplayName("移动文件夹以 openDirectory 打开，openFile 不能打开目录")
        void moveFolder_opensDirectoryAndRenames() {
            when(share.openDirectory(eq("base\\users\\alice\\docs"), eq(EnumSet.of(AccessMask.DELETE, AccessMask.FILE_READ_ATTRIBUTES)),
                    any(), any(), eq(SMB2CreateDisposition.FILE_OPEN), any())).thenReturn(directory);

            assertTrue(service.moveFolder("/", "docs", "/archive", "docs"));

            verify(directory).rename("base\\users\\alice\\archive\\docs", false);
            verify(share, never()).openFile(any(), any(), any(), any(), any(), any());
        }

        @Test
        @DisplayName("上传以 FILE_OVERWRITE_IF 打开并写入全部内容，输入流保持打开")
        void uploadFile_writesContentAndLeavesInputOpen() throws IOException {
            when(share.openFile(eq("base\\users\\alice\\docs\\a.txt"), any(), any(), any(), eq(SMB2CreateDisposition.FILE_OVERWRITE_IF), any()))
                    .thenReturn(file);
            ByteArrayOutputStream written = new ByteArrayOutputStream();
            when(file.getOutputStream()).thenReturn(written);
            byte[] content = "hello smb".getBytes(StandardCharsets.UTF_8);
            AtomicInteger inputClosed = new AtomicInteger();
            InputStream input = new ByteArrayInputStream(content) {

                @Override
                public void close() {
                    inputClosed.incrementAndGet();
                }

            };

            service.uploadFile("/docs/a.txt", input, (long) content.length);

            assertArrayEquals(content, written.toByteArray());
            assertEquals(0, inputClosed.get());
            verify(file).close();
        }

    }

    @Nested
    @DisplayName("删除文件夹")
    class DeleteFolder {

        @BeforeEach
        void setUp() throws IOException {
            initService();
            firstRequestRunsOnShare();
        }

        @Test
        @DisplayName("先删除子项再删除目录本身")
        void deleteFolder_deletesChildrenThenDirectory(@Mock File rootFile, @Mock File nestedFile,
                                                       @Mock Directory subDirectory, @Mock Directory rootDirectory) {
            FileAllInformation information = information(true);
            when(share.getFileInformation("base\\users\\alice\\docs")).thenReturn(information);
            when(connection.share()).thenReturn(share);
            List<FileIdBothDirectoryInformation> rootEntries = List.of(
                    entry(".", DIRECTORY), entry("a.txt", NORMAL), entry("sub", DIRECTORY));
            when(share.list("base\\users\\alice\\docs")).thenReturn(rootEntries);
            List<FileIdBothDirectoryInformation> subEntries = List.of(entry("b.txt", NORMAL));
            when(share.list("base\\users\\alice\\docs\\sub")).thenReturn(subEntries);
            when(share.openFile(eq("base\\users\\alice\\docs\\a.txt"), any(), any(), any(), any(), any())).thenReturn(rootFile);
            when(share.openFile(eq("base\\users\\alice\\docs\\sub\\b.txt"), any(), any(), any(), any(), any())).thenReturn(nestedFile);
            when(share.openDirectory(eq("base\\users\\alice\\docs\\sub"), any(), any(), any(), any(), any())).thenReturn(subDirectory);
            when(share.openDirectory(eq("base\\users\\alice\\docs"), any(), any(), any(), any(), any())).thenReturn(rootDirectory);

            assertTrue(service.deleteFolder("/", "docs"));

            InOrder order = inOrder(rootFile, nestedFile, subDirectory, rootDirectory);
            order.verify(rootFile).deleteOnClose();
            order.verify(nestedFile).deleteOnClose();
            order.verify(subDirectory).deleteOnClose();
            order.verify(rootDirectory).deleteOnClose();
        }

        @Test
        @DisplayName("中途失败时报告失败路径并保留原错误码")
        void deleteFolder_failsMidway_reportsFailedPath() {
            FileAllInformation information = information(true);
            when(share.getFileInformation("base\\users\\alice\\docs")).thenReturn(information);
            when(connection.share()).thenReturn(share);
            List<FileIdBothDirectoryInformation> entries = List.of(entry("locked.txt", NORMAL));
            when(share.list("base\\users\\alice\\docs")).thenReturn(entries);
            when(share.openFile(eq("base\\users\\alice\\docs\\locked.txt"), any(), any(), any(), any(), any()))
                    .thenThrow(apiException(NtStatus.STATUS_ACCESS_DENIED));

            BizException e = assertThrows(BizException.class, () -> service.deleteFolder("/", "docs"));

            assertEquals(ErrorCode.BIZ_SMB_ACCESS_DENIED.getCode(), e.getCode());
            assertTrue(e.getMessage().contains("base\\users\\alice\\docs\\locked.txt"), e.getMessage());
            assertTrue(e.getMessage().contains("此前已删除的内容不会恢复"), e.getMessage());
        }

        @Test
        @DisplayName("目标是文件时报文件夹不存在且不删除")
        void deleteFolder_targetIsFile_throwsWithoutDeleting() {
            FileAllInformation information = information(false);
            when(share.getFileInformation("base\\users\\alice\\a.txt")).thenReturn(information);

            BizException e = assertThrows(BizException.class, () -> service.deleteFolder("/", "a.txt"));

            assertEquals(ErrorCode.BIZ_FOLDER_NOT_EXIST.getCode(), e.getCode());
            verify(connection, never()).share();
        }

    }

    @Nested
    @DisplayName("复制")
    class Copy {

        @Mock
        private File source;

        @Mock
        private File target;

        @BeforeEach
        void setUp() throws IOException {
            initService();
            firstRequestRunsOnShare();
        }

        private void sourceAndTargetOpen(String sourcePath, String targetPath) {
            when(share.openFile(eq(sourcePath), eq(EnumSet.of(AccessMask.GENERIC_READ)), any(), any(), eq(SMB2CreateDisposition.FILE_OPEN), any()))
                    .thenReturn(source);
            when(source.getDiskShare()).thenReturn(share);
            when(share.openFile(eq(targetPath), any(), any(), any(), eq(SMB2CreateDisposition.FILE_CREATE), any()))
                    .thenReturn(target);
        }

        @Test
        @DisplayName("复制文件由服务端复制到新建的目标文件，并关闭两个句柄")
        void copyFile_copiesOnServer() throws Exception {
            sourceAndTargetOpen("base\\users\\alice\\a.txt", "base\\users\\alice\\docs\\a.txt");

            assertTrue(service.copyFile("/", "a.txt", "/docs", "a.txt"));

            verify(source).remoteCopyTo(target);
            verify(source).close();
            verify(target).close();
            verify(target, never()).deleteOnClose();
        }

        @ParameterizedTest(name = "状态码 0x{0}")
        @ValueSource(longs = {0xC00000BBL, 0xC0000010L})
        @DisplayName("服务器不支持服务端复制时报错并删除新建的目标文件")
        void copyFile_unsupported_throwsAndRemovesTarget(long statusCode) throws Exception {
            sourceAndTargetOpen("base\\users\\alice\\a.txt", "base\\users\\alice\\b.txt");
            SMBApiException cause = new SMBApiException(statusCode, SMB2MessageCommandCode.SMB2_IOCTL, null);
            doThrow(cause).when(source).remoteCopyTo(target);

            BizException e = assertThrows(BizException.class, () -> service.copyFile("/", "a.txt", "/", "b.txt"));

            assertEquals(ErrorCode.BIZ_SMB_SERVER_COPY_UNSUPPORTED.getCode(), e.getCode());
            assertSame(cause, e.getCause());
            verify(target).deleteOnClose();
        }

        @Test
        @DisplayName("复制文件夹先建目标目录，再递归复制子目录和文件")
        void copyFolder_copiesRecursively(@Mock Directory targetRoot, @Mock Directory targetSub) throws Exception {
            List<FileIdBothDirectoryInformation> rootEntries = List.of(entry("..", DIRECTORY), entry("sub", DIRECTORY));
            when(share.list("base\\users\\alice\\docs")).thenReturn(rootEntries);
            when(connection.share()).thenReturn(share);
            when(share.openDirectory(eq("base\\users\\alice\\copy"), any(), any(), any(), eq(SMB2CreateDisposition.FILE_CREATE), any()))
                    .thenReturn(targetRoot);
            List<FileIdBothDirectoryInformation> subEntries = List.of(entry("a.txt", NORMAL));
            when(share.list("base\\users\\alice\\docs\\sub")).thenReturn(subEntries);
            when(share.openDirectory(eq("base\\users\\alice\\copy\\sub"), any(), any(), any(), eq(SMB2CreateDisposition.FILE_CREATE), any()))
                    .thenReturn(targetSub);
            sourceAndTargetOpen("base\\users\\alice\\docs\\sub\\a.txt", "base\\users\\alice\\copy\\sub\\a.txt");

            assertTrue(service.copyFolder("/", "docs", "/", "copy"));

            InOrder order = inOrder(targetRoot, targetSub, source);
            order.verify(targetRoot).close();
            order.verify(targetSub).close();
            order.verify(source).remoteCopyTo(target);
        }

        @Test
        @DisplayName("复制文件夹中途失败时报告失败路径并说明已复制内容保留")
        void copyFolder_failsMidway_reportsFailedPath(@Mock Directory targetRoot) {
            List<FileIdBothDirectoryInformation> entries = List.of(entry("a.txt", NORMAL));
            when(share.list("base\\users\\alice\\docs")).thenReturn(entries);
            when(connection.share()).thenReturn(share);
            when(share.openDirectory(eq("base\\users\\alice\\copy"), any(), any(), any(), eq(SMB2CreateDisposition.FILE_CREATE), any()))
                    .thenReturn(targetRoot);
            when(share.openFile(eq("base\\users\\alice\\docs\\a.txt"), any(), any(), any(), any(), any()))
                    .thenThrow(apiException(NtStatus.STATUS_ACCESS_DENIED));

            BizException e = assertThrows(BizException.class, () -> service.copyFolder("/", "docs", "/", "copy"));

            assertEquals(ErrorCode.BIZ_SMB_ACCESS_DENIED.getCode(), e.getCode());
            assertTrue(e.getMessage().contains("base\\users\\alice\\docs\\a.txt"), e.getMessage());
            assertTrue(e.getMessage().contains("此前已复制的内容保留在目标位置"), e.getMessage());
        }

    }

    @Nested
    @DisplayName("读取")
    class Reads {

        @Mock
        private File file;

        @BeforeEach
        void setUp() throws IOException {
            initService();
            firstRequestRunsOnShare();
            when(share.openFile(eq("base\\users\\alice\\a.bin"), eq(EnumSet.of(AccessMask.GENERIC_READ)), any(), any(),
                    eq(SMB2CreateDisposition.FILE_OPEN), any())).thenReturn(file);
        }

        @Test
        @DisplayName("区间读取在服务器分段返回时读满请求长度，到达文件末尾返回 -1")
        void openRangeReader_fillsBufferAndSignalsEof() throws IOException {
            byte[] buffer = new byte[8];
            when(file.read(buffer, 10L, 0, 8)).thenReturn(5);
            when(file.read(buffer, 15L, 5, 3)).thenReturn(3);
            when(file.read(buffer, 100L, 0, 8)).thenReturn(-1);

            try (RangeReader reader = service.openRangeReader("/users/alice/a.bin")) {
                assertEquals(8, reader.read(10L, buffer, 0, 8));
                assertEquals(-1, reader.read(100L, buffer, 0, 8));
            }

            verify(file).close();
        }

        @Test
        @DisplayName("区间读取失败转为 IOException 并保留原因")
        void openRangeReader_smbFailure_throwsIoException() throws IOException {
            byte[] buffer = new byte[4];
            SMBRuntimeException cause = new SMBRuntimeException("connection reset");
            when(file.read(buffer, 0L, 0, 4)).thenThrow(cause);

            try (RangeReader reader = service.openRangeReader("/users/alice/a.bin")) {
                IOException e = assertThrows(IOException.class, () -> reader.read(0L, buffer, 0, 4));
                assertSame(cause, e.getCause());
            }
        }

        @Test
        @DisplayName("消费者失败时异常直接上抛，整个回调只执行一次")
        void consumeDownloadStream_consumerFails_runsOnce() throws IOException {
            InputStream stream = new ByteArrayInputStream(new byte[]{1});
            when(file.getInputStream()).thenReturn(stream);
            IOException failure = new IOException("upload failed");
            AtomicInteger calls = new AtomicInteger();

            IOException e = assertThrows(IOException.class, () -> service.consumeDownloadStream("/users/alice/a.bin", in -> {
                calls.incrementAndGet();
                assertSame(stream, in);
                throw failure;
            }));

            assertSame(failure, e);
            assertEquals(1, calls.get());
            verify(connection, times(1)).firstRequest(any());
            verify(file).close();
        }

    }

}