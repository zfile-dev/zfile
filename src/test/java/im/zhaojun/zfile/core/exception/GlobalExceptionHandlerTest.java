package im.zhaojun.zfile.core.exception;

import cn.dev33.satoken.exception.NotLoginException;
import im.zhaojun.zfile.core.constant.ZFileHttpHeaderConstant;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.core.exception.biz.StorageSourceIllegalOperationBizException;
import im.zhaojun.zfile.core.exception.biz.APIHttpRequestBizException;
import im.zhaojun.zfile.core.exception.biz.CorsBizException;
import im.zhaojun.zfile.core.exception.biz.FilePathSecurityBizException;
import im.zhaojun.zfile.core.exception.biz.GetPreviewTextContentBizException;
import im.zhaojun.zfile.core.exception.biz.InitializeStorageSourceBizException;
import im.zhaojun.zfile.core.exception.biz.StorageSourceFileForbiddenAccessBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.ErrorPageBizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.exception.status.ForbiddenAccessException;
import im.zhaojun.zfile.core.exception.system.UploadFileFailSystemException;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import org.apache.catalina.connector.ClientAbortException;
import org.springframework.core.MethodParameter;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.sqlite.SQLiteErrorCode;
import org.sqlite.SQLiteException;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.stream.Stream;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.share.controller.ShareLinkController;
import im.zhaojun.zfile.module.storage.controller.helper.SharePointHelperController;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link GlobalExceptionHandler} 请求类型分流测试。
 *
 * @author zhaojun
 */
@DisplayName("全局异常处理器测试")
class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler handler;

    private ErrorPageUrlProvider errorPageUrlProvider;

    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        handler = new GlobalExceptionHandler();
        errorPageUrlProvider = mock(ErrorPageUrlProvider.class);
        ReflectionTestUtils.setField(handler, "errorPageUrlProvider", errorPageUrlProvider);
        ReflectionTestUtils.setField(handler, "spaFallbackRenderer", mock(SpaFallbackRenderer.class));
        response = new MockHttpServletResponse();
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    @DisplayName("Axios 未登录请求返回 JSON，不重定向")
    void notLoginException_axiosRequest_returnsJson() {
        request(true);

        AjaxJson<?> result = handler.handleNotLoginException(mock(NotLoginException.class));

        assertEquals(ErrorCode.BIZ_UNAUTHORIZED.getCode(), result.getCode());
        assertEquals("未登录，请登录后再次访问", result.getMsg());
        assertNull(response.getRedirectedUrl());
    }

    @Test
    @DisplayName("浏览器未登录请求重定向登录页")
    void notLoginException_browserRequest_redirectsLoginPage() throws Exception {
        request(false);
        when(errorPageUrlProvider.getLoginUrl()).thenReturn("/login");

        AjaxJson<?> result = handler.handleNotLoginException(mock(NotLoginException.class));

        assertNull(result);
        assertEquals("/login", response.getRedirectedUrl());
    }

    @Test
    @DisplayName("Axios 资源不存在请求返回原始错误码和消息")
    void notFoundAccessException_axiosRequest_returnsOriginalError() {
        request(true);
        NotFoundAccessException exception = new NotFoundAccessException(ErrorCode.BIZ_NOT_FOUND);

        AjaxJson<?> result = handler.notFoundAccessException(exception, response);

        assertEquals(exception.getCode(), result.getCode());
        assertEquals(exception.getMessage(), result.getMsg());
    }

    @Test
    @DisplayName("存储源权限拒绝返回 403 和具体权限提示")
    void storageSourceIllegalOperationBizException_returnsForbidden() throws Exception {
        MockMvcBuilders.standaloneSetup(new PermissionDeniedController())
                .setControllerAdvice(handler)
                .build()
                .perform(get("/permission-denied"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("41018"))
                .andExpect(jsonPath("$.msg").value("缺少「允许覆盖上传」权限，无法执行此操作。请联系管理员在「用户管理 → 对应用户 → 存储源授权」中检查当前存储源的权限。"));
    }

    @Test
    @DisplayName("缺失必填参数返回 400，显式参数可正常绑定")
    void missingRequestParameter_returnsBadRequest() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new RequestBindingController()).setControllerAdvice(handler).build();
        mvc.perform(get("/required-sign"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.BIZ_BAD_REQUEST.getCode()))
                .andExpect(jsonPath("$.msg").value("缺少请求参数: sign"));
        mvc.perform(get("/required-sign").param("sign", "valid"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("无效枚举与损坏 JSON 返回 400，合法枚举可正常绑定")
    void unreadableRequestBody_returnsBadRequest() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new RequestBindingController()).setControllerAdvice(handler).build();
        for (String body : new String[]{"{", "{\"mode\":\"invalid\"}"}) {
            mvc.perform(post("/enum-body").contentType("application/json").content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.BIZ_BAD_REQUEST.getCode()));
        }
        mvc.perform(post("/enum-body").contentType("application/json").content("{\"mode\":\"ALLOW\"}"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("请求方法、Content-Type 或参数类型不受支持时按 Spring MVC 的状态码返回")
    void springMvcRequestErrors_returnTheirStatus() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new RequestBindingController()).setControllerAdvice(handler).build();
        mvc.perform(get("/enum-body"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value(ErrorCode.BIZ_METHOD_NOT_ALLOWED.getCode()));
        mvc.perform(post("/enum-body").contentType("text/plain").content("ALLOW"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value(ErrorCode.BIZ_BAD_REQUEST.getCode()));
        mvc.perform(get("/page").param("page", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.BIZ_BAD_REQUEST.getCode()));
        mvc.perform(get("/page").param("page", "2"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("必填请求体缺失或为 JSON null 时在调用业务方法前返回 400")
    void requiredControllerRequestBodies_returnsBadRequest() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new SharePointHelperController(), new ShareLinkController())
                .setControllerAdvice(handler).build();
        for (String path : List.of("/api/admin/tools/sharepoint/getSites", "/api/share/create")) {
            for (String body : new String[]{"", "null"}) {
                mvc.perform(post(path).contentType("application/json").content(body))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value(ErrorCode.BIZ_BAD_REQUEST.getCode()));
            }
        }
    }

    @Test
    @DisplayName("创建分享的条目列表缺失、为 null 或为空时在调用业务方法前返回 400")
    void createShareLink_invalidEntries_returnsBadRequest() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new ShareLinkController())
                .setControllerAdvice(handler).build();
        for (String entries : new String[]{"", ",\"shareEntries\":null", ",\"shareEntries\":[]"}) {
            String body = "{\"storageKey\":\"local\",\"sharePath\":\"/docs\",\"shareType\":\"FILE\""
                    + entries + "}";
            mvc.perform(post("/api/share/create").contentType("application/json").content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.BIZ_BAD_REQUEST.getCode()));
        }
    }

    @Test
    @DisplayName("角色不足：Axios 返回 403 JSON，浏览器重定向到 403 页")
    void notRoleException_axiosJsonAndBrowserRedirect() throws Exception {
        request(true);
        AjaxJson<?> json = handler.forbiddenAccessException();
        assertEquals(ErrorCode.NO_PERMISSION.getCode(), json.getCode());
        assertNull(response.getRedirectedUrl());

        request(false);
        when(errorPageUrlProvider.getForbiddenUrl()).thenReturn("/403");
        assertNull(handler.forbiddenAccessException());
        assertEquals("/403", response.getRedirectedUrl());
    }

    @Test
    @DisplayName("ForbiddenAccessException 携带错误码重定向或返回原始错误")
    void forbiddenAccessException_carriesCodeAndMessage() throws Exception {
        ForbiddenAccessException exception = new ForbiddenAccessException(ErrorCode.NO_PERMISSION);
        request(true);
        AjaxJson<?> json = handler.forbiddenAccessException(exception, response);
        assertEquals(ErrorCode.NO_PERMISSION.getCode(), json.getCode());
        assertEquals(ErrorCode.NO_PERMISSION.getMessage(), json.getMsg());

        request(false);
        when(errorPageUrlProvider.getForbiddenUrl(ErrorCode.NO_PERMISSION.getCode(), ErrorCode.NO_PERMISSION.getMessage()))
                .thenReturn("/403?code=30000");
        assertNull(handler.forbiddenAccessException(exception, response));
        assertEquals("/403?code=30000", response.getRedirectedUrl());
    }

    @Test
    @DisplayName("NotFoundAccessException 浏览器请求重定向到 404 页")
    void notFoundAccessException_browserRedirectsNotFoundPage() throws Exception {
        request(false);
        when(errorPageUrlProvider.getNotFoundUrl(ErrorCode.BIZ_NOT_FOUND.getCode(), ErrorCode.BIZ_NOT_FOUND.getMessage()))
                .thenReturn("/404");

        assertNull(handler.notFoundAccessException(new NotFoundAccessException(ErrorCode.BIZ_NOT_FOUND), response));

        assertEquals("/404", response.getRedirectedUrl());
    }

    @Test
    @DisplayName("ErrorPageBizException 按请求类型返回 JSON 或重定向到错误页")
    void errorPageBizException_axiosJsonAndBrowserRedirect() throws Exception {
        ErrorPageBizException exception = new ErrorPageBizException(ErrorCode.SYSTEM_ERROR, "页面异常");
        request(true);
        AjaxJson<?> json = handler.errorPageBizException(exception, response);
        assertEquals(ErrorCode.SYSTEM_ERROR.getCode(), json.getCode());
        assertEquals("页面异常", json.getMsg());

        request(false);
        when(errorPageUrlProvider.getErrorPageUrl(ErrorCode.SYSTEM_ERROR.getCode(), "页面异常")).thenReturn("/error?code=50000");
        assertNull(handler.errorPageBizException(exception, response));
        assertEquals("/error?code=50000", response.getRedirectedUrl());
    }

    @Test
    @DisplayName("浏览器请求重定向失败时退回 JSON")
    void browserRequest_redirectFails_fallsBackToJson() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        HttpServletResponse failingResponse = new HttpServletResponseWrapper(response) {
            @Override
            public void sendRedirect(String location) throws IOException {
                throw new IOException("连接已断开");
            }
        };
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, failingResponse));
        when(errorPageUrlProvider.getLoginUrl()).thenReturn("/login");

        AjaxJson<?> result = handler.handleNotLoginException(mock(NotLoginException.class));

        assertEquals(ErrorCode.BIZ_UNAUTHORIZED.getCode(), result.getCode());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("bizExceptionHandlers")
    @DisplayName("业务异常处理器按异常错误码声明的 HTTP 状态返回")
    void bizExceptionHandlers_writeErrorCodeHttpStatus(String name, BizException exception,
                                                       BiFunction<BizException, HttpServletResponse, AjaxJson<?>> handle) {
        request(true);

        AjaxJson<?> result = handle.apply(exception, response);

        assertEquals(exception.getHttpStatus(), response.getStatus());
        assertEquals(exception.getCode(), result.getCode());
    }

    static Stream<Arguments> bizExceptionHandlers() {
        GlobalExceptionHandler h = new GlobalExceptionHandler();
        return Stream.of(
                handlerCase("BizException", new BizException(ErrorCode.BIZ_CONFLICT),
                        (e, r) -> h.bizException(e, r)),
                handlerCase("ForbiddenAccessException", new ForbiddenAccessException(ErrorCode.BIZ_SHORT_LINK_EXPIRED),
                        (e, r) -> h.forbiddenAccessException((ForbiddenAccessException) e, r)),
                handlerCase("NotFoundAccessException", new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST),
                        (e, r) -> h.notFoundAccessException((NotFoundAccessException) e, r)),
                handlerCase("ErrorPageBizException", new ErrorPageBizException(ErrorCode.BIZ_SSO_AUTH_TRANSACTION_INVALID),
                        (e, r) -> h.errorPageBizException((ErrorPageBizException) e, r)),
                handlerCase("APIHttpRequestBizException", new APIHttpRequestBizException(ErrorCode.BIZ_BAD_REQUEST,
                                "http://x/y", 400, "bad request", null),
                        (e, r) -> h.apiHttpRequestBizException((APIHttpRequestBizException) e, r)),
                handlerCase("FilePathSecurityBizException", new FilePathSecurityBizException("/../etc"),
                        (e, r) -> h.filePathSecurityBizException((FilePathSecurityBizException) e, r)),
                handlerCase("StorageSourceFileForbiddenAccessBizException", new StorageSourceFileForbiddenAccessBizException(3, "/a"),
                        (e, r) -> h.storageSourceFileForbiddenAccessBizException((StorageSourceFileForbiddenAccessBizException) e, r)),
                handlerCase("StorageSourceIllegalOperationBizException", new StorageSourceIllegalOperationBizException(3, "upload", "上传"),
                        (e, r) -> h.storageSourceIllegalOperationBizException((StorageSourceIllegalOperationBizException) e, r)),
                handlerCase("CorsBizException", new CorsBizException("来源不允许", null),
                        (e, r) -> h.corsBizException((CorsBizException) e, r)),
                handlerCase("GetPreviewTextContentBizException", new GetPreviewTextContentBizException("http://x", null),
                        (e, r) -> h.getPreviewTextContentBizException((GetPreviewTextContentBizException) e, r)),
                handlerCase("InitializeStorageSourceBizException", new InitializeStorageSourceBizException("认证失败", 7),
                        (e, r) -> h.initializeStorageSourceBizException((InitializeStorageSourceBizException) e, r)));
    }

    private static Arguments handlerCase(String name, BizException exception,
                                         BiFunction<BizException, HttpServletResponse, AjaxJson<?>> handle) {
        return Arguments.of(name, exception, handle);
    }

    @Test
    @DisplayName("预览文本内容失败只返回固定提示，不暴露异常原因")
    void getPreviewTextContentBizException_hidesCause() {
        AjaxJson<String> result = handler.getPreviewTextContentBizException(
                new GetPreviewTextContentBizException("http://internal/file", new IllegalStateException("内部细节")), response);

        assertEquals("预览文件内容失败, 请联系管理员.", result.getMsg());
    }

    @Test
    @DisplayName("存储源初始化失败消息带固定前缀")
    void initializeStorageSourceBizException_prefixesMessage() {
        AjaxJson<String> result = handler.initializeStorageSourceBizException(
                new InitializeStorageSourceBizException("认证失败", 7), response);

        assertEquals("存储源初始化失败：认证失败", result.getMsg());
    }

    @Test
    @DisplayName("第三方 API、上传失败与系统异常返回异常自带的错误码和消息")
    void apiAndSystemExceptions_returnOwnCodeAndMessage() {
        APIHttpRequestBizException api = new APIHttpRequestBizException(ErrorCode.SYSTEM_ERROR, "http://x/y?token=1",
                502, "bad gateway", null);
        AjaxJson<String> apiResult = handler.apiHttpRequestBizException(api, response);
        assertEquals(ErrorCode.SYSTEM_ERROR.getCode(), apiResult.getCode());
        assertEquals(api.getMessage(), apiResult.getMsg());

        SystemException system = new SystemException("磁盘已满");
        assertEquals("磁盘已满", handler.systemException(system).getMsg());

        UploadFileFailSystemException upload = new UploadFileFailSystemException("s3", "/a.txt", 10L, 500, "err");
        AjaxJson<String> uploadResult = handler.uploadFileFailSystemException(upload);
        assertEquals(upload.getMessage(), uploadResult.getMsg());
        assertEquals(upload.getCode(), uploadResult.getCode());
    }

    @Test
    @DisplayName("文件不存在返回文件不存在错误码和提示")
    void fileNotFound_returnsFileNotExistError() {
        AjaxJson<String> result = handler.fileNotFound();

        assertEquals(ErrorCode.BIZ_FILE_NOT_EXIST.getCode(), result.getCode());
        assertEquals(ErrorCode.BIZ_FILE_NOT_EXIST.getMessage(), result.getMsg());
    }

    @Test
    @DisplayName("校验异常把字段错误汇总为字段到提示的映射")
    void handleValidException_collectsFieldErrors() throws Exception {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "target");
        bindingResult.addError(new FieldError("target", "name", "名称不能为空"));
        bindingResult.addError(new FieldError("target", "age", "年龄必须为正数"));

        AjaxJson<Map<String, String>> fromBind = handler.handleValidException(new BindException(bindingResult));
        AjaxJson<Map<String, String>> fromMethodArgument = handler.handleValidException(
                new MethodArgumentNotValidException(
                        new MethodParameter(GlobalExceptionHandlerTest.class.getDeclaredMethod("request", boolean.class), -1),
                        bindingResult));

        Map<String, String> expected = Map.of("name", "名称不能为空", "age", "年龄必须为正数");
        assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), fromBind.getCode());
        assertEquals(expected, fromBind.getData());
        assertEquals(expected, fromMethodArgument.getData());
    }

    @Test
    @DisplayName("兜底处理器：客户端中断连接不产生响应")
    void extraExceptionHandler_clientAbortReturnsNull() {
        assertNull(handler.extraExceptionHandler(new RuntimeException("包装", new ClientAbortException("断开")), response));
    }

    @ParameterizedTest(name = "包装异常={0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("异步响应不可用时结束处理，不生成响应体")
    void extraExceptionHandler_asyncResponseNotUsableReturnsNull(boolean wrapped) {
        Exception exception = new AsyncRequestNotUsableException("异步响应写入失败", new IOException("Broken pipe"));
        if (wrapped) {
            exception = new RuntimeException("异步请求处理失败", exception);
        }

        assertNull(handler.extraExceptionHandler(exception, response));
    }

    @Test
    @DisplayName("普通 IO 异常仍生成系统错误响应")
    void extraExceptionHandler_otherIoFailureReturnsError() {
        AjaxJson<?> result = handler.extraExceptionHandler(new IOException("本地文件读取失败"), response);

        assertEquals(ErrorCode.SYSTEM_ERROR.getCode(), result.getCode());
    }

    @Test
    @DisplayName("兜底处理器：原因链中的 BizException 按其错误码、状态码和消息返回")
    void extraExceptionHandler_nestedBizExceptionRespondsAsBizException() {
        BizException cause = new BizException(ErrorCode.BIZ_CONFLICT, "业务失败");

        AjaxJson<?> result = handler.extraExceptionHandler(new RuntimeException("外层", cause), response);

        assertEquals(cause.getHttpStatus(), response.getStatus());
        assertEquals(cause.getCode(), result.getCode());
        assertEquals("业务失败", result.getMsg());
    }

    @Test
    @DisplayName("兜底处理器：SQLite 锁冲突返回繁忙提示，其他 SQLite 错误返回原消息")
    void extraExceptionHandler_sqliteLockedVersusOtherSqliteError() {
        SQLiteException locked = new SQLiteException("[SQLITE_BUSY] database is locked", SQLiteErrorCode.SQLITE_BUSY);
        SQLiteException other = new SQLiteException("[SQLITE_CORRUPT] malformed", SQLiteErrorCode.SQLITE_CORRUPT);

        assertEquals("数据库繁忙，请稍后再试", handler.extraExceptionHandler(new RuntimeException("包装", locked), response).getMsg());
        assertEquals(503, response.getStatus());

        MockHttpServletResponse otherResponse = new MockHttpServletResponse();
        assertEquals("包装", handler.extraExceptionHandler(new RuntimeException("包装", other), otherResponse).getMsg());
        assertEquals(500, otherResponse.getStatus());
    }

    @Test
    @DisplayName("兜底处理器：只检查原因链前 10 层")
    void extraExceptionHandler_causeSearchDepthLimit() {
        SQLiteException locked = new SQLiteException("database is locked", SQLiteErrorCode.SQLITE_BUSY);

        Exception tenthLevel = wrapTimes(locked, 9);
        Exception eleventhLevel = wrapTimes(locked, 10);

        assertEquals("数据库繁忙，请稍后再试", handler.extraExceptionHandler(tenthLevel, response).getMsg());
        assertEquals("wrapper", handler.extraExceptionHandler(eleventhLevel, new MockHttpServletResponse()).getMsg());
    }

    @Test
    @DisplayName("兜底处理器：裸 Exception 不暴露内部消息，其他异常返回自身消息")
    void extraExceptionHandler_plainExceptionHidesMessage() {
        assertEquals("系统异常, 请联系管理员", handler.extraExceptionHandler(new Exception("内部细节"), response).getMsg());
        assertEquals("boom", handler.extraExceptionHandler(new IllegalStateException("boom"), new MockHttpServletResponse()).getMsg());
    }

    private static Exception wrapTimes(Throwable cause, int times) {
        Exception current = new RuntimeException("wrapper", cause);
        for (int i = 1; i < times; i++) {
            current = new RuntimeException("wrapper", current);
        }
        return current;
    }

    @RestController
    static class RequestBindingController {

        @GetMapping("/required-sign")
        String requiredSign(@RequestParam String sign) {
            return sign;
        }

        @PostMapping("/enum-body")
        String enumBody(@RequestBody java.util.Map<String, Mode> body) {
            return body.get("mode").name();
        }

        @GetMapping("/page")
        int page(@RequestParam int page) {
            return page;
        }

        enum Mode {

            ALLOW

        }

    }

    @RestController
    static class PermissionDeniedController {

        @GetMapping("/permission-denied")
        void denied() {
            throw new StorageSourceIllegalOperationBizException(5, FileOperatorTypeEnum.UPLOAD_OVERWRITE.getValue(), FileOperatorTypeEnum.UPLOAD_OVERWRITE.getName());
        }

    }

    private MockHttpServletRequest request(boolean axios) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (axios) {
            request.addHeader(ZFileHttpHeaderConstant.AXIOS_REQUEST, "true");
        }
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, response));
        return request;
    }

}