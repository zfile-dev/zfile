package im.zhaojun.zfile.module.storage.model.enums;

import lombok.Getter;

import java.util.Arrays;

/**
 * WebDAV 文件复制回退级别.
 *
 * @author zhaojun
 */
@Getter
public enum WebdavCopyFallbackLevel {

    /** 仅使用 WebDAV COPY */
    NONE("none"),

    /** COPY 失败时使用源目录临时副本和 MOVE */
    SERVER_SIDE("serverSide"),

    /** 服务端回退仍失败时通过 ZFile 流式下载再上传 */
    STREAM("stream");

    private final String value;

    WebdavCopyFallbackLevel(String value) {
        this.value = value;
    }

    /**
     * 是否允许服务端 COPY+MOVE 回退.
     *
     * @return  是否允许服务端回退
     */
    public boolean allowsServerSideFallback() {
        return this == SERVER_SIDE || this == STREAM;
    }

    /**
     * 是否允许流式下载再上传回退.
     *
     * @return  是否允许流式回退
     */
    public boolean allowsStreamFallback() {
        return this == STREAM;
    }

    /**
     * 将存储值转换为回退级别，空值或未知值使用服务端回退.
     *
     * @param   value
     *          存储配置值
     * @return  回退级别
     */
    public static WebdavCopyFallbackLevel fromValue(String value) {
        return Arrays.stream(values())
                .filter(level -> level.value.equalsIgnoreCase(value))
                .findFirst()
                .orElse(SERVER_SIDE);
    }

}