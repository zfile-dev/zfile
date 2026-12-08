package im.zhaojun.zfile.module.storage.chain.command;

import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.password.service.PasswordConfigService;
import im.zhaojun.zfile.module.storage.chain.FileContext;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link FolderPasswordMarkCommand} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("FolderPasswordMarkCommand 单元测试")
class FolderPasswordMarkCommandTest {

    @Mock
    private PasswordConfigService passwordConfigService;

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private AbstractBaseFileService<?> fileService;

    @InjectMocks
    private FolderPasswordMarkCommand command;

    @Nested
    @DisplayName("execute")
    class ExecuteTest {

        @Test
        @DisplayName("关闭密码保护标记时不解析也不标记文件夹")
        void execute_badgeDisabled_skipsResolve() {
            FileItemResult docs = buildItem(FileTypeEnum.FOLDER, "/", "docs");
            showBadge(Boolean.FALSE);

            command.execute(createContext(List.of(docs)));

            verifyNoInteractions(passwordConfigService, fileService);
            assertNull(docs.getPasswordProtected());
        }

        @Test
        @DisplayName("文件列表为空时不调用解析服务")
        void execute_emptyFileList_skipsResolve() {
            showBadge(Boolean.TRUE);

            command.execute(createContext(List.of()));

            verifyNoInteractions(passwordConfigService);
        }

        @Test
        @DisplayName("列表中没有文件夹时不调用解析服务")
        void execute_noFolders_skipsResolve() {
            showBadge(Boolean.TRUE);
            when(fileService.getCurrentUserBasePath()).thenReturn("/base");

            command.execute(createContext(List.of(buildItem(FileTypeEnum.FILE, "/", "a.txt"))));

            verifyNoInteractions(passwordConfigService);
        }

        @Test
        @DisplayName("仅受保护的子文件夹被标记为 true，其余保持 null")
        void execute_protectedFolders_marksOnlyMatched() {
            FileItemResult docs = buildItem(FileTypeEnum.FOLDER, "/", "docs");
            FileItemResult photos = buildItem(FileTypeEnum.FOLDER, "/", "photos");
            FileItemResult readme = buildItem(FileTypeEnum.FILE, "/", "readme.txt");
            showBadge(Boolean.TRUE);
            when(fileService.getCurrentUserBasePath()).thenReturn("/base");
            when(passwordConfigService.resolveProtectedFolderPaths(eq(1), isNull(), any()))
                    .thenReturn(Set.of("/base/docs"));

            command.execute(createContext(List.of(docs, photos, readme)));

            assertEquals(Boolean.TRUE, docs.getPasswordProtected());
            assertNull(photos.getPasswordProtected());
            assertNull(readme.getPasswordProtected());
        }

        @Test
        @DisplayName("传给解析服务的是子文件夹的完整全路径")
        void execute_buildsFullPathForFolders() {
            showBadge(null);
            when(fileService.getCurrentUserBasePath()).thenReturn("/base");
            when(passwordConfigService.resolveProtectedFolderPaths(eq(1), isNull(), any()))
                    .thenReturn(Collections.emptySet());

            command.execute(createContext(List.of(
                    buildItem(FileTypeEnum.FOLDER, "/", "docs"),
                    buildItem(FileTypeEnum.FOLDER, "/docs", "secret"),
                    buildItem(FileTypeEnum.FILE, "/", "a.txt"))));

            @SuppressWarnings("unchecked")
            ArgumentCaptor<Collection<String>> captor = ArgumentCaptor.forClass(Collection.class);
            verify(passwordConfigService).resolveProtectedFolderPaths(eq(1), isNull(), captor.capture());
            assertEquals(List.of("/base/docs", "/base/docs/secret"), List.copyOf(captor.getValue()));
        }

    }

    private void showBadge(Boolean showFolderPasswordBadge) {
        SystemConfigDTO systemConfig = new SystemConfigDTO();
        systemConfig.setShowFolderPasswordBadge(showFolderPasswordBadge);
        when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);
    }

    private FileContext createContext(List<FileItemResult> fileItemList) {
        return FileContext.builder()
                .storageId(1)
                .operatorUserId(null)
                .fileItemList(fileItemList)
                .fileService(fileService)
                .build();
    }

    private FileItemResult buildItem(FileTypeEnum type, String path, String name) {
        FileItemResult item = new FileItemResult();
        item.setType(type);
        item.setPath(path);
        item.setName(name);
        return item;
    }

}