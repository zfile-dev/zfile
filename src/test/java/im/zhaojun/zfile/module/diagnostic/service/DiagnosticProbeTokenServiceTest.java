package im.zhaojun.zfile.module.diagnostic.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("反向访问探测令牌服务测试")
class DiagnosticProbeTokenServiceTest {

    private DiagnosticProbeTokenService tokenService;

    @BeforeEach
    void setUp() {
        tokenService = new DiagnosticProbeTokenService();
    }

    @Nested
    @DisplayName("令牌签发")
    class IssueTest {

        @Test
        @DisplayName("每次签发的令牌互不相同")
        void issue_producesUniqueTokens() {
            Set<String> issued = new HashSet<>();
            for (int i = 0; i < 16; i++) {
                String token = tokenService.issue();
                assertNotNull(token);
                assertEquals(16, token.length());
                issued.add(token);
            }

            assertEquals(16, issued.size());
        }

        @Test
        @DisplayName("超出容量后淘汰最早令牌")
        void issue_evictsOldestTokenWhenExceedingCapacity() {
            String oldestToken = tokenService.issue();
            for (int i = 1; i < 32; i++) {
                assertNotNull(tokenService.issue());
            }

            String newestToken = tokenService.issue();

            assertNotNull(newestToken);
            assertFalse(tokenService.consume(oldestToken, "203.0.113.20"));
            assertTrue(tokenService.consume(newestToken, "203.0.113.20"));
        }

    }

    @Nested
    @DisplayName("令牌校验")
    class ConsumeTest {

        @Test
        @DisplayName("有效令牌可被访问并记录来源地址")
        void consume_recordsSourceAddress() {
            String token = tokenService.issue();

            assertTrue(tokenService.consume(token, "203.0.113.20"));

            DiagnosticProbeTokenService.ProbeToken probeToken = tokenService.peek(token);
            assertNotNull(probeToken);
            assertTrue(probeToken.isHit());
            assertEquals("203.0.113.20", probeToken.getSourceAddress());
        }

        @Test
        @DisplayName("重复访问只记录首次来源地址")
        void consume_keepsFirstSourceAddress() {
            String token = tokenService.issue();

            assertTrue(tokenService.consume(token, "203.0.113.20"));
            assertTrue(tokenService.consume(token, "198.51.100.7"));

            assertEquals("203.0.113.20", tokenService.peek(token).getSourceAddress());
        }

        @Test
        @DisplayName("未知令牌与空令牌一律拒绝")
        void consume_rejectsUnknownToken() {
            assertFalse(tokenService.consume("not-exist", "203.0.113.20"));
            assertFalse(tokenService.consume(null, "203.0.113.20"));
            assertFalse(tokenService.consume("", "203.0.113.20"));
        }

        @Test
        @DisplayName("来源地址缺失时回落为未知来源")
        void consume_fallsBackWhenSourceMissing() {
            String token = tokenService.issue();

            assertTrue(tokenService.consume(token, null));

            assertEquals("未知来源", tokenService.peek(token).getSourceAddress());
        }

    }

    @Nested
    @DisplayName("令牌注销")
    class RevokeTest {

        @Test
        @DisplayName("注销返回命中状态并使令牌立即失效")
        void revoke_returnsHitStateAndInvalidates() {
            String token = tokenService.issue();
            tokenService.consume(token, "203.0.113.20");

            DiagnosticProbeTokenService.ProbeToken revoked = tokenService.revoke(token);

            assertTrue(revoked.isHit());
            assertEquals("203.0.113.20", revoked.getSourceAddress());
            assertFalse(tokenService.consume(token, "203.0.113.20"));
            assertNull(tokenService.peek(token));
        }

        @Test
        @DisplayName("注销未命中的令牌返回未命中结果")
        void revoke_returnsMissWhenNeverHit() {
            String token = tokenService.issue();

            DiagnosticProbeTokenService.ProbeToken revoked = tokenService.revoke(token);

            assertFalse(revoked.isHit());
            assertNull(revoked.getSourceAddress());
        }

        @Test
        @DisplayName("注销不存在的令牌不抛异常")
        void revoke_toleratesUnknownToken() {
            assertFalse(tokenService.revoke("not-exist").isHit());
            assertFalse(tokenService.revoke(null).isHit());
        }

    }

}