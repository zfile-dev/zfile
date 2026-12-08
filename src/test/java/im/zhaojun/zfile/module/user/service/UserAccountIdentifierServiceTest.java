package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("UserAccountIdentifierService 单元测试")
class UserAccountIdentifierServiceTest {

    @Mock
    private UserMapper userMapper;

    @InjectMocks
    private UserAccountIdentifierService service;

    @Nested
    @DisplayName("resolveLoginUser")
    class ResolveLoginUserTest {

        @Test
        @DisplayName("已验证邮箱应解析为对应用户")
        void resolveLoginUser_verifiedEmail_shouldResolveUser() {
            User user = new User();
            user.setId(10);
            when(userMapper.findIdByUsername("USER@example.com")).thenReturn(null);
            when(userMapper.findIdByVerifiedEmail("user@example.com")).thenReturn(10);
            when(userMapper.selectById(10)).thenReturn(user);

            User result = service.resolveLoginUser(" USER@example.com ");

            assertSame(user, result);
        }

        @Test
        @DisplayName("用户名与邮箱命中不同用户时应拒绝解析")
        void resolveLoginUser_ambiguousLegacyData_shouldReturnNull() {
            when(userMapper.findIdByUsername("demo@example.com")).thenReturn(10);
            when(userMapper.findIdByVerifiedEmail("demo@example.com")).thenReturn(11);

            assertNull(service.resolveLoginUser("demo@example.com"));
        }

    }

    @Nested
    @DisplayName("validateAvailable")
    class ValidateAvailableTest {

        @Test
        @DisplayName("邮箱与其他用户用户名相同时应拒绝")
        void validateAvailable_emailMatchesUsername_shouldReject() {
            when(userMapper.countByUsername("new-user", null)).thenReturn(0);
            when(userMapper.countByEmail("owner@example.com", null)).thenReturn(0);
            when(userMapper.countByEmail("new-user", null)).thenReturn(0);
            when(userMapper.countByUsername("owner@example.com", null)).thenReturn(1);

            BizException exception = assertThrows(BizException.class,
                    () -> service.validateAvailable("new-user", "OWNER@example.com", null));

            assertEquals(ErrorCode.BIZ_ACCOUNT_IDENTIFIER_CONFLICT.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("用户名与其他用户邮箱相同时应拒绝")
        void validateAvailable_usernameMatchesEmail_shouldReject() {
            when(userMapper.countByUsername("owner@example.com", 10)).thenReturn(0);
            when(userMapper.countByEmail("owner@example.com", 10)).thenReturn(1);

            BizException exception = assertThrows(BizException.class,
                    () -> service.validateAvailable("owner@example.com", null, 10));

            assertEquals(ErrorCode.BIZ_ACCOUNT_IDENTIFIER_CONFLICT.getCode(), exception.getCode());
        }

    }

}