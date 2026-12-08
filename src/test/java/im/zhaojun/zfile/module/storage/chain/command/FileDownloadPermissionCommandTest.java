package im.zhaojun.zfile.module.storage.chain.command;

import im.zhaojun.zfile.module.storage.chain.FileContext;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.when;

/**
 * {@link FileDownloadPermissionCommand} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("FileDownloadPermissionCommand 单元测试")
class FileDownloadPermissionCommandTest {

    @Mock
    private UserStorageSourceService userStorageSourceService;

    @InjectMocks
    private FileDownloadPermissionCommand command;

    @Nested
    @DisplayName("execute")
    class ExecuteTest {

        @ParameterizedTest(name = "download={0}, preview={1}")
        @CsvSource({"true, false", "false, true"})
        @DisplayName("有下载或预览任一权限时保留文件地址")
        void execute_hasDownloadOrPreviewPermission_shouldKeepUrls(boolean download, boolean preview) {
            FileItemResult file = file("a.txt");
            FileContext context = createContext(file);
            stubPermissions(download, preview);

            command.execute(context);

            assertEquals("https://download.example/a.txt", file.getUrl());
            assertEquals("https://download.example/a.txt?download=true", file.getDownloadUrl());
        }

        @Test
        @DisplayName("无下载和预览权限时清空所有文件的预览地址和下载地址")
        void execute_noDownloadOrPreviewPermission_shouldRemoveUrls() {
            FileItemResult first = file("a.txt");
            FileItemResult second = file("b.txt");
            FileContext context = createContext(first, second);
            stubPermissions(false, false);

            command.execute(context);

            for (FileItemResult file : List.of(first, second)) {
                assertNull(file.getUrl());
                assertNull(file.getDownloadUrl());
            }
        }

    }

    private void stubPermissions(boolean download, boolean preview) {
        when(userStorageSourceService.hasUserStorageOperatorPermission(20, 1, FileOperatorTypeEnum.DOWNLOAD))
                .thenReturn(download);
        when(userStorageSourceService.hasUserStorageOperatorPermission(20, 1, FileOperatorTypeEnum.PREVIEW))
                .thenReturn(preview);
    }

    private FileContext createContext(FileItemResult... fileItems) {
        return FileContext.builder()
                .storageId(1)
                .operatorUserId(20)
                .fileItemList(List.of(fileItems))
                .build();
    }

    private FileItemResult file(String name) {
        FileItemResult fileItemResult = new FileItemResult();
        fileItemResult.setUrl("https://download.example/" + name);
        fileItemResult.setDownloadUrl("https://download.example/" + name + "?download=true");
        return fileItemResult;
    }

}