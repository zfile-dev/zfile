package im.zhaojun.zfile.module.sso.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * SSO 登录方式排序请求。
 *
 * @author zhaojun
 */
@Data
@Schema(title = "SSO 登录方式排序请求")
public class SsoConfigOrderRequest {

    @Schema(title = "按显示顺序排列的 SSO 配置 ID")
    @NotEmpty(message = "SSO 配置排序不能为空")
    private List<@NotNull(message = "SSO 配置 ID 不能为空") Integer> ids;

}