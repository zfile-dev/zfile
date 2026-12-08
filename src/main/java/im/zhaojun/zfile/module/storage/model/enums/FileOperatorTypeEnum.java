package im.zhaojun.zfile.module.storage.model.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.annotation.RegisterReflection;

import java.lang.reflect.Field;

/**
 * 文件操作类型枚举
 *
 * @author zhaojun
 */
@Slf4j
@Getter
@AllArgsConstructor
// 通过字段反射读取 @Deprecated，并通过 @EnumValue 参与枚举值转换。
@RegisterReflection(memberCategories = {MemberCategory.ACCESS_PUBLIC_FIELDS, MemberCategory.ACCESS_DECLARED_FIELDS})
public enum FileOperatorTypeEnum {

    @Deprecated
    AVAILABLE("是否可用", "available",
            "显示且可访问存储源，匿名用户通过 URL 也无法访问. 但不影响直链/短链下载.",
            PermissionCategory.FILE_WRITE, new String[]{}),
    NEW_FOLDER("新建文件夹", "newFolder",
            "关闭此权限会同时关闭上传文件夹的功能",
            PermissionCategory.FILE_WRITE, new String[]{}),
    UPLOAD("上传", "upload",
            null,
            PermissionCategory.FILE_WRITE, new String[]{}),
    UPLOAD_OVERWRITE("允许覆盖上传", "uploadOverwrite",
            null,
            PermissionCategory.FILE_WRITE, new String[]{"upload"}),
    UPLOAD_ACTIVE_CONTENT("上传可执行内容", "uploadActiveContent",
            "允许上传 HTML、SVG 等可在浏览器中执行脚本的文件，或将其他文件重命名/移动/复制为此类文件。此类文件可能被用于 XSS 攻击，建议仅授予可信用户",
            PermissionCategory.SECURITY, new String[]{"upload"}),
    NEW_FILE("新建文件", "newFile",
            null,
            PermissionCategory.FILE_WRITE, new String[]{"upload"}),
    TEXT_EDIT("文本编辑", "textEdit",
            "允许在线编辑文本/代码文件。保存会覆盖原文件，需同时具有下载、上传和允许覆盖上传权限；权限不足时仅可预览",
            PermissionCategory.FILE_EDIT, new String[]{"download", "upload", "uploadOverwrite"}),
    ONLYOFFICE_EDIT("OnlyOffice 编辑", "onlyOfficeEdit",
            "允许使用 OnlyOffice 编辑 Office 文档。如果没有上传权限，则只能预览不支持编辑保存",
            PermissionCategory.FILE_EDIT, new String[]{"download", "upload"}),
    PREVIEW("预览", "preview",
            "控制视频、音频、Office 等格式是否支持预览",
            PermissionCategory.FILE_WRITE, new String[]{}),
    DOWNLOAD("下载", "download",
            "如允许预览，但不允许下载，则只是隐藏下载按钮而已，无法真正防止下载。且不会限制直链下载。",
            PermissionCategory.BATCH_OPS, new String[]{}),
    BATCH_DOWNLOAD("批量下载", "batchDownload",
            null,
            PermissionCategory.BATCH_OPS, new String[]{"download"}),
    PACKAGE_DOWNLOAD("打包下载", "packageDownload",
            "建议不要开放此权限给普通用户，且仅建议本地存储使用，不然可能会造成 API 风控/高昂费用",
            PermissionCategory.BATCH_OPS, new String[]{"download"}),
    COPY_DOWNLOAD_LINK("复制下载链接", "copyDownloadLink",
            "如允许则右键菜单会增加复制文件下载链接功能（不是直链和短链，而是存储源本身的下载链接）",
            PermissionCategory.BATCH_OPS, new String[]{"download"}),
    RENAME("重命名", "rename",
            null,
            PermissionCategory.FILE_WRITE, new String[]{}),
    COPY("复制", "copy",
            null,
            PermissionCategory.FILE_WRITE, new String[]{}),
    MOVE("移动", "move",
            null,
            PermissionCategory.FILE_WRITE, new String[]{}),
    DELETE("删除", "delete",
            null,
            PermissionCategory.FILE_WRITE, new String[]{}),
    SEARCH("搜索", "search",
            "如您未启用存储源搜索功能, 此处授权也不会生效.",
            PermissionCategory.FILE_WRITE, new String[]{}),
    LINK("获取直链", "generateLink",
            null,
            PermissionCategory.LINK_SHARE, new String[]{}),
    SHORT_LINK("生成短链", "generateShortLink",
            null,
            PermissionCategory.LINK_SHARE, new String[]{}),
    CUSTOM_SHORT_LINK_KEY("自定义短链 key", "customShortLinkKey",
            "允许用户在生成短链时使用自定义 key，而不是系统自动生成",
            PermissionCategory.LINK_SHARE, new String[]{"generateShortLink"}),
    SHARE_LINK("创建分享链接", "createShareLink",
            "允许用户创建分享链接",
            PermissionCategory.LINK_SHARE, new String[]{}),
    CUSTOM_SHARE_KEY("自定义分享链接 key", "customShareKey",
            "允许用户在创建分享链接时使用自定义 key，而不是系统自动生成",
            PermissionCategory.LINK_SHARE, new String[]{"createShareLink"}),
    IGNORE_PASSWORD("忽略密码", "ignorePassword",
            "勾选上，则会忽略所有密码规则，免输入密码",
            PermissionCategory.SECURITY, new String[]{}),
    IGNORE_SHARE_FOLDER_PASSWORD("允许创建忽略文件夹密码的分享", "ignoreShareFolderPassword",
            "勾选后，该用户在创建分享时可勾选「忽略文件夹密码」选项；\n开启后，访问分享时无需输入分享范围内的文件夹密码。",
            PermissionCategory.SECURITY, new String[]{"createShareLink"}),
    IGNORE_HIDDEN("忽略隐藏", "ignoreHidden",
            "勾选上，则会忽略所有隐藏规则，可查看所有文件夹和文件",
            PermissionCategory.SECURITY, new String[]{}),
    ;


    /**
     * 操作类型描述
     */
    private final String name;

    /**
     * 操作类型值
     */
    @EnumValue
    @JsonValue
    private final String value;

    /**
     * 辅助提示信息
     */
    private final String tips;

    /**
     * 权限所属分组
     */
    private final PermissionCategory category;

    /**
     * 依赖的权限（value 列表）
     */
    private final String[] requires;

    /**
     * 判断当前权限是否已废弃。
     *
     * @return  true 表示已废弃
     */
    public boolean isDeprecated() {
        try {
            Field field = getClass().getField(name());
            return field.isAnnotationPresent(Deprecated.class);
        } catch (NoSuchFieldException e) {
            log.error("获取枚举类注解失败", e);
        }

        return false;
    }

}