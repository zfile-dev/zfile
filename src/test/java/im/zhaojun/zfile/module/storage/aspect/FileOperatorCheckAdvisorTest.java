package im.zhaojun.zfile.module.storage.aspect;

import im.zhaojun.zfile.core.exception.biz.StorageSourceIllegalOperationBizException;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.IStorageParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.StoragePermissionService;
import im.zhaojun.zfile.module.storage.service.impl.LocalServiceImpl;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseDirectory;
import org.springframework.aop.framework.ProxyFactory;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.testutil.ObjectProviderTestSupport;
import org.aopalliance.intercept.MethodInvocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Method;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link FileOperatorCheckAdvisor} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("FileOperatorCheckAdvisor 单元测试")
class FileOperatorCheckAdvisorTest {

    @Mock
    private StoragePermissionService storagePermissionService;

    @Mock
    private MethodInvocation invocation;

    private FileOperatorCheckAdvisor advisor;

    @BeforeEach
    void setUp() {
        advisor = new FileOperatorCheckAdvisor(ObjectProviderTestSupport.of(storagePermissionService));
    }

    @Test
    @DisplayName("已解析目录经本地驱动适配入口读取时仍检查存储源可用权限")
    void resolvedDirectoryRequiresAvailablePermission() {
        LocalServiceImpl target = new LocalServiceImpl();
        ProxyFactory factory = new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvisor(advisor);
        LocalServiceImpl proxy = (LocalServiceImpl) factory.getProxy();
        doThrow(new StorageSourceIllegalOperationBizException(10, FileOperatorTypeEnum.AVAILABLE.getValue(),
                FileOperatorTypeEnum.AVAILABLE.getName())).when(storagePermissionService)
                .check(target, FileOperatorTypeEnum.AVAILABLE);

        assertThrows(StorageSourceIllegalOperationBizException.class,
                () -> proxy.listForBrowse(new BrowseDirectory("/xiaomi", "/project")));
    }

    @Test
    @DisplayName("权限通过时执行目标方法并返回其结果")
    void invoke_allowed_shouldProceed() throws Throwable {
        DummyFileService fileService = new DummyFileService(10);
        when(invocation.getThis()).thenReturn(fileService);
        when(invocation.getMethod()).thenReturn(method("fileList", String.class));
        when(invocation.proceed()).thenReturn(List.of());

        Object result = advisor.invoke(invocation);

        assertEquals(List.of(), result);
        verify(storagePermissionService).check(fileService, FileOperatorTypeEnum.AVAILABLE);
        verify(invocation).proceed();
    }

    @Test
    @DisplayName("权限拒绝时抛异常且不执行目标方法")
    void invoke_denied_shouldNotProceed() throws Throwable {
        DummyFileService fileService = new DummyFileService(10);
        when(invocation.getThis()).thenReturn(fileService);
        when(invocation.getMethod()).thenReturn(method("deleteFile", String.class, String.class));
        doThrow(new StorageSourceIllegalOperationBizException(10, FileOperatorTypeEnum.DELETE.getValue(),
                FileOperatorTypeEnum.DELETE.getName()))
                .when(storagePermissionService).check(fileService, FileOperatorTypeEnum.DELETE);

        assertThrows(StorageSourceIllegalOperationBizException.class, () -> advisor.invoke(invocation));

        verify(storagePermissionService).check(fileService, FileOperatorTypeEnum.DELETE);
        verify(invocation, never()).proceed();
    }

    @ParameterizedTest
    @MethodSource("operatorMethods")
    @DisplayName("按方法上的 @FileOperatorCheck 解析操作类型")
    void invoke_resolvesOperatorTypeFromAnnotation(Method method, FileOperatorTypeEnum expected) throws Throwable {
        DummyFileService fileService = new DummyFileService(10);
        when(invocation.getThis()).thenReturn(fileService);
        when(invocation.getMethod()).thenReturn(method);

        advisor.invoke(invocation);

        verify(storagePermissionService).check(fileService, expected);
    }

    @Test
    @DisplayName("切点仅匹配带 @FileOperatorCheck 的方法")
    void pointcut_matchesOnlyAnnotatedMethod() throws NoSuchMethodException {
        Method annotated = method("fileList", String.class);
        Method plain = method("getDownloadUrl", String.class);

        assertTrue(advisor.getPointcut().getMethodMatcher().matches(annotated, DummyFileService.class));
        assertFalse(advisor.getPointcut().getMethodMatcher().matches(plain, DummyFileService.class));
    }

    static Stream<Arguments> operatorMethods() throws NoSuchMethodException {
        return Stream.of(
                arguments(method("fileList", String.class), FileOperatorTypeEnum.AVAILABLE),
                arguments(method("getFileItem", String.class), FileOperatorTypeEnum.AVAILABLE),
                arguments(method("newFolder", String.class, String.class), FileOperatorTypeEnum.NEW_FOLDER),
                arguments(method("deleteFile", String.class, String.class), FileOperatorTypeEnum.DELETE),
                arguments(method("deleteFolder", String.class, String.class), FileOperatorTypeEnum.DELETE),
                arguments(method("renameFile", String.class, String.class, String.class), FileOperatorTypeEnum.RENAME),
                arguments(method("renameFolder", String.class, String.class, String.class), FileOperatorTypeEnum.RENAME),
                arguments(method("moveFile", String.class, String.class, String.class, String.class),
                        FileOperatorTypeEnum.MOVE),
                arguments(method("moveFolder", String.class, String.class, String.class, String.class),
                        FileOperatorTypeEnum.MOVE),
                arguments(method("copyFile", String.class, String.class, String.class, String.class),
                        FileOperatorTypeEnum.COPY),
                arguments(method("copyFolder", String.class, String.class, String.class, String.class),
                        FileOperatorTypeEnum.COPY),
                arguments(method("getUploadUrl", String.class, String.class, Long.class),
                        FileOperatorTypeEnum.UPLOAD));
    }

    private static Method method(String name, Class<?>... parameterTypes) throws NoSuchMethodException {
        return DummyFileService.class.getMethod(name, parameterTypes);
    }

    private static class DummyFileService extends AbstractBaseFileService<IStorageParam> {

        DummyFileService(Integer storageId) {
            this.storageId = storageId;
        }

        @Override
        public void init() {
        }

        @Override
        public StorageSourceMetadata getStorageSourceMetadata() {
            return null;
        }

        @Override
        public StorageTypeEnum getStorageTypeEnum() {
            return StorageTypeEnum.LOCAL;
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
        public String getDownloadUrl(String pathAndName) {
            return pathAndName;
        }

        @Override
        public String getUploadUrl(String path, String name, Long size) {
            return path + name;
        }

        @Override
        public boolean newFolder(String path, String name) {
            return true;
        }

        @Override
        public boolean deleteFile(String path, String name) {
            return true;
        }

        @Override
        public boolean deleteFolder(String path, String name) {
            return true;
        }

        @Override
        public boolean copyFile(String path, String name, String targetPath, String targetName) {
            return true;
        }

        @Override
        public boolean copyFolder(String path, String name, String targetPath, String targetName) {
            return true;
        }

        @Override
        public boolean moveFile(String path, String name, String targetPath, String targetName) {
            return true;
        }

        @Override
        public boolean moveFolder(String path, String name, String targetPath, String targetName) {
            return true;
        }

        @Override
        public boolean renameFile(String path, String name, String newName) {
            return true;
        }

        @Override
        public boolean renameFolder(String path, String name, String newName) {
            return true;
        }

    }

}