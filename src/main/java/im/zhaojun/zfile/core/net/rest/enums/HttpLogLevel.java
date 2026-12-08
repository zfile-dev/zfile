package im.zhaojun.zfile.core.net.rest.enums;

/**
 * HTTP 日志级别。
 */
public enum HttpLogLevel {

    /**
     * 不记录任何日志。
     */
    NONE,

    /**
     * 仅记录首行（方法、URL、状态码）。
     */
    BASIC,

    /**
     * 记录首行及 Header。
     */
    HEADERS,

    /**
     * 记录首行、Header 以及 Body。
     */
    BODY

}