package im.zhaojun.zfile.core.config.security;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.MergedAnnotation;
import org.springframework.core.annotation.MergedAnnotations;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.type.AnnotationMetadata;
import org.springframework.core.type.classreading.SimpleMetadataReaderFactory;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.lang.annotation.Annotation;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("管理接口控制器类级鉴权注解约束")
class AdminControllerAuthAnnotationTest {

    private static final String ADMIN_PATH = "/api/admin";

    private static final List<Class<? extends Annotation>> MAPPING_ANNOTATIONS = List.of(RequestMapping.class,
            GetMapping.class, PostMapping.class, PutMapping.class, DeleteMapping.class, PatchMapping.class);

    /**
     * 路径拦截器只做前置拦截，类级注解才是绑定到实际处理器的最终鉴权；
     * 新增管理控制器若漏标注解，这里直接失败。
     */
    @Test
    void adminController_shouldDeclareClassLevelAuthAnnotations() throws IOException {
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        SimpleMetadataReaderFactory readerFactory = new SimpleMetadataReaderFactory();
        List<String> violations = new ArrayList<>();
        int adminControllerCount = 0;

        for (Resource resource : resolver.getResources("classpath*:im/zhaojun/zfile/**/*.class")) {
            String location = resource.getURI().toString();
            // 只约束主代码，排除测试 fixture（测试类与主代码同包根）
            if (!location.contains("/classes/") || location.contains("/test-classes/")) {
                continue;
            }
            AnnotationMetadata metadata = readerFactory.getMetadataReader(resource).getAnnotationMetadata();
            if (!metadata.hasAnnotation(RestController.class.getName())
                    && !metadata.hasAnnotation(Controller.class.getName())) {
                continue;
            }

            List<String> classPaths = mappingValues(metadata.getAnnotations().get(RequestMapping.class));
            boolean admin = classPaths.stream().anyMatch(AdminControllerAuthAnnotationTest::isAdminPath);
            if (classPaths.isEmpty()) {
                // 无类级路径时，方法级写绝对路径也可能暴露管理接口
                admin = MAPPING_ANNOTATIONS.stream()
                        .flatMap(type -> metadata.getAnnotatedMethods(type.getName()).stream())
                        .flatMap(method -> MAPPING_ANNOTATIONS.stream()
                                .map(type -> method.getAnnotations().get(type))
                                .filter(MergedAnnotation::isPresent))
                        .flatMap(annotation -> mappingValues(annotation).stream())
                        .anyMatch(AdminControllerAuthAnnotationTest::isAdminPath);
            }
            if (!admin) {
                continue;
            }

            adminControllerCount++;
            MergedAnnotations annotations = metadata.getAnnotations();
            MergedAnnotation<SaCheckRole> roleAnnotation = annotations.get(SaCheckRole.class);
            boolean hasAdminRole = roleAnnotation.isPresent() && Arrays.asList(
                    roleAnnotation.getStringArray(MergedAnnotation.VALUE)).contains("admin");
            if (!annotations.isPresent(SaCheckLogin.class.getName()) || !hasAdminRole) {
                violations.add(metadata.getClassName());
            }
        }

        assertTrue(adminControllerCount > 30, "扫描到的管理控制器数量异常，疑似扫描失效: " + adminControllerCount);
        assertTrue(violations.isEmpty(),
                () -> "管理接口控制器缺少类级 @SaCheckLogin/@SaCheckRole(\"admin\"): " + violations);
    }

    private static boolean isAdminPath(String path) {
        return path.equals(ADMIN_PATH) || path.startsWith(ADMIN_PATH + "/");
    }

    private static List<String> mappingValues(MergedAnnotation<? extends Annotation> annotation) {
        if (!annotation.isPresent()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        annotation.getValue(MergedAnnotation.VALUE, String[].class).ifPresent(v -> values.addAll(Arrays.asList(v)));
        annotation.getValue("path", String[].class).ifPresent(v -> values.addAll(Arrays.asList(v)));
        return values;
    }

}