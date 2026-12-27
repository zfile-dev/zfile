package im.zhaojun.zfile.module.storage.model.enums;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 新建文件模板类型。
 *
 * <p>替换 Office 模板时须保留枚举指定的文件名，并确认空白 OOXML 文件可在 OnlyOffice 中打开。
 *
 * @author zhaojun
 */
@Getter
@AllArgsConstructor
public enum NewFileTemplateTypeEnum {

    /**
     * 纯文本文件
     */
    TXT("txt", null),

    /**
     * JSON 文件
     */
    JSON("json", null),

    /**
     * Markdown 文件
     */
    MARKDOWN("md", null),

    /**
     * Word 文档
     */
    DOCX("docx", "templates/new-file/blank.docx"),

    /**
     * Excel 表格
     */
    XLSX("xlsx", "templates/new-file/blank.xlsx"),

    /**
     * PowerPoint 演示文稿
     */
    PPTX("pptx", "templates/new-file/blank.pptx");

    /**
     * 文件扩展名
     */
    private final String extension;

    /**
     * classpath 模板路径, 纯文本类型为 null
     */
    private final String classpathTemplate;

    /**
     * 忽略大小写解析新建文件模板类型.
     *
     * @param   value
     *          模板类型值
     * @return  新建文件模板类型
     */
    public static NewFileTemplateTypeEnum ofIgnoreCase(String value) {
        for (NewFileTemplateTypeEnum item : values()) {
            if (item.name().equalsIgnoreCase(value)) {
                return item;
            }
        }
        throw new BizException(ErrorCode.BIZ_UNSUPPORTED_OPERATION_TYPE);
    }

}