package im.zhaojun.zfile.module.sso.service;

import im.zhaojun.zfile.module.sso.model.credential.SsoCredentialPurpose;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@DisplayName("SSO 一次性凭证服务测试")
class SsoOneTimeCredentialServiceTest {

    @Test
    @DisplayName("凭证只能按正确用途消费一次，按错误用途或过期后消费返回空且凭证作废")
    void consume_validCredential_shouldOnlySucceedOnce() {
        SsoOneTimeCredentialService service = new SsoOneTimeCredentialService(
                Clock.fixed(Instant.parse("2026-07-10T00:00:00Z"), ZoneOffset.UTC));
        String code = service.create(SsoCredentialPurpose.PENDING_BIND, "payload", 300);
        String wrongPurpose = service.create(SsoCredentialPurpose.PENDING_BIND, "payload", 300);
        String expired = service.create(SsoCredentialPurpose.PENDING_BIND, "payload", 0);

        assertEquals("payload", service.consume(code, SsoCredentialPurpose.PENDING_BIND, String.class));
        assertNull(service.consume(code, SsoCredentialPurpose.PENDING_BIND, String.class));
        assertNull(service.consume(wrongPurpose, SsoCredentialPurpose.CALLBACK, String.class));
        assertNull(service.consume(wrongPurpose, SsoCredentialPurpose.PENDING_BIND, String.class));
        assertNull(service.consume(expired, SsoCredentialPurpose.PENDING_BIND, String.class));
    }

    @Test
    @DisplayName("读取凭证不会提前消费")
    void get_validCredential_shouldRemainConsumable() {
        SsoOneTimeCredentialService service = new SsoOneTimeCredentialService(
                Clock.fixed(Instant.parse("2026-07-10T00:00:00Z"), ZoneOffset.UTC));
        String code = service.create(SsoCredentialPurpose.PENDING_BIND, "payload", 300);

        assertEquals("payload", service.get(code, SsoCredentialPurpose.PENDING_BIND, String.class));
        assertEquals("payload", service.consume(code, SsoCredentialPurpose.PENDING_BIND, String.class));
    }

}