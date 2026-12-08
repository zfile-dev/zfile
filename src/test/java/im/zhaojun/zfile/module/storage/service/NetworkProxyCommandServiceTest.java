package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.storage.mapper.NetworkProxyMapper;
import im.zhaojun.zfile.module.storage.model.entity.NetworkProxy;
import im.zhaojun.zfile.module.storage.model.request.admin.SaveNetworkProxyRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link NetworkProxyCommandService} 命令服务单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("NetworkProxyCommandService 命令服务单元测试")
class NetworkProxyCommandServiceTest {

    @Mock
    private NetworkProxyMapper networkProxyMapper;

    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private NetworkProxyCommandService networkProxyCommandService;

    private SaveNetworkProxyRequest validRequest() {
        SaveNetworkProxyRequest request = new SaveNetworkProxyRequest();
        request.setName("香港节点");
        request.setType("http");
        request.setHost("127.0.0.1");
        request.setPort(7890);
        request.setUsername("u1");
        request.setPassword("pwd");
        return request;
    }

    @Nested
    @DisplayName("save 校验")
    class SaveValidateTest {

        @Test
        @DisplayName("名称为空抛参数异常")
        void save_blankName_shouldThrow() {
            SaveNetworkProxyRequest request = validRequest();
            request.setName("  ");
            BizException ex = assertThrows(BizException.class, () -> networkProxyCommandService.save(request));
            assertEquals(ErrorCode.BIZ_NETWORK_PROXY_PARAM_INVALID.getCode(), ex.getCode());
        }

        @Test
        @DisplayName("协议非 HTTP/SOCKS 抛参数异常")
        void save_invalidType_shouldThrow() {
            SaveNetworkProxyRequest request = validRequest();
            request.setType("FTP");
            BizException ex = assertThrows(BizException.class, () -> networkProxyCommandService.save(request));
            assertEquals(ErrorCode.BIZ_NETWORK_PROXY_PARAM_INVALID.getCode(), ex.getCode());
        }

        @Test
        @DisplayName("端口越界抛参数异常")
        void save_portOutOfRange_shouldThrow() {
            SaveNetworkProxyRequest request = validRequest();
            request.setPort(70000);
            BizException ex = assertThrows(BizException.class, () -> networkProxyCommandService.save(request));
            assertEquals(ErrorCode.BIZ_NETWORK_PROXY_PARAM_INVALID.getCode(), ex.getCode());
        }

    }

    @Nested
    @DisplayName("save 新增 / 编辑")
    class SavePersistTest {

        @Test
        @DisplayName("新增应插入并把协议归一化为大写")
        void save_create_shouldInsertWithUpperType() {
            SaveNetworkProxyRequest request = validRequest();
            when(networkProxyMapper.insert(any(NetworkProxy.class))).thenAnswer(invocation -> {
                NetworkProxy proxy = invocation.getArgument(0);
                proxy.setId(10);
                return 1;
            });

            Integer id = networkProxyCommandService.save(request);

            assertEquals(10, id);
            ArgumentCaptor<NetworkProxy> captor = ArgumentCaptor.forClass(NetworkProxy.class);
            verify(networkProxyMapper).insert(captor.capture());
            NetworkProxy saved = captor.getValue();
            assertEquals("HTTP", saved.getType());
            assertEquals("pwd", saved.getPassword());

            ArgumentCaptor<Object> detailCaptor = ArgumentCaptor.forClass(Object.class);
            verify(auditLogService).success(eq(AuditLogActionEnum.NETWORK_PROXY_CREATE), eq("NETWORK_PROXY"),
                    eq(10), eq("香港节点"), eq("创建网络出站代理"), detailCaptor.capture());
            String detailText = detailCaptor.getValue().toString();
            assertTrue(detailText.contains("password"));
            assertTrue(detailText.contains("***"));
            assertFalse(detailText.contains("pwd"));
        }

        @Test
        @DisplayName("编辑时传入新密码应更新为新值")
        void save_update_newPassword_shouldUpdate() {
            SaveNetworkProxyRequest request = validRequest();
            request.setId(10);
            request.setPassword("new-pwd");

            NetworkProxy old = new NetworkProxy();
            old.setId(10);
            old.setPassword("real-old-pwd");
            when(networkProxyMapper.selectById(10)).thenReturn(old);

            networkProxyCommandService.save(request);

            ArgumentCaptor<NetworkProxy> captor = ArgumentCaptor.forClass(NetworkProxy.class);
            verify(networkProxyMapper).updateById(captor.capture());
            assertEquals("new-pwd", captor.getValue().getPassword());
        }

        @Test
        @DisplayName("编辑不存在的代理应抛 NOT_FOUND")
        void save_update_notFound_shouldThrow() {
            SaveNetworkProxyRequest request = validRequest();
            request.setId(404);
            when(networkProxyMapper.selectById(404)).thenReturn(null);

            BizException ex = assertThrows(BizException.class, () -> networkProxyCommandService.save(request));
            assertEquals(ErrorCode.BIZ_NETWORK_PROXY_NOT_FOUND.getCode(), ex.getCode());
        }

    }

    @Nested
    @DisplayName("delete 删除保护")
    class DeleteTest {

        @Test
        @DisplayName("删除不存在的代理应抛 NOT_FOUND")
        void delete_notFound_shouldThrow() {
            when(networkProxyMapper.selectById(404)).thenReturn(null);
            BizException ex = assertThrows(BizException.class, () -> networkProxyCommandService.delete(404));
            assertEquals(ErrorCode.BIZ_NETWORK_PROXY_NOT_FOUND.getCode(), ex.getCode());
        }

    }

}