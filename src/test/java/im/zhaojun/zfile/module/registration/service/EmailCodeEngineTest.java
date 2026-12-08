package im.zhaojun.zfile.module.registration.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.mail.model.enums.MailTemplateType;
import im.zhaojun.zfile.module.mail.service.MailDeliveryService;
import im.zhaojun.zfile.module.registration.model.entity.RegistrationEmailCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Date;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("EmailCodeEngine 单元测试")
class EmailCodeEngineTest {

    private static final String KEY = "subject";

    private static final String EMAIL = "user@example.com";

    private static final EmailCodeEngine.VerifiedCode VERIFIED_CODE =
            new EmailCodeEngine.VerifiedCode(7, "send-token", EMAIL);

    @Mock
    private EmailCodeEngine.Store<String> store;

    @Mock
    private VerificationCodeHasher verificationCodeHasher;

    @Mock
    private MailDeliveryService mailDeliveryService;

    @Mock
    private RegistrationConfigService registrationConfigService;

    @InjectMocks
    private EmailCodeEngine emailCodeEngine;

    @AfterEach
    void tearDown() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    @Nested
    @DisplayName("verify")
    class VerifyTest {

        @Test
        @DisplayName("验证码错误时记录错误次数后拒绝")
        void verify_wrongCode_shouldRecordAttempt() {
            when(store.find(KEY)).thenReturn(activeRecord());
            when(verificationCodeHasher.matches("000000", "salt", "hash")).thenReturn(false);

            BizException exception = assertThrows(BizException.class,
                    () -> emailCodeEngine.verify(store, KEY, EMAIL, "000000"));

            assertEquals(ErrorCode.BIZ_EMAIL_CODE_INVALID.getCode(), exception.getCode());
            verify(store).incrementAttempt(7, "send-token", VerificationCodeHasher.MAX_ATTEMPTS);
        }

        @ParameterizedTest(name = "attemptCount={0}")
        @ValueSource(ints = {0, 4})
        @DisplayName("验证码正确时返回本次发送的校验结果，不消费也不累计错误次数，最后一次允许的尝试仍可校验")
        void verify_correctCode_shouldReturnVerifiedCodeWithoutConsuming(int attemptCount) {
            RegistrationEmailCode record = activeRecord();
            record.setAttemptCount(attemptCount);
            when(store.find(KEY)).thenReturn(record);
            when(verificationCodeHasher.matches("123456", "salt", "hash")).thenReturn(true);

            assertEquals(VERIFIED_CODE, emailCodeEngine.verify(store, KEY, EMAIL, "123456"));

            verify(store, never()).incrementAttempt(anyInt(), any(), anyInt());
            verify(store, never()).consume(anyInt(), any(), any(Date.class));
        }

        @ParameterizedTest(name = "[{index}] {0}")
        @MethodSource("im.zhaojun.zfile.module.registration.service.EmailCodeEngineTest#unusableRecords")
        @DisplayName("记录不存在、邮箱不一致、已失效、已过期或尝试次数用尽时拒绝，且不比对验证码也不累计尝试")
        void verify_unusableRecord_rejectedWithoutComparing(String reason, Consumer<RegistrationEmailCode> mutation) {
            RegistrationEmailCode record = activeRecord();
            mutation.accept(record);
            when(store.find(KEY)).thenReturn("missing".equals(reason) ? null : record);

            BizException exception = assertThrows(BizException.class,
                    () -> emailCodeEngine.verify(store, KEY, EMAIL, "123456"));

            assertEquals(ErrorCode.BIZ_EMAIL_CODE_INVALID.getCode(), exception.getCode());
            verifyNoInteractions(verificationCodeHasher);
            verify(store, never()).incrementAttempt(anyInt(), any(), anyInt());
        }

        @Test
        @DisplayName("在事务中校验时拒绝，错误次数会随事务回滚撤销")
        void verify_inTransaction_rejected() {
            TransactionSynchronizationManager.setActualTransactionActive(true);

            assertThrows(IllegalStateException.class, () -> emailCodeEngine.verify(store, KEY, EMAIL, "123456"));

            verifyNoInteractions(store, verificationCodeHasher);
        }

    }

    static Stream<Arguments> unusableRecords() {
        return Stream.of(
                Arguments.of("missing", (Consumer<RegistrationEmailCode>) record -> { }),
                Arguments.of("other email", (Consumer<RegistrationEmailCode>) record -> record.setEmail("previous-address")),
                Arguments.of("status", (Consumer<RegistrationEmailCode>) record -> record.setStatus("CONSUMED")),
                Arguments.of("no expiry", (Consumer<RegistrationEmailCode>) record -> record.setExpiresAt(null)),
                Arguments.of("expired", (Consumer<RegistrationEmailCode>) record ->
                        record.setExpiresAt(new Date(System.currentTimeMillis() - 1_000L))),
                Arguments.of("no attempt count", (Consumer<RegistrationEmailCode>) record -> record.setAttemptCount(null)),
                Arguments.of("attempts exhausted", (Consumer<RegistrationEmailCode>) record ->
                        record.setAttemptCount(VerificationCodeHasher.MAX_ATTEMPTS)));
    }

    @Nested
    @DisplayName("consume")
    class ConsumeTest {

        @Test
        @DisplayName("消费时原子标记验证码记录为已消费")
        void consume_shouldMarkConsumed() {
            when(store.consume(eq(7), eq("send-token"), any(Date.class))).thenReturn(1);

            emailCodeEngine.consume(store, VERIFIED_CODE);

            verify(store).consume(eq(7), eq("send-token"), any(Date.class));
        }

        @Test
        @DisplayName("校验后验证码已被并发消费或作废时消费失败")
        void consume_notUpdated_rejected() {
            when(store.consume(eq(7), eq("send-token"), any(Date.class))).thenReturn(0);

            BizException exception = assertThrows(BizException.class,
                    () -> emailCodeEngine.consume(store, VERIFIED_CODE));

            assertEquals(ErrorCode.BIZ_EMAIL_CODE_INVALID.getCode(), exception.getCode());
        }

    }

    @Nested
    @DisplayName("send")
    class SendTest {

        private SystemConfigDTO config;

        @BeforeEach
        void setUpConfig() {
            config = new SystemConfigDTO();
        }

        @Test
        @DisplayName("发送成功时保存待激活验证码、发送邮件并以同一请求令牌激活")
        void send_success_savesPendingMailsAndActivates() {
            stubTiming();
            stubCodeGeneration(true);

            emailCodeEngine.send(store, KEY, EMAIL, MailTemplateType.REGISTER_CODE, "10.0.0.1", config);

            ArgumentCaptor<String> token = ArgumentCaptor.forClass(String.class);
            ArgumentCaptor<Date> expiresAt = ArgumentCaptor.forClass(Date.class);
            ArgumentCaptor<Date> sentAt = ArgumentCaptor.forClass(Date.class);
            verify(store).upsertPending(eq(KEY), eq(EMAIL), token.capture(), eq("hash"), eq("salt"),
                    expiresAt.capture(), eq("10.0.0.1"), sentAt.capture());
            assertEquals(10 * 60_000L, expiresAt.getValue().getTime() - sentAt.getValue().getTime());
            ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
            verify(mailDeliveryService).sendCode(eq(EMAIL), code.capture(), eq(10), eq(MailTemplateType.REGISTER_CODE));
            assertTrue(code.getValue().matches("\\d{6}"));
            verify(verificationCodeHasher).hash(code.getValue(), "salt");
            verify(store).activate(KEY, token.getValue());
            verify(store, never()).invalidate(anyString(), anyString());
        }

        @Test
        @DisplayName("距上次发送不足重发间隔时拒绝")
        void send_withinResendInterval_rejected() {
            when(registrationConfigService.resolveResendSeconds(config)).thenReturn(3600);
            RegistrationEmailCode previous = activeRecord();
            previous.setLastSendAt(new Date(System.currentTimeMillis() - 60_000L));
            when(store.find(KEY)).thenReturn(previous);

            BizException exception = assertThrows(BizException.class,
                    () -> emailCodeEngine.send(store, KEY, EMAIL, MailTemplateType.REGISTER_CODE, "10.0.0.1", config));

            assertEquals(ErrorCode.BIZ_ACCESS_TOO_FREQUENT.getCode(), exception.getCode());
            verifyNoInteractions(mailDeliveryService);
            verify(store, never()).upsertPending(anyString(), anyString(), anyString(), anyString(), anyString(),
                    any(Date.class), anyString(), any(Date.class));
        }

        @Test
        @DisplayName("上次发送已超过重发间隔时允许再次发送")
        void send_afterResendInterval_allowed() {
            stubTiming();
            RegistrationEmailCode previous = activeRecord();
            previous.setLastSendAt(new Date(System.currentTimeMillis() - 7_200_000L));
            when(store.find(KEY)).thenReturn(previous);
            stubCodeGeneration(true);

            emailCodeEngine.send(store, KEY, EMAIL, MailTemplateType.REGISTER_CODE, "10.0.0.1", config);

            verify(mailDeliveryService).sendCode(eq(EMAIL), anyString(), eq(10), eq(MailTemplateType.REGISTER_CODE));
        }

        @Test
        @DisplayName("同一 IP 一小时内发送次数达到上限时拒绝")
        void send_ipLimitReached_rejected() {
            when(registrationConfigService.resolveResendSeconds(config)).thenReturn(60);
            when(store.countRecentByIp(eq("10.0.0.1"), any(Date.class)))
                    .thenReturn(VerificationCodeHasher.MAX_IP_SENDS_PER_HOUR);

            BizException exception = assertThrows(BizException.class,
                    () -> emailCodeEngine.send(store, KEY, EMAIL, MailTemplateType.REGISTER_CODE, "10.0.0.1", config));

            assertEquals(ErrorCode.BIZ_ACCESS_TOO_FREQUENT.getCode(), exception.getCode());
            verifyNoInteractions(mailDeliveryService);
        }

        @Test
        @DisplayName("同一 IP 次数低于上限时允许发送")
        void send_ipBelowLimit_allowed() {
            stubTiming();
            when(store.countRecentByIp(eq("10.0.0.1"), any(Date.class)))
                    .thenReturn(VerificationCodeHasher.MAX_IP_SENDS_PER_HOUR - 1);
            stubCodeGeneration(true);

            emailCodeEngine.send(store, KEY, EMAIL, MailTemplateType.REGISTER_CODE, "10.0.0.1", config);

            verify(mailDeliveryService).sendCode(eq(EMAIL), anyString(), eq(10), eq(MailTemplateType.REGISTER_CODE));
        }

        @ParameterizedTest
        @NullAndEmptySource
        @DisplayName("请求 IP 为空时不做 IP 限流查询")
        void send_blankIp_skipsIpLimit(String ip) {
            stubTiming();
            stubCodeGeneration(true);

            emailCodeEngine.send(store, KEY, EMAIL, MailTemplateType.REGISTER_CODE, ip, config);

            verify(store, never()).countRecentByIp(any(), any());
            verify(mailDeliveryService).sendCode(eq(EMAIL), anyString(), eq(10), eq(MailTemplateType.REGISTER_CODE));
        }

        @Test
        @DisplayName("邮件发送失败时作废待激活验证码并保留原异常")
        void send_mailFailure_invalidatesPendingCode() {
            stubTiming();
            stubCodeGeneration(false);
            IllegalStateException failure = new IllegalStateException("smtp down");
            doThrow(failure).when(mailDeliveryService)
                    .sendCode(eq(EMAIL), anyString(), eq(10), eq(MailTemplateType.REGISTER_CODE));

            IllegalStateException exception = assertThrows(IllegalStateException.class,
                    () -> emailCodeEngine.send(store, KEY, EMAIL, MailTemplateType.REGISTER_CODE, "10.0.0.1", config));

            assertSame(failure, exception);
            ArgumentCaptor<String> token = ArgumentCaptor.forClass(String.class);
            verify(store).upsertPending(eq(KEY), eq(EMAIL), token.capture(), eq("hash"), eq("salt"),
                    any(Date.class), eq("10.0.0.1"), any(Date.class));
            verify(store).invalidate(KEY, token.getValue());
            verify(store, never()).activate(anyString(), anyString());
        }

        @Test
        @DisplayName("激活失败时作废验证码并返回验证码无效")
        void send_activateFails_invalidatesAndRejects() {
            stubTiming();
            stubCodeGeneration(false);
            when(store.activate(eq(KEY), anyString())).thenReturn(0);

            BizException exception = assertThrows(BizException.class,
                    () -> emailCodeEngine.send(store, KEY, EMAIL, MailTemplateType.REGISTER_CODE, "10.0.0.1", config));

            assertEquals(ErrorCode.BIZ_EMAIL_CODE_INVALID.getCode(), exception.getCode());
            verify(store).invalidate(eq(KEY), anyString());
        }

        private void stubTiming() {
            when(registrationConfigService.resolveResendSeconds(config)).thenReturn(60);
            when(registrationConfigService.resolveExpireMinutes(config)).thenReturn(10);
        }

        private void stubCodeGeneration(boolean activateSucceeds) {
            when(verificationCodeHasher.generateSalt()).thenReturn("salt");
            when(verificationCodeHasher.hash(anyString(), eq("salt"))).thenReturn("hash");
            if (activateSucceeds) {
                when(store.activate(eq(KEY), anyString())).thenReturn(1);
            }
        }

    }

    private static RegistrationEmailCode activeRecord() {
        RegistrationEmailCode record = new RegistrationEmailCode();
        record.setId(7);
        record.setRequestToken("send-token");
        record.setEmail(EMAIL);
        record.setStatus(VerificationCodeHasher.STATUS_ACTIVE);
        record.setCodeSalt("salt");
        record.setCodeHash("hash");
        record.setAttemptCount(0);
        record.setExpiresAt(new Date(System.currentTimeMillis() + 60_000L));
        return record;
    }

}