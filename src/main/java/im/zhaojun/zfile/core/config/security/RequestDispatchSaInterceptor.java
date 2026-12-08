package im.zhaojun.zfile.core.config.security;

import cn.dev33.satoken.fun.SaParamFunction;
import cn.dev33.satoken.interceptor.SaInterceptor;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 只在请求首次派发时执行鉴权的 Sa-Token 拦截器。
 *
 * <p>Sa-Token 上下文过滤器只在 REQUEST 派发时写入上下文，SSE、CompletableFuture 等异步结果派发（ASYNC）时
 * 上下文为空，此时读取会话会抛出 SaTokenContextException。ASYNC 派发只由容器为已通过首次鉴权、
 * 已开启异步处理的同一请求发起，客户端无法直接构造，因此跳过鉴权。</p>
 *
 * @author zhaojun
 */
public class RequestDispatchSaInterceptor extends SaInterceptor {

    public RequestDispatchSaInterceptor() {
    }

    public RequestDispatchSaInterceptor(SaParamFunction<Object> auth) {
        super(auth);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        if (request.getDispatcherType() == DispatcherType.ASYNC) {
            return true;
        }
        return super.preHandle(request, response, handler);
    }

}