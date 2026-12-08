package im.zhaojun.zfile.module.share.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import tools.jackson.databind.node.ObjectNode;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.LocalProxyDownloadUtils;
import im.zhaojun.zfile.core.util.RequestHolder;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import im.zhaojun.zfile.core.util.ExcelExportUtils;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.onlyoffice.model.OnlyOfficeFile;
import im.zhaojun.zfile.module.onlyoffice.service.OnlyOfficeConfigService;
import im.zhaojun.zfile.module.onlyoffice.service.OnlyOfficePreviewAvailabilityService;
import im.zhaojun.zfile.module.share.context.ShareAccessContext;
import im.zhaojun.zfile.module.share.model.entity.ShareLink;
import im.zhaojun.zfile.module.share.model.request.CreateShareLinkRequest;
import im.zhaojun.zfile.module.share.model.request.ShareFileListRequest;
import im.zhaojun.zfile.module.share.model.request.ShareFilePreviewRequest;
import im.zhaojun.zfile.module.share.model.request.ShareLinkListRequest;
import im.zhaojun.zfile.module.share.model.request.ShareOnlyOfficeConfigTokenRequest;
import im.zhaojun.zfile.module.share.model.request.VerifySharePasswordRequest;
import im.zhaojun.zfile.module.share.model.result.CreateShareLinkResult;
import im.zhaojun.zfile.module.share.model.result.ShareFileInfoResult;
import im.zhaojun.zfile.module.share.model.result.ShareLinkResult;
import im.zhaojun.zfile.module.share.service.ShareLinkFileService;
import im.zhaojun.zfile.module.share.service.ShareLinkService;
import im.zhaojun.zfile.module.share.service.ShareDownloadSignService;
import im.zhaojun.zfile.module.share.util.ShareLinkFormatUtils;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.service.StoragePermissionService;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * 分享文件相关接口
 *
 * @author zhaojun
 */
@Tag(name = "分享文件模块")
@ApiSort(3)
@Slf4j
@RequestMapping("/api/share")
@RestController
public class ShareLinkController {

    @Resource
    private ShareLinkService shareLinkService;

    @Resource
    private ShareLinkFileService shareLinkFileService;

    @Resource
    private SystemConfigService systemConfigService;

    @Resource
    private OnlyOfficeConfigService onlyOfficeConfigService;

    @Resource
    private OnlyOfficePreviewAvailabilityService onlyOfficePreviewAvailabilityService;

    @Resource
    private AuditLogService auditLogService;

    @Resource
    private StoragePermissionService storagePermissionService;

    @Resource
    private ShareDownloadSignService shareDownloadSignService;

    @ApiOperationSupport(order = 1)
    @Operation(summary = "创建分享链接", description = "根据指定的文件或文件夹创建分享链接")
    @PostMapping("/create")
    public AjaxJson<CreateShareLinkResult> createShareLink(@Valid @RequestBody CreateShareLinkRequest request) {
        storagePermissionService.check(request.getStorageKey(), FileOperatorTypeEnum.SHARE_LINK);
        Map<String, Object> detail = AuditValueFormatter.detail("storageKey", request.getStorageKey(),
                "shareType", request.getShareType(),
                "entryCount", request.getShareEntries().size(),
                "expireTime", request.getExpireDate(),
                "customKeyUsed", StringUtils.isNotBlank(request.getShareKey()));
        try {
            CreateShareLinkResult result = shareLinkService.createShareLink(request);
            auditLogService.success(AuditLogActionEnum.SHARE_CREATE, "SHARE", result.getShareKey(), result.getShareKey(),
                    "创建分享链接", AuditValueFormatter.detailWithMessage(detail, null, "shareKey", result.getShareKey()));
            return AjaxJson.getSuccessData(result);
        } catch (Exception e) {
            auditLogService.fail(AuditLogActionEnum.SHARE_CREATE, "SHARE", request.getShareKey(), request.getShareKey(),
                    "创建分享链接失败", AuditValueFormatter.detailWithMessage(detail, e.getMessage(), "shareKey", request.getShareKey()));
            throw e;
        }
    }

    @ApiOperationSupport(order = 2)
    @Operation(summary = "获取分享信息", description = "根据分享链接key获取分享的基本信息，无需密码")
    @GetMapping("/info/{shareKey}")
    @Parameter(in = ParameterIn.PATH, name = "shareKey", description = "分享链接key", required = true, schema = @Schema(type = "string"))
    public AjaxJson<ShareLinkResult> getShareInfo(@PathVariable String shareKey) {
        ShareLinkResult result = shareLinkService.getShareLinkInfo(shareKey);
        return AjaxJson.getSuccessData(result);
    }

    @ApiOperationSupport(order = 3)
    @Operation(summary = "验证分享密码", description = "验证分享链接的访问密码")
    @PostMapping("/verify")
    public AjaxJson<Boolean> verifyPassword(@Valid @RequestBody VerifySharePasswordRequest request) {
        boolean isValid = shareLinkService.verifyPassword(request.getShareKey(), request.getPassword());
        return AjaxJson.getSuccessData(isValid);
    }

    @ApiOperationSupport(order = 4)
    @Operation(summary = "获取分享文件列表", description = "获取分享链接中的文件和文件夹列表")
    @PostMapping("/files")
    public AjaxJson<ShareFileInfoResult> getShareFileList(@Valid @RequestBody ShareFileListRequest request) {
        request.handleDefaultValue();

        ShareFileInfoResult result = shareLinkFileService.getShareFileList(
                request.getShareKey(),
                request.getPath(),
                request.getPassword(),
                request.getFolderPassword(),
                request.getOrderBy(),
                request.getOrderDirection()
        );

        return AjaxJson.getSuccessData(result);
    }

    @Operation(summary = "获取分享文件预览地址", description = "校验分享访问、预览权限、文件范围和目录密码后签发目标文件地址")
    @PostMapping("/file/preview-url")
    public AjaxJson<String> getShareFilePreviewUrl(@Valid @RequestBody ShareFilePreviewRequest request) {
        String path = StringUtils.concat(request.getPath());
        ShareLink shareLink = shareLinkFileService.getPreviewableShareLink(request.getShareKey(), request.getSharePassword());
        FileItemResult fileInfo = shareLinkFileService.getShareFileItem(shareLink, path, request.getFolderPassword());
        if (fileInfo == null || fileInfo.getType() != FileTypeEnum.FILE) {
            throw new BizException(ErrorCode.BIZ_FILE_NOT_EXIST);
        }
        if (StringUtils.isBlank(fileInfo.getUrl())) {
            throw new BizException(ErrorCode.BIZ_SHARE_CONTENT_FORBIDDEN);
        }
        return AjaxJson.getSuccessData(buildShareDownloadUrl(request.getShareKey(), path));
    }

    /**
     * 获取分享 OnlyOffice 预览配置。
     *
     * @param   request
     *          分享 OnlyOffice 配置请求
     *
     * @return  OnlyOffice 预览配置
     */
    @ApiOperationSupport(order = 5)
    @Operation(summary = "获取分享 OnlyOffice 预览配置", description = "校验分享权限和目录密码后生成 OnlyOffice 预览配置")
    @PostMapping("/onlyOffice/config/token")
    public AjaxJson<ObjectNode> getShareOnlyOfficeConfigToken(@Valid @RequestBody ShareOnlyOfficeConfigTokenRequest request) {
        request.handleDefaultValue();

        ShareLink shareLink = shareLinkFileService.getPreviewableShareLink(request.getShareKey(), request.getSharePassword());
        FileItemResult fileInfo = shareLinkFileService.getShareFileItem(shareLink, request.getPath(), request.getFolderPassword());
        if (fileInfo == null) {
            throw new BizException(ErrorCode.BIZ_FILE_NOT_EXIST);
        }
        onlyOfficePreviewAvailabilityService.verify();
        fileInfo.setUrl(buildShareDownloadUrl(request.getShareKey(), request.getPath()));

        String originalPath = request.getPath();
        String basePath = shareLink.getSharePath();
        String fullPath = StringUtils.concat(basePath, originalPath);
        OnlyOfficeFile onlyOfficeFile = new OnlyOfficeFile(shareLink.getStorageKey(),
                fullPath,
                originalPath,
                basePath,
                shareLink.getUserId());

        try {
            ShareAccessContext.setShareAccess(request.getShareKey(),
                    basePath,
                    shareLink.getUserId(),
                    Boolean.TRUE.equals(shareLink.getIgnoreFolderPassword()));
            // 分享页不允许查看文档历史。
            return AjaxJson.getSuccessData(onlyOfficeConfigService.createConfig(fileInfo,
                    onlyOfficeFile,
                    false,
                    true,
                    false));
        } finally {
            ShareAccessContext.clear();
        }
    }

    private String buildShareDownloadUrl(String shareKey, String path) {
        return StringUtils.trimEndSlashes(systemConfigService.getAxiosFromDomainOrSetting())
                + ShareLinkFormatUtils.buildDownloadPath(shareKey, path, shareDownloadSignService.generate(shareKey, path));
    }

    @ApiOperationSupport(order = 6)
    @Operation(summary = "下载分享文件", description = "通过分享签名访问文件；本站代理内部转发，外部地址返回302；download=true 仅用于本站附件下载")
    @GetMapping("/download/{shareKey}")
    @Parameter(in = ParameterIn.PATH, name = "shareKey", description = "分享链接key", required = true, schema = @Schema(type = "string"))
    @Parameter(in = ParameterIn.QUERY, name = "path", description = "文件路径", required = true, schema = @Schema(type = "string"))
    @Parameter(in = ParameterIn.QUERY, name = "sign", description = "分享下载签名", required = true, schema = @Schema(type = "string"))
    @Parameter(in = ParameterIn.QUERY, name = "download", description = "true 表示本次请求必须由 ZFile 返回附件；省略或 false 使用存储源展示配置",
            schema = @Schema(type = "boolean", defaultValue = "false"))
    public ResponseEntity<?> downloadShareFile(
            @PathVariable String shareKey,
            @RequestParam String path,
            @RequestParam String sign,
            HttpServletRequest request,
            HttpServletResponse response) {
        try {
            boolean download = RequestHolder.isDownloadRequested(request);
            String actualDownloadUrl = shareLinkFileService.getShareFileDownloadUrl(shareKey, path, sign, download);

            String proxyDispatchPath = LocalProxyDownloadUtils.resolveDispatchPath(actualDownloadUrl, systemConfigService.getAxiosFromDomainOrSetting());
            if (proxyDispatchPath != null) {
                request.setAttribute(RequestHolder.DOWNLOAD_ATTACHMENT_ATTRIBUTE, download);
                request.getRequestDispatcher(proxyDispatchPath).forward(request, response);
                return null;
            }

            if (download) {
                throw new BizException(ErrorCode.BIZ_UNSUPPORTED_PROXY_DOWNLOAD);
            }

            return ResponseEntity.status(302)
                    .header(HttpHeaders.CACHE_CONTROL, "no-cache, no-store, must-revalidate, private")
                    .header(HttpHeaders.PRAGMA, "no-cache")
                    .header(HttpHeaders.EXPIRES, "0")
                    .header(HttpHeaders.LOCATION, actualDownloadUrl)
                    .build();

        } catch (BizException | SystemException e) {
            throw e;
        } catch (Exception e) {
            log.error("分享文件下载失败, shareKey: {}, path: {}", shareKey, path, e);
            throw new BizException(ErrorCode.BIZ_SHARE_FILE_DOWNLOAD_ERROR,
                    ErrorCode.BIZ_SHARE_FILE_DOWNLOAD_ERROR.getMessage() + ": " + e.getMessage(), e);
        }
    }

    @ApiOperationSupport(order = 7)
    @Operation(summary = "取消分享", description = "删除指定的分享链接")
    @DeleteMapping("/{shareKey}")
    @DemoDisable
    @Parameter(in = ParameterIn.PATH, name = "shareKey", description = "分享链接key", required = true, schema = @Schema(type = "string"))
    @SaCheckLogin
    public AjaxJson<Boolean> deleteShare(@PathVariable String shareKey) {
        shareLinkService.deleteShareLink(shareKey);
        return AjaxJson.getSuccessData(true);
    }

    @ApiOperationSupport(order = 8)
    @Operation(summary = "获取用户分享列表", description = "获取当前用户创建的分享链接（支持分页与筛选）")
    @GetMapping("/list")
    public AjaxJson<List<ShareLinkResult>> getUserShareList(@Valid @ModelAttribute ShareLinkListRequest request) {
        Page<ShareLinkResult> result = shareLinkService.getUserShareList(request);
        return AjaxJson.getPageData(result.getTotal(), result.getRecords());
    }

    @ApiOperationSupport(order = 9)
    @Operation(summary = "清理过期分享", description = "删除当前登录用户已过期的分享链接")
    @DeleteMapping("/expired")
    @DemoDisable
    @SaCheckLogin
    public AjaxJson<Integer> deleteExpiredShares() {
        Integer currentUserId = ZFileAuthUtil.getCurrentUserId();
        int deletedCount = shareLinkService.deleteExpiredLinksByUserId(currentUserId);
        return AjaxJson.getSuccessData(deletedCount);
    }

    @ApiOperationSupport(order = 11)
    @Operation(summary = "清空我的全部分享", description = "删除当前登录用户的全部分享链接（不限是否过期），匿名用户无权操作")
    @DeleteMapping("/all")
    @DemoDisable
    @SaCheckLogin
    public AjaxJson<Integer> deleteAllMyShares() {
        Integer currentUserId = ZFileAuthUtil.getCurrentUserId();
        int deletedCount = shareLinkService.deleteAllLinksByUserId(currentUserId);
        return AjaxJson.getSuccessData(deletedCount);
    }

    @ApiOperationSupport(order = 10)
    @Operation(summary = "导出当前用户分享列表", description = "按当前查询条件导出当前登录用户的分享记录；不包含分享密码列")
    @GetMapping("/export")
    @SaCheckLogin
    public void exportUserShares(@ModelAttribute ShareLinkListRequest request, HttpServletResponse response)
            throws IOException {
        List<ShareLinkResult> records = shareLinkService.getUserShareExportList(request);
        ExcelExportUtils.write(response, "我的分享",
                ShareLinkFormatUtils.exportColumns(systemConfigService.getAxiosFromDomainOrSetting(), false), records);
    }

}