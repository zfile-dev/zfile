package im.zhaojun.zfile.module.storage.chain.command;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.model.enums.AuditLogSceneEnum;
import im.zhaojun.zfile.module.password.model.dto.VerifyResultDTO;
import im.zhaojun.zfile.module.password.service.PasswordConfigService;
import im.zhaojun.zfile.module.storage.chain.FileContext;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.request.base.FileListRequest;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link FolderPasswordVerifyCommand} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("FolderPasswordVerifyCommand 单元测试")
class FolderPasswordVerifyCommandTest {

    @Mock
    private PasswordConfigService passwordConfigService;

    @Mock
    private UserStorageSourceService userStorageSourceService;

    @Mock
    private AbstractBaseFileService<?> fileService;

    @InjectMocks
    private FolderPasswordVerifyCommand command;

    @BeforeEach
    void setUp() {
        when(fileService.getCurrentUserBasePath()).thenReturn("/base");
    }

    @Nested
    @DisplayName("execute")
    class ExecuteTest {

        @Test
        @DisplayName("操作者拥有忽略密码权限时应跳过目录密码校验")
        void execute_ignorePasswordPermission_shouldSkipVerify() {
            FileContext context = createContext(20, "/docs/", "bad");
            when(userStorageSourceService.hasUserStorageOperatorPermission(20, 1, FileOperatorTypeEnum.IGNORE_PASSWORD))
                    .thenReturn(true);

            command.execute(context);

            verifyNoInteractions(passwordConfigService);
            assertNull(context.getPasswordPattern());
        }

        @Test
        @DisplayName("未指定操作者时不查询忽略密码权限，直接校验目录密码")
        void execute_withoutOperator_shouldVerifyPassword() {
            FileContext context = createContext(null, "/docs/", "pwd");
            when(passwordConfigService.verifyPassword(1, "/base/docs/", "pwd"))
                    .thenReturn(VerifyResultDTO.success("/base/docs/**"));

            command.execute(context);

            verifyNoInteractions(userStorageSourceService);
            assertEquals("/base/docs/**", context.getPasswordPattern());
        }

        @Test
        @DisplayName("目录密码校验成功时应写入匹配表达式")
        void execute_verifySuccess_shouldSetPattern() {
            FileContext context = createContext(20, "/docs/", "pwd");
            when(userStorageSourceService.hasUserStorageOperatorPermission(20, 1, FileOperatorTypeEnum.IGNORE_PASSWORD))
                    .thenReturn(false);
            when(passwordConfigService.verifyPassword(1, "/base/docs/", "pwd"))
                    .thenReturn(VerifyResultDTO.success("/base/docs/**"));

            command.execute(context);

            assertEquals("/base/docs/**", context.getPasswordPattern());
        }

        @Test
        @DisplayName("目录密码校验失败时以请求目录为资源名记录文件列表场景的失败审计并抛出业务异常")
        void execute_verifyFail_shouldThrowBizException() {
            FileContext context = createContext(20, "/secret/", "bad");
            when(userStorageSourceService.hasUserStorageOperatorPermission(20, 1, FileOperatorTypeEnum.IGNORE_PASSWORD))
                    .thenReturn(false);
            VerifyResultDTO failResult = VerifyResultDTO.fail(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_REQUIRED);
            when(passwordConfigService.verifyPassword(1, "/base/secret/", "bad")).thenReturn(failResult);

            BizException exception = assertThrows(BizException.class, () -> command.execute(context));

            assertEquals(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_REQUIRED.getCode(), exception.getCode());
            verify(passwordConfigService).recordVerifyFail("local", "/secret/", null,
                    AuditLogSceneEnum.FILE_LIST.getValue(), "/secret/", failResult);
        }

    }

    private FileContext createContext(Integer operatorUserId, String path, String password) {
        FileListRequest request = new FileListRequest();
        request.setStorageKey("local");
        request.setPath(path);
        request.setPassword(password);
        return FileContext.builder()
                .storageId(1)
                .operatorUserId(operatorUserId)
                .fileListRequest(request)
                .fileService(fileService)
                .build();
    }

}