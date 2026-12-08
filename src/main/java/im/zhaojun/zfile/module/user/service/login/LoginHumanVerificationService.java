package im.zhaojun.zfile.module.user.service.login;

import im.zhaojun.zfile.module.user.model.request.LoginVerificationRequest;
import im.zhaojun.zfile.module.user.service.login.verify.impl.ImgCodeLoginVerifyService;
import im.zhaojun.zfile.module.user.service.login.verify.impl.TurnstileLoginVerifyService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 登录人机验证编排服务。
 */
@Service
@RequiredArgsConstructor
public class LoginHumanVerificationService {

    private final ImgCodeLoginVerifyService imgCodeLoginVerifyService;

    private final TurnstileLoginVerifyService turnstileLoginVerifyService;

    /**
     * 按统一顺序执行图形验证码和 Turnstile 校验。
     *
     * @param   request
     *          登录请求
     */
    public void verify(LoginVerificationRequest request) {
        imgCodeLoginVerifyService.verify(request);
        turnstileLoginVerifyService.verify(request);
    }

}