package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.storage.model.param.LocalParam;
import im.zhaojun.zfile.module.storage.service.impl.LocalServiceImpl;
import im.zhaojun.zfile.module.storage.aspect.FileOperatorCheckAdvisor;
import im.zhaojun.zfile.module.storage.service.StoragePermissionService;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import im.zhaojun.zfile.module.user.context.UserExecutionContext;
import im.zhaojun.zfile.testutil.ObjectProviderTestSupport;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DisplayName("用户变量目录本地存储")
class UserStorageRootPathResolverTest {

    @TempDir
    Path directory;

    UserStorageRootPathResolver resolver;

    UserStorageSourceService permissions;

    UserQueryService users;

    LocalServiceImpl target;

    LocalServiceImpl proxy;

    UserStorageSource permission;

    @BeforeEach
    void setUp() {
        resolver = new UserStorageRootPathResolver();
        permissions = mock(UserStorageSourceService.class);
        users = mock(UserQueryService.class);
        ReflectionTestUtils.setField(resolver, "userQueryService", users);
        permission = new UserStorageSource();
        permission.setRootPath("/users/public");
        when(permissions.getByUserIdAndStorageId(2, 9)).thenReturn(permission);
        target = new LocalServiceImpl();
        LocalParam param = new LocalParam();
        ReflectionTestUtils.setField(param, "filePath", directory.toString());
        target.param = param;
        ReflectionTestUtils.setField(target, "storageId", 9);
        ReflectionTestUtils.setField(target, "isInitialized", true);
        ReflectionTestUtils.setField(target, "userStorageSourceService", permissions);
        ReflectionTestUtils.setField(target, "userStorageRootPathResolver", resolver);
        FileOperatorCheckAdvisor advisor = new FileOperatorCheckAdvisor(
                ObjectProviderTestSupport.of(mock(StoragePermissionService.class)));
        ProxyFactory factory = new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvisor(advisor);
        proxy = (LocalServiceImpl) factory.getProxy();
    }

    @Nested
    @DisplayName("路径解析与初始化边界")
    class ResolveTest {

        @Test
        @DisplayName("所有变量按用户与日期精确替换")
        void resolve_allVariables() {
            User user = new User();
            user.setUsername("alice");
            when(users.getById(17)).thenReturn(user);
            assertEquals("/17/alice/2026/09/08", resolver.resolve(
                    "/${userId}/${username}/${year}/${month}/${day}", 17, LocalDate.of(2026, 9, 8)));
        }

        @Test
        @DisplayName("新用户模板以外的用户原样返回已保存路径，不替换变量")
        void resolve_nonTemplateUserKeepsStoredPath() {
            assertEquals("/users/${userId}", resolver.resolve("/users/${userId}", 2));
            verifyNoInteractions(users);
        }

        @Test
        @DisplayName("匿名用户已有目录可正常列举")
        void fileList_staticExisting() throws Exception {
            Files.createDirectories(directory.resolve("users/public"));
            UserExecutionContext.runAs(2, () -> {
                assertEquals(List.of(), assertDoesNotThrow(() -> proxy.fileList("/")));
                return null;
            });
        }

        @Test
        @DisplayName("匿名用户固定目录缺失时不自动创建")
        void fileList_staticMissing() {
            UserExecutionContext.runAs(2, () -> {
                assertThrows(BizException.class, () -> proxy.fileList("/"));
                assertFalse(Files.exists(directory.resolve("users")));
                return null;
            });
        }

    }

}