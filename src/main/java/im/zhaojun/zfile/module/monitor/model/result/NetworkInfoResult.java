package im.zhaojun.zfile.module.monitor.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 网络信息结果
 *
 * @author zhaojun
 */
@Data
@Schema(description = "网络信息")
public class NetworkInfoResult {

    @Schema(description = "上传速率（字节/秒）", example = "1048576")
    private Long uploadSpeed;

    @Schema(description = "下载速率（字节/秒）", example = "5242880")
    private Long downloadSpeed;

}