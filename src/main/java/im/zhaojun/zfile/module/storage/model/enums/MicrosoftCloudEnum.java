package im.zhaojun.zfile.module.storage.model.enums;

import im.zhaojun.zfile.core.config.ZFileProperties;
import im.zhaojun.zfile.core.util.StringUtils;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.function.Function;

/**
 * 微软云的服务区域。OneDrive、SharePoint 的存储源和授权流程按区域选择 Graph 端点、登录端点和全局 OAuth2 应用配置。
 *
 * @author zhaojun
 */
@Getter
@AllArgsConstructor
public enum MicrosoftCloudEnum {

    /**
     * 国际版
     */
    GLOBAL("graph.microsoft.com", "login.microsoftonline.com", ZFileProperties::getOnedrive),

    /**
     * 世纪互联版
     */
    CHINA("microsoftgraph.chinacloudapi.cn", "login.partner.microsoftonline.cn", ZFileProperties::getOnedriveChina);

    private final String graphEndPoint;

    private final String authenticateEndPoint;

    @Getter(AccessLevel.NONE)
    private final Function<ZFileProperties, ZFileProperties.OAuth2Properties> oauth2Properties;

    public String getAuthorizeUrl() {
        return "https://" + authenticateEndPoint + "/common/oauth2/v2.0/authorize";
    }

    public String getTokenUrl() {
        return "https://" + authenticateEndPoint + "/common/oauth2/v2.0/token";
    }

    public ZFileProperties.OAuth2Properties getOAuth2Properties(ZFileProperties properties) {
        return oauth2Properties.apply(properties);
    }

    /**
     * 解析一项 OAuth2 应用参数：存储源或授权请求未填写（null 或空串）时使用该区域全局配置中的同名值，各项单独判断。
     *
     * @param   properties
     *          全局配置
     *
     * @param   value
     *          存储源或授权请求中填写的值
     *
     * @param   globalField
     *          从该区域全局 OAuth2 配置中取同名值
     *
     * @return  实际使用的值
     */
    public String resolveOAuth2Value(ZFileProperties properties, String value,
                                     Function<ZFileProperties.OAuth2Properties, String> globalField) {
        return StringUtils.isEmpty(value) ? globalField.apply(getOAuth2Properties(properties)) : value;
    }

}