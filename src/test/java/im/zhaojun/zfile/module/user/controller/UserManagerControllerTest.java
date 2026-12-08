package im.zhaojun.zfile.module.user.controller;

import im.zhaojun.zfile.module.user.model.request.CopyUserRequest;
import im.zhaojun.zfile.module.user.model.request.SaveUserRequest;
import im.zhaojun.zfile.module.user.service.UserService;
import im.zhaojun.zfile.module.user.service.login.PasswordTransferCryptoService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

/**
 * {@link UserManagerController} 控制器测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("UserManagerController 控制器测试")
class UserManagerControllerTest {

    @Mock
    private UserService userService;

    @Mock
    private PasswordTransferCryptoService passwordTransferCryptoService;

    @InjectMocks
    private UserManagerController controller;

    @Nested
    @DisplayName("user")
    class UserTest {

        @Test
        @DisplayName("保存用户前应解密传输加密的密码")
        void saveOrUpdate_shouldDecryptPasswordBeforeSaving() {
            SaveUserRequest request = new SaveUserRequest();
            request.setPassword("encrypted");
            when(passwordTransferCryptoService.decryptIfEncrypted("encrypted")).thenReturn("plain");

            controller.saveOrUpdate(request);

            assertEquals("plain", request.getPassword());
        }

        @Test
        @DisplayName("复制用户前应解密传输加密的目标密码")
        void copyStorage_shouldDecryptTargetPasswordBeforeCopying() {
            CopyUserRequest request = new CopyUserRequest();
            request.setToPassword("encrypted");
            when(passwordTransferCryptoService.decryptIfEncrypted("encrypted")).thenReturn("plain");

            controller.copyStorage(request);

            assertEquals("plain", request.getToPassword());
        }

    }

}