package im.zhaojun.zfile.module.storage.controller.file;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.LocalProxyDownloadUtils;
import im.zhaojun.zfile.core.util.RequestHolder;
import im.zhaojun.zfile.core.util.SpringMvcUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.filter.service.FilterConfigService;
import im.zhaojun.zfile.module.storage.controller.proxy.ProxyDownloadController;
import im.zhaojun.zfile.module.storage.extension.FileAccessRules;
import im.zhaojun.zfile.module.storage.model.bo.FileRedirectSignPayload;
import im.zhaojun.zfile.module.storage.service.FileUrlRedirectHelper;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.net.URI;

/**
 * 获取文件最新下载地址并重定向，不记录下载日志。
 *
 * @author zhaojun
 */
@Controller
@Tag(name = "文件下载重定向", description = "通过签名的虚拟地址获取实时下载地址")
public class FileRedirectController {

    @Resource
    private FilterConfigService filterConfigService;

    @Resource
    private SystemConfigService systemConfigService;

    @Resource
    private FileUrlRedirectHelper fileUrlRedirectHelper;

    @Resource
    private StorageSourceResolver storageSourceResolver;

    @Resource
    private FileAccessRules fileAccessRules;

    /**
     * 根据存储源 key 和文件路径，实时获取下载地址并 302 重定向。
     *
     * @param   storageKey
     *          存储源 key
     * @param   request
     *          HTTP 请求
     * @param   response
     *          HTTP 响应
     */
    @RequestMapping(value = "/api/file/redirect/{storageKey}/**", method = {RequestMethod.GET, RequestMethod.HEAD})
    @Operation(summary = "跳转到文件实际下载地址",
            description = "校验签名后实时生成下载地址，并返回 302 重定向或内部转发.")
    @Parameter(in = ParameterIn.QUERY, name = "download", description = "true 表示本次请求必须由 ZFile 返回附件；省略或 false 使用存储源展示配置",
            schema = @Schema(type = "boolean", defaultValue = "false"))
    public void redirect(@PathVariable String storageKey,
                         HttpServletRequest request,
                         HttpServletResponse response) throws Exception {
        // 1. 路径已由 Spring 解码，直接规范化并校验安全性
        String filePath = StringUtils.concat(SpringMvcUtils.getExtractPathWithinPattern());
        FileUtils.checkPathSecurity(filePath);

        // 2. 签名校验：防止伪造 redirect URL
        String sign = request.getParameter("sign");
        FileRedirectSignPayload signPayload = fileUrlRedirectHelper.validateAndGetPayload(storageKey, filePath, sign);
        if (signPayload == null) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        // 3. 获取存储源 Service
        AbstractBaseFileService<?> fileService = storageSourceResolver.getByStorageKey(storageKey);
        if (fileService == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        Integer storageId = fileService.getStorageId();
        if (storageId == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        if (fileAccessRules.isEnforced()
                && (signPayload.getUserId() == null
                || !fileAccessRules.isDownloadAllowed(signPayload.getUserId(), storageId,
                filePath))) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        if (filterConfigService.checkFileIsDisableDownload(storageId, filePath)) {
            String forbiddenUrl = systemConfigService.getForbiddenUrl();
            if (StringUtils.isNotEmpty(forbiddenUrl)) {
                response.setStatus(HttpServletResponse.SC_FOUND);
                response.setHeader(HttpHeaders.LOCATION, forbiddenUrl);
            } else {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
            }
            return;
        }

        // 4. 调用 getDownloadUrl() 获取新鲜 URL
        String downloadUrl;
        try {
            if (hasProxyLimitSnapshot(signPayload) && fileService instanceof AbstractProxyTransferService<?>) {
                request.setAttribute(AbstractProxyTransferService.REQUEST_ATTRIBUTE_REDIRECT_PROXY_LIMIT_SPEED,
                        signPayload.getEffectiveProxyLimitSpeed());
                request.setAttribute(AbstractProxyTransferService.REQUEST_ATTRIBUTE_PROXY_DOWNLOAD_RULE_USER_ID,
                        signPayload.getUserId());
            }
            downloadUrl = fileService.getDownloadUrl(filePath);
        } catch (BizException e) {
            throw new BizException(e, "获取文件下载地址失败: " + e.getMessage());
        } catch (Exception e) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "获取文件下载地址失败: " + e.getMessage(), e);
        }

        if (StringUtils.isEmpty(downloadUrl)) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        boolean download = RequestHolder.isDownloadRequested(request);

        // 5. 代理下载场景：对与当前后端同源的 /pd/ 绝对地址进行内部转发，避免双重跳转
        String proxyDispatchPath = LocalProxyDownloadUtils.resolveSameOriginProxyDispatchPath(downloadUrl, systemConfigService.getAxiosFromDomainOrSetting());
        if (proxyDispatchPath != null) {
            String dispatchPath = LocalProxyDownloadUtils.appendQueryParamIfAbsent(proxyDispatchPath,
                    ProxyDownloadController.LOGGED_PARAM, ProxyDownloadController.LOGGED_PARAM_VALUE);
            request.setAttribute(RequestHolder.DOWNLOAD_ATTACHMENT_ATTRIBUTE, download);
            request.getRequestDispatcher(dispatchPath).forward(request, response);
            return;
        }

        if (download) {
            throw new BizException(ErrorCode.BIZ_UNSUPPORTED_PROXY_DOWNLOAD);
        }

        // 6. 302 重定向到实际下载地址（仅允许 http/https 协议或相对路径）
        validateRedirectTarget(downloadUrl);
        response.setStatus(HttpServletResponse.SC_FOUND);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-cache, no-store, must-revalidate, private");
        response.setHeader(HttpHeaders.PRAGMA, "no-cache");
        response.setHeader(HttpHeaders.EXPIRES, "0");
        response.setHeader(HttpHeaders.LOCATION, downloadUrl);
    }

    /**
     * 判断签名载荷是否携带代理下载限速快照。版本 2 起携带限速快照，版本 3 起另带规则用户 ID；
     * 版本 1 的旧签名两者都没有，此时按当前请求重新解析限速。
     *
     * @param   signPayload
     *          已校验的签名载荷
     * @return  载荷版本不低于 2 时返回 true
     */
    private boolean hasProxyLimitSnapshot(FileRedirectSignPayload signPayload) {
        return signPayload.getVersion() != null && signPayload.getVersion() >= 2;
    }

    private void validateRedirectTarget(String url) {
        if (url.startsWith("/")) {
            return;
        }
        try {
            String scheme = URI.create(url).getScheme();
            if (scheme != null && !"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
                throw new BizException(ErrorCode.SYSTEM_ERROR, "非法重定向协议: " + scheme);
            }
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "非法重定向目标", e);
        }
    }

}