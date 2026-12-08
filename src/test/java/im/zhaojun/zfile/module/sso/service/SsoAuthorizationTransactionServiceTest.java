package im.zhaojun.zfile.module.sso.service;

import im.zhaojun.zfile.core.exception.core.ErrorPageBizException;
import im.zhaojun.zfile.module.sso.model.entity.SsoConfig;
import im.zhaojun.zfile.module.sso.model.enums.SsoAuthorizationIntent;
import im.zhaojun.zfile.module.sso.model.enums.SsoProtocolType;
import im.zhaojun.zfile.module.sso.model.transaction.SsoAuthorizationTransaction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("SSO 授权事务服务测试")
class SsoAuthorizationTransactionServiceTest {

    private MutableClock clock;

    private SsoAuthorizationTransactionService service;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-07-10T00:00:00Z"));
        service = new SsoAuthorizationTransactionService(clock);
    }

    @Nested
    @DisplayName("授权事务消费")
    class ConsumeTest {

        @Test
        @DisplayName("同一 state 只能消费一次")
        void consume_sameStateTwice_shouldRejectSecondConsumption() {
            SsoAuthorizationTransaction transaction = service.create(
                    createConfig("github"), SsoAuthorizationIntent.LOGIN, null);

            assertDoesNotThrow(() -> service.consume(transaction.state(), "github"));
            assertThrows(ErrorPageBizException.class,
                    () -> service.consume(transaction.state(), "github"));
        }

        @Test
        @DisplayName("provider 不一致时拒绝")
        void consume_providerMismatch_shouldReject() {
            SsoAuthorizationTransaction transaction = service.create(
                    createConfig("github"), SsoAuthorizationIntent.LOGIN, null);

            assertThrows(ErrorPageBizException.class,
                    () -> service.consume(transaction.state(), "gitlab"));
        }

        @Test
        @DisplayName("过期 state 拒绝")
        void consume_expired_shouldReject() {
            SsoAuthorizationTransaction transaction = service.create(
                    createConfig("github"), SsoAuthorizationIntent.LOGIN, null);
            clock.setInstant(Instant.parse("2026-07-10T00:05:01Z"));

            assertThrows(ErrorPageBizException.class,
                    () -> service.consume(transaction.state(), "github"));
        }

        @Test
        @DisplayName("并发授权事务互不覆盖")
        void create_multipleTransactions_shouldRemainIndependent() {
            SsoAuthorizationTransaction first = service.create(
                    createConfig("github"), SsoAuthorizationIntent.LOGIN, null);
            SsoAuthorizationTransaction second = service.create(
                    createConfig("gitlab"), SsoAuthorizationIntent.BIND, 10);

            assertNotEquals(first.state(), second.state());
            assertNotNull(first.nonce());
            assertDoesNotThrow(() -> service.consume(first.state(), "github"));
            assertDoesNotThrow(() -> service.consume(second.state(), "gitlab"));
        }

    }

    private SsoConfig createConfig(String provider) {
        SsoConfig config = new SsoConfig();
        config.setId(1);
        config.setProvider(provider);
        config.setProtocolType(SsoProtocolType.OIDC);
        return config;
    }

    private static class MutableClock extends Clock {

        private Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        private void setInstant(Instant instant) {
            this.instant = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }

    }

}