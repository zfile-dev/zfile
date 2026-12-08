package im.zhaojun.zfile.module.permission.service;

import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.mybatis.MyMetaObjectHandler;
import im.zhaojun.zfile.core.config.spring.SpringCacheConfig;
import im.zhaojun.zfile.core.config.redis.RedisRuntimeMode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.permission.mapper.PermissionTemplateMapper;
import im.zhaojun.zfile.module.permission.model.entity.PermissionTemplate;
import im.zhaojun.zfile.module.permission.model.request.SavePermissionTemplateRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.convention.TestBean;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 权限模板集成测试。
 * <p>
 * 验证 V115 双库迁移后 permission_template 真实落库、seed 默认模板存在、save→读回、删除的端到端行为，
 * 以及写操作后 list 缓存经代理失效。
 *
 * @author zhaojun
 */
@SpringBootTest(
        classes = PermissionTemplateServiceIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "mybatis-plus.mapper-locations=classpath*:mapper/PermissionTemplateMapper.xml")
@ActiveProfiles("test")
@DisplayName("权限模板集成测试")
class PermissionTemplateServiceIntegrationTest {

    @Autowired
    private PermissionTemplateService permissionTemplateService;

    @Autowired
    private PermissionTemplateMapper permissionTemplateMapper;

    /**
     * Native 测试镜像无法运行 Mockito，审计服务以空实现替换；本测试不校验审计记录。
     */
    @TestBean
    private AuditLogService auditLogService;

    static AuditLogService auditLogService() {
        return new NoOpAuditLogService();
    }

    @Nested
    @DisplayName("seed 默认模板")
    class SeedTest {

        @Test
        @DisplayName("迁移后应存在 5 个系统预置默认模板")
        void list_shouldContainSeedTemplates() {
            List<String> names = permissionTemplateService.list().stream()
                    .map(PermissionTemplate::getName)
                    .toList();
            assertTrue(names.contains("只读不可下载"));
            assertTrue(names.contains("只读可下载"));
            assertTrue(names.contains("上传下载"));
            assertTrue(names.contains("完全控制"));
            assertTrue(names.contains("分享专用"));
        }

        @Test
        @DisplayName("只读可下载模板权限应为 preview + download")
        void seed_readonlyWithDownload_permissions() {
            PermissionTemplate template = permissionTemplateService.list().stream()
                    .filter(t -> "只读可下载".equals(t.getName()))
                    .findFirst()
                    .orElseThrow();
            assertEquals(Set.of("preview", "download"), template.getPermissions());
        }

    }

    @Nested
    @DisplayName("CRUD")
    class CrudTest {

        @Test
        @DisplayName("新增后所有字段应能完整读回")
        void save_create_shouldReadBack() {
            SavePermissionTemplateRequest request = new SavePermissionTemplateRequest();
            request.setName("集成测试模板");
            request.setPermissions(Set.of("preview", "download", "upload"));

            Integer id = permissionTemplateService.save(request);
            assertNotNull(id);

            PermissionTemplate saved = permissionTemplateMapper.selectById(id);
            assertNotNull(saved);
            assertEquals("集成测试模板", saved.getName());
            assertEquals(Set.of("preview", "download", "upload"), saved.getPermissions());
            assertNotNull(saved.getCreateTime());
        }

        @Test
        @DisplayName("保存时不修正模板名称")
        void save_nameWithSpaces_preservesOriginalValue() {
            SavePermissionTemplateRequest request = new SavePermissionTemplateRequest();
            request.setName(" 带空格模板 ");
            request.setPermissions(Set.of("preview"));

            Integer id = permissionTemplateService.save(request);

            PermissionTemplate saved = permissionTemplateMapper.selectById(id);
            assertEquals(" 带空格模板 ", saved.getName());
        }

        @Test
        @DisplayName("编辑应覆盖名称与权限")
        void save_update_shouldOverwrite() {
            SavePermissionTemplateRequest create = new SavePermissionTemplateRequest();
            create.setName("待编辑模板");
            create.setPermissions(Set.of("preview"));
            Integer id = permissionTemplateService.save(create);

            SavePermissionTemplateRequest update = new SavePermissionTemplateRequest();
            update.setId(id);
            update.setName("已编辑模板");
            update.setPermissions(Set.of("preview", "download"));
            permissionTemplateService.save(update);

            PermissionTemplate saved = permissionTemplateMapper.selectById(id);
            assertEquals("已编辑模板", saved.getName());
            assertEquals(Set.of("preview", "download"), saved.getPermissions());
        }

        @Test
        @DisplayName("编辑缺失权限集合时拒绝覆盖原权限")
        void save_updateWithoutPermissions_shouldPreserveExisting() {
            SavePermissionTemplateRequest create = new SavePermissionTemplateRequest();
            create.setName("待编辑模板");
            create.setPermissions(Set.of("preview"));
            Integer id = permissionTemplateService.save(create);

            SavePermissionTemplateRequest update = new SavePermissionTemplateRequest();
            update.setId(id);
            update.setName("已编辑模板");

            BizException exception = assertThrows(BizException.class, () -> permissionTemplateService.save(update));
            assertEquals(ErrorCode.BIZ_PERMISSION_TEMPLATE_PARAM_INVALID.getCode(), exception.getCode());
            PermissionTemplate saved = permissionTemplateMapper.selectById(id);
            assertEquals("待编辑模板", saved.getName());
            assertEquals(Set.of("preview"), saved.getPermissions());
        }

        @Test
        @DisplayName("显式提交空权限集合时允许清空")
        void save_updateWithEmptyPermissions_shouldClear() {
            SavePermissionTemplateRequest create = new SavePermissionTemplateRequest();
            create.setName("待编辑模板");
            create.setPermissions(Set.of("preview"));
            Integer id = permissionTemplateService.save(create);

            SavePermissionTemplateRequest update = new SavePermissionTemplateRequest();
            update.setId(id);
            update.setName("已编辑模板");
            update.setPermissions(Set.of());
            permissionTemplateService.save(update);

            assertTrue(permissionTemplateMapper.selectById(id).getPermissions().isEmpty());
        }

        @Test
        @DisplayName("删除后查不到")
        void delete_shouldRemove() {
            SavePermissionTemplateRequest create = new SavePermissionTemplateRequest();
            create.setName("待删除模板");
            create.setPermissions(Set.of("preview"));
            Integer id = permissionTemplateService.save(create);

            permissionTemplateService.delete(id);

            assertNull(permissionTemplateMapper.selectById(id));
        }

        @Test
        @DisplayName("编辑不存在的模板抛 BIZ_PERMISSION_TEMPLATE_NOT_FOUND")
        void save_updateNotExist_shouldThrow() {
            SavePermissionTemplateRequest update = new SavePermissionTemplateRequest();
            update.setId(999999);
            update.setName("不存在");
            update.setPermissions(Set.of("preview"));

            BizException ex = assertThrows(BizException.class, () -> permissionTemplateService.save(update));
            assertEquals(ErrorCode.BIZ_PERMISSION_TEMPLATE_NOT_FOUND.getCode(), ex.getCode());
        }

        @Test
        @DisplayName("名称为空抛 BIZ_PERMISSION_TEMPLATE_PARAM_INVALID")
        void save_blankName_shouldThrow() {
            SavePermissionTemplateRequest request = new SavePermissionTemplateRequest();
            request.setName("  ");
            request.setPermissions(Set.of("preview"));

            BizException ex = assertThrows(BizException.class, () -> permissionTemplateService.save(request));
            assertEquals(ErrorCode.BIZ_PERMISSION_TEMPLATE_PARAM_INVALID.getCode(), ex.getCode());
        }

    }

    @Nested
    @DisplayName("缓存失效")
    class CacheEvictionTest {

        @Test
        @DisplayName("save 后 list 应返回新增模板")
        void save_thenList_shouldContainNewTemplate() {
            // 预热缓存, 确保断言验证的是 @CacheEvict 经代理失效, 而非首次查询直查库
            permissionTemplateService.list();

            SavePermissionTemplateRequest request = new SavePermissionTemplateRequest();
            request.setName("缓存失效-新增模板");
            request.setPermissions(Set.of("preview"));
            Integer id = permissionTemplateService.save(request);

            assertTrue(permissionTemplateService.list().stream()
                    .anyMatch(t -> id.equals(t.getId())));
        }

        @Test
        @DisplayName("delete 后 list 不应再返回该模板")
        void delete_thenList_shouldNotContainTemplate() {
            SavePermissionTemplateRequest request = new SavePermissionTemplateRequest();
            request.setName("缓存失效-删除模板");
            request.setPermissions(Set.of("preview"));
            Integer id = permissionTemplateService.save(request);
            // 预热缓存, 使缓存中持有含该模板的列表
            permissionTemplateService.list();

            permissionTemplateService.delete(id);

            assertTrue(permissionTemplateService.list().stream()
                    .noneMatch(t -> id.equals(t.getId())));
        }

    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    // 聚焦 AOT 上下文不保留扫描器的按类型自动装配，显式引用 SqlSessionFactory 才能在 Native 测试中创建 Mapper
    @MapperScan(value = "im.zhaojun.zfile.module.permission.mapper", sqlSessionFactoryRef = "sqlSessionFactory")
    @Import({
            DataSourceBeanPostProcessor.class,
            MyMetaObjectHandler.class,
            SpringCacheConfig.class,
            RedisRuntimeMode.class,
            PermissionTemplateService.class
    })
    static class TestApplication {
    }

    static class NoOpAuditLogService extends AuditLogService {

        @Override
        public void success(AuditLogActionEnum action, String resourceType, Object resourceId,
                            String resourceName, String summary, Object detail) {
        }

    }

}