package im.zhaojun.zfile.core.config.security;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.config.SaTokenConfig;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.context.mock.SaTokenContextMockUtil;
import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.SaTokenDaoDefaultImpl;
import cn.dev33.satoken.filter.SaTokenContextFilterForJakartaServlet;
import cn.dev33.satoken.stp.StpInterface;
import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.stp.StpUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.GlobalExceptionHandler;
import im.zhaojun.zfile.module.user.config.PasswordExpiryInterceptorConfigure;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.service.PasswordPolicyService;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import im.zhaojun.zfile.testutil.SaTokenContextTestSupport;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.handler.MappedInterceptor;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.net.URI;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("请求路径规范化后的权限校验")
class SaTokenPathAuthorizationTest {

    private SaTokenContextTestSupport contextSupport;

    private SaTokenConfig previousConfig;

    private SaTokenDao previousDao;

    private SaTokenContext previousContext;

    private StpInterface previousStpInterface;

    private StpLogic previousStpLogic;

    private SaTokenDaoDefaultImpl tokenDao;

    private UserQueryService previousUserQueryService;

    private PasswordPolicyService passwordPolicyService;

    private User currentUser;

    private TestController controller;

    private HandlerInterceptor authorization;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        contextSupport = new SaTokenContextTestSupport();
        previousConfig = SaManager.getConfig();
        previousDao = SaManager.getSaTokenDao();
        previousContext = SaManager.getSaTokenContext();
        previousStpInterface = SaManager.getStpInterface();
        previousStpLogic = StpUtil.getStpLogic();
        SaTokenConfig config = new SaTokenConfig().setTokenName("zfile-token")
                .setIsReadCookie(false).setIsPrint(false);
        tokenDao = new SaTokenDaoDefaultImpl();
        SaManager.setConfig(config);
        SaManager.setSaTokenDao(tokenDao);
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        SaManager.setStpInterface(new StpInterface() {

            @Override
            public List<String> getPermissionList(Object loginId, String loginType) {
                return List.of();
            }

            @Override
            public List<String> getRoleList(Object loginId, String loginType) {
                return "1".equals(loginId) ? List.of("admin") : List.of();
            }

        });
        StpUtil.setStpLogic(new StpLogic(StpUtil.TYPE).setConfig(config));
        currentUser = new User();
        currentUser.setId(1);
        previousUserQueryService = (UserQueryService) ReflectionTestUtils.getField(ZFileAuthUtil.class, "userQueryService");
        UserQueryService userQueryService = mock(UserQueryService.class);
        when(userQueryService.getById(1)).thenReturn(currentUser);
        when(userQueryService.getById(2)).thenReturn(currentUser);
        ReflectionTestUtils.setField(ZFileAuthUtil.class, "userQueryService", userQueryService);
        passwordPolicyService = mock(PasswordPolicyService.class);
        TestInterceptorRegistry registry = new TestInterceptorRegistry();
        new SaTokenConfigure().addInterceptors(registry);
        PasswordExpiryInterceptorConfigure passwordConfigure = new PasswordExpiryInterceptorConfigure();
        ReflectionTestUtils.setField(passwordConfigure, "passwordPolicyService", passwordPolicyService);
        passwordConfigure.addInterceptors(registry);
        List<MappedInterceptor> interceptors = registry.registeredInterceptors();
        authorization = new HandlerInterceptor() {

            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
                    throws Exception {
                for (MappedInterceptor interceptor : interceptors) {
                    if (interceptor.matches(request) && !interceptor.preHandle(request, response, handler)) {
                        return false;
                    }
                }
                return true;
            }

        };
        controller = new TestController();
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setPatternParser(null)
                .setControllerAdvice(new GlobalExceptionHandler())
                .addInterceptors(authorization)
                .addFilters(new SaTokenContextFilterForJakartaServlet())
                .build();
    }

    @AfterEach
    void tearDown() {
        ReflectionTestUtils.setField(ZFileAuthUtil.class, "userQueryService", previousUserQueryService);
        SaTokenContextMockUtil.clearContext();
        StpUtil.setStpLogic(previousStpLogic);
        SaManager.setConfig(previousConfig);
        SaManager.setSaTokenDao(previousDao);
        SaManager.setSaTokenContext(previousContext);
        SaManager.setStpInterface(previousStpInterface);
        tokenDao.destroy();
        contextSupport.close();
    }

    @ParameterizedTest(name = "匿名用户 {0} {1}")
    @MethodSource("adminRequests")
    void anonymous_adminRequest_shouldRequireLogin(HttpMethod method, String path) throws Exception {
        mockMvc.perform(apiRequest(method, path)).andExpect(status().isUnauthorized());

        assertEquals(0, controller.adminInvocations);
    }

    @ParameterizedTest(name = "普通用户 {0}")
    @MethodSource("adminPaths")
    void member_adminRequest_shouldRequireAdminRole(String path) throws Exception {
        mockMvc.perform(apiRequest(HttpMethod.GET, path).header("zfile-token", login(2)))
                .andExpect(status().isForbidden());

        assertEquals(0, controller.adminInvocations);
    }

    @ParameterizedTest(name = "管理员 {0} {1}")
    @MethodSource("adminRequests")
    void admin_adminRequest_shouldReachController(HttpMethod method, String path) throws Exception {
        mockMvc.perform(apiRequest(method, path).header("zfile-token", login(1)))
                .andExpect(status().isOk());

        assertEquals(1, controller.adminInvocations);
    }

    @Test
    void adminRequest_contextPath_shouldKeepAuthorization() throws Exception {
        String path = "/zfile/;/api/admin/config/view";
        mockMvc.perform(apiRequest(HttpMethod.GET, path).contextPath("/zfile"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(apiRequest(HttpMethod.GET, path).contextPath("/zfile")
                        .header("zfile-token", login(1)))
                .andExpect(status().isOk());

        assertEquals(1, controller.adminInvocations);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/user/account", "/;/user/account", "/user;session=1/account"})
    void annotationAuthorization_shouldRequireLoginOutsideAdminRoutes(String path) throws Exception {
        mockMvc.perform(apiRequest(HttpMethod.GET, path)).andExpect(status().isUnauthorized());
        mockMvc.perform(apiRequest(HttpMethod.GET, path).header("zfile-token", login(2)))
                .andExpect(status().isOk());
    }

    @ParameterizedTest(name = "密码过期 {0}")
    @MethodSource("protectedPaths")
    void expiredPassword_protectedRequest_shouldBeRejected(String path) throws Exception {
        when(passwordPolicyService.isPasswordExpired(currentUser)).thenReturn(true);

        mockMvc.perform(apiRequest(HttpMethod.GET, path).header("zfile-token", login(2)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.BIZ_PASSWORD_EXPIRED.getCode()));

        assertEquals(0, controller.protectedInvocations);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/site/config", "/;/api/site/config", "/api;session=1/site/config",
            "/onlyOffice/callback", "/;/onlyOffice/callback", "/onlyOffice/history/blob",
            "/;/onlyOffice/history/blob", "/user/login", "/error", "/error/detail"})
    void publicRequest_shouldKeepPasswordExpiryExclusions(String path) throws Exception {
        mockMvc.perform(apiRequest(HttpMethod.GET, path).header("zfile-token", login(2)))
                .andExpect(status().isOk());

        verifyNoInteractions(passwordPolicyService);
    }

    @Test
    @DisplayName("异步结果派发时 Sa-Token 上下文过滤器不再执行，已通过首次鉴权的管理接口仍能完成派发")
    void adminAsyncRequest_asyncDispatchWithoutSaTokenContext_shouldComplete() throws Exception {
        MockMvc requestOnlyContextMvc = MockMvcBuilders.standaloneSetup(controller)
                .setPatternParser(null)
                .setControllerAdvice(new GlobalExceptionHandler())
                .addInterceptors(authorization)
                .addFilter(new SaTokenContextFilterForJakartaServlet(), "saTokenContextFilter", Map.of(),
                        EnumSet.of(DispatcherType.REQUEST), "/*")
                .build();
        MvcResult result = requestOnlyContextMvc.perform(apiRequest(HttpMethod.GET, "/api/admin/monitor/async")
                        .header("zfile-token", login(1)))
                .andExpect(MockMvcResultMatchers.request().asyncStarted())
                .andReturn();

        requestOnlyContextMvc.perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(content().string("async"));
    }

    @Test
    @DisplayName("前端同时接受 SSE 和 JSON 时，未登录订阅 SSE 接口返回 401 和未登录错误码")
    void anonymous_eventStreamRequest_shouldReturnUnauthorizedJson() throws Exception {
        mockMvc.perform(apiRequest(HttpMethod.GET, "/api/admin/monitor/stream")
                        .header("Accept", "text/event-stream, application/json"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.BIZ_UNAUTHORIZED.getCode()));
    }

    @ParameterizedTest(name = "loginId={0}")
    @MethodSource("eventStreamOnlyRejections")
    @DisplayName("只接受 SSE 的客户端鉴权失败时只返回状态码，不返回 JSON 或重定向")
    void eventStreamOnlyRequest_authorizationFailure_shouldReturnStatusWithoutBody(Integer loginId, int expectedStatus)
            throws Exception {
        MockHttpServletRequestBuilder request = request(HttpMethod.GET,
                URI.create("http://localhost/api/admin/monitor/stream")).header("Accept", "text/event-stream");
        if (loginId != null) {
            request.header("zfile-token", login(loginId));
        }

        mockMvc.perform(request)
                .andExpect(status().is(expectedStatus))
                .andExpect(header().doesNotExist("Location"))
                .andExpect(content().string(""));
    }

    @Test
    void fileName_semicolon_shouldRemainAccessible() throws Exception {
        mockMvc.perform(apiRequest(HttpMethod.GET, "/files/report%3b2026.txt"))
                .andExpect(status().isOk())
                .andExpect(content().string("report;2026.txt"));

        verifyNoInteractions(passwordPolicyService);
    }

    private static Stream<Arguments> eventStreamOnlyRejections() {
        return Stream.of(Arguments.of(null, 401), Arguments.of(2, 403));
    }

    private static Stream<String> adminPaths() {
        return Stream.of("/api/admin/config/view", "/;/api/admin/config/view",
                "/;session=1/api/admin/config/view", "/api;session=1/admin/config/view",
                "/api/admin;session=1/config/view", "/api/admin/config/view;session=1",
                "/%61pi/admin/config/view", "/api/%61dmin/config/view", "/api/admin/config%2fview",
                "//api//admin/config/view", "/;/api/admin/config/view?_v=5.0.9-dev");
    }

    private static Stream<Arguments> adminRequests() {
        return adminPaths().flatMap(path -> Stream.of(HttpMethod.GET, HttpMethod.POST, HttpMethod.PUT,
                HttpMethod.PATCH, HttpMethod.DELETE, HttpMethod.HEAD).map(method -> Arguments.of(method, path)));
    }

    private static Stream<String> protectedPaths() {
        return Stream.of("/api/storage/list", "/onlyOffice/preview", "/user/preference/list",
                "/user/passkey/list", "/user/2fa/list")
                .flatMap(path -> Stream.of(path, "/;" + path,
                        "/%" + Integer.toHexString(path.charAt(1)) + path.substring(2)));
    }

    private static MockHttpServletRequestBuilder apiRequest(HttpMethod method, String path) {
        return request(method, URI.create("http://localhost" + path)).header("axios-request", "true");
    }

    private static String login(int loginId) {
        SaTokenContextMockUtil.setMockContext();
        try {
            StpUtil.login(loginId);
            return StpUtil.getTokenValue();
        } finally {
            SaTokenContextMockUtil.clearContext();
        }
    }

    private static final class TestInterceptorRegistry extends InterceptorRegistry {

        private List<MappedInterceptor> registeredInterceptors() {
            return getInterceptors().stream().map(MappedInterceptor.class::cast).toList();
        }

    }

    @RestController
    private static final class TestController {

        private int adminInvocations;

        private int protectedInvocations;

        @RequestMapping(path = "/api/admin/config/view", method = {RequestMethod.GET, RequestMethod.POST,
                RequestMethod.PUT, RequestMethod.PATCH, RequestMethod.DELETE, RequestMethod.HEAD})
        public String admin() {
            adminInvocations++;
            return "admin";
        }

        @GetMapping({"/api/storage/list", "/onlyOffice/preview", "/user/preference/list",
                "/user/passkey/list", "/user/2fa/list"})
        public String protectedRequest() {
            protectedInvocations++;
            return "protected";
        }

        @GetMapping("/user/account")
        @SaCheckLogin
        public String account() {
            return "account";
        }

        @GetMapping({"/api/site/config", "/onlyOffice/callback", "/onlyOffice/history/blob",
                "/user/login", "/error", "/error/detail"})
        public String publicRequest() {
            return "public";
        }

        @GetMapping(value = "/api/admin/monitor/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
        @SaCheckLogin
        public SseEmitter stream() {
            return new SseEmitter();
        }

        @GetMapping("/api/admin/monitor/async")
        @SaCheckLogin
        public CompletableFuture<String> adminAsync() {
            return CompletableFuture.completedFuture("async");
        }

        @GetMapping("/files/{fileName}")
        public String file(@PathVariable String fileName) {
            return fileName;
        }

    }

}