package im.zhaojun.zfile.module.user.service.login;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import im.zhaojun.zfile.module.user.constant.LoginType;
import im.zhaojun.zfile.module.user.service.login.UserLoginPolicyService.Restriction;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.List;

@Slf4j
@Component
public class LoginSessionRevoker {

    // 数据库会话撤销依赖独立提交，不能复用已提交但尚未解绑的业务连接。
    @TransactionalEventListener
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void revoke(Restriction change) {
        try {
            if (change.userId() != null) {
                revoke(StpUtil.getSessionByLoginId(change.userId(), false), change);
            } else {
                for (String id : StpUtil.searchSessionId("", 0, -1, false)) {
                    revoke(StpUtil.getSessionBySessionId(id), change);
                }
            }
        } catch (RuntimeException e) {
            log.error("登录策略已保存，检查现有会话失败，异常类型 {}", e.getClass().getName());
        }
    }

    private void revoke(SaSession session, Restriction change) {
        if (session == null || session.getTerminalList() == null) {
            return;
        }
        for (var terminal : List.copyOf(session.getTerminalList())) {
            Object type = terminal.getExtra(LoginParameterEnricher.EXTRA_LOGIN_TYPE);
            Object provider = terminal.getExtra(LoginParameterEnricher.EXTRA_SSO_PROVIDER_ID);
            String key = LoginType.SSO.equals(type) ? "sso:" + provider : String.valueOf(type);
            if (type == null || (LoginType.SSO.equals(type) && provider == null) || key.equals(change.disabled())
                    || !LoginPolicy.allows(change.policy(), key)) {
                try {
                    StpUtil.kickoutByTokenValue(terminal.getTokenValue());
                } catch (RuntimeException e) {
                    log.error("登录策略已保存，撤销会话失败，异常类型 {}", e.getClass().getName());
                }
            }
        }
    }

}