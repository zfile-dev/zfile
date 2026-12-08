package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.StorageSourceIllegalOperationBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.onlyoffice.context.OnlyOfficeCallbackContext;
import im.zhaojun.zfile.module.storage.extension.FileAccessRules;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link StoragePermissionService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("StoragePermissionService 单元测试")
class StoragePermissionServiceTest {

    @Mock
    private StorageSourceService storageSourceService;

    @Mock
    private UserStorageSourceService userStorageSourceService;

    @Mock
    private FileAccessRules fileAccessRules;

    private StoragePermissionService service;

    @BeforeEach
    void setUp() {
        service = new StoragePermissionService();
        setField(service, "storageSourceService", storageSourceService);
        setField(service, "userStorageSourceService", userStorageSourceService);
        setField(service, "fileAccessRules", fileAccessRules);
    }

    @AfterEach
    void tearDown() {
        OnlyOfficeCallbackContext.clear();
    }

    @Test
    @DisplayName("文件操作路径按回调用户校验访问规则")
    void checkFilePath_callback_shouldUseOwnerIdentity() {
        OnlyOfficeCallbackContext.set(7, "/users/demo");

        service.checkFilePath(3, "/users/demo/private.txt", FileTypeEnum.FILE);

        verify(fileAccessRules).requireOperationAllowed(
                7, 3, "/users/demo/private.txt", FileTypeEnum.FILE);
    }

    @Test
    @DisplayName("存储源存在且有权限时返回存储源 ID")
    void check_allowed_shouldReturnStorageId() {
        when(storageSourceService.findIdByKey("local")).thenReturn(10);
        when(userStorageSourceService.checkCurrentUserPermission(10, FileOperatorTypeEnum.UPLOAD)).thenReturn(true);

        Integer storageId = service.check("local", FileOperatorTypeEnum.UPLOAD);

        assertEquals(10, storageId);
        verify(userStorageSourceService).checkCurrentUserPermission(10, FileOperatorTypeEnum.UPLOAD);
    }

    @Test
    @DisplayName("存储源不存在时抛出存储源不存在异常")
    void check_storageMissing_shouldThrowStorageNotFound() {
        when(storageSourceService.findIdByKey("missing")).thenReturn(null);

        BizException exception = assertThrows(BizException.class,
                () -> service.check("missing", FileOperatorTypeEnum.UPLOAD));

        assertEquals(ErrorCode.BIZ_STORAGE_NOT_FOUND.getCode(), exception.getCode());
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "DELETE, delete, 删除",
            "UPLOAD_OVERWRITE, uploadOverwrite, 允许覆盖上传"
    })
    @DisplayName("用户缺少权限时抛出提示权限名称和配置位置的非法操作异常")
    void check_denied_shouldExplainRequiredPermission(FileOperatorTypeEnum operation, String action, String actionName) {
        when(userStorageSourceService.checkCurrentUserPermission(10, operation)).thenReturn(false);

        StorageSourceIllegalOperationBizException exception = assertThrows(StorageSourceIllegalOperationBizException.class,
                () -> service.check(10, operation));

        assertEquals(ErrorCode.BIZ_STORAGE_SOURCE_ILLEGAL_OPERATION.getCode(), exception.getCode());
        assertEquals(10, exception.getStorageId());
        assertEquals(action, exception.getAction());
        assertEquals("缺少「" + actionName + "」权限，无法执行此操作。请联系管理员在「用户管理 → 对应用户 → 存储源授权」中检查当前存储源的权限。", exception.getMessage());
    }

    private void setField(Object target, String fieldName, Object value) {
        try {
            Field field = target.getClass().getDeclaredField(fieldName);
            field.setAccessible(true);
            field.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("设置字段失败: " + fieldName, e);
        }
    }

}