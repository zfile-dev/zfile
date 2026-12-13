package im.zhaojun.zfile.module.link.controller;

import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.config.spring.DynamicRequestMappingRegistry;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.link.service.FileLinkCreationService;
import im.zhaojun.zfile.core.util.RequestHolder;
import im.zhaojun.zfile.core.util.SpringMvcUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.config.model.entity.SystemConfig;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.link.model.request.BatchGenerateLinkRequest;
import im.zhaojun.zfile.module.link.model.result.BatchGenerateLinkResponse;
import im.zhaojun.zfile.module.link.service.LinkDownloadService;
import im.zhaojun.zfile.module.link.service.WechatBrowserGuideService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;

import java.io.IOException;
import java.lang.reflect.Method;
import java.util.List;

/**
 * 路径直链接口
 *
 * @author zhaojun
 */
@Tag(name = "路径直链")
@ApiSort(5)
@Controller
@Slf4j
@RequiredArgsConstructor
public class DirectLinkController {

    private final FileLinkCreationService operations;

    private final LinkDownloadService linkDownloadService;

    private final WechatBrowserGuideService wechatBrowserGuideService;

    private final SystemConfigService systemConfigService;

    private final DynamicRequestMappingRegistry dynamicRequestMappingRegistry;

    public static final String DIRECT_LINK_SUFFIX_PATH = "/{storageKey}/**";

    @EventListener(ApplicationReadyEvent.class)
    public void init() throws NoSuchMethodException {
        String directLinkPrefix = systemConfigService.getSystemConfig().getDirectLinkPrefix();
        Method directLinkMethod = DirectLinkController.class.getMethod("directLink", String.class);
        RequestMappingInfo requestMappingInfo = RequestMappingInfo.paths(directLinkPrefix + DIRECT_LINK_SUFFIX_PATH).build();
        dynamicRequestMappingRegistry.register(SystemConfig.DIRECT_LINK_PREFIX_NAME, requestMappingInfo, this, directLinkMethod);
    }

    /**
     * 路径直链下载入口, 按 URL 中的存储源 key 和文件路径交由 {@link LinkDownloadService} 处理下载.
     *
     * @param   storageKey
     *          存储源 key
     *
     * @return  文件下载响应, 微信内置浏览器访问时返回引导页
     */
    public ResponseEntity<?> directLink(@PathVariable("storageKey") String storageKey) throws IOException {
        HttpServletRequest request = RequestHolder.getRequest();
        if (wechatBrowserGuideService.shouldInterceptForWechat(request)) {
            return wechatBrowserGuideService.buildGuideResponse(request, true);
        }

        String filePath = SpringMvcUtils.getExtractPathWithinPattern();

        if (StringUtils.isNotEmpty(filePath) && filePath.charAt(0) != StringUtils.SLASH_CHAR) {
            filePath = StringUtils.SLASH + filePath;
        }

        return linkDownloadService.handleDirectLink(storageKey, filePath);
    }

    @PostMapping("/api/path-link/batch/generate")
    @ResponseBody
    @ApiOperationSupport(order = 1)
    @Operation(summary = "生成路径直链", description ="对指定存储源的某文件路径生成路径直链")
    public AjaxJson<List<BatchGenerateLinkResponse>> generatorPathLink(@RequestBody @Valid BatchGenerateLinkRequest batchGenerateLinkRequest) {
        return AjaxJson.getSuccessData(operations.generatorPathLink(batchGenerateLinkRequest));
    }

}