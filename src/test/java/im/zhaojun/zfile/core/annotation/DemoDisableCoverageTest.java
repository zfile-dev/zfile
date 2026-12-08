package im.zhaojun.zfile.core.annotation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("演示站禁用端点覆盖测试")
class DemoDisableCoverageTest {

    private static final Set<String> ALLOWED_POST_ENDPOINTS = Set.of(
            "ShareLinkController.createShareLink",
            "ShareLinkController.verifyPassword",
            "ShareLinkController.getShareFileList",
            "ShareLinkController.getShareFilePreviewUrl",
            "ShareLinkController.getShareOnlyOfficeConfigToken",
            "ShortLinkController.validateCustomShortKey",
            "SsoManagerController.exchangeTest",
            "SsoController.exchangeLoginCode",
            "SsoController.verifySecondFactor"
    );

    private static final Map<String, String[]> REQUIRED_METHODS = Map.ofEntries(
                Map.entry("im.zhaojun.zfile.module.share.controller.ShareLinkController",
                        new String[]{"deleteShare", "deleteExpiredShares", "deleteAllMyShares"}),
                Map.entry("im.zhaojun.zfile.module.link.controller.ShortLinkController",
                        new String[]{"generatorShortLink", "deleteUserShortLink", "deleteExpiredShortLinks"}),
                Map.entry("im.zhaojun.zfile.module.favorite.controller.FavoriteController",
                        new String[]{"add", "remove", "clearInvalid"}),
                Map.entry("im.zhaojun.zfile.module.user.controller.UserPreferenceController",
                        new String[]{"batchSave"}),
                Map.entry("im.zhaojun.zfile.module.storage.controller.proxy.ProxyUploadController",
                        new String[]{"upload"}),
                Map.entry("im.zhaojun.zfile.module.storage.controller.tus.TusUploadController",
                        new String[]{"handle"}),
                Map.entry("im.zhaojun.zfile.module.onlyoffice.controller.OnlyOfficeAdminController",
                        new String[]{"test"}),
                Map.entry("im.zhaojun.zfile.module.storage.controller.base.NetworkProxyController",
                        new String[]{"check"}),

                Map.entry("im.zhaojun.zfile.module.storage.controller.helper.S3HelperController",
                        new String[]{"getBucketNames", "getCorsConfig"}),
                Map.entry("im.zhaojun.zfile.module.sso.controller.SsoManagerController",
                        new String[]{"discovery"}),
                Map.entry("im.zhaojun.zfile.module.sso.controller.SsoController",
                        new String[]{"confirmBinding", "startPasskeyBinding", "confirmPasskeyBinding"}),
                Map.entry("im.zhaojun.zfile.module.log.controller.LogController",
                        new String[]{"downloadLog", "downloadLogFile", "getLogFiles", "tailLogContent", "getLogContent"})
    );

    @Test
    @DisplayName("业务写入、上传、敏感探测和日志读取端点均被禁用")
    void demoDisabledEndpoints_allAnnotated() throws Exception {

        for (Map.Entry<String, String[]> entry : REQUIRED_METHODS.entrySet()) {
            Class<?> controllerClass = Class.forName(entry.getKey());
            for (String methodName : entry.getValue()) {
                Method method = findMethod(controllerClass, methodName);
                assertNotNull(method.getAnnotation(DemoDisable.class),
                        controllerClass.getSimpleName() + "." + methodName + " 应标注 @DemoDisable");
            }
        }
    }

    @Test
    @DisplayName("受保护控制器新增写入接口时仍须标记演示站禁用")
    void mutatingEndpoints_inProtectedControllersMustBeDisabled() throws Exception {
        List<String> missing = new ArrayList<>();
        Set<String> observedAllowedEndpoints = new java.util.HashSet<>();
        for (String controllerName : REQUIRED_METHODS.keySet()) {
            Class<?> controllerClass = Class.forName(controllerName);
            for (Method method : controllerClass.getDeclaredMethods()) {
                RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
                if (mapping == null || Arrays.stream(mapping.method()).noneMatch(this::isMutation)) {
                    continue;
                }
                String methodName = controllerClass.getSimpleName() + "." + method.getName();
                if (ALLOWED_POST_ENDPOINTS.contains(methodName)) {
                    observedAllowedEndpoints.add(methodName);
                } else if (method.getAnnotation(DemoDisable.class) == null) {
                    missing.add(methodName);
                }
            }
        }
        assertTrue(observedAllowedEndpoints.containsAll(ALLOWED_POST_ENDPOINTS), () ->
                "演示站允许的接口未匹配到请求映射: " + ALLOWED_POST_ENDPOINTS.stream()
                        .filter(endpoint -> !observedAllowedEndpoints.contains(endpoint)).toList());
        assertTrue(missing.isEmpty(), () -> "新增的演示站写入接口缺少 @DemoDisable: " + missing);
    }

    private boolean isMutation(RequestMethod requestMethod) {
        return requestMethod == RequestMethod.POST || requestMethod == RequestMethod.PUT
                || requestMethod == RequestMethod.PATCH || requestMethod == RequestMethod.DELETE;
    }

    private Method findMethod(Class<?> controllerClass, String methodName) {
        for (Method method : controllerClass.getDeclaredMethods()) {
            if (method.getName().equals(methodName)) {
                return method;
            }
        }
        throw new IllegalArgumentException("未找到方法: " + controllerClass.getName() + "." + methodName);
    }

}