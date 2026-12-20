package im.zhaojun.zfile.core.exception;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.exception.NotRoleException;
import im.zhaojun.zfile.core.exception.biz.*;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.ErrorPageBizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.exception.status.ForbiddenAccessException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.core.exception.system.UploadFileFailSystemException;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.RequestHolder;
import im.zhaojun.zfile.core.util.SpringMvcUtils;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.catalina.connector.ClientAbortException;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.ResponseEntity;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.sqlite.SQLiteException;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 全局异常处理
 *
 * @author zhaojun
 */
@ControllerAdvice
@Slf4j
@Order(1)
public class GlobalExceptionHandler {

    private static final int MAX_FIND_CAUSE_EXCEPTION_DEPTH = 10;

    @Resource
    private ErrorPageUrlProvider errorPageUrlProvider;

    @Resource
    private SpaFallbackRenderer spaFallbackRenderer;

    // ---------------------- status exception start ----------------------

    @ExceptionHandler(value = {
            NotRoleException.class
    })
    @ResponseBody
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public AjaxJson<?> forbiddenAccessException() {
        return jsonOrRedirect(AjaxJson::getForbiddenResult, () -> errorPageUrlProvider.getForbiddenUrl());
    }

    @ExceptionHandler(value = ForbiddenAccessException.class)
    @ResponseBody
    public AjaxJson<?> forbiddenAccessException(ForbiddenAccessException e, HttpServletResponse response) {
        response.setStatus(e.getHttpStatus());
        return jsonOrRedirect(() -> AjaxJson.getError(e.getCode(), e.getMessage()),
                () -> errorPageUrlProvider.getForbiddenUrl(e.getCode(), e.getMessage()));
    }

    @ExceptionHandler(value = NotFoundAccessException.class)
    @ResponseBody
    public AjaxJson<?> notFoundAccessException(NotFoundAccessException e, HttpServletResponse response) {
        response.setStatus(e.getHttpStatus());
        return jsonOrRedirect(() -> AjaxJson.getError(e.getCode(), e.getMessage()),
                () -> errorPageUrlProvider.getNotFoundUrl(e.getCode(), e.getMessage()));
    }

    /**
     * 资源未找到时返回前端首页, 由 {@link SpaFallbackRenderer} 渲染.
     *
     * @return  前端首页 HTML
     */
    @ExceptionHandler(value = NoResourceFoundException.class)
    @ResponseBody
    public ResponseEntity<String> notFoundAccessException() {
        return spaFallbackRenderer.render();
    }

    // ---------------------- status exception end ----------------------

    // ---------------------- biz exception start ----------------------

    @ExceptionHandler(value = APIHttpRequestBizException.class)
    @ResponseBody
    public AjaxJson<String> apiHttpRequestBizException(APIHttpRequestBizException e, HttpServletResponse response) {
        log.warn("请求第三方 API 异常, 请求地址: {}, 响应码: {}, 响应摘要: {}",
                LogSanitizer.sanitize(e.getUrl()), e.getResponseCode(), LogSanitizer.summarize(e.getResponseBody()));
        return bizException(e, response);
    }

    @ExceptionHandler(value = FilePathSecurityBizException.class)
    @ResponseBody
    public AjaxJson<String> filePathSecurityBizException(FilePathSecurityBizException e, HttpServletResponse response) {
        log.warn("获取文件路径存在安全风险, 文件路径: {}", e.getPath());
        return bizException(e, response);
    }

    @ExceptionHandler(value = GetPreviewTextContentBizException.class)
    @ResponseBody
    public AjaxJson<String> getPreviewTextContentBizException(GetPreviewTextContentBizException e,
                                                              HttpServletResponse response) {
        log.warn("获取预览文件内容失败, 文件 url: {}", LogSanitizer.sanitize(e.getUrl()), e);
        response.setStatus(e.getHttpStatus());
        return new AjaxJson<>(e.getCode(), "预览文件内容失败, 请联系管理员.");
    }

    @ExceptionHandler(value = InitializeStorageSourceBizException.class)
    @ResponseBody
    public AjaxJson<String> initializeStorageSourceBizException(InitializeStorageSourceBizException e,
                                                                HttpServletResponse response) {
        log.error("存储源初始化失败, 存储源 ID: {}.", e.getStorageId(), e);
        response.setStatus(e.getHttpStatus());
        return new AjaxJson<>(e.getCode(), "存储源初始化失败：" + e.getMessage());
    }

    @ExceptionHandler(value = StorageSourceFileForbiddenAccessBizException.class)
    @ResponseBody
    public AjaxJson<String> storageSourceFileForbiddenAccessBizException(StorageSourceFileForbiddenAccessBizException e,
                                                                         HttpServletResponse response) {
        log.warn("尝试访问不被授权的文件/目录, 存储源 ID: {}: 目录: {}", e.getStorageId(), e.getPath());
        return bizException(e, response);
    }

    @ExceptionHandler(value = StorageSourceIllegalOperationBizException.class)
    @ResponseBody
    public AjaxJson<String> storageSourceIllegalOperationBizException(StorageSourceIllegalOperationBizException e,
                                                                      HttpServletResponse response) {
        log.warn("存储源非法或未授权的操作, 存储源 ID: {}, 操作类型: {}", e.getStorageId(), e.getAction());
        return bizException(e, response);
    }

    @ExceptionHandler(value = CorsBizException.class)
    @ResponseBody
    public AjaxJson<String> corsBizException(CorsBizException e, HttpServletResponse response) {
        log.warn("跨域异常:", e);
        return bizException(e, response);
    }

    @ExceptionHandler(value = ErrorPageBizException.class)
    @ResponseBody
    public AjaxJson<?> errorPageBizException(ErrorPageBizException e, HttpServletResponse response) {
        response.setStatus(e.getHttpStatus());
        return jsonOrRedirect(() -> AjaxJson.getError(e.getCode(), e.getMessage()),
                () -> errorPageUrlProvider.getErrorPageUrl(e.getCode(), e.getMessage()));
    }

    @ExceptionHandler(value = BizException.class)
    @ResponseBody
    public AjaxJson<String> bizException(BizException e, HttpServletResponse response) {
        response.setStatus(e.getHttpStatus());
        return new AjaxJson<>(e.getCode(), e.getMessage());
    }

    // ---------------------- biz exception end ----------------------

    // ---------------------- system exception start ----------------------

    @ExceptionHandler(value = UploadFileFailSystemException.class)
    @ResponseBody
    @ResponseStatus
    public AjaxJson<String> uploadFileFailSystemException(UploadFileFailSystemException e) {
        log.warn("上传文件失败, 存储类型: {}, 上传路径: {}, 输入流可用字节数: {}, 响应码: {}, 响应摘要: {}",
                e.getStorageType(), e.getUploadPath(), e.getInputStreamAvailable(),
                e.getResponseCode(), LogSanitizer.summarize(e.getResponseBody()));
        return new AjaxJson<>(e.getCode(), e.getMessage());
    }

    @ExceptionHandler(value = SystemException.class)
    @ResponseBody
    @ResponseStatus
    public AjaxJson<?> systemException(SystemException e) {
        return new AjaxJson<>(e.getCode(), e.getMessage());
    }

    // ---------------------- system exception end ----------------------

    // ---------------------- common exception start ----------------------

    @ExceptionHandler(MissingServletRequestParameterException.class)
    @ResponseBody
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public AjaxJson<?> missingRequestParameter(MissingServletRequestParameterException exception) {
        return AjaxJson.getError(ErrorCode.BIZ_BAD_REQUEST.getCode(), "缺少请求参数: " + exception.getParameterName());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseBody
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public AjaxJson<?> unreadableRequestBody(HttpMessageNotReadableException exception) {
        log.warn("请求体解析失败: {}", LogSanitizer.sanitize(exception.getMessage()));
        return AjaxJson.getError(ErrorCode.BIZ_BAD_REQUEST.getCode(), "请求体格式或字段值不合法");
    }

    @ExceptionHandler(value = {MethodArgumentNotValidException.class, BindException.class})
    @ResponseBody
    @ResponseStatus(code = HttpStatus.BAD_REQUEST)
    public AjaxJson<Map<String, String>> handleValidException(BindException e) {
        Map<String, String> errorMap = new HashMap<>(16);
        for (FieldError fieldError : e.getBindingResult().getFieldErrors()) {
            errorMap.put(fieldError.getField(), fieldError.getDefaultMessage());
        }
        return new AjaxJson<>(ErrorCode.BIZ_BAD_REQUEST.getCode(), ErrorCode.BIZ_BAD_REQUEST.getMessage(), errorMap);
    }

    @ExceptionHandler({FileNotFoundException.class})
    @ResponseBody
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public AjaxJson<String> fileNotFound() {
        return new AjaxJson<>(ErrorCode.BIZ_FILE_NOT_EXIST.getCode(), ErrorCode.BIZ_FILE_NOT_EXIST.getMessage());
    }


    /**
     * 登录异常拦截器
     */
    @ExceptionHandler(NotLoginException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    @ResponseBody
    public AjaxJson<?> handleNotLoginException(NotLoginException e) {
        return jsonOrRedirect(AjaxJson::getUnauthorizedResult, () -> errorPageUrlProvider.getLoginUrl());
    }

    /**
     * 兜底处理器. Spring MVC 的请求错误（请求方法、Content-Type、参数类型不匹配等）按其自带状态码返回，
     * 原因链中的业务异常按业务异常返回，其余为 500.
     */
    @ExceptionHandler
    @ResponseBody
    public AjaxJson<?> extraExceptionHandler(Exception e, HttpServletResponse response) {
        int requestErrorStatus = requestErrorStatus(e);
        if (requestErrorStatus > 0 && requestErrorStatus < HttpStatus.INTERNAL_SERVER_ERROR.value()) {
            log.warn("请求无法处理, status: {}, message: {}", requestErrorStatus, LogSanitizer.sanitize(e.getMessage()));
            response.setStatus(requestErrorStatus);
            return AjaxJson.getError(requestErrorCode(requestErrorStatus).getCode(), e.getMessage());
        }
        response.setStatus(requestErrorStatus > 0 ? requestErrorStatus : HttpStatus.INTERNAL_SERVER_ERROR.value());

        ExceptionClassification classification = classify(e);
        switch (classification.type()) {
            case IGNORE_EXCEPTION -> {
                return null;
            }
            case BIZ_EXCEPTION -> {
                log.warn(e.getMessage());
                return bizException(classification.bizException(), response);
            }
            case SPECIFY_MESSAGE_EXCEPTION -> {
                log.error("发生异常: {}", classification.message(), e);
                response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
                return AjaxJson.getError(classification.message());
            }
            case OTHER -> log.error(e.getMessage(), e);
        }

        if (e.getClass() == Exception.class) {
            return AjaxJson.getError("系统异常, 请联系管理员");
        } else {
            return AjaxJson.getError(e.getMessage());
        }
    }

    /**
     * Ajax 请求直接返回 JSON；只接受 SSE 的请求只返回状态码；浏览器直接访问时重定向到前端错误页，重定向失败时退回 JSON。
     */
    private AjaxJson<?> jsonOrRedirect(Supplier<AjaxJson<?>> jsonResult, Supplier<String> redirectUrl) {
        if (acceptsEventStreamOnly(RequestHolder.getRequest())) {
            return null;
        }
        if (RequestHolder.isAxiosRequest()) {
            return jsonResult.get();
        }
        try {
            SpringMvcUtils.redirectToErrorPage(RequestHolder.getResponse(), redirectUrl.get());
        } catch (IOException ex) {
            return jsonResult.get();
        }
        return null;
    }

    /**
     * 判断请求是否只接受 SSE（如浏览器原生 EventSource 发出的 Accept: text/event-stream）。这类请求无法协商出 JSON，
     * 返回 AjaxJson 会使异常处理失败、原异常抛给容器；重定向到的错误页也无法被 SSE 客户端解析。
     *
     * @param   request
     *          当前请求
     * @return  Accept 包含 text/event-stream 且不接受 application/json 时返回 true，Accept 缺失或格式无效时返回 false
     */
    private static boolean acceptsEventStreamOnly(HttpServletRequest request) {
        List<MediaType> acceptTypes;
        try {
            acceptTypes = MediaType.parseMediaTypes(request.getHeader(HttpHeaders.ACCEPT));
        } catch (InvalidMediaTypeException e) {
            return false;
        }
        return acceptTypes.stream().anyMatch(MediaType.TEXT_EVENT_STREAM::equalsTypeAndSubtype)
                && acceptTypes.stream().noneMatch(MediaType.APPLICATION_JSON::isCompatibleWith);
    }

    /**
     * @return  Spring MVC 请求错误的状态码，其他异常返回 0
     */
    private static int requestErrorStatus(Exception e) {
        if (e instanceof ErrorResponse errorResponse) {
            return errorResponse.getStatusCode().value();
        }
        // 参数类型不匹配未实现 ErrorResponse，Spring 默认按 400 处理。
        if (e instanceof TypeMismatchException) {
            return HttpStatus.BAD_REQUEST.value();
        }
        return 0;
    }

    private static ErrorCode requestErrorCode(int status) {
        return switch (status) {
            case 404 -> ErrorCode.BIZ_NOT_FOUND;
            case 405 -> ErrorCode.BIZ_METHOD_NOT_ALLOWED;
            default -> ErrorCode.BIZ_BAD_REQUEST;
        };
    }

    private static ExceptionClassification classify(Exception e) {
        int findCauseCount = 0;
        Throwable cause = e;
        do {
            if (cause instanceof BizException bizException) {
                return new ExceptionClassification(ExceptionType.BIZ_EXCEPTION, null, bizException);
            } else if (cause instanceof ClientAbortException || cause instanceof AsyncRequestNotUsableException) {
                return new ExceptionClassification(ExceptionType.IGNORE_EXCEPTION, null, null);
            } else if (cause instanceof SQLiteException && cause.getMessage() != null && cause.getMessage().contains("database is locked")) {
                return new ExceptionClassification(ExceptionType.SPECIFY_MESSAGE_EXCEPTION, "数据库繁忙，请稍后再试", null);
            }
            cause = cause.getCause();
            findCauseCount++;
        } while (cause != null && findCauseCount < MAX_FIND_CAUSE_EXCEPTION_DEPTH);

        return new ExceptionClassification(ExceptionType.OTHER, null, null);
    }

    /**
     * @param   message
     *          仅 {@link ExceptionType#SPECIFY_MESSAGE_EXCEPTION} 时返回给前端的提示
     * @param   bizException
     *          仅 {@link ExceptionType#BIZ_EXCEPTION} 时为原因链中的业务异常
     */
    private record ExceptionClassification(ExceptionType type, String message, BizException bizException) {

    }

    enum ExceptionType {

        /**
         * 忽略打印异常信息和堆栈信息
         */
        IGNORE_EXCEPTION,

        /**
         * 原因链中有业务异常，仅打印异常信息，按业务异常返回
         */
        BIZ_EXCEPTION,

        /**
         * 不打印堆栈信息，但指定异常信息
         */
        SPECIFY_MESSAGE_EXCEPTION,

        /**
         * 其他异常, 打印异常信息和堆栈信息
         */
        OTHER;

    }

}