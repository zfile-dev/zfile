package im.zhaojun.zfile.module.config.service;

import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.monitor.service.BuildInfoProvider;
import im.zhaojun.zfile.module.storage.constant.ReservedStorageKeywords;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.web.WebProperties;
import org.springframework.core.io.FileSystemResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;

/**
 * 首页 index.html 缓存服务.
 *
 * @author zhaojun
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FrontIndexHtmlCacheService {

    private final WebProperties webProperties;

    private final BuildInfoProvider buildInfoProvider;

    private final ResourceLoader resourceLoader = new FileSystemResourceLoader();

    private volatile ResolvedIndexHtml resolvedIndexHtml;

    private volatile long templateLastModified = -1;

    private volatile String templateContent;

    private volatile RenderedIndexHtml renderedIndexHtml;

    private volatile boolean notFoundLogged;


    /**
     * 获取首页 index.html 内容（已根据系统配置渲染）。
     *
     * @param   systemConfig
     *          系统配置
     *
     * @return  读取结果（成功时返回渲染后的 HTML）
     */
    public LoadResult getIndexHtml(SystemConfigDTO systemConfig) {
        ResolvedIndexHtml resolved = getOrResolveIndexHtml();
        if (resolved == null) {
            return LoadResult.notFound();
        }

        long lastModified;
        try {
            lastModified = resolved.resource().lastModified();
        } catch (Exception e) {
            clearResolvedCache();
            log.error("获取 index.html 文件 lastModified 失败, location: {}", resolved.staticLocation(), e);
            return LoadResult.readError();
        }

        String template = templateContent;
        if (template == null || lastModified != templateLastModified) {
            synchronized (this) {
                template = templateContent;
                if (template == null || lastModified != templateLastModified) {
                    try {
                        template = resolved.resource().getContentAsString(StandardCharsets.UTF_8);
                    } catch (Exception e) {
                        log.error("读取 index.html 文件失败, location: {}", resolved.staticLocation(), e);
                        return LoadResult.readError();
                    }

                    templateContent = template;
                    templateLastModified = lastModified;
                    renderedIndexHtml = null;

                    log.info("检测到 index.html 变更, 已刷新模板缓存, location: {}, lastModified: {}", resolved.staticLocation(), lastModified);
                }
            }
        }

        String siteName = systemConfig.getSiteName();
        String faviconUrl = systemConfig.getFaviconUrl();
        String directLinkPrefix = normalizeDirectLinkPrefix(systemConfig.getDirectLinkPrefix());
        String zfileVersion = normalizeZFileVersion(buildInfoProvider.get().getVersion());

        RenderedIndexHtml cached = renderedIndexHtml;
        if (cached != null && cached.match(templateLastModified, siteName, faviconUrl, directLinkPrefix,
                zfileVersion)) {
            return LoadResult.ok(cached.html());
        }

        synchronized (this) {
            cached = renderedIndexHtml;
            if (cached != null && cached.match(templateLastModified, siteName, faviconUrl, directLinkPrefix,
                    zfileVersion)) {
                return LoadResult.ok(cached.html());
            }

            String html = template;

            if (StringUtils.isNotBlank(siteName)) {
                html = html.replace("<title>ZFile</title>", "<title>" + siteName + "</title>");
            }

            if (StringUtils.isNotBlank(faviconUrl)) {
                html = html.replace("/favicon.svg", faviconUrl);
            }

            // 注入位置紧贴 <head>，确保前端模块加载前即可按运行中的后端版本隔离缓存，
            // 同时让 PWA Service Worker 读取当前直链前缀。
            html = html.replaceFirst(
                    "(?i)<head>",
                    "<head>\n    <script>window.__ZFILE_VERSION__ = \"" + zfileVersion
                            + "\"; window.__ZFILE_DIRECT_LINK_PREFIX__ = \"" + directLinkPrefix + "\";</script>"
            );

            renderedIndexHtml = new RenderedIndexHtml(templateLastModified, siteName, faviconUrl, directLinkPrefix,
                    zfileVersion, html);
            return LoadResult.ok(html);
        }
    }

    /**
     * 规范化注入前端的 ZFile 版本号，避免异常构建信息破坏脚本上下文.
     *
     * @param   version
     *          后端构建版本号
     * @return  可安全注入 JavaScript 字符串的版本号
     */
    private String normalizeZFileVersion(String version) {
        if (StringUtils.isBlank(version)) {
            return "unknown";
        }
        StringBuilder safeVersion = new StringBuilder(version.length());
        for (int i = 0; i < version.length(); i++) {
            char c = version.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '.' || c == '-' || c == '_' || c == '+') {
                safeVersion.append(c);
            }
        }
        return safeVersion.isEmpty() ? "unknown" : safeVersion.toString();
    }

    /**
     * 把 directLinkPrefix 规范化为仅包含字母数字下划线短横线
     *
     * @param   prefix
     *          系统配置中的原始 directLinkPrefix
     *
     * @return  规范化后的安全字符串
     */
    private String normalizeDirectLinkPrefix(String prefix) {
        String normalized = ReservedStorageKeywords.normalize(prefix);
        if (normalized.isEmpty()) {
            return ReservedStorageKeywords.DEFAULT_DIRECT_LINK_PREFIX;
        }
        StringBuilder sb = new StringBuilder(normalized.length());
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-') {
                sb.append(c);
            }
        }
        String safe = sb.toString();
        return safe.isEmpty() ? ReservedStorageKeywords.DEFAULT_DIRECT_LINK_PREFIX : safe;
    }


    private ResolvedIndexHtml getOrResolveIndexHtml() {
        ResolvedIndexHtml resolved = resolvedIndexHtml;
        if (resolved != null) {
            return resolved;
        }

        synchronized (this) {
            resolved = resolvedIndexHtml;
            if (resolved != null) {
                return resolved;
            }

            String[] staticLocations = webProperties.getResources().getStaticLocations();

            // 如果 staticLocations 里没有包含 file:static/, 则手动添加
            boolean fileStaticExist = false;
            for (String staticLocation : staticLocations) {
                if (staticLocation.startsWith("file:")) {
                    fileStaticExist = true;
                    break;
                }
            }
            if (!fileStaticExist) {
                staticLocations = org.apache.commons.lang3.ArrayUtils.add(staticLocations, "file:static/");
            }

            for (String staticLocation : staticLocations) {
                Resource resource = resourceLoader.getResource(staticLocation + "/index.html");
                if (resource.exists()) {
                    resolved = new ResolvedIndexHtml(staticLocation, resource);
                    resolvedIndexHtml = resolved;
                    notFoundLogged = false;
                    log.info("已定位 static index.html, location: {}", staticLocation);
                    return resolved;
                }
            }

            if (!notFoundLogged) {
                notFoundLogged = true;
                log.warn("未找到 static index.html, 已检查 locations: {}", Arrays.toString(staticLocations));
            }
            return null;
        }
    }

    private void clearResolvedCache() {
        synchronized (this) {
            resolvedIndexHtml = null;
            templateLastModified = -1;
            templateContent = null;
            renderedIndexHtml = null;
        }
    }


    private record ResolvedIndexHtml(String staticLocation, Resource resource) {
    }

    private record RenderedIndexHtml(long templateLastModified, String siteName, String faviconUrl,
                                     String directLinkPrefix, String zfileVersion, String html) {

        private boolean match(long templateLastModified, String siteName, String faviconUrl, String directLinkPrefix,
                              String zfileVersion) {
            return this.templateLastModified == templateLastModified
                    && Objects.equals(this.siteName, siteName)
                    && Objects.equals(this.faviconUrl, faviconUrl)
                    && Objects.equals(this.directLinkPrefix, directLinkPrefix)
                    && Objects.equals(this.zfileVersion, zfileVersion);
        }

    }

    public record LoadResult(Status status, String html) {

        public static LoadResult ok(String html) {
            return new LoadResult(Status.OK, html);
        }

        public static LoadResult notFound() {
            return new LoadResult(Status.NOT_FOUND, null);
        }

        public static LoadResult readError() {
            return new LoadResult(Status.READ_ERROR, null);
        }

        public boolean isOk() {
            return status == Status.OK;
        }

        public enum Status {

            OK,

            NOT_FOUND,

            READ_ERROR

        }
    }

}