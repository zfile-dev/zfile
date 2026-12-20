package im.zhaojun.zfile.module.link.aspect;

import im.zhaojun.zfile.core.util.CollectionUtils;
import im.zhaojun.zfile.core.util.SpringMvcUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.link.model.enums.RefererTypeEnum;
import im.zhaojun.zfile.module.storage.annotation.RefererCheck;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;

import java.util.Collection;
import java.util.List;

/**
 * 对标注 {@link RefererCheck} 的方法校验 Referer 防盗链规则。
 *
 * @author zhaojun
 */
@Aspect
@Component
@Slf4j
@RequiredArgsConstructor
public class RefererCheckAspect {

    private final HttpServletRequest httpServletRequest;

    private final HttpServletResponse httpServletResponse;

    private final SystemConfigService systemConfigService;

    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    /**
     * 校验 referer 防盗链.
     *
     * @param   point
     *          连接点
     *
     * @return  方法运行结果
     */
    @Around(value = "@annotation(im.zhaojun.zfile.module.storage.annotation.RefererCheck)")
    public Object around(ProceedingJoinPoint point) throws Throwable {
        SystemConfigDTO systemConfig = systemConfigService.getSystemConfig();
        RefererTypeEnum refererType = systemConfig.getRefererType();

        if (refererType == RefererTypeEnum.OFF) {
            return point.proceed();
        }

        String referer = httpServletRequest.getHeader(HttpHeaders.REFERER);
        String requestUrl = httpServletRequest.getRequestURI();

        String forbiddenUrl = systemConfigService.getForbiddenUrl();

        Boolean refererAllowEmpty = systemConfig.getRefererAllowEmpty();
        if (!refererAllowEmpty && StringUtils.isEmpty(referer)) {
            if (log.isDebugEnabled()) {
                log.debug("请求路径 {}, referer 不允许为空，当前请求 referer 为空，禁止访问.", requestUrl);
            }
            SpringMvcUtils.redirectToErrorPage(httpServletResponse, forbiddenUrl);
            return null;
        } else if (refererAllowEmpty && StringUtils.isEmpty(referer)) {
            return point.proceed();
        }

        String refererValue = systemConfig.getRefererValue();
        List<String> refererValueList = StringUtils.splitLines(refererValue);

        if (refererType == RefererTypeEnum.WHITE_LIST && containsPathMatcher(refererValueList, referer) == null) {
            if (log.isDebugEnabled()) {
                log.debug("请求路径 {}, referer 为白名单模式，当前请求 referer {} 未在白名单中，禁止访问.", requestUrl, referer);
            }
            SpringMvcUtils.redirectToErrorPage(httpServletResponse, forbiddenUrl);
            return null;
        }

        if (refererType == RefererTypeEnum.BLACK_LIST && containsPathMatcher(refererValueList, referer) != null) {
            if (log.isDebugEnabled()) {
                log.debug("请求路径 {}, referer 为黑名单模式，当前请求 referer {} 在黑名单中，禁止访问.", requestUrl, referer);
            }

            SpringMvcUtils.redirectToErrorPage(httpServletResponse, forbiddenUrl);
            return null;
        }

        return point.proceed();
    }

    /**
     * 校验 value 是否在 Ant 表达式列表中.
     *
     * @param   patternList
     *          Ant 表达式列表
     *
     * @param   value
     *          要校验的值
     *
     * @return  返回匹配到的规则项，如果没有匹配到，则返回 null.
     */
    public String containsPathMatcher(Collection<String> patternList, String value) {
        if (CollectionUtils.isEmpty(patternList)) {
            return null;
        }

        for (String pattern : patternList) {
            if (pathMatcher.match(pattern, value)) {
                return pattern;
            }
        }

        return null;
    }

}