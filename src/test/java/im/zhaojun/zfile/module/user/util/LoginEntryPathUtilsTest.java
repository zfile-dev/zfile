package im.zhaojun.zfile.module.user.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;

import static org.junit.jupiter.api.Assertions.*;

/**
 * LoginEntryPathUtils 登录入口路径工具类测试
 *
 * @author zhaojun
 */
@DisplayName("LoginEntryPathUtils 登录入口路径工具类测试")
class LoginEntryPathUtilsTest {

    @Nested
    @DisplayName("resolveLoginPath 方法测试")
    class ResolveLoginPathTest {

        @Test
        @DisplayName("无安全入口 - 返回默认登录路径")
        void resolveLoginPath_noEntry() {
            assertEquals("/login", LoginEntryPathUtils.resolveLoginPath(null));
            assertEquals("/login", LoginEntryPathUtils.resolveLoginPath(""));
            assertEquals("/login", LoginEntryPathUtils.resolveLoginPath("   "));
        }

        @Test
        @DisplayName("有安全入口 - 拼接路径")
        void resolveLoginPath_withEntry() {
            assertEquals("/login/abc123", LoginEntryPathUtils.resolveLoginPath("abc123"));
            assertEquals("/login/secure", LoginEntryPathUtils.resolveLoginPath("secure"));
        }

    }

    @Nested
    @DisplayName("resolveLoginApiPath 方法测试")
    class ResolveLoginApiPathTest {

        @Test
        @DisplayName("无安全入口 - 返回默认 API 路径")
        void resolveLoginApiPath_noEntry() {
            assertEquals("/user/login", LoginEntryPathUtils.resolveLoginApiPath(null));
            assertEquals("/user/login", LoginEntryPathUtils.resolveLoginApiPath(""));
            assertEquals("/user/login", LoginEntryPathUtils.resolveLoginApiPath("   "));
        }

        @Test
        @DisplayName("有安全入口 - 拼接 API 路径")
        void resolveLoginApiPath_withEntry() {
            assertEquals("/user/login/abc123", LoginEntryPathUtils.resolveLoginApiPath("abc123"));
            assertEquals("/user/login/secure", LoginEntryPathUtils.resolveLoginApiPath("secure"));
        }

    }

    @Nested
    @DisplayName("buildLoginRequestMappingInfo 方法测试")
    class BuildLoginRequestMappingInfoTest {

        @Test
        @DisplayName("登录接口映射为安全入口路径上的 JSON POST")
        void buildLoginRequestMappingInfo_shouldUseResolvedLoginApiPath() {
            RequestMappingInfo mappingInfo = LoginEntryPathUtils.buildLoginRequestMappingInfo("secure-login");

            assertTrue(mappingInfo.getMethodsCondition().getMethods().contains(RequestMethod.POST));
            assertTrue(mappingInfo.getConsumesCondition().getConsumableMediaTypes().contains(MediaType.APPLICATION_JSON));
            assertTrue(mappingInfo.getProducesCondition().getProducibleMediaTypes().contains(MediaType.APPLICATION_JSON));
            assertTrue(mappingInfo.getPathPatternsCondition().getPatternValues().contains("/user/login/secure-login"));
        }

    }

}