package im.zhaojun.zfile.module.log.model.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 审计日志详情 scene 字段枚举。
 *
 * @author zhaojun
 */
@Getter
@AllArgsConstructor
public enum AuditLogSceneEnum {

    FILE_LIST("fileList"),
    FILE_ITEM("fileItem"),
    VALIDATE("validate"),
    VERIFY("verify"),
    FILE_OPERATION("fileOperation"),
    DELETE_PARENT("deleteParent"),
    DELETE_SOURCE_FOLDER("deleteSourceFolder"),
    MOVE_SOURCE_FOLDER("moveSourceFolder"),
    COPY_SOURCE_FOLDER("copySourceFolder"),
    PROXY_UPLOAD("proxyUpload"),
    TUS("tus"),
    S3_MULTIPART("s3Multipart"),
    WEBDAV("webdav");

    private final String value;

}