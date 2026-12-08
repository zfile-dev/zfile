package im.zhaojun.zfile.module.link.controller;

import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.config.spring.DynamicRequestMappingRegistry;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.RequestHolder;
import im.zhaojun.zfile.core.util.SpringMvcUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.config.model.entity.SystemConfig;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.link.model.request.BatchGenerateLinkRequest;
import im.zhaojun.zfile.module.link.model.result.BatchGenerateLinkResponse;
import im.zhaojun.zfile.module.link.service.LinkDownloadService;
import im.zhaojun.zfile.module.link.service.WechatBrowserGuideService;
import im.zhaojun.zfile.module.link.util.LinkKeyUtils;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.service.StoragePermissionService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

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

    private final LinkDownloadService linkDownloadService;

    private final WechatBrowserGuideService wechatBrowserGuideService;

    private final SystemConfigService systemConfigService;

    private final DynamicRequestMappingRegistry dynamicRequestMappingRegistry;

    private final StorageSourceResolver storageSourceResolver;

    private final AuditLogService auditLogService;

    private final StoragePermissionService storagePermissionService;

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
        storagePermissionService.check(batchGenerateLinkRequest.getStorageKey(), FileOperatorTypeEnum.LINK);
        FileUtils.checkPathSecurity(batchGenerateLinkRequest.getPaths().toArray(String[]::new));
        String storageKey = batchGenerateLinkRequest.getStorageKey();
        Map<String, Object> detail = AuditValueFormatter.detail("storageKey", storageKey,
                "pathCount", batchGenerateLinkRequest.getPaths().size(),
                "expireTime", batchGenerateLinkRequest.getExpireTime(),
                "customKeyUsed", StringUtils.isNotBlank(batchGenerateLinkRequest.getCustomKey()));
        try {
            List<BatchGenerateLinkResponse> result = new ArrayList<>();

            String serverAddress = systemConfigService.getAxiosFromDomainOrSetting();
            String directLinkPrefix = systemConfigService.getSystemConfig().getDirectLinkPrefix();

            AbstractBaseFileService<?> baseFileService = storageSourceResolver.getByStorageKey(storageKey);
            if (baseFileService == null) {
                throw new BizException(ErrorCode.BIZ_STORAGE_NOT_FOUND);
            }
            String currentUserBasePath = baseFileService.getCurrentUserBasePath();

            for (String path : batchGenerateLinkRequest.getPaths()) {
                storagePermissionService.checkFilePath(baseFileService.getStorageId(),
                        StringUtils.concat(currentUserBasePath, path), FileTypeEnum.FILE);
            }
            for (String path : batchGenerateLinkRequest.getPaths()) {
                String fullPath = LinkKeyUtils.buildPathLinkUrl(serverAddress, directLinkPrefix, storageKey,
                        StringUtils.concat(currentUserBasePath, path));
                result.add(new BatchGenerateLinkResponse(fullPath));
            }
            auditLogService.success(AuditLogActionEnum.LINK_GENERATE, "LINK", null, "路径直链",
                    "生成路径直链 " + result.size() + " 条", AuditValueFormatter.detailWithMessage(detail, null, "successCount", result.size()));
            return AjaxJson.getSuccessData(result);
        } catch (Exception e) {
            auditLogService.fail(AuditLogActionEnum.LINK_GENERATE, "LINK", null, "路径直链",
                    "生成路径直链失败", AuditValueFormatter.detailWithMessage(detail, e.getMessage()));
            throw e;
        }
    }

}