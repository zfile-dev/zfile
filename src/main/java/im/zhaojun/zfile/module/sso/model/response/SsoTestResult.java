package im.zhaojun.zfile.module.sso.model.response;

import im.zhaojun.zfile.module.sso.model.identity.ExternalIdentity;
import tools.jackson.databind.JsonNode;

import java.util.Map;

/**
 * SSO 测试登录返回的外部身份及原始接口数据。
 */
public record SsoTestResult(ExternalIdentity identity, JsonNode resolvedProfile,
                            Map<String, Object> rawResponses) {
}