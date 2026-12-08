package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.core.filter.CurrentUserIdProvider;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import org.springframework.stereotype.Component;

/**
 * 当前请求用户 ID 提供者实现, 委托 {@link ZFileAuthUtil} 从请求上下文解析用户身份.
 *
 * @author zhaojun
 */
@Component
public class CurrentUserIdProviderImpl implements CurrentUserIdProvider {

    @Override
    public Integer getCurrentUserId() {
        return ZFileAuthUtil.getCurrentUserId();
    }

}