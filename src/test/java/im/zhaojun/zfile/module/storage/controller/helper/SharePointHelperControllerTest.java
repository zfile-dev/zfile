package im.zhaojun.zfile.module.storage.controller.helper;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.APIHttpRequestBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupportTestHook;
import im.zhaojun.zfile.module.storage.model.request.SharePointSearchSitesRequest;
import im.zhaojun.zfile.module.storage.model.request.SharePointSiteListsRequest;
import im.zhaojun.zfile.module.storage.model.result.SharepointSiteListResult;
import im.zhaojun.zfile.module.storage.model.result.SharepointSiteResult;
import im.zhaojun.zfile.module.storage.service.NetworkProxyService;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend.Recorded;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend.Reply;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClientResponseException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("SharePoint 辅助接口")
class SharePointHelperControllerTest {

    private static final String SITES = "https://graph.microsoft.com/v1.0/sites";

    private static final String SITES_CN = "https://microsoftgraph.chinacloudapi.cn/v1.0/sites";

    private static final String ROOT = "https://graph.microsoft.com/v1.0/sites/root";

    @Mock
    private NetworkProxyService networkProxyService;

    private ScriptedHttpBackend backend;

    private RestClientSupportTestHook.Restore restore;

    @InjectMocks
    private SharePointHelperController controller;

    @BeforeEach
    void setUp() {
        backend = new ScriptedHttpBackend();
        restore = RestClientSupportTestHook.replaceManager(backend.restClientManagerApplyingCustomizers());
    }

    @AfterEach
    void tearDown() {
        restore.close();
    }

    private static SharePointSiteListsRequest listsRequest(String type, String siteId) {
        SharePointSiteListsRequest request = new SharePointSiteListsRequest();
        request.setType(type);
        request.setAccessToken("tok");
        request.setSiteId(siteId);
        return request;
    }

    private static String list(String id, String name, String created) {
        return list(id, name, created, "documentLibrary", false);
    }

    private static String list(String id, String name, String created, String template, boolean hidden) {
        return "{\"id\":\"" + id + "\",\"displayName\":\"" + name + "\",\"createdDateTime\":\"" + created
                + "\",\"webUrl\":\"https://w/" + id + "\",\"list\":{\"template\":\"" + template + "\",\"hidden\":" + hidden + "}}";
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "standard", "china", "Other"})
    @DisplayName("账号类型不是 Standard 或 China 时在发出请求前拒绝")
    void unsupportedType_rejectedBeforeAnyRequest(String type) {
        SharePointSearchSitesRequest sites = new SharePointSearchSitesRequest();
        sites.setType(type);
        sites.setAccessToken("t");
        SharePointSiteListsRequest lists = new SharePointSiteListsRequest();
        lists.setType(type);
        lists.setAccessToken("t");
        lists.setSiteId("s");

        assertUnsupported(assertThrows(BizException.class, () -> controller.getSites(sites)));
        assertUnsupported(assertThrows(BizException.class, () -> controller.getSites(lists)));
        verifyNoInteractions(networkProxyService);
    }

    private static void assertUnsupported(BizException e) {
        assertEquals(ErrorCode.BIZ_UNSUPPORTED_STORAGE_TYPE.getCode(), e.getCode());
    }

    @Nested
    @DisplayName("获取网站列表")
    class GetSites {

        private SharePointSearchSitesRequest request(String type) {
            SharePointSearchSitesRequest request = new SharePointSearchSitesRequest();
            request.setType(type);
            request.setAccessToken("tok");
            return request;
        }

        @Test
        @DisplayName("Standard 账号请求国际版 Graph 并带空格搜索词、Bearer 令牌与所选代理")
        void standard_requestShapeAndMapping() {
            ProxyConfig proxy = ProxyConfig.builder().enabled(true).host("10.3.3.3").port(1).build();
            when(networkProxyService.resolveProxyConfig(8)).thenReturn(proxy);
            backend.on("GET", SITES, "{\"value\":[{\"id\":\"s1\",\"displayName\":\"Site 1\",\"webUrl\":\"https://w1\"},"
                    + "{\"id\":\"s2\",\"displayName\":\"Site 2\",\"webUrl\":\"https://w2\"}]}");
            SharePointSearchSitesRequest request = request("Standard");
            request.setProxyId(8);

            List<SharepointSiteResult> sites = controller.getSites(request).getData();

            Recorded sent = backend.requestsTo(SITES).getFirst();
            assertEquals(" ", sent.query("search"));
            assertEquals("Bearer tok", sent.headers().getFirst(HttpHeaders.AUTHORIZATION));
            assertSame(proxy, backend.profiles().getFirst().getProxyConfig());
            assertEquals(List.of("s1", "s2"), sites.stream().map(SharepointSiteResult::getId).toList());
            assertEquals("Site 2", sites.get(1).getDisplayName());
        }

        @Test
        @DisplayName("China 账号请求世纪互联 Graph")
        void china_usesChinaHost() {
            backend.on("GET", SITES_CN, "{\"value\":[]}");

            assertTrue(controller.getSites(request("China")).getData().isEmpty());
            assertEquals(1, backend.requestsTo(SITES_CN).size());
        }

        @Test
        @DisplayName("响应状态为 2xx 但不是 200 时抛出携带请求地址与状态码的 API 异常")
        void nonOkSuccessStatus_throwsApiException() {
            backend.on("GET", SITES, request -> new Reply(202, "{\"value\":[]}"));

            APIHttpRequestBizException e = assertThrows(APIHttpRequestBizException.class,
                    () -> controller.getSites(request("Standard")));

            assertEquals(202, e.getResponseCode());
            assertTrue(e.getUrl().startsWith(SITES));
            assertEquals("{\"value\":[]}", e.getResponseBody());
        }

        @Test
        @DisplayName("响应状态为 4xx 时抛出携带状态码、响应体和原始异常的 API 异常")
        void clientErrorStatus_throwsApiExceptionWithCause() {
            String errorBody = "{\"error\":{\"code\":\"accessDenied\"}}";
            backend.on("GET", SITES, request -> new Reply(403, errorBody));

            APIHttpRequestBizException e = assertThrows(APIHttpRequestBizException.class,
                    () -> controller.getSites(request("Standard")));

            assertEquals(403, e.getResponseCode());
            assertEquals(errorBody, e.getResponseBody());
            assertInstanceOf(RestClientResponseException.class, e.getCause());
        }

    }

    @Nested
    @DisplayName("获取网站下的目录")
    class GetSiteLists {

        @Test
        @DisplayName("复合 siteId 取逗号后的第二段拼入请求地址")
        void compositeSiteId_usesSecondSegment() {
            backend.on("GET", "https://graph.microsoft.com/v1.0/sites/web-guid/lists", "{\"value\":[]}");

            controller.getSites(listsRequest("Standard", "host.sharepoint.com,web-guid,other-guid"));

            assertEquals(1, backend.requestsTo("https://graph.microsoft.com/v1.0/sites/web-guid/lists").size());
        }

        @Test
        @DisplayName("不含逗号的 siteId 原样使用，China 账号走世纪互联域名")
        void plainSiteId_usedAsIs() {
            backend.on("GET", "https://microsoftgraph.chinacloudapi.cn/v1.0/sites/abc/lists", "{\"value\":[]}");

            controller.getSites(listsRequest("China", "abc"));

            assertEquals(1, backend.requestsTo("https://microsoftgraph.chinacloudapi.cn/v1.0/sites/abc/lists").size());
        }

        @Test
        @DisplayName("请求文档库模板字段，只返回未隐藏的文档库，「文档」改名为「默认文档」")
        void keepsVisibleDocumentLibrariesAndRenamesDocuments() {
            backend.on("GET", "https://graph.microsoft.com/v1.0/sites/s/lists", "{\"value\":["
                    + list("1", "事件", "2023-01-01T00:00:00Z", "events", false) + ","
                    + list("2", "文档", "2023-01-02T00:00:00Z") + ","
                    + list("3", "网站页面", "2023-01-03T00:00:00Z", "webPageLibrary", false) + ","
                    + list("4", "表单模板", "2023-01-04T00:00:00Z", "documentLibrary", true) + ","
                    + list("5", "Documents", "2023-01-05T00:00:00Z") + "]}");

            List<SharepointSiteListResult> lists = controller.getSites(listsRequest("Standard", "s")).getData();

            assertEquals(List.of("2", "5"), lists.stream().map(SharepointSiteListResult::getId).toList());
            assertEquals(List.of("默认文档", "Documents"),
                    lists.stream().map(SharepointSiteListResult::getDisplayName).toList());
            assertEquals("https://w/2", lists.getFirst().getWebUrl());
            assertTrue(List.of(backend.requestsTo("https://graph.microsoft.com/v1.0/sites/s/lists").getFirst()
                    .query("$select").split(",")).contains("list"));
        }

        @Test
        @DisplayName("结果按创建时间升序排列")
        void sortedByCreatedDateTimeAscending() {
            backend.on("GET", "https://graph.microsoft.com/v1.0/sites/s/lists", "{\"value\":["
                    + list("late", "C", "2024-05-01T10:00:00Z") + ","
                    + list("early", "A", "2022-01-01T00:00:00Z") + ","
                    + list("mid", "B", "2023-03-01T00:00:00Z") + "]}");

            List<SharepointSiteListResult> lists = controller.getSites(listsRequest("Standard", "s")).getData();

            assertEquals(List.of("early", "mid", "late"), lists.stream().map(SharepointSiteListResult::getId).toList());
        }

        @Test
        @DisplayName("响应状态为 2xx 但不是 200 时抛出 API 异常")
        void nonOkSuccessStatus_throwsApiException() {
            backend.on("GET", "https://graph.microsoft.com/v1.0/sites/s/lists", request -> new Reply(204, ""));

            APIHttpRequestBizException e = assertThrows(APIHttpRequestBizException.class,
                    () -> controller.getSites(listsRequest("Standard", "s")));

            assertEquals(204, e.getResponseCode());
        }

    }

}