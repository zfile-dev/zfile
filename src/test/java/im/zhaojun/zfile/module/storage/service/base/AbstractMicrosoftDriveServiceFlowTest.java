package im.zhaojun.zfile.module.storage.service.base;

import cn.hutool.jwt.JWTUtil;
import tools.jackson.databind.JsonNode;
import im.zhaojun.zfile.core.config.ZFileProperties;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.core.exception.system.UploadFileFailSystemException;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.throttle.UnlimitedTransferRateLimiter;
import im.zhaojun.zfile.core.util.Lazy;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.storage.constant.StorageConfigConstant;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.share.context.ShareAccessContext;
import im.zhaojun.zfile.module.storage.model.bo.RefreshTokenCacheBO;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.dto.RefreshTokenInfoDTO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.UploadConflictStrategyEnum;
import im.zhaojun.zfile.module.storage.model.param.OneDriveParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.ActiveContentSecurityService;
import im.zhaojun.zfile.module.storage.service.ProxyDownloadLimitResolver;
import im.zhaojun.zfile.module.storage.service.StorageSourceConfigService;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.service.impl.OneDriveServiceImpl;
import im.zhaojun.zfile.module.storage.service.upload.UploadConflictStrategyContext;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend;
import im.zhaojun.zfile.module.storage.util.ProxyDownloadUrlUtils;
import im.zhaojun.zfile.module.user.context.UserExecutionContext;
import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import im.zhaojun.zfile.module.user.service.UserStorageRootPathResolver;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import im.zhaojun.zfile.testutil.SpringUtilTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("微软云存储通用流程")
class AbstractMicrosoftDriveServiceFlowTest {

    private static final int STORAGE_ID = 911777;

    private static final String LIST_SELECT = "select=name,size,lastModifiedDateTime,file,@microsoft.graph.downloadUrl,@odata.nextLink,value";

    private final List<Call> calls = new CopyOnWriteArrayList<>();

    private Function<Call, Reply> responder = call -> Reply.json(HttpStatus.OK, "{}");

    private OneDriveParam param;

    private OneDriveServiceImpl service;

    private Object originalBeanFactory;

    private boolean beanFactoryInstalled;

    @BeforeEach
    void setUp() {
        service = new OneDriveServiceImpl();
        useUserBase("/u");
        param = new OneDriveParam();
        ReflectionTestUtils.setField(param, "basePath", "/");
        ReflectionTestUtils.setField(service, "param", param);
        ReflectionTestUtils.setField(service, "storageId", STORAGE_ID);
        installToken("access-token");

        RestClient client = RestClient.builder().requestInterceptor((request, body, execution) -> {
            Call call = new Call(request.getMethod(), request.getURI(), request.getHeaders(), new String(body, StandardCharsets.UTF_8));
            calls.add(call);
            Reply reply = responder.apply(call);
            MockClientHttpResponse response = new MockClientHttpResponse(reply.body().getBytes(StandardCharsets.UTF_8), reply.status());
            response.getHeaders().putAll(reply.headers());
            return response;
        }).build();
        RestClientHandle handle = new RestClientHandle(client, null, profile -> client) {

            @Override
            public RestClient getStreamingRestClient() {
                return client;
            }

        };
        ReflectionTestUtils.setField(service, "restClientHandle", new Lazy<>(() -> handle));
    }

    @AfterEach
    void tearDown() {
        RefreshTokenCacheBO.removeRefreshTokenInfo(STORAGE_ID);
        RequestContextHolder.resetRequestAttributes();
        ShareAccessContext.clear();
        if (beanFactoryInstalled) {
            SpringUtilTestSupport.restore(originalBeanFactory);
        }
    }

    private void useUserBase(String userBase) {
        ShareAccessContext.setShareAccess("fixture", userBase, 1);
    }

    private void installToken(String accessToken) {
        int farFuture = (int) (System.currentTimeMillis() / 1000L + 86400L);
        RefreshTokenCacheBO.putRefreshTokenInfo(STORAGE_ID,
                RefreshTokenCacheBO.RefreshTokenInfo.success(RefreshTokenInfoDTO.success(accessToken, "refresh-token", farFuture)));
    }

    private void installDownloadPresentation() {
        originalBeanFactory = SpringUtilTestSupport.install(new ActiveContentSecurityService(),
                new UnlimitedTransferRateLimiter());
        beanFactoryInstalled = true;
    }

    private Call lastCall() {
        return calls.get(calls.size() - 1);
    }

    private static String listPage(String nextLink, String... itemJson) {
        String value = "\"value\":[" + String.join(",", itemJson) + "]";
        return nextLink == null ? "{" + value + "}" : "{" + value + ",\"@odata.nextLink\":\"" + nextLink + "\"}";
    }

    private static String fileJson(String name, long size, String downloadUrl) {
        return "{\"name\":\"" + name + "\",\"size\":" + size + ",\"lastModifiedDateTime\":\"2024-01-02T03:04:05Z\",\"file\":{}"
                + (downloadUrl == null ? "" : ",\"@microsoft.graph.downloadUrl\":\"" + downloadUrl + "\"") + "}";
    }

    private static String folderJson(String name) {
        return "{\"name\":\"" + name + "\",\"size\":0,\"lastModifiedDateTime\":\"2024-01-02T03:04:05Z\",\"folder\":{}}";
    }

    @Nested
    @DisplayName("文件列表")
    class FileList {

        @Test
        @DisplayName("根目录使用 root/children 并携带 Bearer 令牌")
        void fileList_root_usesRootChildrenWithBearer() {
            useUserBase("/");
            responder = call -> Reply.json(HttpStatus.OK, listPage(null));

            assertTrue(service.fileList("/").isEmpty());

            Call call = lastCall();
            assertEquals(HttpMethod.GET, call.method());
            assertEquals("graph.microsoft.com", call.uri().getHost());
            assertEquals("/v1.0/me/drive/root/children", call.uri().getRawPath());
            assertEquals(LIST_SELECT, call.uri().getRawQuery());
            assertEquals("Bearer access-token", call.headers().getFirst(HttpHeaders.AUTHORIZATION));
        }

        @Test
        @DisplayName("子目录路径由存储根、用户根和目录拼接并整体编码")
        void fileList_subFolder_encodesJoinedPath() {
            ReflectionTestUtils.setField(param, "basePath", "/base");
            responder = call -> Reply.json(HttpStatus.OK, listPage(null));

            service.fileList("/docs/a b");

            assertEquals("/v1.0/me/drive/root:%2Fbase%2Fu%2Fdocs%2Fa%20b:/children", lastCall().uri().getRawPath());
        }

        @Test
        @DisplayName("文件与文件夹按 Graph 返回字段映射")
        void fileList_mapsFilesAndFolders() {
            ReflectionTestUtils.setField(param, "proxyDomain", "https://cdn.example.com");
            responder = call -> Reply.json(HttpStatus.OK, listPage(null, folderJson("sub"),
                    fileJson("a.txt", 12, "https://dl.example.com/x/y?tempauth=1"),
                    "{\"name\":\"bare\",\"file\":{}}"));

            List<FileItemResult> items = service.fileList("/docs");

            assertEquals(3, items.size());
            FileItemResult folder = items.get(0);
            assertEquals(FileTypeEnum.FOLDER, folder.getType());
            assertNull(folder.getUrl());
            assertEquals("/docs", folder.getPath());
            FileItemResult file = items.get(1);
            assertEquals(FileTypeEnum.FILE, file.getType());
            assertEquals(12L, file.getSize());
            assertEquals(1704164645000L, file.getTime().getTime());
            assertEquals("https://cdn.example.com/x/y?tempauth=1", file.getUrl());
            FileItemResult bare = items.get(2);
            assertEquals(0L, bare.getSize());
            assertNull(bare.getTime());
            assertNull(bare.getUrl());
        }

        @Test
        @DisplayName("未配置加速域名时保留 Graph 下载地址")
        void fileList_noProxyDomain_keepsGraphDownloadUrl() {
            responder = call -> Reply.json(HttpStatus.OK, listPage(null, fileJson("a.txt", 1, "https://dl.example.com/x?t=1")));

            assertEquals("https://dl.example.com/x?t=1", service.fileList("/docs").get(0).getUrl());
        }

        @Test
        @DisplayName("管理员根目录浏览不生成下载地址")
        void fileList_rootBrowse_omitsDownloadUrl() {
            responder = call -> Reply.json(HttpStatus.OK, listPage(null, fileJson("a.txt", 1, "https://dl.example.com/x?t=1")));

            try (StorageContextFlag.Scope ignored = StorageContextFlag.ROOT_BROWSE.enter()) {
                assertNull(service.fileList("/docs").get(0).getUrl());
            }
        }

        @Test
        @DisplayName("跟随 nextLink 翻页并按顺序合并结果")
        void fileList_followsNextLink() {
            responder = call -> {
                if (call.uri().getRawPath().contains("page2")) {
                    return Reply.json(HttpStatus.OK, listPage(null, fileJson("c.txt", 3, null)));
                }
                return Reply.json(HttpStatus.OK, listPage("https://graph.microsoft.com/v1.0/me/drive/page2?token=abc",
                        fileJson("a.txt", 1, null), fileJson("b.txt", 2, null)));
            };

            List<FileItemResult> items = service.fileList("/docs");

            assertEquals(List.of("a.txt", "b.txt", "c.txt"), items.stream().map(FileItemResult::getName).toList());
            assertEquals(2, calls.size());
            assertEquals("token=abc", lastCall().uri().getRawQuery());
            assertEquals("Bearer access-token", lastCall().headers().getFirst(HttpHeaders.AUTHORIZATION));
        }

        @ParameterizedTest
        @ValueSource(strings = {"a%2Bb", "a%26b"})
        @DisplayName("nextLink 中的保留字符转义原样发送")
        void fileList_nextLink_preservesReservedEscapes(String token) {
            responder = call -> {
                if (call.uri().getRawPath().contains("page2")) {
                    return Reply.json(HttpStatus.OK, listPage(null));
                }
                return Reply.json(HttpStatus.OK, listPage("https://graph.microsoft.com/v1.0/me/drive/page2?$skiptoken=" + token));
            };

            service.fileList("/docs");

            assertEquals("$skiptoken=" + token, lastCall().uri().getRawQuery());
        }

        @ParameterizedTest
        @CsvSource({"a%3Db, a%3Db", "a+b, a+b"})
        @DisplayName("nextLink 中的转义字符原样发送")
        void fileList_nextLink_preservesEscapes(String token, String expectedRawQuery) {
            responder = call -> {
                if (call.uri().getRawPath().contains("page2")) {
                    return Reply.json(HttpStatus.OK, listPage(null));
                }
                return Reply.json(HttpStatus.OK, listPage("https://graph.microsoft.com/v1.0/me/drive/page2?$skiptoken=" + token));
            };

            service.fileList("/docs");

            assertEquals("$skiptoken=" + expectedRawQuery, lastCall().uri().getRawQuery());
        }

        @Test
        @DisplayName("目录不存在时转换为业务异常")
        void fileList_notFound_throwsFolderNotExist() {
            responder = call -> Reply.json(HttpStatus.NOT_FOUND, "{}");

            BizException e = assertThrows(BizException.class, () -> service.fileList("/missing"));

            assertEquals(ErrorCode.BIZ_FOLDER_NOT_EXIST.getCode(), e.getCode());
        }

        @Test
        @DisplayName("其他 HTTP 错误原样抛出")
        void fileList_serverError_propagates() {
            responder = call -> Reply.json(HttpStatus.INTERNAL_SERVER_ERROR, "{}");

            assertThrows(org.springframework.web.client.HttpServerErrorException.class, () -> service.fileList("/docs"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "{}"})
        @DisplayName("空响应或缺少 value 时返回空列表")
        void fileList_emptyPayload_returnsEmpty(String body) {
            responder = call -> Reply.json(HttpStatus.OK, body);

            assertTrue(service.fileList("/docs").isEmpty());
        }

    }

    @Nested
    @DisplayName("单个文件")
    class SingleItem {

        @Test
        @DisplayName("原始文件信息按存储根拼接含用户根的路径，并以同口径父目录作为文件路径")
        void getOriginFileItem_buildsPathAndParent() {
            ReflectionTestUtils.setField(param, "basePath", "/base");
            responder = call -> Reply.json(HttpStatus.OK, fileJson("r.txt", 5, "https://dl.example.com/r"));

            FileItemResult item = service.getOriginFileItem("/u/docs/r.txt");

            assertEquals("/v1.0/me/drive/root:%2Fbase%2Fu%2Fdocs%2Fr.txt", lastCall().uri().getRawPath());
            assertEquals("/u/docs", item.getPath());
            assertEquals("r.txt", item.getName());
            assertEquals("https://dl.example.com/r", item.getUrl());
        }

        @Test
        @DisplayName("根路径使用 drive/root 查询")
        void getOriginFileItem_root_usesRootFolderUrl() {
            responder = call -> Reply.json(HttpStatus.OK, folderJson("root"));

            FileItemResult item = service.getOriginFileItem("/");

            assertEquals("/v1.0/me/drive/root", lastCall().uri().getRawPath());
            assertEquals("select=name,size,lastModifiedDateTime,file,id", lastCall().uri().getRawQuery());
            assertEquals(FileTypeEnum.FOLDER, item.getType());
        }

        @Test
        @DisplayName("404 或空响应视为不存在")
        void getOriginFileItem_notFoundOrEmpty_returnsNull() {
            responder = call -> Reply.json(HttpStatus.NOT_FOUND, "{}");
            assertNull(service.getOriginFileItem("/x"));

            responder = call -> Reply.json(HttpStatus.OK, "");
            assertNull(service.getOriginFileItem("/x"));
        }

        @Test
        @DisplayName("非 404 错误原样抛出")
        void getOriginFileItem_forbidden_propagates() {
            responder = call -> Reply.json(HttpStatus.FORBIDDEN, "{}");

            assertThrows(HttpClientErrorException.class, () -> service.getOriginFileItem("/x"));
        }

    }

    /**
     * 用户根目录由真实的 {@link UserStorageRootPathResolver} 按当前用户的存储源授权解析，不经外层设定的分享上下文。
     */
    @Nested
    @DisplayName("按用户根目录访问")
    class UserView {

        private static final String GRAPH = "https://graph.microsoft.com/v1.0/me/drive/root:";

        private static final int USER_ID = 7;

        @Mock
        private StorageSourceConfigService storageSourceConfigService;

        @Mock
        private ProxyDownloadLimitResolver proxyDownloadLimitResolver;

        @Mock
        private UserStorageSourceService userStorageSourceService;

        private final SystemConfigService systemConfigService = new SystemConfigService() {

            @Override
            public synchronized String getAesHexKeyOrGenerate() {
                return "00112233445566778899aabbccddeeff";
            }

            @Override
            public String getAxiosFromDomainOrSetting() {
                return "https://zfile.test";
            }

        };

        private final StorageSourceService storageSourceService = new StorageSourceService() {

            @Override
            public String findStorageKeyById(Integer id) {
                return "od";
            }

        };

        private OneDriveServiceImpl userViewService;

        private OneDriveParam userViewParam;

        private Object previousUrlUtilsConfigService;

        @BeforeEach
        void setUpUserView() {
            ShareAccessContext.clear();
            // 存储源 basePath 为 /base，其下 /docs/a.txt 与 /u/docs/a.txt 是两个不同文件
            ScriptedHttpBackend backend = new ScriptedHttpBackend();
            backend.on("GET", GRAPH + "/base:/children", listPage(null, folderJson("docs"), folderJson("u")));
            backend.on("GET", GRAPH + "/base/docs:/children", listPage(null, fileJson("a.txt", 1, "https://dl.test/root-a")));
            backend.on("GET", GRAPH + "/base/u/docs:/children", listPage(null, fileJson("a.txt", 1, "https://dl.test/u-a")));
            backend.on("GET", GRAPH + "/base/docs/a.txt", fileJson("a.txt", 1, "https://dl.test/root-a"));
            backend.on("GET", GRAPH + "/base/u/docs/a.txt", fileJson("a.txt", 1, "https://dl.test/u-a"));

            userViewParam = new OneDriveParam();
            ReflectionTestUtils.setField(userViewParam, "basePath", "/base");
            ReflectionTestUtils.setField(userViewParam, "accessToken", "at-1");
            ReflectionTestUtils.setField(userViewParam, "refreshToken", "rt-1");
            ReflectionTestUtils.setField(userViewParam, "refreshTokenExpiredAt", (int) (System.currentTimeMillis() / 1000) + 86400);

            userViewService = new OneDriveServiceImpl();
            ReflectionTestUtils.setField(userViewService, "restClientManager", backend.restClientManager());
            ReflectionTestUtils.setField(userViewService, "storageSourceConfigService", storageSourceConfigService);
            ReflectionTestUtils.setField(userViewService, "systemConfigService", systemConfigService);
            ReflectionTestUtils.setField(userViewService, "proxyDownloadLimitResolver", proxyDownloadLimitResolver);
            ReflectionTestUtils.setField(userViewService, "storageSourceService", storageSourceService);
            ReflectionTestUtils.setField(userViewService, "userStorageSourceService", userStorageSourceService);
            ReflectionTestUtils.setField(userViewService, "userStorageRootPathResolver", new UserStorageRootPathResolver());
            userViewService.init("onedrive", STORAGE_ID, userViewParam);
            // 连接测试通过后存储源才按当前用户解析根目录
            userViewService.testConnection();

            previousUrlUtilsConfigService = ReflectionTestUtils.getField(ProxyDownloadUrlUtils.class, "systemConfigService");
            ReflectionTestUtils.setField(ProxyDownloadUrlUtils.class, "systemConfigService", systemConfigService);
        }

        @AfterEach
        void tearDownUserView() {
            ReflectionTestUtils.setField(ProxyDownloadUrlUtils.class, "systemConfigService", previousUrlUtilsConfigService);
        }

        private static String endpointOf(String url) {
            URI uri = URI.create(url);
            return uri.getScheme() + "://" + uri.getHost() + uri.getRawPath();
        }

        @ParameterizedTest(name = "用户根目录 {0}，代理下载 {1}")
        @CsvSource({"/, false", "/, true", "/u, false", "/u, true"})
        @DisplayName("文件详情返回的 path 与下载地址和目录列表中同一文件一致")
        void getFileItem_matchesFileList(String rootPath, boolean proxyDownload) {
            ReflectionTestUtils.setField(userViewParam, "enableProxyDownload", proxyDownload);
            UserStorageSource permission = new UserStorageSource();
            permission.setRootPath(rootPath);
            when(userStorageSourceService.getByUserIdAndStorageId(USER_ID, STORAGE_ID)).thenReturn(permission);

            FileItemResult listItem = UserExecutionContext.runAs(USER_ID, () -> userViewService.fileList("/docs").getFirst());
            FileItemResult item = UserExecutionContext.runAs(USER_ID, () -> userViewService.getFileItem("/docs/a.txt"));

            assertEquals(listItem.getPath(), item.getPath());
            assertEquals(endpointOf(listItem.getUrl()), endpointOf(item.getUrl()));
        }

    }

    @Nested
    @DisplayName("增删改")
    class Mutations {

        @Test
        @DisplayName("在根目录创建文件夹时 POST 到 root/children")
        void newFolder_root_postsToRootChildren() {
            useUserBase("/");
            responder = call -> Reply.json(HttpStatus.CREATED, "{}");

            assertTrue(service.newFolder("/", "new"));

            Call call = lastCall();
            assertEquals(HttpMethod.POST, call.method());
            assertEquals("/v1.0/me/drive/root/children", call.uri().getRawPath());
            JsonNode body = JsonUtil.parseNode(call.body());
            assertEquals("new", body.path("name").asText());
            assertTrue(body.path("folder").isObject());
            assertEquals(0, body.path("folder").size());
            assertEquals("replace", body.path("@microsoft.graph.conflictBehavior").asText());
        }

        @Test
        @DisplayName("在子目录创建文件夹时路径去掉首尾斜杠后编码")
        void newFolder_subFolder_postsToItemChildren() {
            responder = call -> Reply.json(HttpStatus.CREATED, "{}");

            assertTrue(service.newFolder("/docs/", "new"));

            assertEquals("/v1.0/me/drive/root:%2Fu%2Fdocs:/children", lastCall().uri().getRawPath());
        }

        @Test
        @DisplayName("创建文件夹被拒绝时抛出 HTTP 异常")
        void newFolder_rejected_throws() {
            responder = call -> Reply.json(HttpStatus.CONFLICT, "{}");

            assertThrows(HttpClientErrorException.class, () -> service.newFolder("/docs", "new"));
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("删除文件和文件夹发送 DELETE")
        void delete_sendsDelete(boolean folder) {
            responder = call -> Reply.json(HttpStatus.NO_CONTENT, "");

            assertTrue(folder ? service.deleteFolder("/docs", "x") : service.deleteFile("/docs", "x"));

            assertEquals(HttpMethod.DELETE, lastCall().method());
            assertEquals("/v1.0/me/drive/root:%2Fu%2Fdocs%2Fx", lastCall().uri().getRawPath());
        }

        @Test
        @DisplayName("删除不存在的文件时抛出 HTTP 异常")
        void deleteFile_notFound_throws() {
            responder = call -> Reply.json(HttpStatus.NOT_FOUND, "{}");

            assertThrows(HttpClientErrorException.class, () -> service.deleteFile("/docs", "x"));
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("重命名只提交新名称")
        void rename_sendsNameOnly(boolean folder) {
            responder = call -> Reply.json(HttpStatus.OK, "{}");

            assertTrue(folder ? service.renameFolder("/docs", "old", "new") : service.renameFile("/docs", "old", "new"));

            Call call = lastCall();
            assertEquals(HttpMethod.PATCH, call.method());
            assertEquals("/v1.0/me/drive/root:%2Fu%2Fdocs%2Fold", call.uri().getRawPath());
            assertEquals("{\"name\":\"new\"}", call.body());
        }

        @Test
        @DisplayName("重命名被服务端拒绝时返回 false")
        void rename_rejected_returnsFalse() {
            responder = call -> Reply.json(HttpStatus.BAD_REQUEST, "{}");

            assertFalse(service.renameFile("/docs", "old", "new"));
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("移动先解析目标目录 id 再 PATCH 父引用")
        void move_resolvesTargetFolderId(boolean folder) {
            responder = call -> call.method() == HttpMethod.GET
                    ? Reply.json(HttpStatus.OK, "{\"id\":\"tid\",\"name\":\"t\"}") : Reply.json(HttpStatus.OK, "{}");

            assertTrue(folder ? service.moveFolder("/a", "x", "/t", "y") : service.moveFile("/a", "x", "/t", "y"));

            Call lookup = calls.get(0);
            assertEquals("/v1.0/me/drive/root:%2Fu%2Ft", lookup.uri().getRawPath());
            Call patch = calls.get(1);
            assertEquals(HttpMethod.PATCH, patch.method());
            assertEquals("/v1.0/me/drive/root:%2Fu%2Fa%2Fx", patch.uri().getRawPath());
            JsonNode body = JsonUtil.parseNode(patch.body());
            assertEquals("y", body.path("name").asText());
            assertEquals("tid", body.path("parentReference").path("id").asText());
            assertEquals("replace", body.path("@microsoft.graph.conflictBehavior").asText());
        }

        @Test
        @DisplayName("复制到目标目录时 POST copy 并接受异步 202")
        void copy_postsCopyAndAcceptsAccepted() {
            responder = call -> call.method() == HttpMethod.GET
                    ? Reply.json(HttpStatus.OK, "{\"id\":\"tid\"}") : Reply.json(HttpStatus.ACCEPTED, "");

            assertTrue(service.copyFolder("/a", "x", "/t", "y"));

            Call post = lastCall();
            assertEquals(HttpMethod.POST, post.method());
            assertEquals("/v1.0/me/drive/root:%2Fu%2Fa%2Fx:/copy", post.uri().getRawPath());
            assertEquals("tid", JsonUtil.parseNode(post.body()).path("parentReference").path("id").asText());
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("目标目录不存在时不发出写请求")
        void moveOrCopy_targetMissing_throwsWithoutWrite(boolean move) {
            responder = call -> Reply.json(HttpStatus.NOT_FOUND, "{}");

            BizException e = assertThrows(BizException.class,
                    () -> { if (move) { service.moveFile("/a", "x", "/t", "y"); } else { service.copyFile("/a", "x", "/t", "y"); } });

            assertEquals(ErrorCode.BIZ_FOLDER_NOT_EXIST.getCode(), e.getCode());
            assertEquals(1, calls.size());
            assertEquals(HttpMethod.GET, calls.get(0).method());
        }

    }

    @Nested
    @DisplayName("上传")
    class Upload {

        @Test
        @DisplayName("创建上传会话默认覆盖同名文件")
        void getUploadUrl_default_replaces() {
            responder = call -> Reply.json(HttpStatus.OK, "{\"uploadUrl\":\"https://up.example.com/session/1\"}");

            assertEquals("https://up.example.com/session/1", service.getUploadUrl("/docs", "a.txt", 10L));

            Call call = lastCall();
            assertEquals(HttpMethod.POST, call.method());
            assertEquals("/v1.0/me/drive/root:%2Fu%2Fdocs%2Fa.txt:/createUploadSession", call.uri().getRawPath());
            assertEquals(MediaType.APPLICATION_JSON, call.headers().getContentType());
            assertEquals("replace", JsonUtil.parseNode(call.body()).path("item").path("@microsoft.graph.conflictBehavior").asText());
        }

        @Test
        @DisplayName("非覆盖冲突策略下创建会话时目标存在即失败")
        void getUploadUrl_nonOverwriteStrategy_failsIfExists() {
            responder = call -> Reply.json(HttpStatus.OK, "{\"uploadUrl\":\"https://up.example.com/s\"}");

            try (UploadConflictStrategyContext.Scope ignored = UploadConflictStrategyContext.use(UploadConflictStrategyEnum.FAIL_ON_EXIST)) {
                service.getUploadUrl("/docs", "a.txt", 10L);
            }

            assertEquals("fail", JsonUtil.parseNode(lastCall().body()).path("item").path("@microsoft.graph.conflictBehavior").asText());
        }

        @Test
        @DisplayName("创建会话返回空响应时报错")
        void getUploadUrl_emptyBody_throws() {
            responder = call -> Reply.json(HttpStatus.OK, "");

            assertThrows(SystemException.class, () -> service.getUploadUrl("/docs", "a.txt", 10L));
        }

        @Test
        @DisplayName("会话响应缺少 uploadUrl 时报系统异常")
        void getUploadUrl_missingUploadUrl_throwsSystemException() {
            responder = call -> Reply.json(HttpStatus.OK, "{}");

            SystemException e = assertThrows(SystemException.class, () -> service.getUploadUrl("/docs", "a.txt", 10L));

            assertTrue(e.getMessage().contains("uploadUrl"));
        }

        @ParameterizedTest
        @ValueSource(longs = {-1})
        @DisplayName("上传大小为负数时拒绝")
        void uploadFile_negativeSize_rejected(long size) {
            assertThrows(SystemException.class, () -> service.uploadFile("/a.txt", new ByteArrayInputStream(new byte[0]), size));
            assertThrows(SystemException.class, () -> service.uploadFile("/a.txt", new ByteArrayInputStream(new byte[0]), null));
            assertTrue(calls.isEmpty());
        }

        @ParameterizedTest
        @CsvSource({"OVERWRITE, replace", "RENAME, fail", "FAIL_ON_EXIST, fail"})
        @DisplayName("空文件通过简单上传创建且按冲突策略设置 conflictBehavior")
        void uploadFile_empty_usesSimplePut(UploadConflictStrategyEnum strategy, String behavior) throws Exception {
            responder = call -> Reply.json(HttpStatus.CREATED, "{}");

            try (UploadConflictStrategyContext.Scope ignored = UploadConflictStrategyContext.use(strategy)) {
                service.uploadFile("/docs/e.txt", new ByteArrayInputStream(new byte[0]), 0L);
            }

            assertEquals(1, calls.size());
            Call call = lastCall();
            assertEquals(HttpMethod.PUT, call.method());
            assertEquals("/v1.0/me/drive/root:%2Fu%2Fdocs%2Fe.txt:/content", call.uri().getRawPath());
            assertEquals("@microsoft.graph.conflictBehavior=" + behavior, call.uri().getRawQuery());
            assertEquals(MediaType.APPLICATION_OCTET_STREAM, call.headers().getContentType());
            assertEquals("Bearer access-token", call.headers().getFirst(HttpHeaders.AUTHORIZATION));
            assertEquals("", call.body());
        }

        @Test
        @DisplayName("空文件上传被拒绝时抛出上传失败")
        void uploadFile_empty_rejected_throwsUploadFailure() {
            responder = call -> Reply.json(HttpStatus.FORBIDDEN, "{}");

            UploadFileFailSystemException e = assertThrows(UploadFileFailSystemException.class,
                    () -> service.uploadFile("/docs/e.txt", new ByteArrayInputStream(new byte[0]), 0L));

            assertEquals("/docs/e.txt", e.getUploadPath());
        }

        @Test
        @DisplayName("空文件上传被拒绝时保留服务端响应码")
        void uploadFile_empty_rejected_keepsServerStatus() {
            responder = call -> Reply.json(HttpStatus.FORBIDDEN, "{}");

            UploadFileFailSystemException e = assertThrows(UploadFileFailSystemException.class,
                    () -> service.uploadFile("/docs/e.txt", new ByteArrayInputStream(new byte[0]), 0L));

            assertEquals(403, e.getResponseCode());
        }

        @Test
        @DisplayName("非空文件先创建会话再带 Content-Range 一次性 PUT 内容")
        void uploadFile_nonEmpty_createsSessionThenPutsRange() throws Exception {
            responder = call -> call.uri().getHost().equals("up.example.com")
                    ? Reply.json(HttpStatus.CREATED, "{}")
                    : Reply.json(HttpStatus.OK, "{\"uploadUrl\":\"https://up.example.com/session/1?ticket=a%2Fb\"}");
            byte[] content = "hello".getBytes(StandardCharsets.UTF_8);

            service.uploadFile("/docs/a.txt", new ByteArrayInputStream(content), 5L);

            assertEquals(2, calls.size());
            assertEquals("/v1.0/me/drive/root:%2Fu%2Fdocs%2Fa.txt:/createUploadSession", calls.get(0).uri().getRawPath());
            Call put = calls.get(1);
            assertEquals(HttpMethod.PUT, put.method());
            assertEquals("/session/1", put.uri().getRawPath());
            assertEquals("ticket=a%2Fb", put.uri().getRawQuery());
            assertEquals("bytes 0-4/5", put.headers().getFirst(HttpHeaders.CONTENT_RANGE));
            assertEquals(5L, put.headers().getContentLength());
            assertEquals("hello", put.body());
            assertNull(put.headers().getFirst(HttpHeaders.AUTHORIZATION));
        }

        @Test
        @DisplayName("会话上传被拒绝时保留服务端响应码")
        void uploadFile_putRejected_keepsServerStatus() {
            responder = call -> call.uri().getHost().equals("up.example.com")
                    ? Reply.json(HttpStatus.FORBIDDEN, "{}")
                    : Reply.json(HttpStatus.OK, "{\"uploadUrl\":\"https://up.example.com/session/1\"}");

            UploadFileFailSystemException e = assertThrows(UploadFileFailSystemException.class,
                    () -> service.uploadFile("/docs/a.txt", new ByteArrayInputStream(new byte[]{1}), 1L));

            assertEquals(403, e.getResponseCode());
        }

        @Test
        @DisplayName("会话上传被拒绝时抛出上传失败")
        void uploadFile_putRejected_throwsUploadFailure() {
            responder = call -> call.uri().getHost().equals("up.example.com")
                    ? Reply.json(HttpStatus.FORBIDDEN, "{}")
                    : Reply.json(HttpStatus.OK, "{\"uploadUrl\":\"https://up.example.com/session/1\"}");

            UploadFileFailSystemException e = assertThrows(UploadFileFailSystemException.class,
                    () -> service.uploadFile("/docs/a.txt", new ByteArrayInputStream(new byte[]{1}), 1L));

            assertEquals("/docs/a.txt", e.getUploadPath());
            assertEquals(1L, e.getInputStreamAvailable());
        }

        @Test
        @DisplayName("传输层超时映射为上传超时业务异常")
        void uploadFile_timeout_mapsToTimeoutBizException() {
            responder = call -> {
                throw new IllegalStateException("unused");
            };
            RestClient timeoutClient = RestClient.builder().requestInterceptor((request, body, execution) -> {
                if (request.getURI().getHost().equals("up.example.com")) {
                    throw new IOException("Timeout on blocking read for 30000 MILLISECONDS");
                }
                return new MockClientHttpResponse("{\"uploadUrl\":\"https://up.example.com/s\"}".getBytes(StandardCharsets.UTF_8), HttpStatus.OK);
            }).build();
            RestClientHandle handle = new RestClientHandle(timeoutClient, null, profile -> timeoutClient) {

                @Override
                public RestClient getStreamingRestClient() {
                    return timeoutClient;
                }

            };
            ReflectionTestUtils.setField(service, "restClientHandle", new Lazy<>(() -> handle));

            BizException e = assertThrows(BizException.class,
                    () -> service.uploadFile("/docs/a.txt", new ByteArrayInputStream(new byte[]{1}), 1L));

            assertEquals(ErrorCode.BIZ_UPLOAD_FILE_TIMEOUT_ERROR.getCode(), e.getCode());
        }

        @Test
        @DisplayName("其他传输异常保留原始原因")
        void uploadFile_transportFailure_keepsCause() {
            RestClient failingClient = RestClient.builder().requestInterceptor((request, body, execution) -> {
                if (request.getURI().getHost().equals("up.example.com")) {
                    throw new IOException("connection reset");
                }
                return new MockClientHttpResponse("{\"uploadUrl\":\"https://up.example.com/s\"}".getBytes(StandardCharsets.UTF_8), HttpStatus.OK);
            }).build();
            RestClientHandle handle = new RestClientHandle(failingClient, null, profile -> failingClient) {

                @Override
                public RestClient getStreamingRestClient() {
                    return failingClient;
                }

            };
            ReflectionTestUtils.setField(service, "restClientHandle", new Lazy<>(() -> handle));

            UploadFileFailSystemException e = assertThrows(UploadFileFailSystemException.class,
                    () -> service.uploadFile("/docs/a.txt", new ByteArrayInputStream(new byte[]{1}), 1L));

            assertTrue(e.getCause().getMessage().contains("connection reset"));
        }

    }

    @Nested
    @DisplayName("下载")
    class Download {

        @Mock
        private ProxyDownloadLimitResolver limitResolver;

        @ParameterizedTest
        @CsvSource({"false, ''", "true, 'https://cdn.example.com'", "false, 'https://cdn.example.com'"})
        @DisplayName("未启用服务端代理或配置加速域名时下载地址不是永久代理地址")
        void downloadUrl_flags(boolean enableProxy, String proxyDomain) {
            ReflectionTestUtils.setField(param, "enableProxyDownload", enableProxy);
            ReflectionTestUtils.setField(param, "proxyDomain", proxyDomain);

            assertFalse(service.isDownloadUrlPermanent());
            assertEquals(enableProxy && proxyDomain.isEmpty(), service.isProxyDownloadEnabled());
        }

        @Test
        @DisplayName("代理下载且无签名要求时下载地址永久有效")
        void isDownloadUrlPermanent_proxyWithoutSignature_true() {
            ReflectionTestUtils.setField(param, "enableProxyDownload", true);
            ReflectionTestUtils.setField(service, "proxyDownloadLimitResolver", limitResolver);
            when(limitResolver.hasCustomLimitConfig(STORAGE_ID)).thenReturn(false);

            assertTrue(service.isDownloadUrlPermanent());
        }

        @Test
        @DisplayName("代理下载存在用户级限速配置时需要签名")
        void isDownloadUrlPermanent_customLimit_false() {
            ReflectionTestUtils.setField(param, "enableProxyDownload", true);
            ReflectionTestUtils.setField(service, "proxyDownloadLimitResolver", limitResolver);
            when(limitResolver.hasCustomLimitConfig(STORAGE_ID)).thenReturn(true);

            assertFalse(service.isDownloadUrlPermanent());
        }

        @Test
        @DisplayName("直链下载返回 Graph 临时下载地址")
        void getDownloadUrl_direct_returnsGraphUrl() {
            responder = call -> Reply.json(HttpStatus.OK, fileJson("a.txt", 1, "https://dl.example.com/x?t=1"));

            assertEquals("https://dl.example.com/x?t=1", service.getDownloadUrl("/docs/a.txt"));
        }

        @Test
        @DisplayName("文件不存在时获取下载地址抛出文件不存在")
        void getDownloadUrl_missing_throwsNotFound() {
            responder = call -> Reply.json(HttpStatus.NOT_FOUND, "{}");

            assertThrows(NotFoundAccessException.class, () -> service.getDownloadUrl("/docs/a.txt"));
        }

        @Test
        @DisplayName("内部文件流经流式客户端读取下载地址内容")
        void consumeDownloadStream_readsDownloadUrl() {
            responder = call -> call.uri().getHost().equals("dl.example.com")
                    ? Reply.raw(HttpStatus.OK, "file-bytes")
                    : Reply.json(HttpStatus.OK, fileJson("a.txt", 10, "https://dl.example.com/x?t=a%2Fb"));
            AtomicReference<String> consumed = new AtomicReference<>();

            service.consumeDownloadStream("/docs/a.txt", in -> consumed.set(new String(in.readAllBytes(), StandardCharsets.UTF_8)));

            assertEquals("file-bytes", consumed.get());
            assertEquals("t=a%2Fb", lastCall().uri().getRawQuery());
            assertNull(lastCall().headers().getFirst(HttpHeaders.AUTHORIZATION));
        }

        @Test
        @DisplayName("区间读取保留临时下载地址的编码")
        void openRangeReader_preservesDownloadUrlEncoding() throws Exception {
            responder = call -> call.uri().getHost().equals("dl.example.com")
                    ? Reply.raw(HttpStatus.PARTIAL_CONTENT, "34")
                    : Reply.json(HttpStatus.OK, fileJson("a.txt", 10, "https://dl.example.com/x?t=a%2Fb"));
            byte[] buffer = new byte[2];

            try (var reader = service.openRangeReader("/docs/a.txt")) {
                assertEquals(2, reader.read(3, buffer, 0, 2));
            }

            assertEquals("34", new String(buffer, StandardCharsets.UTF_8));
            assertEquals("bytes=3-4", lastCall().headers().getFirst(HttpHeaders.RANGE));
            assertEquals("t=a%2Fb", lastCall().uri().getRawQuery());
        }

        @ParameterizedTest
        @ValueSource(ints = {206, 403, 500})
        @DisplayName("下载地址返回非完整成功响应时报错")
        void consumeDownloadStream_badStatus_throws(int status) {
            responder = call -> call.uri().getHost().equals("dl.example.com")
                    ? Reply.raw(HttpStatus.valueOf(status), "denied")
                    : Reply.json(HttpStatus.OK, fileJson("a.txt", 10, "https://dl.example.com/x?t=1"));

            SystemException e = assertThrows(SystemException.class,
                    () -> service.consumeDownloadStream("/docs/a.txt", in -> in.readAllBytes()));

            assertTrue(e.getMessage().contains(String.valueOf(status)));
        }

        @Test
        @DisplayName("文件不存在时消费下载流抛出文件不存在")
        void consumeDownloadStream_missing_throwsNotFound() {
            responder = call -> Reply.json(HttpStatus.NOT_FOUND, "{}");

            assertThrows(NotFoundAccessException.class, () -> service.consumeDownloadStream("/a", in -> { }));
        }

        @Test
        @DisplayName("文件不存在时代理下载抛出文件不存在")
        void downloadToStream_missing_throwsNotFound() {
            responder = call -> Reply.json(HttpStatus.NOT_FOUND, "{}");

            assertThrows(NotFoundAccessException.class, () -> service.downloadToStream("/a"));
        }

        @Test
        @DisplayName("未启用 Range 时完整输出上游内容")
        void downloadToStream_noRange_writesWholeBody() throws Exception {
            installDownloadPresentation();
            MockHttpServletResponse response = bindRequest(null);
            responder = call -> call.uri().getHost().equals("dl.example.com")
                    ? Reply.raw(HttpStatus.OK, "0123456789")
                    : Reply.json(HttpStatus.OK, fileJson("a.txt", 10, "https://dl.example.com/x?t=a%2Fb"));

            assertNull(service.downloadToStream("/docs/a.txt"));

            assertEquals("0123456789", response.getContentAsString());
            assertEquals(200, response.getStatus());
            assertEquals("t=a%2Fb", lastCall().uri().getRawQuery());
            assertNull(response.getHeader(HttpHeaders.CONTENT_RANGE));
        }

        @Test
        @DisplayName("启用 Range 时按请求区间截取上游内容")
        void downloadToStream_range_sendsRequestedSlice() throws Exception {
            installDownloadPresentation();
            ReflectionTestUtils.setField(param, "enableRange", true);
            MockHttpServletResponse response = bindRequest("bytes=2-5");
            responder = call -> call.uri().getHost().equals("dl.example.com")
                    ? Reply.raw(HttpStatus.OK, "0123456789")
                    : Reply.json(HttpStatus.OK, fileJson("a.txt", 10, "https://dl.example.com/x?t=1"));

            service.downloadToStream("/docs/a.txt");

            assertEquals("2345", response.getContentAsString());
            assertEquals(206, response.getStatus());
            assertEquals("bytes 2-5/10", response.getHeader(HttpHeaders.CONTENT_RANGE));
        }

        private MockHttpServletResponse bindRequest(String range) {
            MockHttpServletRequest request = new MockHttpServletRequest();
            if (range != null) {
                request.addHeader(HttpHeaders.RANGE, range);
            }
            MockHttpServletResponse response = new MockHttpServletResponse();
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, response));
            return response;
        }

    }

    @Nested
    @DisplayName("令牌与初始化")
    class Tokens {

        @Mock
        private StorageSourceConfigService configService;

        @BeforeEach
        void removeToken() {
            RefreshTokenCacheBO.removeRefreshTokenInfo(STORAGE_ID);
        }

        @Test
        @DisplayName("连接探测模式写入表单令牌且不发请求")
        void init_probe_cachesFormTokens() {
            ReflectionTestUtils.setField(param, "accessToken", "probe-access");
            ReflectionTestUtils.setField(param, "refreshToken", "probe-refresh");

            try (StorageContextFlag.Scope ignored = StorageContextFlag.CONNECTION_PROBE.enter()) {
                service.init();
            }

            RefreshTokenInfoDTO cached = RefreshTokenCacheBO.getRefreshTokenInfo(STORAGE_ID).getData();
            assertEquals("probe-access", cached.getAccessToken());
            assertEquals("probe-refresh", cached.getRefreshToken());
            assertTrue(calls.isEmpty());
        }

        @Test
        @DisplayName("已保存到期时间时直接缓存令牌")
        void init_savedExpiry_cachesWithoutRefresh() {
            int expiredAt = (int) (System.currentTimeMillis() / 1000L + 7200);
            ReflectionTestUtils.setField(param, "accessToken", "saved-access");
            ReflectionTestUtils.setField(param, "refreshToken", "saved-refresh");
            ReflectionTestUtils.setField(param, "refreshTokenExpiredAt", expiredAt);

            service.init();

            RefreshTokenInfoDTO cached = RefreshTokenCacheBO.getRefreshTokenInfo(STORAGE_ID).getData();
            assertEquals("saved-access", cached.getAccessToken());
            assertEquals(expiredAt, cached.getExpiredAt());
            assertTrue(calls.isEmpty());
        }

        @Test
        @DisplayName("未保存到期时间时从访问令牌 exp 解析")
        void init_noExpiry_parsesJwtExp() {
            int exp = (int) (System.currentTimeMillis() / 1000L + 7200);
            String jwt = JWTUtil.createToken(Map.of("exp", exp), "k".getBytes(StandardCharsets.UTF_8));
            ReflectionTestUtils.setField(param, "accessToken", jwt);
            ReflectionTestUtils.setField(param, "refreshToken", "r");

            service.init();

            RefreshTokenInfoDTO cached = RefreshTokenCacheBO.getRefreshTokenInfo(STORAGE_ID).getData();
            assertEquals(exp, cached.getExpiredAt());
            assertEquals(jwt, cached.getAccessToken());
            assertTrue(calls.isEmpty());
        }

        @Test
        @DisplayName("无法解析到期时间时立即刷新令牌并写回配置")
        void init_unparsableToken_refreshesAndPersists() {
            ReflectionTestUtils.setField(service, "storageSourceConfigService", configService);
            ReflectionTestUtils.setField(param, "accessToken", "opaque");
            ReflectionTestUtils.setField(param, "clientId", "cid");
            ReflectionTestUtils.setField(param, "clientSecret", "sec ret");
            ReflectionTestUtils.setField(param, "redirectUri", "http://localhost/cb");
            StorageSourceConfig refresh = config(StorageConfigConstant.REFRESH_TOKEN_KEY, "old-refresh");
            StorageSourceConfig access = config(StorageConfigConstant.ACCESS_TOKEN_KEY, "old-access");
            StorageSourceConfig expiry = config(StorageConfigConstant.REFRESH_TOKEN_EXPIRED_AT_KEY, "1");
            when(configService.findByStorageIdAndName(STORAGE_ID, StorageConfigConstant.REFRESH_TOKEN_KEY)).thenReturn(refresh);
            when(configService.findByStorageIdAndName(STORAGE_ID, StorageConfigConstant.ACCESS_TOKEN_KEY)).thenReturn(access);
            when(configService.findByStorageIdAndName(STORAGE_ID, StorageConfigConstant.REFRESH_TOKEN_EXPIRED_AT_KEY)).thenReturn(expiry);
            responder = call -> Reply.json(HttpStatus.OK,
                    "{\"access_token\":\"new-access\",\"refresh_token\":\"new-refresh\",\"expires_in\":3600}");

            service.init();

            Call call = lastCall();
            assertEquals(HttpMethod.POST, call.method());
            assertEquals("login.microsoftonline.com", call.uri().getHost());
            assertEquals("/common/oauth2/v2.0/token", call.uri().getRawPath());
            assertEquals(MediaType.APPLICATION_FORM_URLENCODED, call.headers().getContentType());
            assertTrue(call.body().contains("client_id=cid"));
            assertTrue(call.body().contains("refresh_token=old-refresh"));
            assertTrue(call.body().contains("grant_type=refresh_token"));
            assertTrue(call.body().contains("client_secret=sec"));
            assertEquals("new-access", access.getValue());
            assertEquals("new-refresh", refresh.getValue());
            RefreshTokenInfoDTO cached = RefreshTokenCacheBO.getRefreshTokenInfo(STORAGE_ID).getData();
            assertEquals("new-access", cached.getAccessToken());
            assertEquals(String.valueOf(cached.getExpiredAt()), expiry.getValue());
            ArgumentCaptor<List<StorageSourceConfig>> captor = ArgumentCaptor.forClass(List.class);
            verify(configService).updateBatch(eq(STORAGE_ID), captor.capture());
            assertEquals(3, captor.getValue().size());
        }

        @Test
        @DisplayName("令牌端点失败时记录失败状态并保留原因")
        void refreshAccessToken_endpointFails_recordsFailure() {
            ReflectionTestUtils.setField(service, "storageSourceConfigService", configService);
            ReflectionTestUtils.setField(param, "clientId", "cid");
            ReflectionTestUtils.setField(param, "clientSecret", "s");
            ReflectionTestUtils.setField(param, "redirectUri", "u");
            when(configService.findByStorageIdAndName(STORAGE_ID, StorageConfigConstant.REFRESH_TOKEN_KEY))
                    .thenReturn(config(StorageConfigConstant.REFRESH_TOKEN_KEY, "old-refresh"));
            responder = call -> Reply.json(HttpStatus.BAD_REQUEST,
                    "{\"error\":\"invalid_grant\",\"error_description\":\"AADSTS70000: refresh token expired\"}");

            SystemException e = assertThrows(SystemException.class, () -> service.refreshAccessToken());

            assertEquals("刷新令牌失败: invalid_grant (AADSTS70000: refresh token expired)", e.getCause().getMessage());
            RefreshTokenCacheBO.RefreshTokenInfo info = RefreshTokenCacheBO.getRefreshTokenInfo(STORAGE_ID);
            assertFalse(info.isSuccess());
            assertTrue(info.getMsg().startsWith("AccessToken 刷新失败: 刷新令牌失败: invalid_grant"), info.getMsg());
        }

        @Test
        @DisplayName("请求前令牌已过期时先刷新再使用新令牌")
        void request_expiredToken_refreshesFirst() {
            ReflectionTestUtils.setField(service, "storageSourceConfigService", configService);
            ReflectionTestUtils.setField(param, "clientId", "cid");
            ReflectionTestUtils.setField(param, "clientSecret", "s");
            ReflectionTestUtils.setField(param, "redirectUri", "u");
            RefreshTokenCacheBO.putRefreshTokenInfo(STORAGE_ID, RefreshTokenCacheBO.RefreshTokenInfo.success(
                    RefreshTokenInfoDTO.success("stale", "r", (int) (System.currentTimeMillis() / 1000L - 10))));
            when(configService.findByStorageIdAndName(STORAGE_ID, StorageConfigConstant.REFRESH_TOKEN_KEY))
                    .thenReturn(config(StorageConfigConstant.REFRESH_TOKEN_KEY, "r"));
            when(configService.findByStorageIdAndName(STORAGE_ID, StorageConfigConstant.ACCESS_TOKEN_KEY))
                    .thenReturn(config(StorageConfigConstant.ACCESS_TOKEN_KEY, "stale"));
            when(configService.findByStorageIdAndName(STORAGE_ID, StorageConfigConstant.REFRESH_TOKEN_EXPIRED_AT_KEY))
                    .thenReturn(config(StorageConfigConstant.REFRESH_TOKEN_EXPIRED_AT_KEY, "1"));
            responder = call -> call.uri().getHost().equals("login.microsoftonline.com")
                    ? Reply.json(HttpStatus.OK, "{\"access_token\":\"fresh\",\"refresh_token\":\"r2\",\"expires_in\":3600}")
                    : Reply.json(HttpStatus.OK, listPage(null));

            service.fileList("/docs");

            assertEquals("Bearer fresh", lastCall().headers().getFirst(HttpHeaders.AUTHORIZATION));
        }

        private StorageSourceConfig config(String name, String value) {
            StorageSourceConfig config = new StorageSourceConfig();
            config.setName(name);
            config.setValue(value);
            return config;
        }

    }

    @Nested
    @DisplayName("OAuth 应用参数与元数据")
    class Settings {

        @Test
        @DisplayName("存储源未填写或填写空串的应用参数逐项使用全局配置")
        void oauthSettings_fallBackToGlobalDefaults() {
            ZFileProperties properties = new ZFileProperties();
            properties.getOnedrive().setClientId("g-id");
            properties.getOnedrive().setClientSecret("g-secret");
            properties.getOnedrive().setRedirectUri("g-uri");
            ReflectionTestUtils.setField(service, "zFileProperties", properties);
            ReflectionTestUtils.setField(param, "clientId", "p-id");
            ReflectionTestUtils.setField(param, "clientSecret", "");

            assertEquals("p-id", service.getClientId());
            assertEquals("g-secret", service.getClientSecret());
            assertEquals("g-uri", service.getRedirectUri());
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("上传方式随代理上传开关变化且上传前需创建文件夹")
        void metadata_uploadType(boolean proxyUpload) {
            ReflectionTestUtils.setField(param, "enableProxyUpload", proxyUpload);

            StorageSourceMetadata metadata = service.getStorageSourceMetadata();

            assertEquals(proxyUpload ? StorageSourceMetadata.UploadType.PROXY : StorageSourceMetadata.UploadType.MICROSOFT,
                    metadata.getUploadType());
            assertTrue(metadata.isNeedCreateFolderBeforeUpload());
            assertNotNull(service.getType());
        }

    }

    private record Call(HttpMethod method, URI uri, HttpHeaders headers, String body) {
    }

    private record Reply(HttpStatus status, String body, HttpHeaders headers) {

        static Reply json(HttpStatus status, String body) {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.parseMediaType("application/json;charset=UTF-8"));
            return new Reply(status, body, headers);
        }

        static Reply raw(HttpStatus status, String body) {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.parseMediaType("application/octet-stream"));
            return new Reply(status, body, headers);
        }

    }

}