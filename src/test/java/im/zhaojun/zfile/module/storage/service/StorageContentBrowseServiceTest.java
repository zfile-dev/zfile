package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.request.BrowseStorageContentRequest;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.model.result.StorageContentBrowseResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link StorageContentBrowseService} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("存储源内容浏览服务")
class StorageContentBrowseServiceTest {

    private final AbstractProxyTransferService<?> fileService = mock(AbstractProxyTransferService.class);

    private final StorageSourceResolver storageSourceResolver = mock(StorageSourceResolver.class);

    private final StorageContentBrowseService service = new StorageContentBrowseService(storageSourceResolver);

    @BeforeEach
    void setUp() {
        doReturn(fileService).when(storageSourceResolver).getSavedByStorageId(1);
    }

    @Nested
    @DisplayName("路径坐标")
    class PathCoordinateTests {

        @Test
        @DisplayName("非根用户视角应同时返回可见路径和存储源内路径")
        void browse_nonRootUser_shouldReturnVisibleAndStoragePaths() throws Exception {
            when(fileService.fileListInStorageRoot("/users/alice/docs"))
                    .thenReturn(List.of(folder("manuals", "/users/alice/docs"),
                            file("guide.pdf", "/users/alice/docs")));

            StorageContentBrowseResult result = service.browse(1,
                    request("//docs/", "/users/alice/", false));

            assertEquals("/docs", result.getVisiblePath());
            assertEquals("/users/alice/docs", result.getStoragePath());
            assertFalse(result.isTruncated());
            assertEquals(1, result.getItems().size());
            assertEquals("/docs/manuals", result.getItems().getFirst().getVisibleFullPath());
            assertEquals("/users/alice/docs/manuals", result.getItems().getFirst().getStorageFullPath());
            verify(fileService).fileListInStorageRoot("/users/alice/docs");
        }

        @Test
        @DisplayName("启用文件选择时应保留文件和目录")
        void browse_includeFiles_shouldReturnFilesAndFolders() throws Exception {
            when(fileService.fileListInStorageRoot("/docs"))
                    .thenReturn(List.of(folder("manuals", "/docs"), file("guide.pdf", "/docs")));

            StorageContentBrowseResult result = service.browse(1, request("/docs", "/", true));

            assertEquals(2, result.getItems().size());
            assertEquals(FileTypeEnum.FOLDER, result.getItems().get(0).getType());
            assertEquals(FileTypeEnum.FILE, result.getItems().get(1).getType());
            assertEquals("/docs/guide.pdf", result.getItems().get(1).getVisibleFullPath());
        }

        @Test
        @DisplayName("路径穿越应在读取存储源前被拒绝")
        void browse_parentPathSegment_shouldRejectBeforeStorageAccess() {
            BrowseStorageContentRequest request = request("/docs/../private", "/", true);

            assertThrows(BizException.class, () -> service.browse(1, request));

            verifyNoInteractions(storageSourceResolver, fileService);
        }

        @Test
        @DisplayName("目标路径不存在应返回可识别的未找到异常")
        void browse_missingPath_shouldThrowNotFoundAccessException() throws Exception {
            when(fileService.fileListInStorageRoot("/missing"))
                    .thenThrow(new BizException(ErrorCode.BIZ_FOLDER_NOT_EXIST));

            NotFoundAccessException exception = assertThrows(NotFoundAccessException.class,
                    () -> service.browse(1, request("/missing", "/", false)));

            assertEquals(ErrorCode.BIZ_FOLDER_NOT_EXIST.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("空列表且目标不存在时应拒绝伪装成空目录")
        void browse_emptyListAndMissingTarget_shouldThrowNotFoundAccessException() throws Exception {
            when(fileService.fileListInStorageRoot("/missing")).thenReturn(List.of());
            when(fileService.getFileItemInStorageRoot("/missing")).thenReturn(null);

            assertThrows(NotFoundAccessException.class,
                    () -> service.browse(1, request("/missing", "/", false)));
        }

        @Test
        @DisplayName("空列表但目标是文件夹时应正常返回")
        void browse_emptyListAndExistingFolder_shouldReturnEmptyItems() throws Exception {
            when(fileService.fileListInStorageRoot("/empty")).thenReturn(List.of());
            when(fileService.getFileItemInStorageRoot("/empty"))
                    .thenReturn(folder("empty", "/"));

            StorageContentBrowseResult result = service.browse(1, request("/empty", "/", false));

            assertTrue(result.getItems().isEmpty());
        }

    }

    @Nested
    @DisplayName("返回数量")
    class ResultLimitTests {

        @Test
        @DisplayName("超过五百项时应截断并显式标记")
        void browse_moreThanLimit_shouldTruncate() throws Exception {
            List<FileItemResult> fileItems = new ArrayList<>();
            for (int index = 0; index < 501; index++) {
                fileItems.add(folder("folder-" + index, "/"));
            }
            when(fileService.fileListInStorageRoot("/")).thenReturn(fileItems);

            StorageContentBrowseResult result = service.browse(1, request("/", "/", false));

            assertEquals(500, result.getItems().size());
            assertTrue(result.isTruncated());
        }

    }

    private BrowseStorageContentRequest request(String path, String rootPath, boolean includeFiles) {
        BrowseStorageContentRequest request = new BrowseStorageContentRequest();
        request.setPath(path);
        request.setRootPath(rootPath);
        request.setIncludeFiles(includeFiles);
        return request;
    }

    private FileItemResult folder(String name, String path) {
        return item(name, path, FileTypeEnum.FOLDER);
    }

    private FileItemResult file(String name, String path) {
        return item(name, path, FileTypeEnum.FILE);
    }

    private FileItemResult item(String name, String path, FileTypeEnum type) {
        FileItemResult item = new FileItemResult();
        item.setName(name);
        item.setPath(path);
        item.setType(type);
        return item;
    }

}