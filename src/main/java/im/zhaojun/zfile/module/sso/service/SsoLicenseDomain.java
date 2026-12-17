package im.zhaojun.zfile.module.sso.service;

import org.springframework.stereotype.Component;

/**
 * 跨 SSO 跳转传递授权校验域名，不传递授权结果。
 */
public interface SsoLicenseDomain {

    String capture();

    void restore(String domain);

    default void runSync(String domain, Runnable action) {
        action.run();
    }

    @Component
    class Default implements SsoLicenseDomain {

        @Override
        public String capture() {
            return null;
        }

        @Override
        public void restore(String domain) {
        }

    }

}