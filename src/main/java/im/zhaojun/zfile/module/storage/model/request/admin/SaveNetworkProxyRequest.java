package im.zhaojun.zfile.module.storage.model.request.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "新增 / 编辑网络出站代理请求")
public class SaveNetworkProxyRequest {

    @Schema(title = "代理 ID, 新增时留空, 编辑时必填", example = "1")
    private Integer id;

    @Schema(title = "代理名称", example = "香港节点-HTTP")
    private String name;

    @Schema(title = "代理协议", example = "HTTP", description = "HTTP / SOCKS")
    private String type;

    @Schema(title = "代理主机 IP / 域名", example = "127.0.0.1")
    private String host;

    @Schema(title = "代理端口", example = "7890")
    private Integer port;

    @Schema(title = "代理认证用户名, 无认证则留空")
    private String username;

    @Schema(title = "代理认证密码, 无认证则留空")
    private String password;

    @Schema(title = "备注")
    private String remark;

}