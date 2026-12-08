package im.zhaojun.zfile.module.config.service;

import im.zhaojun.zfile.core.exception.ErrorPageUrlProvider;
import im.zhaojun.zfile.core.util.StringUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 错误页/跳转地址提供者实现, 委托系统设置基于前端站点域名构造各错误页地址.
 *
 * @author zhaojun
 */
@Component
@RequiredArgsConstructor
public class ErrorPageUrlProviderImpl implements ErrorPageUrlProvider {

    private final SystemConfigService systemConfigService;

    @Override
    public String getForbiddenUrl() {
        return systemConfigService.getForbiddenUrl();
    }

    @Override
    public String getForbiddenUrl(String code, String message) {
        return systemConfigService.getForbiddenUrl(code, message);
    }

    @Override
    public String getNotFoundUrl(String code, String message) {
        return systemConfigService.getNotFoundUrl(code, message);
    }

    @Override
    public String getErrorPageUrl(String code, String message) {
        return systemConfigService.getErrorPageUrl(code, message);
    }

    @Override
    public String getLoginUrl() {
        String domain = systemConfigService.getRealFrontDomain();
        if (StringUtils.isBlank(domain)) {
            domain = "";
        }
        return StringUtils.concat(domain, "/login");
    }

}