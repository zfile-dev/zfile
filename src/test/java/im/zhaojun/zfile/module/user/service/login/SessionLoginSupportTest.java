package im.zhaojun.zfile.module.user.service.login;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.config.SaTokenConfig;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.context.mock.SaTokenContextMockUtil;
import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.SaTokenDaoDefaultImpl;
import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.stp.StpUtil;
import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigQueryService;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.constant.LoginType;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.result.LoginResult;
import im.zhaojun.zfile.module.user.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link SessionLoginSupport} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("SessionLoginSupport 单元测试")
class SessionLoginSupportTest {

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private UserService userService;

    @InjectMocks
    private SessionLoginSupport sessionLoginSupport;

    private SaTokenConfig originalConfig;

    private SaTokenDao originalDao;

    private SaTokenContext originalContext;

    private StpLogic originalStpLogic;

    @BeforeEach
    void setUp() {
        originalConfig = SaManager.getConfig();
        originalDao = SaManager.getSaTokenDao();
        originalContext = SaManager.getSaTokenContext();
        originalStpLogic = StpUtil.stpLogic;
        SaTokenConfig config = new SaTokenConfig()
                .setTokenName("zfile-token")
                .setIsReadCookie(false)
                .setIsPrint(false);
        SaManager.setConfig(config);
        SaManager.setSaTokenDao(new SaTokenDaoDefaultImpl());
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        StpUtil.setStpLogic(new StpLogic(StpUtil.TYPE).setConfig(config));
    }

    @AfterEach
    void restoreSaToken() {
        SaManager.setConfig(originalConfig);
        SaManager.setSaTokenDao(originalDao);
        SaManager.setSaTokenContext(originalContext);
        StpUtil.setStpLogic(originalStpLogic);
    }

    @Nested
    @DisplayName("login（绑定上下文模式）")
    class LoginTest {

        @Test
        @DisplayName("管理员登录应建会话绑定上下文并组装管理端跳转")
        void login_admin_shouldBindContextAndBuildResult() {
            SystemConfigDTO config = new SystemConfigDTO();
            config.setAdminLoginRedirect("/admin/storage");
            when(systemConfigService.calculateSessionTimeoutSeconds(30)).thenReturn(1800L);
            when(systemConfigService.getSystemConfig()).thenReturn(config);
            when(userService.isAdmin(10)).thenReturn(true);

            SaTokenContextMockUtil.setMockContext();
            try {
                LoginResult result = sessionLoginSupport.login(10, 30, LoginType.PASSWORD);

                assertNotNull(result.getToken());
                assertEquals(StpUtil.getTokenValue(), result.getToken());
                assertEquals("10", StpUtil.getLoginIdByToken(result.getToken()));
                assertTrue(result.isAdmin());
                assertEquals("/admin/storage", result.getAdminLoginRedirect());
                assertFalse(result.isPasswordExpired());
            } finally {
                SaTokenContextMockUtil.clearContext();
            }
            verify(systemConfigService).calculateSessionTimeoutSeconds(30);
        }

        @Test
        @DisplayName("非管理员登录不返回管理端跳转地址")
        void login_nonAdmin_adminLoginRedirectShouldBeNull() {
            when(systemConfigService.calculateSessionTimeoutSeconds(null)).thenReturn(3600L);
            when(userService.isAdmin(20)).thenReturn(false);

            SaTokenContextMockUtil.setMockContext();
            try {
                LoginResult result = sessionLoginSupport.login(20, null, LoginType.PASSWORD);

                assertEquals("20", StpUtil.getLoginIdByToken(result.getToken()));
                assertFalse(result.isAdmin());
                assertNull(result.getAdminLoginRedirect());
            } finally {
                SaTokenContextMockUtil.clearContext();
            }
        }

        @Test
        @DisplayName("匿名用户不允许创建登录会话")
        void login_anonymous_shouldThrowBizException() {
            SaTokenContextMockUtil.setMockContext();
            try {
                BizException exception = assertThrows(BizException.class,
                        () -> sessionLoginSupport.login(UserConstant.ANONYMOUS_ID, null, LoginType.PASSWORD));

                assertEquals(ErrorCode.BIZ_ANONYMOUS_USER_LOGIN_FORBIDDEN.getCode(), exception.getCode());
                assertFalse(StpUtil.isLogin());
            } finally {
                SaTokenContextMockUtil.clearContext();
            }
            verify(systemConfigService, never()).calculateSessionTimeoutSeconds(null);
            verify(userService, never()).isAdmin(UserConstant.ANONYMOUS_ID);
        }

    }

    @Nested
    @DisplayName("createLoginSession（不绑定上下文模式）")
    class CreateLoginSessionTest {

        @Test
        @DisplayName("无请求上下文也应能建会话换取 token")
        void createLoginSession_noContext_shouldIssueTokenWithoutBinding() {
            when(systemConfigService.calculateSessionTimeoutSeconds(null)).thenReturn(3600L);
            when(userService.isAdmin(100)).thenReturn(false);

            LoginResult result = sessionLoginSupport.createLoginSession(100, null, LoginType.SSO, Map.of());

            assertNotNull(result.getToken());
            assertEquals("100", StpUtil.getLoginIdByToken(result.getToken()));
            assertFalse(result.isAdmin());
            assertNull(result.getAdminLoginRedirect());
            assertFalse(result.isPasswordExpired());
            verify(systemConfigService).calculateSessionTimeoutSeconds(null);
        }

        @Test
        @DisplayName("匿名用户不允许签发登录 token")
        void createLoginSession_anonymous_shouldThrowBizException() {
            BizException exception = assertThrows(BizException.class,
                    () -> sessionLoginSupport.createLoginSession(UserConstant.ANONYMOUS_ID, null, LoginType.SSO, Map.of()));

            assertEquals(ErrorCode.BIZ_ANONYMOUS_USER_LOGIN_FORBIDDEN.getCode(), exception.getCode());
            verify(systemConfigService, never()).calculateSessionTimeoutSeconds(null);
            verify(userService, never()).isAdmin(UserConstant.ANONYMOUS_ID);
        }

    }

    @Nested
    @DisplayName("buildLoginParameter（会话超时接线）")
    class BuildLoginParameterTest {

        @Test
        @DisplayName("列表外的会话有效期应拒绝登录")
        void buildLoginParameter_notAllowedMinutes_shouldReject() {
            SystemConfigDTO config = new SystemConfigDTO();
            config.setSessionExpireOptions(List.of(0, 60));
            config.setSessionExpireDefault(60);
            SystemConfigQueryService queryService = mock(SystemConfigQueryService.class);
            when(queryService.getSystemConfig()).thenReturn(config);
            SystemConfigService realSystemConfigService = new SystemConfigService();
            ReflectionTestUtils.setField(realSystemConfigService, "systemConfigQueryService", queryService);
            ReflectionTestUtils.setField(sessionLoginSupport, "systemConfigService", realSystemConfigService);

            BizException exception = assertThrows(BizException.class,
                    () -> sessionLoginSupport.buildLoginParameter(1440, LoginType.PASSWORD));

            assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), exception.getCode());
            assertEquals("不支持的会话有效期: 1440", exception.getMessage());
        }

        @Test
        @DisplayName("校验通过的会话有效期应原样换算为秒")
        void buildLoginParameter_allowedMinutes_shouldUseGivenTimeout() {
            when(systemConfigService.calculateSessionTimeoutSeconds(60)).thenReturn(3600L);

            SaLoginParameter parameter = sessionLoginSupport.buildLoginParameter(60, LoginType.PASSKEY);

            assertEquals(3600L, parameter.getTimeout());
            verify(systemConfigService).calculateSessionTimeoutSeconds(60);
        }

    }

}