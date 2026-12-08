package im.zhaojun.zfile.module.storage.model.result;

import im.zhaojun.zfile.module.storage.model.bo.InitializationInfoBO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@AllArgsConstructor
@Schema(description = "保存存储源响应类")
public class SaveStorageSourceResult {

    @Schema(title = "存储源 ID")
    private Integer id;

    @Schema(title = "存储源初始化状态信息，停用状态为空")
    private InitializationInfoBO initializationInfo;

}