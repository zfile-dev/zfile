package im.zhaojun.zfile.module.storage.support.smb;

import com.hierynomus.mserref.NtStatus;
import com.hierynomus.mssmb2.SMB2MessageCommandCode;
import com.hierynomus.mssmb2.SMBApiException;
import com.hierynomus.smbj.SMBClient;
import com.hierynomus.smbj.auth.AuthenticationContext;
import com.hierynomus.smbj.connection.Connection;
import com.hierynomus.smbj.session.SMB2GuestSigningRequiredException;
import com.hierynomus.smbj.session.Session;
import com.hierynomus.smbj.share.DiskShare;
import com.hierynomus.smbj.share.PipeShare;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.module.storage.model.param.SmbParam;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.net.ConnectException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("SMB 共享连接")
class SmbShareConnectionTest {

    @Mock
    private SMBClient client;

    @Mock
    private Connection connection;

    @Mock
    private Session session;

    @Mock
    private DiskShare share;

    @Mock
    private DiskShare rebuiltShare;

    private SmbParam param;

    private SmbShareConnection smbConnection;

    @BeforeEach
    void setUp() {
        param = new SmbParam();
        ReflectionTestUtils.setField(param, "host", "nas.local");
        ReflectionTestUtils.setField(param, "port", 445);
        ReflectionTestUtils.setField(param, "shareName", "public");
        ReflectionTestUtils.setField(param, "authType", SmbParam.AUTH_TYPE_PASSWORD);
        ReflectionTestUtils.setField(param, "username", "alice");
        ReflectionTestUtils.setField(param, "password", "secret");
        ReflectionTestUtils.setField(param, "authDomain", "WORKGROUP");
        smbConnection = new SmbShareConnection(param, () -> client);
    }

    private void connectSucceeds() throws IOException {
        when(client.connect("nas.local", 445)).thenReturn(connection);
        when(connection.authenticate(any())).thenReturn(session);
        when(session.connectShare("public")).thenReturn(share);
    }

    private static SMBApiException apiException(NtStatus status) {
        return new SMBApiException(status.getValue(), SMB2MessageCommandCode.SMB2_CREATE, null);
    }

    @Nested
    @DisplayName("取用共享")
    class AcquireShare {

        @Test
        @DisplayName("共享和连接仍有效时复用，不重新连接")
        void share_connected_reusesShare() throws IOException {
            connectSucceeds();
            when(share.isConnected()).thenReturn(true);
            when(session.getConnection()).thenReturn(connection);
            when(connection.isConnected()).thenReturn(true);

            assertSame(share, smbConnection.share());
            assertSame(share, smbConnection.share());

            verify(client, times(1)).connect("nas.local", 445);
        }

        @Test
        @DisplayName("服务器已断开连接时关闭旧会话和客户端，用新客户端重建")
        void share_connectionClosed_rebuildsWithNewClient(@Mock SMBClient rebuiltClient) throws Exception {
            Iterator<SMBClient> clients = List.of(client, rebuiltClient).iterator();
            smbConnection = new SmbShareConnection(param, clients::next);
            connectSucceeds();
            when(rebuiltClient.connect("nas.local", 445)).thenReturn(connection);
            when(session.connectShare("public")).thenReturn(share, rebuiltShare);
            when(share.isConnected()).thenReturn(true);
            when(session.getConnection()).thenReturn(connection);
            when(connection.isConnected()).thenReturn(false);

            smbConnection.share();
            DiskShare result = smbConnection.share();

            assertSame(rebuiltShare, result);
            verify(share).close();
            verify(session).close();
            verify(client).close();
            verify(rebuiltClient, never()).close();
        }

    }

    @Nested
    @DisplayName("第一个请求的重放")
    class FirstRequest {

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = NtStatus.class, names = {"STATUS_NETWORK_SESSION_EXPIRED", "STATUS_USER_SESSION_DELETED"})
        @DisplayName("会话失效时重建会话并在新共享上重放一次")
        void firstRequest_sessionInvalid_replaysOnRebuiltShare(NtStatus status) throws Exception {
            connectSucceeds();
            when(session.connectShare("public")).thenReturn(share, rebuiltShare);
            List<DiskShare> executedOn = new ArrayList<>();

            String result = smbConnection.firstRequest(current -> {
                executedOn.add(current);
                if (current == share) {
                    throw apiException(status);
                }
                return "ok";
            });

            assertEquals("ok", result);
            assertEquals(List.of(share, rebuiltShare), executedOn);
            verify(session).close();
        }

        @Test
        @DisplayName("重放后仍失败时直接上抛，不再重放")
        void firstRequest_replayFails_throwsWithoutSecondReplay() throws Exception {
            connectSucceeds();
            when(session.connectShare("public")).thenReturn(share, rebuiltShare);
            SMBApiException second = apiException(NtStatus.STATUS_NETWORK_SESSION_EXPIRED);
            List<DiskShare> executedOn = new ArrayList<>();

            SMBApiException thrown = assertThrows(SMBApiException.class, () -> smbConnection.firstRequest(current -> {
                executedOn.add(current);
                throw current == share ? apiException(NtStatus.STATUS_NETWORK_SESSION_EXPIRED) : second;
            }));

            assertSame(second, thrown);
            assertEquals(2, executedOn.size());
        }

        @Test
        @DisplayName("其他状态码直接上抛，不重建会话")
        void firstRequest_otherStatus_throwsWithoutReplay() throws Exception {
            connectSucceeds();
            SMBApiException denied = apiException(NtStatus.STATUS_ACCESS_DENIED);
            List<DiskShare> executedOn = new ArrayList<>();

            SMBApiException thrown = assertThrows(SMBApiException.class, () -> smbConnection.firstRequest(current -> {
                executedOn.add(current);
                throw denied;
            }));

            assertSame(denied, thrown);
            assertEquals(List.of(share), executedOn);
            verify(session, never()).close();
        }

    }

    @Nested
    @DisplayName("认证方式")
    class Authentication {

        @Test
        @DisplayName("账号密码方式携带用户名、密码和域")
        void connect_password_usesCredentials() throws IOException {
            connectSucceeds();

            smbConnection.share();

            AuthenticationContext context = captureAuthenticationContext();
            assertEquals("alice", context.getUsername());
            assertArrayEquals("secret".toCharArray(), context.getPassword());
            assertEquals("WORKGROUP", context.getDomain());
        }

        @Test
        @DisplayName("访客方式以访客身份登录")
        void connect_guest_usesGuestContext() throws IOException {
            ReflectionTestUtils.setField(param, "authType", SmbParam.AUTH_TYPE_GUEST);
            connectSucceeds();

            smbConnection.share();

            assertTrue(captureAuthenticationContext().isGuest());
        }

        @Test
        @DisplayName("匿名方式不携带身份")
        void connect_anonymous_usesAnonymousContext() throws IOException {
            ReflectionTestUtils.setField(param, "authType", SmbParam.AUTH_TYPE_ANONYMOUS);
            connectSucceeds();

            smbConnection.share();

            assertTrue(captureAuthenticationContext().isAnonymous());
        }

        private AuthenticationContext captureAuthenticationContext() {
            ArgumentCaptor<AuthenticationContext> captor = ArgumentCaptor.forClass(AuthenticationContext.class);
            verify(connection).authenticate(captor.capture());
            return captor.getValue();
        }

    }

    @Nested
    @DisplayName("连接失败")
    class ConnectFailures {

        @Test
        @DisplayName("TCP 连接失败时保留原始原因")
        void connect_ioFailure_wrapsCause() throws IOException {
            ConnectException cause = new ConnectException("Connection refused");
            when(client.connect("nas.local", 445)).thenThrow(cause);

            SystemException e = assertThrows(SystemException.class, () -> smbConnection.share());

            assertSame(cause, e.getCause());
        }

        @Test
        @DisplayName("登录失败映射为 SMB 认证失败")
        void connect_logonFailure_throwsAuthFailed() throws IOException {
            when(client.connect("nas.local", 445)).thenReturn(connection);
            SMBApiException cause = apiException(NtStatus.STATUS_LOGON_FAILURE);
            when(connection.authenticate(any())).thenThrow(cause);

            BizException e = assertThrows(BizException.class, () -> smbConnection.share());

            assertEquals(ErrorCode.BIZ_SMB_AUTH_FAILED.getCode(), e.getCode());
            assertSame(cause, e.getCause());
        }

        @Test
        @DisplayName("访客会话遇到强制签名时提示参数冲突")
        void connect_guestSigningRequired_throwsParamInvalid() throws IOException {
            when(client.connect("nas.local", 445)).thenReturn(connection);
            when(connection.authenticate(any())).thenThrow(new SMB2GuestSigningRequiredException());

            BizException e = assertThrows(BizException.class, () -> smbConnection.share());

            assertEquals(ErrorCode.BIZ_SMB_PARAM_INVALID.getCode(), e.getCode());
        }

        @Test
        @DisplayName("要求加密且会话按客户端要求加密时正常连接")
        void connect_encryptionRequiredAndEncrypted_connects() throws Exception {
            ReflectionTestUtils.setField(param, "requireEncryption", true);
            connectSucceeds();
            when(session.shouldEncryptData()).thenReturn(true);

            assertSame(share, smbConnection.share());
        }

        @Test
        @DisplayName("要求加密但会话未加密时拒绝连接并关闭会话")
        void connect_encryptionRequiredButNotEncrypted_throwsAndClosesSession() throws Exception {
            ReflectionTestUtils.setField(param, "requireEncryption", true);
            when(client.connect("nas.local", 445)).thenReturn(connection);
            when(connection.authenticate(any())).thenReturn(session);
            when(session.shouldEncryptData()).thenReturn(false);

            BizException e = assertThrows(BizException.class, () -> smbConnection.share());

            assertEquals(ErrorCode.BIZ_SMB_ENCRYPTION_UNAVAILABLE.getCode(), e.getCode());
            verify(session).close();
            verify(session, never()).connectShare(any());
        }

        @Test
        @DisplayName("共享名不存在映射为共享不存在")
        void connect_badNetworkName_throwsShareNotFound() throws Exception {
            when(client.connect("nas.local", 445)).thenReturn(connection);
            when(connection.authenticate(any())).thenReturn(session);
            when(session.connectShare("public")).thenThrow(apiException(NtStatus.STATUS_BAD_NETWORK_NAME));

            BizException e = assertThrows(BizException.class, () -> smbConnection.share());

            assertEquals(ErrorCode.BIZ_SMB_SHARE_NOT_FOUND.getCode(), e.getCode());
            verify(session).close();
        }

        @Test
        @DisplayName("连接共享被拒绝访问时映射为 403 并指出共享名")
        void connect_accessDenied_throwsAccessDeniedWithShareName() throws Exception {
            when(client.connect("nas.local", 445)).thenReturn(connection);
            when(connection.authenticate(any())).thenReturn(session);
            SMBApiException cause = apiException(NtStatus.STATUS_ACCESS_DENIED);
            when(session.connectShare("public")).thenThrow(cause);

            BizException e = assertThrows(BizException.class, () -> smbConnection.share());

            assertEquals(ErrorCode.BIZ_SMB_ACCESS_DENIED.getCode(), e.getCode());
            assertTrue(e.getMessage().contains("「public」"), e.getMessage());
            assertSame(cause, e.getCause());
            verify(session).close();
        }

        @Test
        @DisplayName("共享不是文件共享时拒绝连接并关闭该共享")
        void connect_nonDiskShare_throwsShareNotFound(@Mock PipeShare pipeShare) throws Exception {
            when(client.connect("nas.local", 445)).thenReturn(connection);
            when(connection.authenticate(any())).thenReturn(session);
            when(session.connectShare("public")).thenReturn(pipeShare);

            BizException e = assertThrows(BizException.class, () -> smbConnection.share());

            assertEquals(ErrorCode.BIZ_SMB_SHARE_NOT_FOUND.getCode(), e.getCode());
            verify(pipeShare).close();
            verify(session).close();
        }

    }

    @Test
    @DisplayName("关闭时关闭会话和客户端")
    void close_closesSessionAndClient() throws Exception {
        connectSucceeds();
        smbConnection.share();

        smbConnection.close();

        verify(share).close();
        verify(session).close();
        verify(client).close();
    }

}