package im.zhaojun.zfile.module.storage.controller.helper;

import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupportTestHook;
import im.zhaojun.zfile.module.storage.model.request.GetGoogleDriveListRequest;
import im.zhaojun.zfile.module.storage.model.result.GoogleDriveInfoResult;
import im.zhaojun.zfile.module.storage.service.NetworkProxyService;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend.Recorded;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend.Reply;
import im.zhaojun.zfile.core.exception.core.SystemException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Google Drive 辅助接口")
class GoogleDriveHelperControllerTest {

    private static final String DRIVES = "https://www.googleapis.com/drive/v3/drives";

    @Mock
    private NetworkProxyService networkProxyService;

    private ScriptedHttpBackend backend;

    private RestClientSupportTestHook.Restore restore;

    private GoogleDriveHelperController controller;

    @BeforeEach
    void setUp() {
        backend = new ScriptedHttpBackend();
        restore = RestClientSupportTestHook.replaceManager(backend.restClientManagerApplyingCustomizers());
        controller = new GoogleDriveHelperController(networkProxyService);
    }

    @AfterEach
    void tearDown() {
        restore.close();
    }

    private static GetGoogleDriveListRequest request(Integer proxyId) {
        GetGoogleDriveListRequest request = new GetGoogleDriveListRequest();
        request.setAccessToken("tok");
        request.setProxyId(proxyId);
        return request;
    }

    @Test
    @DisplayName("共享云端硬盘列表: 以 Bearer 令牌经所选代理请求并按响应顺序映射 id 与名称")
    void getDrives_mapsDrivesInOrder() {
        ProxyConfig proxy = ProxyConfig.builder().enabled(true).host("10.2.2.2").port(8888).build();
        when(networkProxyService.resolveProxyConfig(6)).thenReturn(proxy);
        backend.on("GET", DRIVES, "{\"drives\":[{\"id\":\"d2\",\"name\":\"Team B\"},{\"id\":\"d1\",\"name\":\"Team A\"}]}");

        List<GoogleDriveInfoResult> drives = controller.getDrives(request(6)).getData();

        Recorded sent = backend.requestsTo(DRIVES).getFirst();
        assertEquals("Bearer tok", sent.headers().getFirst(HttpHeaders.AUTHORIZATION));
        assertSame(proxy, backend.profiles().getFirst().getProxyConfig());
        assertEquals(List.of("d2", "d1"), drives.stream().map(GoogleDriveInfoResult::getId).toList());
        assertEquals(List.of("Team B", "Team A"), drives.stream().map(GoogleDriveInfoResult::getName).toList());
    }

    @Test
    @DisplayName("共享云端硬盘列表: 账号没有共享盘时返回空列表")
    void getDrives_emptyArray_returnsEmptyList() {
        backend.on("GET", DRIVES, "{\"kind\":\"drive#driveList\",\"drives\":[]}");

        assertTrue(controller.getDrives(request(null)).getData().isEmpty());
    }

    @Test
    @DisplayName("共享云端硬盘列表: 令牌被拒绝(4xx)时异常向上传播而不是返回空列表")
    void getDrives_unauthorized_propagates() {
        backend.on("GET", DRIVES, request -> new Reply(401, "{\"error\":{\"code\":401}}"));

        assertThrows(org.springframework.web.client.HttpClientErrorException.class, () -> controller.getDrives(request(null)));
    }

    @Test
    @DisplayName("共享云端硬盘列表: 跟随 nextPageToken 取回全部分页")
    void getDrives_followsNextPageToken() {
        backend.on("GET", DRIVES, request -> {
            if ("p2".equals(request.query("pageToken"))) {
                return Reply.ok("{\"drives\":[{\"id\":\"d2\",\"name\":\"B\"}]}");
            }
            return Reply.ok("{\"nextPageToken\":\"p2\",\"drives\":[{\"id\":\"d1\",\"name\":\"A\"}]}");
        });

        List<GoogleDriveInfoResult> drives = controller.getDrives(request(null)).getData();

        assertEquals(List.of("d1", "d2"), drives.stream().map(GoogleDriveInfoResult::getId).toList());
        List<Recorded> sent = backend.requestsTo(DRIVES);
        assertEquals(2, sent.size());
        assertEquals("100", sent.get(0).query("pageSize"));
        assertNull(sent.get(0).query("pageToken"));
        assertEquals("100", sent.get(1).query("pageSize"));
        assertEquals("p2", sent.get(1).query("pageToken"));
    }

    @Test
    @DisplayName("共享云端硬盘列表: nextPageToken 重复时抛出系统异常而不是无限续页")
    void getDrives_repeatedNextPageToken_throws() {
        backend.on("GET", DRIVES, "{\"nextPageToken\":\"same\",\"drives\":[{\"id\":\"d1\",\"name\":\"A\"}]}");

        SystemException e = assertThrows(SystemException.class, () -> controller.getDrives(request(null)));

        assertTrue(e.getMessage().contains("same"));
        assertEquals(2, backend.requestsTo(DRIVES).size());
    }

    @Test
    @DisplayName("共享云端硬盘列表: 续页超过上限时抛出系统异常")
    void getDrives_neverEndingPages_throws() {
        AtomicInteger calls = new AtomicInteger();
        backend.on("GET", DRIVES, request -> Reply.ok("{\"nextPageToken\":\"t" + calls.incrementAndGet() + "\",\"drives\":[]}"));

        assertThrows(SystemException.class, () -> controller.getDrives(request(null)));

        assertEquals(100, calls.get());
    }

}