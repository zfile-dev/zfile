package im.zhaojun.zfile.module.link.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.util.StringUtils;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import im.zhaojun.zfile.core.util.RequestHolder;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.link.model.entity.ShortLink;
import im.zhaojun.zfile.module.link.model.request.BatchGenerateLinkRequest;
import im.zhaojun.zfile.module.link.model.request.ShortLinkListRequest;
import im.zhaojun.zfile.module.link.model.request.ShortLinkResult;
import im.zhaojun.zfile.module.link.model.result.BatchGenerateLinkResponse;
import im.zhaojun.zfile.module.link.service.LinkDownloadService;
import im.zhaojun.zfile.module.link.service.ShortLinkService;
import im.zhaojun.zfile.module.link.service.WechatBrowserGuideService;
import im.zhaojun.zfile.module.link.util.LinkKeyUtils;
import im.zhaojun.zfile.module.link.model.request.ValidateShortLinkKeyRequest;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.service.StoragePermissionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 短链接口
 *
 * @author zhaojun
 */
@Tag(name = "直短链模块")
@ApiSort(5)
@Controller
@Slf4j
@RequiredArgsConstructor
public class ShortLinkController {

    private final SystemConfigService systemConfigService;

    private final ShortLinkService shortLinkService;

    private final StorageSourceService storageSourceService;

    private final LinkDownloadService linkDownloadService;

    private final WechatBrowserGuideService wechatBrowserGuideService;

    private final AuditLogService auditLogService;

    private final StoragePermissionService storagePermissionService;

    @PostMapping("/api/short-link/batch/generate")
    @DemoDisable
    @ResponseBody
    @ApiOperationSupport(order = 1)
    @Operation(summary = "生成短链", description ="对指定存储源的某文件路径生成短链")
    public AjaxJson<List<BatchGenerateLinkResponse>> generatorShortLink(@RequestBody @Valid BatchGenerateLinkRequest batchGenerateLinkRequest) {
        storagePermissionService.check(batchGenerateLinkRequest.getStorageKey(), FileOperatorTypeEnum.SHORT_LINK);
        FileUtils.checkPathSecurity(batchGenerateLinkRequest.getPaths().toArray(String[]::new));
        Long expireTime = batchGenerateLinkRequest.getExpireTime();
        String storageKey = batchGenerateLinkRequest.getStorageKey();
        String customKey = batchGenerateLinkRequest.getCustomKey();
        Map<String, Object> detail = AuditValueFormatter.detail("storageKey", storageKey,
                "pathCount", batchGenerateLinkRequest.getPaths().size(),
                "expireTime", expireTime,
                "customKeyUsed", StrUtil.isNotBlank(customKey));
        try {
            List<BatchGenerateLinkResponse> result = new ArrayList<>();

            String domain = systemConfigService.getAxiosFromDomainOrSetting();
            Integer storageId = storageSourceService.findIdByKey(storageKey);

            if (StrUtil.isNotBlank(customKey) && batchGenerateLinkRequest.getPaths().size() != 1) {
                throw new BizException(ErrorCode.BIZ_CUSTOM_SHORT_LINK_KEY_ONLY_SUPPORT_SINGLE);
            }

            String currentUserBasePath = StorageSourceContext.getByStorageId(storageId).getCurrentUserBasePath();
            for (String path : batchGenerateLinkRequest.getPaths()) {
                storagePermissionService.checkFilePath(storageId,
                        StringUtils.concat(currentUserBasePath, path), FileTypeEnum.FILE);
            }
            for (String path : batchGenerateLinkRequest.getPaths()) {
                String fullPath = StringUtils.concat(currentUserBasePath, path);
                ShortLink shortLink = shortLinkService.generatorShortLink(storageId, fullPath, expireTime, customKey);
                String shortUrl = LinkKeyUtils.buildShortLinkUrl(domain, shortLink.getShortKey());
                result.add(new BatchGenerateLinkResponse(shortUrl));
            }
            auditLogService.success(AuditLogActionEnum.SHORT_LINK_CREATE, "LINK", null, "短链",
                    "创建短链 " + result.size() + " 条", AuditValueFormatter.detailWithMessage(detail, null, "successCount", result.size()));
            return AjaxJson.getSuccessData(result);
        } catch (Exception e) {
            auditLogService.fail(AuditLogActionEnum.SHORT_LINK_CREATE, "LINK", null, "短链",
                    "创建短链失败", AuditValueFormatter.detailWithMessage(detail, e.getMessage()));
            throw e;
        }
    }

    @PostMapping("/api/short-link/custom-key/validate")
    @ResponseBody
    @ApiOperationSupport(order = 2)
    @Operation(summary = "校验自定义短链 key", description = "校验权限、格式和唯一性")
    public AjaxJson<Void> validateCustomShortKey(@RequestBody @Valid ValidateShortLinkKeyRequest validateRequest) {
        shortLinkService.validateCustomShortKey(validateRequest.getCustomKey(), null);
        return AjaxJson.getSuccess();
    }

    @GetMapping("/api/short-link/list")
    @ResponseBody
    @ApiOperationSupport(order = 3)
    @Operation(summary = "获取当前用户短链列表", description = "获取当前登录用户创建的短链列表")
    @SaCheckLogin
    public AjaxJson<List<ShortLinkResult>> getUserShortLinkList(
            @Valid @ModelAttribute ShortLinkListRequest request) {
        Page<ShortLinkResult> result = shortLinkService.getUserShortLinkList(request);
        return AjaxJson.getPageData(result.getTotal(), result.getRecords());
    }

    @DeleteMapping("/api/short-link/{id}")
    @DemoDisable
    @ResponseBody
    @ApiOperationSupport(order = 4)
    @Operation(summary = "删除当前用户短链", description = "删除当前登录用户自己创建的短链")
    @Parameter(in = ParameterIn.PATH, name = "id", description = "短链 id", required = true, schema = @Schema(type = "integer"))
    @SaCheckLogin
    public AjaxJson<Void> deleteUserShortLink(@PathVariable Integer id) {
        Integer currentUserId = ZFileAuthUtil.getCurrentUserId();
        shortLinkService.removeByUserId(id, currentUserId);
        return AjaxJson.getSuccess();
    }

    @DeleteMapping("/api/short-link/expired")
    @DemoDisable
    @ResponseBody
    @ApiOperationSupport(order = 5)
    @Operation(summary = "清理当前用户过期短链", description = "删除当前登录用户已过期的短链")
    @SaCheckLogin
    public AjaxJson<Integer> deleteExpiredShortLinks() {
        Integer currentUserId = ZFileAuthUtil.getCurrentUserId();
        int deletedCount = shortLinkService.deleteExpiredLinksByUserId(currentUserId);
        return AjaxJson.getSuccessData(deletedCount);
    }

    @GetMapping("/s/{key}")
    @ApiOperationSupport(order = 6)
    @Operation(summary = "跳转短链", description ="根据短链 key 跳转（302 重定向）到对应的直链.")
    @Parameter(in = ParameterIn.PATH, name = "key", description = "短链 key", required = true, schema = @Schema(type = "string"))
    public ResponseEntity<?> parseShortKey(@PathVariable String key) throws IOException {
        HttpServletRequest request = RequestHolder.getRequest();
        if (wechatBrowserGuideService.shouldInterceptForWechat(request)) {
            return wechatBrowserGuideService.buildGuideResponse(request, false);
        }
        return linkDownloadService.handleShortLink(key);
    }

}