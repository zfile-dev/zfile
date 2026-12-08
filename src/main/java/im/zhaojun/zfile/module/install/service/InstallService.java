package im.zhaojun.zfile.module.install.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.install.model.request.InstallSystemRequest;
import im.zhaojun.zfile.module.user.service.PasswordPolicyService;
import im.zhaojun.zfile.module.user.service.UserService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

@Service
public class InstallService {

    @Resource
    private SystemConfigService systemConfigService;

    @Resource
    private UserService userService;

    @Resource
    private InstallCommandService installCommandService;

    /**
     * 初始化管理员账号和站点配置。密码校验与哈希在写入事务之前完成，写入见 {@link InstallCommandService#install}。
     *
     * @param   installSystemRequest
     *          系统初始化请求
     */
    public void install(InstallSystemRequest installSystemRequest) {
        if (Boolean.TRUE.equals(getSystemIsInstalled())) {
            throw new BizException(ErrorCode.BIZ_SYSTEM_ALREADY_INIT);
        }

        PasswordPolicyService.PreparedPassword prepared =
                userService.prepareAdminPassword(installSystemRequest.getPassword());
        installCommandService.install(installSystemRequest, prepared);
    }

    /**
     * 获取系统是否已初始化。
     *
     * @return  是否已初始化
     */
    public Boolean getSystemIsInstalled() {
        return systemConfigService.getSystemConfig().getInstalled();
    }

}