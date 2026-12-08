package im.zhaojun.zfile.module.storage.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 当前目录列表的缓存状态。
 *
 * @author zhaojun
 */
@Data
@Schema(title = "目录缓存状态")
public class DirectoryCacheInfoResult {

    @Schema(title = "本次列表是否来自缓存")
    private Boolean hit;

    @Schema(title = "缓存时间（毫秒时间戳）", description = "目录规则为不缓存时为 null")
    private Long cachedAt;

    @Schema(title = "过期时间（毫秒时间戳）", description = "目录规则为不缓存时为 null")
    private Long expireAt;

    @Schema(title = "生效的过期时间（秒）", description = "0 表示不缓存")
    private Integer ttlSeconds;

    @Schema(title = "使用存储源默认过期时间")
    private boolean defaultRule;

    @Schema(title = "生效规则所在目录", description = "相对当前用户根目录；使用存储源默认过期时间或规则位于用户根目录之上时为 null")
    private String rulePath;

}