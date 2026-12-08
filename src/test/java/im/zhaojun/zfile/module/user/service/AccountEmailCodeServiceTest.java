package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigLoader;
import im.zhaojun.zfile.module.mail.model.enums.MailTemplateType;
import im.zhaojun.zfile.module.registration.service.EmailCodeEngine;
import im.zhaojun.zfile.module.user.mapper.AccountEmailCodeMapper;
import im.zhaojun.zfile.module.user.model.entity.AccountEmailCode;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.enums.AccountEmailCodePurpose;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("AccountEmailCodeService 单元测试")
class AccountEmailCodeServiceTest {

    private static final String EMAIL = "user@example.com";

    @Mock
    private AccountEmailCodeMapper accountEmailCodeMapper;

    @Mock
    private EmailCodeEngine emailCodeEngine;

    @Mock
    private SystemConfigLoader systemConfigLoader;

    @InjectMocks
    private AccountEmailCodeService accountEmailCodeService;

    @ParameterizedTest
    @CsvSource({"BIND_EMAIL, EMAIL_BIND_CODE", "RESET_PASSWORD, PASSWORD_RESET_CODE"})
    @DisplayName("发送时按验证目的选择邮件模板，验证码记录按用户和验证目的定位")
    @SuppressWarnings({"unchecked", "rawtypes"})
    void send_usesTemplateOfPurposeAndRecordOfUser(AccountEmailCodePurpose purpose, MailTemplateType template) {
        SystemConfigDTO config = new SystemConfigDTO();
        when(systemConfigLoader.loadSystemConfig()).thenReturn(config);
        User user = new User();
        user.setId(10);

        accountEmailCodeService.send(user, EMAIL, purpose, "10.0.0.1");

        ArgumentCaptor<EmailCodeEngine.Store> store = ArgumentCaptor.forClass(EmailCodeEngine.Store.class);
        ArgumentCaptor<Object> key = ArgumentCaptor.forClass(Object.class);
        verify(emailCodeEngine).send(store.capture(), key.capture(), eq(EMAIL), eq(template), eq("10.0.0.1"),
                eq(config));
        AccountEmailCode record = new AccountEmailCode();
        when(accountEmailCodeMapper.find(purpose, 10)).thenReturn(record);
        assertSame(record, store.getValue().find(key.getValue()));
    }

    @Test
    @DisplayName("校验时读取该用户该验证目的的验证码记录")
    @SuppressWarnings({"unchecked", "rawtypes"})
    void verify_readsRecordOfUserAndPurpose() {
        EmailCodeEngine.VerifiedCode verified = new EmailCodeEngine.VerifiedCode(7, "send-token", EMAIL);
        ArgumentCaptor<EmailCodeEngine.Store> store = ArgumentCaptor.forClass(EmailCodeEngine.Store.class);
        ArgumentCaptor<Object> key = ArgumentCaptor.forClass(Object.class);
        when(emailCodeEngine.verify(store.capture(), key.capture(), eq(EMAIL), eq("123456"))).thenReturn(verified);

        assertSame(verified, accountEmailCodeService.verify(10, EMAIL, AccountEmailCodePurpose.RESET_PASSWORD, "123456"));

        AccountEmailCode record = new AccountEmailCode();
        when(accountEmailCodeMapper.find(AccountEmailCodePurpose.RESET_PASSWORD, 10)).thenReturn(record);
        assertSame(record, store.getValue().find(key.getValue()));
    }

}