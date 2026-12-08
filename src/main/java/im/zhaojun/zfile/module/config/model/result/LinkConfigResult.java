package im.zhaojun.zfile.module.config.model.result;

import im.zhaojun.zfile.module.config.model.request.UpdateLinkSettingRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * @author zhaojun
 */
@Schema(description = "直链设置响应参数类")
@Data
@EqualsAndHashCode(callSuper = true)
public class LinkConfigResult extends UpdateLinkSettingRequest {

}