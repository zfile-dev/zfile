package im.zhaojun.zfile.core.util.matcher.impl;

import im.zhaojun.zfile.core.constant.RuleTypeConstant;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.core.util.matcher.AbstractRuleMatcher;
import lombok.extern.slf4j.Slf4j;

/**
 * 匹配 IPv4 / IPv6 地址或 CIDR 网段，如 {@code 192.168.0.0/24}、{@code 2001:db8::/32}。
 * 规则与测试值均只接受 IP 字面量，不做域名解析。
 *
 * @author zhaojun
 */
@Slf4j
public class IpRuleMatcher extends AbstractRuleMatcher {

    @Override
    public boolean match(String ruleExpression, String testStr) {
        boolean match = ClientIpUtils.matchesIpRule(testStr, ruleExpression);
        if (log.isDebugEnabled()) {
            log.debug("IP 匹配结果: {}, 规则表达式: {}, 测试值: {}", match, ruleExpression, testStr);
        }
        return match;
    }

    @Override
    public String getRuleType() {
        return RuleTypeConstant.IP;
    }

}