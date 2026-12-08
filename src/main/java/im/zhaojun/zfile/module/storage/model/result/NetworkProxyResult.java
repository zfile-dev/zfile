package im.zhaojun.zfile.module.storage.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.Date;
import java.util.List;

@Data
@Schema(description = "网络出站代理管理端回显结果")
public class NetworkProxyResult {

    @Schema(title = "代理 ID", example = "1")
    private Integer id;

    @Schema(title = "代理名称", example = "香港节点-HTTP")
    private String name;

    @Schema(title = "代理协议", example = "HTTP", description = "HTTP / SOCKS")
    private String type;

    @Schema(title = "代理主机 IP / 域名", example = "127.0.0.1")
    private String host;

    @Schema(title = "代理端口", example = "7890")
    private Integer port;

    @Schema(title = "代理认证用户名, 无认证则为空")
    private String username;

    @Schema(title = "代理认证密码, 无认证则为空")
    private String password;

    @Schema(title = "备注")
    private String remark;

    @Schema(title = "创建时间")
    private Date createTime;

    @Schema(title = "更新时间")
    private Date updateTime;

    @Schema(title = "引用该代理的存储源详情列表")
    private List<ReferencedStorage> storageList;

    @Data
    @Schema(description = "代理引用的存储源简要信息")
    public static class ReferencedStorage {

        @Schema(title = "存储源 ID", example = "1")
        private Integer id;

        @Schema(title = "存储源名称", example = "OneDrive 团队盘")
        private String name;

        @Schema(title = "存储源别名 key", example = "onedrive")
        private String key;

        @Schema(title = "存储源类型标识", example = "onedrive")
        private String type;

        @Schema(title = "存储源类型名称", example = "OneDrive")
        private String typeDescription;

        @Schema(title = "存储源是否启用")
        private Boolean enable;

    }

}