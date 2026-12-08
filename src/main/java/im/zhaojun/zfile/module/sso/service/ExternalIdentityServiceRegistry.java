package im.zhaojun.zfile.module.sso.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.ErrorPageBizException;
import im.zhaojun.zfile.module.sso.model.enums.SsoProtocolType;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 外部身份认证服务注册表。
 */
@Component
public class ExternalIdentityServiceRegistry {

    private final Map<SsoProtocolType, ExternalIdentityService> services = new EnumMap<>(SsoProtocolType.class);

    /**
     * 创建注册表。
     *
     * @param   serviceList
     *          外部身份认证服务列表
     */
    public ExternalIdentityServiceRegistry(List<ExternalIdentityService> serviceList) {
        serviceList.forEach(service -> services.put(service.protocolType(), service));
    }

    /**
     * 获取指定协议的身份认证服务。
     *
     * @param   protocolType
     *          认证协议
     * @return  身份认证服务
     */
    public ExternalIdentityService get(SsoProtocolType protocolType) {
        ExternalIdentityService service = services.get(protocolType);
        if (service == null) {
            throw new ErrorPageBizException(ErrorCode.BIZ_SSO_IDENTITY_INVALID);
        }
        return service;
    }

}