package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.biz.StorageSourceIllegalOperationBizException;
import im.zhaojun.zfile.core.util.ActiveContentFileUtils;
import im.zhaojun.zfile.core.util.RequestHolder;
import im.zhaojun.zfile.core.util.DownloadPresentationResolver;
import im.zhaojun.zfile.core.util.DownloadPresentationResolver.DownloadPresentation;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.stereotype.Service;

/**
 * 独立校验可执行内容的上传权限与在线预览策略。
 * 未允许预览时，HTML / XHTML 强制下载，SVG 保留图片渲染但禁用脚本。
 *
 * @author zhaojun
 */
@Service
public class ActiveContentSecurityService implements DownloadPresentationResolver {

    /**
     * 导航直开 SVG 时禁用脚本执行的 CSP 值，同时保留其作为图片的渲染能力.
     */
    public static final String SVG_SCRIPT_DISABLED_CSP = "sandbox; script-src 'none'";

    @Resource
    private SystemConfigService systemConfigService;

    @Resource
    private UserStorageSourceService userStorageSourceService;

    /**
     * 解析代理下载响应的展示策略.
     *
     * @param   fileName
     *          文件名称
     * @param   forceDownload
     *          存储源是否开启了强制下载
     * @return  下载展示策略
     */
    @Override
    public DownloadPresentation resolveDownloadPresentation(String fileName, boolean forceDownload) {
        if (forceDownload || RequestHolder.isDownloadAttachmentRequested()) {
            return new DownloadPresentation(MediaType.APPLICATION_OCTET_STREAM, true, null, true);
        }
        MediaType mediaType = MediaTypeFactory.getMediaType(fileName).orElse(MediaType.APPLICATION_OCTET_STREAM);
        boolean attachment = MediaType.APPLICATION_OCTET_STREAM.equalsTypeAndSubtype(mediaType);
        if (!ActiveContentFileUtils.isRenderableHtml(mediaType) && !ActiveContentFileUtils.isSvg(mediaType)) {
            return new DownloadPresentation(mediaType, attachment, null, false);
        }
        if (isActiveContentPreviewAllowed()) {
            return new DownloadPresentation(mediaType, attachment, null, false);
        }
        if (ActiveContentFileUtils.isRenderableHtml(mediaType)) {
            // 降级为二进制流强制下载，避免浏览器将用户上传的 HTML 作为本站页面渲染执行
            return new DownloadPresentation(MediaType.APPLICATION_OCTET_STREAM, true, null, true);
        }
        if (ActiveContentFileUtils.isSvg(mediaType)) {
            // sandbox 同时隔离 SVG 及其嵌入文档的源，防止 foreignObject 内的子页面绕过脚本限制。
            return new DownloadPresentation(mediaType, attachment, SVG_SCRIPT_DISABLED_CSP, true);
        }
        return new DownloadPresentation(mediaType, attachment, null, false);
    }

    /**
     * 校验当前用户是否有权在指定存储源产生可执行内容文件（上传新文件）.
     *
     * @param   storageId
     *          存储源 ID
     * @param   fileName
     *          文件名称
     */
    public void checkUploadActiveContent(Integer storageId, String fileName) {
        if (!canUploadActiveContent(storageId, fileName)) {
            throw new StorageSourceIllegalOperationBizException(storageId,
                    FileOperatorTypeEnum.UPLOAD_ACTIVE_CONTENT.getValue(), FileOperatorTypeEnum.UPLOAD_ACTIVE_CONTENT.getName());
        }
    }

    /**
     * 校验重命名/移动/复制导致普通文件变为可执行内容文件的权限.
     * <p>
     * 源文件已是可执行内容时不拦截：操作未引入新的可执行内容，仅变更名称或位置。
     *
     * @param   storageId
     *          存储源 ID
     * @param   sourceName
     *          源文件名称
     * @param   targetName
     *          目标文件名称
     */
    public void checkIntroduceActiveContent(Integer storageId, String sourceName, String targetName) {
        if (ActiveContentFileUtils.isActiveContent(sourceName) || !ActiveContentFileUtils.isActiveContent(targetName)) {
            return;
        }
        if (!hasUploadActiveContentPermission(storageId)) {
            throw new StorageSourceIllegalOperationBizException(storageId,
                    FileOperatorTypeEnum.UPLOAD_ACTIVE_CONTENT.getValue(), FileOperatorTypeEnum.UPLOAD_ACTIVE_CONTENT.getName());
        }
    }

    /**
     * 判断当前用户是否可以在指定存储源上传指定名称的文件（仅对可执行内容文件有限制）.
     *
     * @param   storageId
     *          存储源 ID
     * @param   fileName
     *          文件名称
     * @return  是否允许上传
     */
    public boolean canUploadActiveContent(Integer storageId, String fileName) {
        if (!ActiveContentFileUtils.isActiveContent(fileName)) {
            return true;
        }
        return hasUploadActiveContentPermission(storageId);
    }

    private boolean hasUploadActiveContentPermission(Integer storageId) {
        return userStorageSourceService.checkCurrentUserPermission(storageId, FileOperatorTypeEnum.UPLOAD_ACTIVE_CONTENT);
    }

    /**
     * 判断系统是否允许在线预览可执行内容.
     *
     * @return  是否允许在线预览
     */
    public boolean isActiveContentPreviewAllowed() {
        return BooleanUtils.isTrue(systemConfigService.getSystemConfig().getAllowActiveContentPreview());
    }

}