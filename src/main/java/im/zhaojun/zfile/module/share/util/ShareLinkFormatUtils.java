package im.zhaojun.zfile.module.share.util;

import cn.hutool.core.io.FileUtil;
import im.zhaojun.zfile.core.util.DateUtils;
import im.zhaojun.zfile.core.util.ExcelExportUtils.Column;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.share.model.dto.ShareEntryDTO;
import im.zhaojun.zfile.module.share.model.dto.SharePermissionDTO;
import im.zhaojun.zfile.module.share.model.result.ShareLinkResult;
import im.zhaojun.zfile.module.user.util.UserDisplayNameUtils;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 分享链接展示格式化工具类。
 *
 * @author zhaojun
 */
public final class ShareLinkFormatUtils {

    private ShareLinkFormatUtils() {
    }

    /**
     * 构建分享访问 URL。
     *
     * @param   backendUrl
     *          后端访问地址
     * @param   shareKey
     *          分享 key（写入前做路径段编码）
     * @return  完整分享 URL
     */
    public static String buildShareUrl(String backendUrl, String shareKey) {
        String encodedShareKey = UriUtils.encodePathSegment(shareKey, StandardCharsets.UTF_8);
        return StringUtils.removeDuplicateSlashes(backendUrl + "/share/" + encodedShareKey);
    }

    /**
     * 构建分享文件的站内下载地址 {@code /api/share/download/{shareKey}?path=...&sign=...}。
     *
     * @param   shareKey
     *          分享 key（写入前做路径段编码）
     * @param   path
     *          相对分享根目录的文件路径（写入前按路径段编码，保留 /）
     * @param   sign
     *          下载签名
     * @return  以 / 开头的相对地址
     */
    public static String buildDownloadPath(String shareKey, String path, String sign) {
        return "/api/share/download/" + UriUtils.encodePathSegment(shareKey, StandardCharsets.UTF_8)
                + "?path=" + StringUtils.encodeAllIgnoreSlashes(path)
                + "&sign=" + sign;
    }

    /**
     * 将分享条目列表格式化为逗号分隔的名称串。没有条目的分享以分享目录本身为根，返回目录名；分享目录为根目录时返回占位符。
     *
     * @param   shareLinkResult
     *          分享链接结果
     * @return  条目名称串
     */
    public static String formatShareEntries(ShareLinkResult shareLinkResult) {
        List<ShareEntryDTO> shareEntries = shareLinkResult.getShareEntries();
        if (shareEntries == null || shareEntries.isEmpty()) {
            String folderName = FileUtil.getName(shareLinkResult.getSharePath());
            return StringUtils.isEmpty(folderName) ? "-" : folderName;
        }
        return shareEntries.stream()
                .map(ShareEntryDTO::getName)
                .filter(name -> !StringUtils.isEmpty(name))
                .collect(Collectors.joining(", "));
    }

    /**
     * 分享列表导出列。管理员导出包含创建用户与分享密码列，用户导出不含这两列。
     *
     * @param   backendUrl
     *          后端访问地址，用于生成分享链接列
     * @param   admin
     *          是否为管理员导出
     * @return  导出列定义
     */
    public static List<Column<ShareLinkResult>> exportColumns(String backendUrl, boolean admin) {
        List<Column<ShareLinkResult>> columns = new ArrayList<>();
        columns.add(new Column<>("分享 key", 16, ShareLinkResult::getShareKey));
        columns.add(new Column<>("分享链接", 50, r -> buildShareUrl(backendUrl, r.getShareKey())));
        if (admin) {
            columns.add(new Column<>("创建用户", 24,
                    r -> UserDisplayNameUtils.resolveDisplayName(r.getUsername(), r.getNickname())));
        }
        columns.add(new Column<>("存储源", 30,
                r -> StringUtils.isEmpty(r.getStorageName()) ? r.getStorageKey() : r.getStorageName()));
        columns.add(new Column<>("分享路径", 45, ShareLinkResult::getSharePath));
        columns.add(new Column<>("分享内容", 45, ShareLinkFormatUtils::formatShareEntries));
        columns.add(new Column<>("分享类型", 18, r -> r.getShareType() == null ? "-" : r.getShareType().getDescription()));
        columns.add(new Column<>("是否需密码", 12, r -> Boolean.TRUE.equals(r.getNeedPassword()) ? "是" : "否"));
        if (admin) {
            columns.add(new Column<>("分享密码", 18, ShareLinkResult::getPassword));
        }
        columns.add(new Column<>("忽略文件夹密码", 16, r -> Boolean.TRUE.equals(r.getIgnoreFolderPassword()) ? "是" : "否"));
        columns.add(new Column<>("分享权限", 36, r -> formatPermission(r.getPermission())));
        columns.add(new Column<>("创建时间", 20, r -> DateUtils.formatDateTime(r.getCreateDate())));
        columns.add(new Column<>("有效期至", 20, r -> DateUtils.formatDateTime(r.getExpireDate())));
        columns.add(new Column<>("访问次数", 12, ShareLinkResult::getAccessCount));
        columns.add(new Column<>("下载次数", 12, ShareLinkResult::getDownloadCount));
        columns.add(new Column<>("状态", 12, r -> Boolean.TRUE.equals(r.getExpired()) ? "已过期" : "有效"));
        return columns;
    }

    /**
     * 将分享权限格式化为逗号分隔的名称串，预览和下载类权限都不允许时返回「仅浏览」。
     *
     * @param   permission
     *          分享权限
     * @return  权限名称串
     */
    public static String formatPermission(SharePermissionDTO permission) {
        if (permission == null) {
            return "-";
        }
        List<String> names = new ArrayList<>(4);
        if (Boolean.TRUE.equals(permission.getPreview())) {
            names.add("预览");
        }
        if (Boolean.TRUE.equals(permission.getDownload())) {
            names.add("下载");
        }
        if (Boolean.TRUE.equals(permission.getBatchDownload())) {
            names.add("批量下载");
        }
        if (Boolean.TRUE.equals(permission.getPackageDownload())) {
            names.add("打包下载");
        }
        return names.isEmpty() ? "仅浏览" : String.join(", ", names);
    }

}