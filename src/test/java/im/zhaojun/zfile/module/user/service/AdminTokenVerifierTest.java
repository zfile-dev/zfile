package im.zhaojun.zfile.module.user.service;

import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.stp.StpUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("长连接管理员身份校验")
class AdminTokenVerifierTest {

    @Mock
    private UserService userService;

    @Mock
    private StpLogic stpLogic;

    private StpLogic originalStpLogic;

    private AdminTokenVerifier verifier;

    @BeforeEach
    void setUp() {
        originalStpLogic = StpUtil.stpLogic;
        when(stpLogic.getLoginType()).thenReturn(StpUtil.TYPE);
        StpUtil.setStpLogic(stpLogic);
        verifier = new AdminTokenVerifier(userService);
    }

    @AfterEach
    void restoreStpLogic() {
        StpUtil.setStpLogic(originalStpLogic);
    }

    @Test
    @DisplayName("令牌无效时判定未登录且不查询管理员身份")
    void verifyToken_unknownToken_notLoggedIn() {
        AdminTokenVerifier.Result result = verifier.verifyToken("token");

        assertFalse(result.loggedIn());
        assertFalse(result.admin());
        verifyNoInteractions(userService);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("令牌有效时按登录用户 ID 查询管理员身份")
    void verifyToken_validToken_checksAdminByLoginId(boolean admin) {
        when(stpLogic.getLoginIdByToken("token")).thenReturn("7");
        when(userService.isAdmin(7)).thenReturn(admin);

        AdminTokenVerifier.Result result = verifier.verifyToken("token");

        assertEquals(new AdminTokenVerifier.Result("7", admin), result);
    }

    @Test
    @DisplayName("当前请求未登录时判定未登录且不读取登录 ID")
    void verifyCurrentLogin_notLoggedIn() {
        when(stpLogic.isLogin()).thenReturn(false);

        AdminTokenVerifier.Result result = verifier.verifyCurrentLogin();

        assertFalse(result.loggedIn());
        verify(stpLogic, never()).getLoginId();
        verifyNoInteractions(userService);
    }

    @Test
    @DisplayName("当前请求已登录时按其登录用户 ID 查询管理员身份")
    void verifyCurrentLogin_loggedIn_checksAdmin() {
        when(stpLogic.isLogin()).thenReturn(true);
        when(stpLogic.getLoginId()).thenReturn(2);
        when(userService.isAdmin(2)).thenReturn(true);

        assertEquals(new AdminTokenVerifier.Result(2, true), verifier.verifyCurrentLogin());
    }

}