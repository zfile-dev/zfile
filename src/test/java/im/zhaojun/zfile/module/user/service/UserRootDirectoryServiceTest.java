package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.service.StorageSourceQueryService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.user.mapper.UserStorageSourceMapper;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import im.zhaojun.zfile.module.user.model.result.UserRootDirectoryFailure;
import im.zhaojun.zfile.testutil.StorageSourceContextTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("UserRootDirectoryService 单元测试")
class UserRootDirectoryServiceTest {

    private static final int VARIABLE_STORAGE_ID = -9301;

    private static final int FIXED_STORAGE_ID = -9302;

    private static final int FAILING_STORAGE_ID = -9303;

    private static final int USER_ID = 17;

    @Mock
    private UserStorageSourceMapper userStorageSourceMapper;

    @Mock
    private StorageSourceQueryService storageSourceQueryService;

    @InjectMocks
    private UserRootDirectoryService service;

    @AfterEach
    void tearDown() {
        StorageSourceContextTestSupport.unregister("root-dir-variable", VARIABLE_STORAGE_ID);
        StorageSourceContextTestSupport.unregister("root-dir-fixed", FIXED_STORAGE_ID);
        StorageSourceContextTestSupport.unregister("root-dir-failing", FAILING_STORAGE_ID);
    }

    @Test
    @DisplayName("只为模板中根路径含变量的存储源按用户已固化的路径创建目录")
    void initialize_shouldCreateOnlyVariableTemplateDirectories() throws Exception {
        AbstractBaseFileService<?> variableService = register("root-dir-variable", VARIABLE_STORAGE_ID);
        AbstractBaseFileService<?> fixedService = register("root-dir-fixed", FIXED_STORAGE_ID);
        when(userStorageSourceMapper.selectByUserId(UserConstant.NEW_USER_TEMPLATE_ID)).thenReturn(List.of(
                row(UserConstant.NEW_USER_TEMPLATE_ID, VARIABLE_STORAGE_ID, "/users/${userId}"),
                row(UserConstant.NEW_USER_TEMPLATE_ID, FIXED_STORAGE_ID, "/public")));
        when(userStorageSourceMapper.selectByUserId(USER_ID)).thenReturn(List.of(
                row(USER_ID, VARIABLE_STORAGE_ID, "/users/17"),
                row(USER_ID, FIXED_STORAGE_ID, "/public")));

        List<UserRootDirectoryFailure> failures = service.initializeTemplateRootDirectories(USER_ID);

        assertEquals(List.of(), failures);
        verify(variableService).ensureDirectoryInStorageRoot("/users/17");
        verifyNoInteractions(fixedService);
    }

    @Test
    @DisplayName("某个存储源创建失败时继续创建其他存储源，并返回失败存储源的 ID 和名称")
    void initialize_failure_shouldContinueAndReturnFailedStorage() throws Exception {
        AbstractBaseFileService<?> failingService = register("root-dir-failing", FAILING_STORAGE_ID);
        AbstractBaseFileService<?> variableService = register("root-dir-variable", VARIABLE_STORAGE_ID);
        doThrow(new IllegalStateException("remote unavailable"))
                .when(failingService).ensureDirectoryInStorageRoot("/users/17");
        when(userStorageSourceMapper.selectByUserId(UserConstant.NEW_USER_TEMPLATE_ID)).thenReturn(List.of(
                row(UserConstant.NEW_USER_TEMPLATE_ID, FAILING_STORAGE_ID, "/users/${userId}"),
                row(UserConstant.NEW_USER_TEMPLATE_ID, VARIABLE_STORAGE_ID, "/home/${username}")));
        when(userStorageSourceMapper.selectByUserId(USER_ID)).thenReturn(List.of(
                row(USER_ID, FAILING_STORAGE_ID, "/users/17"),
                row(USER_ID, VARIABLE_STORAGE_ID, "/home/alice")));
        StorageSource storageSource = new StorageSource();
        storageSource.setName("对象存储");
        when(storageSourceQueryService.findById(FAILING_STORAGE_ID)).thenReturn(storageSource);

        List<UserRootDirectoryFailure> failures = service.initializeTemplateRootDirectories(USER_ID);

        assertEquals(List.of(new UserRootDirectoryFailure(FAILING_STORAGE_ID, "对象存储")), failures);
        verify(variableService).ensureDirectoryInStorageRoot("/home/alice");
    }

    @Test
    @DisplayName("存储源未初始化时记为创建失败")
    void initialize_storageNotInitialized_shouldReturnFailure() {
        when(userStorageSourceMapper.selectByUserId(UserConstant.NEW_USER_TEMPLATE_ID)).thenReturn(List.of(
                row(UserConstant.NEW_USER_TEMPLATE_ID, FAILING_STORAGE_ID, "/users/${userId}")));
        when(userStorageSourceMapper.selectByUserId(USER_ID)).thenReturn(List.of(
                row(USER_ID, FAILING_STORAGE_ID, "/users/17")));
        StorageSource storageSource = new StorageSource();
        storageSource.setName("网盘");
        when(storageSourceQueryService.findById(FAILING_STORAGE_ID)).thenReturn(storageSource);

        List<UserRootDirectoryFailure> failures = service.initializeTemplateRootDirectories(USER_ID);

        assertEquals(List.of(new UserRootDirectoryFailure(FAILING_STORAGE_ID, "网盘")), failures);
    }

    private static AbstractBaseFileService<?> register(String storageKey, int storageId) {
        AbstractBaseFileService<?> fileService = mock(AbstractBaseFileService.class);
        StorageSourceContextTestSupport.register(storageKey, storageId, fileService);
        return fileService;
    }

    private static UserStorageSource row(Integer userId, Integer storageId, String rootPath) {
        UserStorageSource row = new UserStorageSource();
        row.setUserId(userId);
        row.setStorageSourceId(storageId);
        row.setRootPath(rootPath);
        return row;
    }

}