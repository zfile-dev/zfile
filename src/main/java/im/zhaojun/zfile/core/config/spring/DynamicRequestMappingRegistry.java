package im.zhaojun.zfile.core.config.spring;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 运行时注册与替换请求映射，供路径由系统设置决定的接口（直链前缀、安全登录入口）使用。
 *
 * @author zhaojun
 */
@Slf4j
@Component
public class DynamicRequestMappingRegistry {

    private final RequestMappingHandlerMapping requestMappingHandlerMapping;

    private final Map<String, Registration> registrations = new ConcurrentHashMap<>();

    public DynamicRequestMappingRegistry(RequestMappingHandlerMapping requestMappingHandlerMapping) {
        this.requestMappingHandlerMapping = requestMappingHandlerMapping;
    }

    /**
     * 注册映射并按 key 记录处理器，之后可用同一 key 替换路径。
     *
     * @param   key
     *          映射标识，同一 key 后注册的覆盖先注册的记录
     *
     * @param   requestMappingInfo
     *          请求映射
     *
     * @param   handler
     *          处理器对象，须传容器代理对象，切面才会生效
     *
     * @param   method
     *          处理方法
     */
    public void register(String key, RequestMappingInfo requestMappingInfo, Object handler, Method method) {
        requestMappingHandlerMapping.registerMapping(requestMappingInfo, handler, method);
        registrations.put(key, new Registration(requestMappingInfo, handler, method));
    }

    /**
     * 注销 key 对应的旧映射并以原处理器注册新映射；key 未注册过时只记录告警，不注册新映射。
     *
     * @param   key
     *          映射标识
     *
     * @param   requestMappingInfo
     *          新的请求映射
     */
    public void update(String key, RequestMappingInfo requestMappingInfo) {
        synchronized (key.intern()) {
            Registration registration = registrations.get(key);
            if (registration == null) {
                log.warn("尝试更新未注册的动态请求映射, key: {}", key);
                return;
            }
            requestMappingHandlerMapping.unregisterMapping(registration.requestMappingInfo());
            requestMappingHandlerMapping.registerMapping(requestMappingInfo, registration.handler(), registration.method());
            registrations.put(key, new Registration(requestMappingInfo, registration.handler(), registration.method()));
        }
    }

    private record Registration(RequestMappingInfo requestMappingInfo, Object handler, Method method) {
    }

}