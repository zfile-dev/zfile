package im.zhaojun.zfile.core.exception;

import org.springframework.http.ResponseEntity;

/**
 * SPA 回退页面渲染器, 由配置模块提供实现, 供全局异常处理器在资源未找到时渲染前端首页,
 * 解决 vue history 模式直接访问路由 404 的问题.
 *
 * @author zhaojun
 */
public interface SpaFallbackRenderer {

    /**
     * 渲染前端首页 HTML.
     *
     * @return  首页 HTML 响应
     */
    ResponseEntity<String> render();

}