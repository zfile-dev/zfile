package im.zhaojun.zfile.module.system.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
@Schema(description = "数据库 VACUUM 压缩结果")
public class DbVacuumResult {

    @Schema(description = "VACUUM 执行前数据库文件大小（字节）")
    private Long beforeBytes;

    @Schema(description = "VACUUM 执行后数据库文件大小（字节）")
    private Long afterBytes;

    @Schema(description = "本次回收的空间大小（字节），= beforeBytes - afterBytes，小于 0 时按 0 处理")
    private Long reclaimedBytes;

    @Schema(description = "本次回收空间的可读大小", example = "10 MB")
    private String reclaimedReadable;

    @Schema(description = "VACUUM 执行耗时（毫秒）")
    private long durationMs;

}