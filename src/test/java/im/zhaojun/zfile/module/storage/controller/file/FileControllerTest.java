package im.zhaojun.zfile.module.storage.controller.file;

import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.storage.model.request.base.FileItemRequest;
import im.zhaojun.zfile.module.storage.model.request.base.FileListRequest;
import im.zhaojun.zfile.module.storage.model.result.FileInfoResult;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.query.FileQueryAppService;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseItemAppRequest;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseItemCoreResult;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseListAppRequest;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseListCoreResult;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseSceneTypeEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link FileController} 控制器测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("FileController 控制器测试")
class FileControllerTest {

    @Mock
    private FileQueryAppService fileQueryAppService;

    @InjectMocks
    private FileController controller;

    @Nested
    @DisplayName("list")
    class ListTest {

        @Test
        @DisplayName("文件列表应按普通浏览场景委托查询应用服务")
        void list_shouldDelegateNormalBrowseScene() throws Exception {
            FileItemResult file = new FileItemResult();
            when(fileQueryAppService.list(org.mockito.ArgumentMatchers.any(BrowseListAppRequest.class)))
                    .thenReturn(BrowseListCoreResult.builder()
                            .files(List.of(file))
                            .passwordPattern("/secret/**")
                            .build());

            FileListRequest request = new FileListRequest();
            request.setStorageKey("local");
            request.setPath("/docs/");
            request.setPassword("pwd");

            AjaxJson<FileInfoResult> result = controller.list(request);

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            assertEquals(List.of(file), result.getData().getFiles());
            assertEquals("/secret/**", result.getData().getPasswordPattern());

            ArgumentCaptor<BrowseListAppRequest> captor = ArgumentCaptor.forClass(BrowseListAppRequest.class);
            verify(fileQueryAppService).list(captor.capture());
            assertEquals(BrowseSceneTypeEnum.NORMAL, captor.getValue().getSceneType());
            assertEquals("local", captor.getValue().getStorageKey());
            assertEquals("/docs/", captor.getValue().getPath());
            assertEquals("pwd", captor.getValue().getFolderPassword());
            assertEquals(true, captor.getValue().isRewriteFileUrl());
        }

    }

    @Nested
    @DisplayName("fileItem")
    class FileItemTest {

        @Test
        @DisplayName("查询单文件应校验父级目录密码并重写 URL")
        void fileItem_success_shouldBuildBrowseItemRequest() throws Exception {
            FileItemResult file = new FileItemResult();
            when(fileQueryAppService.getItem(org.mockito.ArgumentMatchers.any(BrowseItemAppRequest.class)))
                    .thenReturn(BrowseItemCoreResult.builder().fileItem(file).build());

            FileItemRequest request = new FileItemRequest();
            request.setStorageKey("local");
            request.setPath("/docs/a.txt");
            request.setPassword("pwd");

            AjaxJson<FileItemResult> result = controller.fileItem(request);

            assertSame(file, result.getData());
            ArgumentCaptor<BrowseItemAppRequest> captor = ArgumentCaptor.forClass(BrowseItemAppRequest.class);
            verify(fileQueryAppService).getItem(captor.capture());
            assertEquals(BrowseSceneTypeEnum.NORMAL, captor.getValue().getSceneType());
            assertEquals(true, captor.getValue().isVerifyParentFolderPassword());
            assertEquals(true, captor.getValue().isRewriteFileUrl());
        }

    }

}