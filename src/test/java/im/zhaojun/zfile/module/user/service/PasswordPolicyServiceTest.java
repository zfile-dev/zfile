package im.zhaojun.zfile.module.user.service;

import tools.jackson.databind.node.ArrayNode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.util.PasswordVerifyUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.when;

/**
 * {@link PasswordPolicyService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PasswordPolicyService 单元测试")
class PasswordPolicyServiceTest {

    private static final long ONE_DAY_MILLIS = 86_400_000L;

    @Mock
    private SystemConfigService systemConfigService;

    @InjectMocks
    private PasswordPolicyService passwordPolicyService;

    /**
     * 桩入密码策略配置。
     *
     * @param   minStrength
     *          最低强度
     *
     * @param   expireDays
     *          过期天数
     *
     * @param   historyCount
     *          历史不可重复次数
     */
    private void stubConfig(Integer minStrength, Integer expireDays, Integer historyCount) {
        SystemConfigDTO dto = new SystemConfigDTO();
        dto.setPasswordMinStrength(minStrength);
        dto.setPasswordExpireDays(expireDays);
        dto.setPasswordHistoryCount(historyCount);
        dto.setPasswordMinLength(8);
        when(systemConfigService.getSystemConfig()).thenReturn(dto);
    }

    @Nested
    @DisplayName("calcStrength")
    class CalcStrengthTest {

        @Test
        @DisplayName("空密码强度为 0")
        void calcStrength_blank_returnsZero() {
            assertEquals(0, passwordPolicyService.calcStrength("", 8));
            assertEquals(0, passwordPolicyService.calcStrength(null, 8));
        }

        @Test
        @DisplayName("仅字母且长度不足为较弱(1)")
        void calcStrength_onlyLetters_returnsWeak() {
            assertEquals(1, passwordPolicyService.calcStrength("abcdefgh", 8));
            assertEquals(1, passwordPolicyService.calcStrength("abc", 8));
        }

        @Test
        @DisplayName("8位且含字母数字为中等(2)")
        void calcStrength_lengthAndLetterDigit_returnsMedium() {
            assertEquals(2, passwordPolicyService.calcStrength("abcd1234", 8));
        }

        @Test
        @DisplayName("8位且含字母数字符号为较强(3)")
        void calcStrength_lengthLetterDigitSymbol_returnsStrong() {
            assertEquals(3, passwordPolicyService.calcStrength("abcd123!", 8));
        }

        @Test
        @DisplayName("短但含字母数字符号为中等(2)")
        void calcStrength_shortButComplex_returnsMedium() {
            assertEquals(2, passwordPolicyService.calcStrength("Ab1!", 8));
        }

    }

    @Nested
    @DisplayName("validateStrength")
    class ValidateStrengthTest {

        @Test
        @DisplayName("低于最低强度抛出异常")
        void validateStrength_belowMin_throws() {
            stubConfig(3, 0, 0);
            BizException ex = assertThrows(BizException.class,
                    () -> passwordPolicyService.validateStrength("abcd1234"));
            assertEquals(ErrorCode.BIZ_PASSWORD_TOO_WEAK.getCode(), ex.getCode());
        }

        @Test
        @DisplayName("达到最低强度通过")
        void validateStrength_meetsMin_passes() {
            stubConfig(3, 0, 0);
            assertDoesNotThrow(() -> passwordPolicyService.validateStrength("abcd123!"));
        }

        @Test
        @DisplayName("最低强度缺失时拒绝校验")
        void validateStrength_minNull_throws() {
            stubConfig(null, 0, 0);
            assertThrows(SystemException.class, () -> passwordPolicyService.validateStrength("a"));
        }

        @Test
        @DisplayName("最低强度越界时拒绝校验")
        void validateStrength_invalidMin_throws() {
            stubConfig(0, 0, 0);
            assertThrows(SystemException.class, () -> passwordPolicyService.validateStrength("abcd123!"));
        }

    }

    @Test
    @DisplayName("密码最短长度缺失时不使用默认值")
    void validateLength_missingMinLength_throws() {
        SystemConfigDTO config = new SystemConfigDTO();
        when(systemConfigService.getSystemConfig()).thenReturn(config);

        assertThrows(SystemException.class, () -> passwordPolicyService.validateLength("abcd123!"));
    }

    @Test
    @DisplayName("密码过期配置缺失时不按永不过期处理")
    void isPasswordExpired_missingExpireDays_throws() {
        stubConfig(3, null, 3);
        User user = new User();
        user.setPassword("hash");

        assertThrows(SystemException.class, () -> passwordPolicyService.isPasswordExpired(user));
    }

    @Test
    @DisplayName("密码历史次数缺失时不跳过校验")
    void prepare_missingHistoryCount_throws() {
        stubConfig(1, 0, null);

        assertThrows(SystemException.class,
                () -> passwordPolicyService.prepare(new User(), "Abcd123!"));
    }

    @Nested
    @DisplayName("isPasswordExpired")
    class IsPasswordExpiredTest {

        private User userWithUpdateTime(Date updateTime) {
            User user = new User();
            user.setId(10);
            user.setPassword("somehash");
            user.setPasswordUpdateTime(updateTime);
            return user;
        }

        @Test
        @DisplayName("超过过期天数判定为过期")
        void isPasswordExpired_olderThanDays_true() {
            stubConfig(3, 30, 3);
            User user = userWithUpdateTime(new Date(System.currentTimeMillis() - 40 * ONE_DAY_MILLIS));
            assertTrue(passwordPolicyService.isPasswordExpired(user));
        }

        @Test
        @DisplayName("未超过过期天数判定为未过期")
        void isPasswordExpired_withinDays_false() {
            stubConfig(3, 30, 3);
            User user = userWithUpdateTime(new Date(System.currentTimeMillis() - 10 * ONE_DAY_MILLIS));
            assertFalse(passwordPolicyService.isPasswordExpired(user));
        }

        @Test
        @DisplayName("过期天数为 0 时永不过期")
        void isPasswordExpired_daysZero_false() {
            stubConfig(3, 0, 3);
            User user = userWithUpdateTime(new Date(System.currentTimeMillis() - 9999 * ONE_DAY_MILLIS));
            assertFalse(passwordPolicyService.isPasswordExpired(user));
        }

        @Test
        @DisplayName("无密码修改时间判定为未过期")
        void isPasswordExpired_updateTimeNull_false() {
            stubConfig(3, 30, 3);
            assertFalse(passwordPolicyService.isPasswordExpired(userWithUpdateTime(null)));
        }

    }

    @Nested
    @DisplayName("applyNewPassword")
    class ApplyNewPasswordTest {

        @Test
        @DisplayName("新用户设置密码：写入可校验的密码哈希、修改时间与空历史")
        void applyNewPassword_newUser_setsFields() {
            stubConfig(1, 0, 3);
            User user = new User();

            setPassword(user, "Abcd123!");

            assertTrue(PasswordVerifyUtils.verify(user.getPassword(), user.getSalt(), "Abcd123!"));
            assertNotNull(user.getPasswordUpdateTime());
            assertEquals("[]", user.getPasswordHistory());
        }

        @Test
        @DisplayName("新密码与当前密码相同时拒绝")
        void applyNewPassword_sameAsCurrent_throws() {
            stubConfig(1, 0, 3);
            User user = new User();
            setPassword(user, "Abcd123!");

            BizException ex = assertThrows(BizException.class,
                    () -> setPassword(user, "Abcd123!"));
            assertEquals(ErrorCode.BIZ_PASSWORD_RECENTLY_USED.getCode(), ex.getCode());
        }

        @Test
        @DisplayName("新密码命中历史记录时拒绝")
        void applyNewPassword_hitHistory_throws() {
            stubConfig(1, 0, 3);
            User user = new User();
            setPassword(user, "Aaa11111!");
            setPassword(user, "Bbb22222!");

            BizException ex = assertThrows(BizException.class,
                    () -> setPassword(user, "Aaa11111!"));
            assertEquals(ErrorCode.BIZ_PASSWORD_RECENTLY_USED.getCode(), ex.getCode());
        }

        @Test
        @DisplayName("历史次数为 0 时允许重用旧密码")
        void applyNewPassword_historyZero_allowsReuse() {
            stubConfig(1, 0, 0);
            User user = new User();
            setPassword(user, "Same1234!");

            assertDoesNotThrow(() -> setPassword(user, "Same1234!"));
        }

        @Test
        @DisplayName("强度不足时拒绝设置密码")
        void applyNewPassword_tooWeak_throws() {
            stubConfig(3, 0, 3);
            User user = new User();

            BizException ex = assertThrows(BizException.class,
                    () -> setPassword(user, "abcd1234"));
            assertEquals(ErrorCode.BIZ_PASSWORD_TOO_WEAK.getCode(), ex.getCode());
        }

        @Test
        @DisplayName("历史 JSON 损坏时仍可应用新密码并保留当前旧密码")
        void applyNewPassword_brokenHistoryJson_ignoresHistoryAndKeepsCurrentPassword() {
            stubConfig(1, 0, 3);
            User user = new User();
            setPassword(user, "Aaa11111!");
            String oldHash = user.getPassword();
            user.setPasswordHistory("{broken");

            assertDoesNotThrow(() -> setPassword(user, "Bbb22222!"));

            ArrayNode history = JsonUtil.parseArrayNode(user.getPasswordHistory());
            assertNotNull(history);
            assertEquals(1, history.size());
            assertEquals(oldHash, history.get(0).get("hash").asText());
        }

        @Test
        @DisplayName("准备新密码后用户密码已被修改时拒绝写入并保留当前密码")
        void apply_passwordChangedAfterPrepare_throwsAndKeepsCurrentPassword() {
            stubConfig(1, 0, 3);
            User user = new User();
            setPassword(user, "Aaa11111!");
            PasswordPolicyService.PreparedPassword prepared = passwordPolicyService.prepare(user, "Bbb22222!");
            user.setPassword("changed-elsewhere");

            BizException ex = assertThrows(BizException.class, () -> passwordPolicyService.apply(user, prepared));

            assertEquals(ErrorCode.BIZ_PASSWORD_CHANGED_CONCURRENTLY.getCode(), ex.getCode());
            assertEquals("changed-elsewhere", user.getPassword());
        }

    }

    private void setPassword(User user, String rawPassword) {
        passwordPolicyService.apply(user, passwordPolicyService.prepare(user, rawPassword));
    }

}