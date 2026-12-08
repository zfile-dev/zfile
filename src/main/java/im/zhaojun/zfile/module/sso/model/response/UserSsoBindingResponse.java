package im.zhaojun.zfile.module.sso.model.response;

import im.zhaojun.zfile.module.sso.model.enums.SsoProtocolType;
import lombok.Data;

import java.util.Date;

/**
 * 用户外部账号绑定信息。
 */
@Data
public class UserSsoBindingResponse {

    private Integer id;

    private Integer userId;

    private Integer ssoConfigId;

    private String provider;

    private String providerName;

    private String providerIcon;

    private SsoProtocolType protocolType;

    private String externalUsername;

    private String maskedEmail;

    private String displayName;

    private String avatar;

    private Boolean providerEnabled;

    private Date createdAt;

    private Date lastLoginAt;

}