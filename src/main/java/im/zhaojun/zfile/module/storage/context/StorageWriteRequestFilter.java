package im.zhaojun.zfile.module.storage.context;

import im.zhaojun.zfile.module.storage.tus.TusUploadConstant;
import jakarta.servlet.Filter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.stereotype.Component;

/** 让目录密码校验、冲突预检和最终写入在同一 HTTP 请求中共用访问根。 */
@Component
public class StorageWriteRequestFilter extends FilterRegistrationBean<Filter> {

    public StorageWriteRequestFilter() {
        setFilter((request, response, chain) -> {
            try (StorageAccessScope ignored = StorageAccessScope.open()) {
                chain.doFilter(request, response);
            }
        });
        addUrlPatterns("/api/file/operator/*", "/file/upload/*", TusUploadConstant.DEFAULT_UPLOAD_URI + "/*");
    }

}