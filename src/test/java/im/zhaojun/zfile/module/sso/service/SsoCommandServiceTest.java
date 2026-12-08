package im.zhaojun.zfile.module.sso.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.sso.mapper.SsoConfigMapper;
import im.zhaojun.zfile.module.sso.mapper.UserSsoBindingMapper;
import im.zhaojun.zfile.module.sso.model.entity.SsoConfig;
import im.zhaojun.zfile.module.sso.model.enums.SsoProtocolType;
import im.zhaojun.zfile.module.sso.model.enums.SsoUnboundPolicy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("SSO 配置命令服务测试")
class SsoCommandServiceTest {

    @Mock private SsoConfigMapper ssoConfigMapper;

    @Mock private AuditLogService auditLogService;

    @Mock private UserSsoBindingMapper userSsoBindingMapper;

    @InjectMocks
    private SsoCommandService service;

    @Nested
    @DisplayName("配置保存")
    class SaveTest {

        @Test
        @DisplayName("OAuth2 可变用户名字段不能作为 subject")
        void save_oauthMutableSubjectField_shouldReject() {
            SsoConfig config = oauthConfig();
            config.setSubjectField("username");

            BizException exception = assertThrows(BizException.class, () -> service.saveOrUpdate(config));

            assertEquals(ErrorCode.BIZ_SSO_SUBJECT_FIELD_INVALID.getCode(), exception.getCode());
            verify(ssoConfigMapper, never()).insert(config);
        }

        @Test
        @DisplayName("配置缺少必填端点时报请求参数异常且不保存")
        void save_missingEndpoint_shouldRejectAsBadRequest() {
            SsoConfig config = oauthConfig();
            config.setUserInfoUrl("");

            BizException exception = assertThrows(BizException.class, () -> service.saveOrUpdate(config));

            assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), exception.getCode());
            assertEquals("OAuth2 必须配置客户端和端点", exception.getMessage());
            verify(ssoConfigMapper, never()).insert(config);
        }

        @Test
        @DisplayName("已有绑定时不能修改身份关键字段")
        void save_existingBindingsAndIdentityChanged_shouldReject() {
            SsoConfig config = oauthConfig();
            config.setId(1);
            SsoConfig current = oauthConfig();
            current.setId(1);
            current.setClientId("old-client");
            when(userSsoBindingMapper.countByConfigId(1)).thenReturn(1);
            when(ssoConfigMapper.selectById(1)).thenReturn(current);

            BizException exception = assertThrows(BizException.class, () -> service.saveOrUpdate(config));

            assertEquals(ErrorCode.BIZ_SSO_IDENTITY_CONFIG_LOCKED.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("新增配置自动追加到现有排序末尾")
        void save_create_shouldAppendOrder() {
            SsoConfig config = oauthConfig();
            config.setOrderNum(0);
            when(ssoConfigMapper.selectNextOrderNum()).thenReturn(5);

            service.saveOrUpdate(config);

            assertEquals(5, config.getOrderNum());
            verify(ssoConfigMapper).insert(config);
            ArgumentCaptor<Object> detailCaptor = ArgumentCaptor.forClass(Object.class);
            verify(auditLogService).success(eq(AuditLogActionEnum.SSO_CONFIG_SAVE), eq("SSO"),
                    eq(config.getId()), eq("github"), eq("新增 SSO 服务商配置"), detailCaptor.capture());
            String detailText = detailCaptor.getValue().toString();
            assertTrue(detailText.contains("clientSecret"));
            assertTrue(detailText.contains("***"));
            assertFalse(detailText.contains("client-secret"));
        }

        @Test
        @DisplayName("普通配置保存保留已有排序值")
        void save_update_shouldPreserveOrder() {
            SsoConfig config = oauthConfig();
            config.setId(1);
            config.setOrderNum(0);
            SsoConfig current = oauthConfig();
            current.setId(1);
            current.setOrderNum(7);
            when(ssoConfigMapper.selectById(1)).thenReturn(current);

            service.saveOrUpdate(config);

            assertEquals(7, config.getOrderNum());
            verify(ssoConfigMapper).updateById(config);
        }

    }

    @Nested
    @DisplayName("配置删除")
    class DeleteTest {

        @Test
        @DisplayName("存在绑定时拒绝删除配置")
        void delete_existingBindings_shouldReject() {
            SsoConfig config = oauthConfig();
            config.setId(1);
            when(ssoConfigMapper.selectById(1)).thenReturn(config);
            when(userSsoBindingMapper.countByConfigId(1)).thenReturn(1);

            BizException exception = assertThrows(BizException.class, () -> service.deleteProvider(1));

            assertEquals(ErrorCode.BIZ_SSO_CONFIG_HAS_BINDINGS.getCode(), exception.getCode());
            verify(ssoConfigMapper, never()).deleteById(1);
        }

        @Test
        @DisplayName("配置不存在时报错且不写审计")
        void delete_missingConfig_shouldThrowNotFound() {
            BizException exception = assertThrows(BizException.class, () -> service.deleteProvider(1));

            assertEquals(ErrorCode.BIZ_NOT_FOUND.getCode(), exception.getCode());
            verify(ssoConfigMapper, never()).deleteById(1);
            verifyNoInteractions(auditLogService);
        }

    }

    @Nested
    @DisplayName("配置排序")
    class OrderTest {

        @Test
        @DisplayName("完整配置 ID 按列表位置更新排序值")
        void updateOrder_completeIds_shouldUpdateByPosition() {
            SsoConfig first = oauthConfig();
            first.setId(1);
            SsoConfig second = oauthConfig();
            second.setId(2);
            when(ssoConfigMapper.findAll()).thenReturn(List.of(first, second));
            when(ssoConfigMapper.updateOrderNum(2, 0)).thenReturn(1);
            when(ssoConfigMapper.updateOrderNum(1, 1)).thenReturn(1);

            service.updateOrder(List.of(2, 1));

            verify(ssoConfigMapper).updateOrderNum(2, 0);
            verify(ssoConfigMapper).updateOrderNum(1, 1);
        }

        @Test
        @DisplayName("配置 ID 不完整时拒绝更新")
        void updateOrder_incompleteIds_shouldReject() {
            SsoConfig first = oauthConfig();
            first.setId(1);
            SsoConfig second = oauthConfig();
            second.setId(2);
            when(ssoConfigMapper.findAll()).thenReturn(List.of(first, second));

            BizException exception = assertThrows(BizException.class,
                    () -> service.updateOrder(List.of(1)));

            assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), exception.getCode());
            verify(ssoConfigMapper, never()).updateOrderNum(1, 0);
        }

    }

    private SsoConfig oauthConfig() {
        SsoConfig config = new SsoConfig();
        config.setProvider("github");
        config.setName("GitHub");
        config.setIcon("icon");
        config.setClientId("client-id");
        config.setClientSecret("client-secret");
        config.setAuthUrl("https://github.com/login/oauth/authorize");
        config.setTokenUrl("https://github.com/login/oauth/access_token");
        config.setUserInfoUrl("https://api.github.com/user");
        config.setScope("read:user");
        config.setProtocolType(SsoProtocolType.OAUTH2);
        config.setSubjectField("id");
        config.setDisplayNameField("name");
        config.setUsernameField("login");
        config.setEmailField("email");
        config.setUnboundPolicy(SsoUnboundPolicy.BIND_ONLY);
        config.setIdentityConfigConfirmed(true);
        config.setEnabled(true);
        return config;
    }

}