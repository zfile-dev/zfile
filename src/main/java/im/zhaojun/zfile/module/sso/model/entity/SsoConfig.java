package im.zhaojun.zfile.module.sso.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;
import im.zhaojun.zfile.module.sso.model.enums.SsoProtocolType;
import im.zhaojun.zfile.module.sso.model.enums.SsoUnboundPolicy;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 单点登录厂商配置
 *
 * @author OnEvent
 */
@Data
@Schema(title = "单点登录厂商配置")
@TableName(value = "`sso_config`")
public class SsoConfig implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    @TableField(value = "provider")
    @Schema(title = "OIDC/OAuth2 厂商名", example = "Logto", description = "简称，仅可包含数字、字母，-，_")
    @NotBlank(message = "OIDC/OAuth2 厂商名不能为空")
    private String provider;

    @TableField(value = "`name`")
    @Schema(title = "显示名称", description = "登录页悬浮到图标上的名称")
    @NotBlank(message = "显示名称不能为空")
    private String name;

    @TableField(value = "`icon`")
    @Schema(title = "ICON", description = "登录页显示的图标，支持 URL、SVG、Base64 格式")
    @NotBlank(message = "ICON 不能为空")
    private String icon;

    @TableField(value = "`client_id`")
    @Schema(title = "在 SSO 厂商处生成的 ID")
    private String clientId;

    @TableField(value = "`client_secret`")
    @Schema(title = "在 SSO 厂商处生成的密钥")
    private String clientSecret;

    @TableField(value = "`wework_corp_id`")
    @Schema(title = "企业微信企业 ID")
    private String weworkCorpId;

    @TableField(value = "`wework_agent_id`")
    @Schema(title = "企业微信应用 ID")
    private String weworkAgentId;

    @TableField(value = "`wework_corp_secret`")
    @Schema(title = "企业微信应用密钥")
    private String weworkCorpSecret;

    @TableField(value = "`auth_url`")
    @Schema(title = "SSO 厂商提供的授权端点")
    private String authUrl;

    @TableField(value = "`token_url`")
    @Schema(title = "SSO 厂商提供的 Token 端点")
    private String tokenUrl;

    @TableField(value = "`user_info_url`")
    @Schema(title = "SSO 厂商提供的用户信息端点")
    private String userInfoUrl;

    @TableField(value = "`scope`")
    @Schema(title = "SSO 厂商提供的授权范围")
    private String scope;

    @TableField(value = "`protocol_type`")
    @Schema(title = "认证协议")
    @NotNull(message = "认证协议不能为空")
    private SsoProtocolType protocolType;

    @TableField(value = "`issuer`")
    @Schema(title = "OIDC Issuer")
    private String issuer;

    @TableField(value = "`discovery_url`")
    @Schema(title = "OIDC Discovery 地址")
    private String discoveryUrl;

    @TableField(value = "`jwks_url`")
    @Schema(title = "OIDC JWK Set 地址")
    private String jwksUrl;

    @TableField(value = "`subject_field`")
    @Schema(title = "OAuth2 外部账号唯一 ID 字段")
    private String subjectField;

    @TableField(value = "`display_name_field`")
    @Schema(title = "外部显示名称字段")
    private String displayNameField;

    @TableField(value = "`username_field`")
    @Schema(title = "外部用户名字段")
    private String usernameField;

    @TableField(value = "`email_field`")
    @Schema(title = "外部邮箱字段")
    private String emailField;

    @TableField(value = "`avatar_field`")
    @Schema(title = "外部头像字段")
    private String avatarField;

    @TableField(value = "`unbound_policy`")
    @Schema(title = "未绑定账号处理策略")
    @NotNull(message = "未绑定账号处理策略不能为空")
    private SsoUnboundPolicy unboundPolicy;

    @TableField(value = "`identity_config_confirmed`")
    @Schema(title = "身份配置是否已确认")
    @NotNull(message = "请确认外部身份配置")
    private Boolean identityConfigConfirmed;

    @TableField(value = "`enabled`")
    @Schema(title = "是否启用")
    @NotNull(message = "启用状态不能为空")
    private Boolean enabled;

    @TableField(value = "`order_num`")
    @Schema(title = "排序", description = "数字越小越靠前")
    private Integer orderNum;

}