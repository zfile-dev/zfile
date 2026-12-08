package im.zhaojun.zfile.module.user.service;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.config.SaTokenConfig;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.context.mock.SaTokenContextMockUtil;
import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.SaTokenDaoDefaultImpl;
import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.stp.StpUtil;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("UserSessionService 修改密码后的会话处理")
class UserSessionServiceTest {

    private static final int USER_ID = 10;

    private static final int OTHER_USER_ID = 20;

    @Mock
    private SystemConfigService systemConfigService;

    @InjectMocks
    private UserSessionService userSessionService;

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
        SaTokenContextMockUtil.setMockContext();
    }

    @AfterEach
    void restoreSaToken() {
        SaTokenContextMockUtil.clearContext();
        SaManager.setConfig(originalConfig);
        SaManager.setSaTokenDao(originalDao);
        SaManager.setSaTokenContext(originalContext);
        StpUtil.setStpLogic(originalStpLogic);
    }

    @Test
    @DisplayName("本人修改密码：保留当前会话，注销本人其他会话，不影响其他用户")
    void logoutAfterPasswordChange_self_keepsCurrentSession() {
        enable(true);
        String otherDevice = StpUtil.createLoginSession(USER_ID);
        StpUtil.login(USER_ID);
        String current = StpUtil.getTokenValue();
        String otherUser = StpUtil.createLoginSession(OTHER_USER_ID);

        userSessionService.logoutAfterPasswordChange(USER_ID);

        assertEquals(List.of(current), StpUtil.getTokenValueListByLoginId(USER_ID));
        assertEquals(List.of(otherUser), StpUtil.getTokenValueListByLoginId(OTHER_USER_ID));
        assertNull(StpUtil.getLoginIdByToken(otherDevice));
    }

    @Test
    @DisplayName("管理员修改其他用户密码：注销该用户全部会话，保留管理员当前会话")
    void logoutAfterPasswordChange_byAdmin_logsOutAllTargetSessions() {
        enable(true);
        StpUtil.createLoginSession(USER_ID);
        StpUtil.createLoginSession(USER_ID);
        StpUtil.login(OTHER_USER_ID);
        String adminToken = StpUtil.getTokenValue();

        userSessionService.logoutAfterPasswordChange(USER_ID);

        assertEquals(List.of(), StpUtil.getTokenValueListByLoginId(USER_ID));
        assertEquals(List.of(adminToken), StpUtil.getTokenValueListByLoginId(OTHER_USER_ID));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(booleans = false)
    @DisplayName("配置未开启时保留全部会话")
    void logoutAfterPasswordChange_disabled_keepsSessions(Boolean enabled) {
        enable(enabled);
        String first = StpUtil.createLoginSession(USER_ID);
        String second = StpUtil.createLoginSession(USER_ID);

        userSessionService.logoutAfterPasswordChange(USER_ID);

        assertEquals(Set.of(first, second), new HashSet<>(StpUtil.getTokenValueListByLoginId(USER_ID)));
    }

    private void enable(Boolean enabled) {
        SystemConfigDTO config = new SystemConfigDTO();
        config.setPasswordChangeLogoutSessions(enabled);
        when(systemConfigService.getSystemConfig()).thenReturn(config);
    }

}