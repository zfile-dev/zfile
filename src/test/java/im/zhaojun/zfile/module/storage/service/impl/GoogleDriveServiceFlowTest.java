package im.zhaojun.zfile.module.storage.service.impl;

import tools.jackson.databind.JsonNode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.throttle.UnlimitedTransferRateLimiter;
import im.zhaojun.zfile.core.util.Lazy;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.share.context.ShareAccessContext;
import im.zhaojun.zfile.module.storage.constant.StorageConfigConstant;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.model.bo.RefreshTokenCacheBO;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.dto.RefreshTokenInfoDTO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.GoogleDriveParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.ActiveContentSecurityService;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.storage.service.ProxyDownloadLimitResolver;
import im.zhaojun.zfile.module.storage.service.StorageSourceConfigService;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.util.ProxyDownloadUrlUtils;
import im.zhaojun.zfile.testutil.SpringUtilTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Google Drive 存储服务流程")
class GoogleDriveServiceFlowTest {

    private static final int STORAGE_ID = 911888;

    private static final String FILES = "https://www.googleapis.com/drive/v3/files";

    private static final String DOC_MIME = "application/vnd.google-apps.document";

    private final List<Call> calls = new CopyOnWriteArrayList<>();

    private Function<Call, Reply> responder = call -> Reply.json(HttpStatus.OK, "{}");

    private GoogleDriveParam param;

    private GoogleDriveServiceImpl service;

    private Object originalBeanFactory;

    private Object previousUrlUtilsConfigService;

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
            return "gd";
        }

    };

    private final ProxyDownloadLimitResolver proxyDownloadLimitResolver = new ProxyDownloadLimitResolver() {

        @Override
        public Integer resolve(Integer storageId, Integer storageLimitSpeed) {
            return 0;
        }

    };

    private boolean beanFactoryInstalled;

    @BeforeEach
    void setUp() {
        service = new GoogleDriveServiceImpl();
        useUserBase("/");
        param = new GoogleDriveParam();
        ReflectionTestUtils.setField(param, "basePath", "/");
        ReflectionTestUtils.setField(service, "param", param);
        ReflectionTestUtils.setField(service, "storageId", STORAGE_ID);
        ReflectionTestUtils.setField(service, "systemConfigService", systemConfigService);
        ReflectionTestUtils.setField(service, "storageSourceService", storageSourceService);
        ReflectionTestUtils.setField(service, "proxyDownloadLimitResolver", proxyDownloadLimitResolver);
        previousUrlUtilsConfigService = ReflectionTestUtils.getField(ProxyDownloadUrlUtils.class, "systemConfigService");
        ReflectionTestUtils.setField(ProxyDownloadUrlUtils.class, "systemConfigService", systemConfigService);

        installClient(call -> responder.apply(call));
    }

    private void installClient(Function<Call, Reply> handler) {
        RestClient client = RestClient.builder().requestInterceptor((request, body, execution) -> {
            Call call = new Call(request.getMethod(), request.getURI(), request.getHeaders(), new String(body, StandardCharsets.UTF_8));
            calls.add(call);
            Reply reply = handler.apply(call);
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
        ReflectionTestUtils.setField(service, "plainRestClientHandle", new Lazy<>(() -> handle));
    }

    @AfterEach
    void tearDown() {
        RefreshTokenCacheBO.removeRefreshTokenInfo(STORAGE_ID);
        RequestContextHolder.resetRequestAttributes();
        ShareAccessContext.clear();
        ReflectionTestUtils.setField(ProxyDownloadUrlUtils.class, "systemConfigService", previousUrlUtilsConfigService);
        if (beanFactoryInstalled) {
            SpringUtilTestSupport.restore(originalBeanFactory);
        }
    }

    private void useUserBase(String userBase) {
        ShareAccessContext.setShareAccess("fixture", userBase, 1);
    }

    private static Map<String, String> query(Call call) {
        Map<String, String> result = new LinkedHashMap<>();
        UriComponentsBuilder.fromUri(call.uri()).build().getQueryParams()
                .forEach((key, values) -> result.put(key, UriUtils.decode(values.get(0), StandardCharsets.UTF_8)));
        return result;
    }

    private Call lastCall() {
        return calls.get(calls.size() - 1);
    }

    private static String files(String... itemJson) {
        return "{\"files\":[" + String.join(",", itemJson) + "]}";
    }

    private static String fileJson(String id, String name, String mime, Long size) {
        return "{\"id\":\"" + id + "\",\"name\":\"" + name + "\",\"mimeType\":\"" + mime + "\""
                + (size == null ? "" : ",\"size\":\"" + size + "\"") + ",\"modifiedTime\":\"2024-01-02T03:04:05.000Z\"}";
    }

    private static String idOnly(String id) {
        return "{\"id\":\"" + id + "\"}";
    }

    /** 按 q 参数中的 name 条件返回对应目录 id：docs -> d1, sub -> d2, 其余为空。 */
    private Function<Call, Reply> folderTree() {
        return call -> {
            String q = query(call).getOrDefault("q", "");
            if (q.contains("name = 'docs'")) {
                return Reply.json(HttpStatus.OK, files(idOnly("d1")));
            }
            if (q.contains("'d1' in parents and name = 'sub'")) {
                return Reply.json(HttpStatus.OK, files(idOnly("d2")));
            }
            if (q.contains("name = 'a.txt'")) {
                return Reply.json(HttpStatus.OK, files(idOnly("f1")));
            }
            if (q.contains("name = 'b.txt'")) {
                return Reply.json(HttpStatus.OK, files(idOnly("f2")));
            }
            return Reply.json(HttpStatus.OK, files());
        };
    }

    private void bindRequest(String range, MockHttpServletResponse response) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (range != null) {
            request.addHeader(HttpHeaders.RANGE, range);
        }
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, response));
    }

    private void installDownloadPresentation() {
        originalBeanFactory = SpringUtilTestSupport.install(new ActiveContentSecurityService(),
                new UnlimitedTransferRateLimiter());
        beanFactoryInstalled = true;
    }

    @Nested
    @DisplayName("路径解析与列表")
    class Listing {

        @Test
        @DisplayName("快捷方式指向在线文档时，详情和链接保留别名，显示名使用导出后缀")
        void statDocumentShortcutKeepsLogicalName() {
            responder = call -> {
                if (call.uri().getPath().endsWith("/target-id")) {
                    return Reply.json(HttpStatus.OK, fileJson("target-id", "original",
                            "application/vnd.google-apps.document", null));
                }
                return Reply.json(HttpStatus.OK, files("{\"id\":\"shortcut\",\"shortcutDetails\":{\"targetId\":\"target-id\"}}"));
            };

            FileItemResult item = service.getFileItem("/alias");

            assertEquals("alias", item.getName());
            assertEquals("alias.docx", item.getDisplayName());
            assertTrue(item.getUrl().contains("/gd/alias?"));
        }

        @Test
        @DisplayName("逐级按名称和父目录查询 id 后列出目录内容")
        void fileList_resolvesPathSegmentsThenLists() throws Exception {
            responder = call -> {
                Map<String, String> q = query(call);
                if (q.get("q").contains("name = 'docs'")) {
                    return Reply.json(HttpStatus.OK, files(idOnly("d1")));
                }
                if (q.get("q").contains("'d1' in parents and name = 'sub'")) {
                    return Reply.json(HttpStatus.OK, files(idOnly("d2")));
                }
                return Reply.json(HttpStatus.OK, files(fileJson("f1", "a.txt", "text/plain", 3L)));
            };

            List<FileItemResult> items = service.fileList("/docs/sub");

            assertEquals(3, calls.size());
            Map<String, String> first = query(calls.get(0));
            assertEquals("name = 'docs' and trashed = false", first.get("q"));
            assertEquals("files(id,shortcutDetails)", first.get("fields"));
            assertEquals("user", first.get("corpora"));
            assertEquals("true", first.get("includeItemsFromAllDrives"));
            assertEquals("true", first.get("supportsAllDrives"));
            assertEquals("'d1' in parents and name = 'sub' and trashed = false", query(calls.get(1)).get("q"));
            Map<String, String> list = query(calls.get(2));
            assertEquals("'d2' in parents and trashed = false", list.get("q"));
            assertEquals("1000", list.get("pageSize"));
            assertEquals("files(id,name,mimeType,shortcutDetails,size,modifiedTime),nextPageToken", list.get("fields"));
            assertEquals(1, items.size());
            assertEquals("/docs/sub", items.get(0).getPath());
            assertTrue(items.get(0).getUrl().startsWith("https://zfile.test/pd/gd/docs/sub/a.txt?signature="));
        }

        @Test
        @DisplayName("用户根目录与存储根拼接后参与路径解析")
        void fileList_joinsBaseAndUserRoot() throws Exception {
            ReflectionTestUtils.setField(param, "basePath", "/docs");
            useUserBase("/sub");
            responder = folderTree();

            service.fileList("/");

            assertEquals("name = 'docs' and trashed = false", query(calls.get(0)).get("q"));
            assertEquals("'d1' in parents and name = 'sub' and trashed = false", query(calls.get(1)).get("q"));
            assertEquals("'d2' in parents and trashed = false", query(calls.get(2)).get("q"));
        }

        @Test
        @DisplayName("根目录个人盘直接使用 root 作为父目录")
        void fileList_root_usesRootId() throws Exception {
            responder = call -> Reply.json(HttpStatus.OK, files());

            service.fileList("/");

            assertEquals(1, calls.size());
            assertEquals("'root' in parents and trashed = false", query(calls.get(0)).get("q"));
        }

        @Test
        @DisplayName("团队盘根目录使用 driveId 且查询范围为 drive")
        void fileList_teamDrive_usesDriveScope() throws Exception {
            ReflectionTestUtils.setField(param, "driveId", "0ADRIVE");
            responder = call -> Reply.json(HttpStatus.OK, files());

            service.fileList("/");

            Map<String, String> q = query(lastCall());
            assertEquals("'0ADRIVE' in parents and trashed = false", q.get("q"));
            assertEquals("drive", q.get("corpora"));
            assertEquals("0ADRIVE", q.get("driveId"));
        }

        @Test
        @DisplayName("名称中的单引号被转义")
        void fileList_apostropheInName_escaped() {
            responder = call -> Reply.json(HttpStatus.OK, files());

            assertThrows(BizException.class, () -> service.fileList("/it's"));

            assertEquals("name = 'it\\'s' and trashed = false", query(lastCall()).get("q"));
        }

        @Test
        @DisplayName("路径中某级不存在时报文件不存在并停止查询")
        void fileList_missingSegment_throwsNotExist() {
            responder = folderTree();

            BizException e = assertThrows(BizException.class, () -> service.fileList("/docs/missing/deeper"));

            assertEquals(ErrorCode.BIZ_FILE_NOT_EXIST.getCode(), e.getCode());
            assertEquals(2, calls.size());
        }

        @Test
        @DisplayName("中间路径是快捷方式时使用其目标 id")
        void fileList_shortcutSegment_usesTargetId() throws Exception {
            responder = call -> {
                String q = query(call).get("q");
                if (q.contains("name = 'link'")) {
                    return Reply.json(HttpStatus.OK, files("{\"id\":\"shortcut-id\",\"shortcutDetails\":{\"targetId\":\"target-id\"}}"));
                }
                return Reply.json(HttpStatus.OK, files());
            };

            service.fileList("/link");

            assertEquals("'target-id' in parents and trashed = false", query(lastCall()).get("q"));
        }

        @Test
        @DisplayName("按 nextPageToken 翻页直到没有下一页")
        void fileList_paginates() throws Exception {
            responder = call -> {
                Map<String, String> q = query(call);
                if ("T1".equals(q.get("pageToken"))) {
                    return Reply.json(HttpStatus.OK, "{\"files\":[" + fileJson("2", "b.txt", "text/plain", 2L) + "],\"nextPageToken\":\"T2\"}");
                }
                if ("T2".equals(q.get("pageToken"))) {
                    return Reply.json(HttpStatus.OK, files(fileJson("3", "c.txt", "text/plain", 3L)));
                }
                return Reply.json(HttpStatus.OK, "{\"files\":[" + fileJson("1", "a.txt", "text/plain", 1L) + "],\"nextPageToken\":\"T1\"}");
            };

            List<FileItemResult> items = service.fileList("/");

            assertEquals(List.of("a.txt", "b.txt", "c.txt"), items.stream().map(FileItemResult::getName).toList());
            assertEquals(3, calls.size());
            assertNull(query(calls.get(0)).get("pageToken"));
        }

        @Test
        @DisplayName("查询失败时抛出带状态码和响应摘要的系统异常")
        void fileList_apiError_translated() {
            responder = call -> Reply.json(HttpStatus.FORBIDDEN, "{\"error\":\"quota\"}");

            SystemException e = assertThrows(SystemException.class, () -> service.fileList("/"));

            assertEquals("statusCode: 403, responseBody: JSON object: error=string(length=5)", e.getMessage());
        }

        @Test
        @DisplayName("传输失败时抛出带原因的系统异常")
        void fileList_transportError_translated() {
            RestClient failing = RestClient.builder().requestInterceptor((request, body, execution) -> {
                throw new IOException("connection reset");
            }).build();
            RestClientHandle handle = new RestClientHandle(failing, null, profile -> failing);
            ReflectionTestUtils.setField(service, "restClientHandle", new Lazy<>(() -> handle));

            SystemException e = assertThrows(SystemException.class, () -> service.fileList("/"));

            assertTrue(e.getMessage().startsWith("请求失败: "));
            assertTrue(e.getMessage().contains("connection reset"));
        }

    }

    @Nested
    @DisplayName("条目映射")
    class Mapping {

        @Test
        @DisplayName("文件夹、普通文件和原生文档按类型映射")
        void fileList_mapsTypes() throws Exception {
            responder = call -> Reply.json(HttpStatus.OK, files(
                    fileJson("1", "dir", "application/vnd.google-apps.folder", null),
                    fileJson("2", "a.bin", "application/octet-stream", 12L),
                    fileJson("3", "notes", DOC_MIME, null),
                    fileJson("4", "sheet.XLSX", "application/vnd.google-apps.spreadsheet", null),
                    "{\"id\":\"5\",\"name\":\"nosize\",\"mimeType\":\"text/plain\"}"));

            List<FileItemResult> items = service.fileList("/");

            assertEquals(FileTypeEnum.FOLDER, items.get(0).getType());
            assertNull(items.get(0).getUrl());
            assertEquals(FileTypeEnum.FILE, items.get(1).getType());
            assertEquals(12L, items.get(1).getSize());
            assertEquals(1704164645000L, items.get(1).getTime().getTime());
            assertNull(items.get(1).getDisplayName());
            assertEquals(-1L, items.get(2).getSize());
            assertEquals("notes.docx", items.get(2).getDisplayName());
            assertEquals("sheet.XLSX", items.get(3).getDisplayName());
            assertEquals(-1L, items.get(4).getSize());
            assertNull(items.get(4).getTime());
        }

        @Test
        @DisplayName("文件夹快捷方式按文件夹展示且不查询目标大小")
        void fileList_folderShortcut_isFolder() throws Exception {
            responder = call -> Reply.json(HttpStatus.OK, files("{\"id\":\"s\",\"name\":\"link\","
                    + "\"mimeType\":\"application/vnd.google-apps.shortcut\","
                    + "\"shortcutDetails\":{\"targetId\":\"t\",\"targetMimeType\":\"application/vnd.google-apps.folder\"}}"));

            List<FileItemResult> items = service.fileList("/");

            assertEquals(FileTypeEnum.FOLDER, items.get(0).getType());
            assertEquals(1, calls.size());
        }

        @Test
        @DisplayName("文件快捷方式从目标元数据读取大小")
        void fileList_fileShortcut_readsTargetSize() throws Exception {
            responder = call -> call.uri().getPath().endsWith("/files/target-id")
                    ? Reply.json(HttpStatus.OK, "{\"id\":\"target-id\",\"size\":\"4096\"}")
                    : Reply.json(HttpStatus.OK, files("{\"id\":\"s\",\"name\":\"v.mp4\","
                    + "\"mimeType\":\"application/vnd.google-apps.shortcut\","
                    + "\"shortcutDetails\":{\"targetId\":\"target-id\",\"targetMimeType\":\"video/mp4\"}}"));

            List<FileItemResult> items = service.fileList("/");

            assertEquals(4096L, items.get(0).getSize());
            Call metadata = lastCall();
            assertEquals(FILES + "/target-id?fields=id,name,mimeType,size&supportsAllDrives=true", metadata.uri().toString());
        }

        @ParameterizedTest
        @ValueSource(ints = {404, 500})
        @DisplayName("快捷方式目标元数据请求失败时大小保持未知且列表继续")
        void fileList_shortcutTargetFails_sizeUnknown(int status) throws Exception {
            responder = call -> call.uri().getPath().endsWith("/files/target-id")
                    ? Reply.json(HttpStatus.valueOf(status), "{}")
                    : Reply.json(HttpStatus.OK, files("{\"id\":\"s\",\"name\":\"v.mp4\","
                    + "\"mimeType\":\"application/vnd.google-apps.shortcut\","
                    + "\"shortcutDetails\":{\"targetId\":\"target-id\",\"targetMimeType\":\"video/mp4\"}}"));

            List<FileItemResult> items = service.fileList("/");

            assertEquals(-1L, items.get(0).getSize());
            assertEquals(FileTypeEnum.FILE, items.get(0).getType());
        }

        @Test
        @DisplayName("快捷方式缺少目标详情时按未知大小的文件展示且不查询目标")
        void fileList_shortcutWithoutDetails_unknownSizeFile() throws Exception {
            responder = call -> Reply.json(HttpStatus.OK, files("{\"id\":\"s\",\"name\":\"broken\","
                    + "\"mimeType\":\"application/vnd.google-apps.shortcut\"}"));

            List<FileItemResult> items = service.fileList("/");

            assertEquals(FileTypeEnum.FILE, items.get(0).getType());
            assertEquals(-1L, items.get(0).getSize());
            assertEquals(1, calls.size());
        }

    }

    @Nested
    @DisplayName("与我共享")
    class SharedWithMe {

        @BeforeEach
        void enableSharedWithMe() {
            ReflectionTestUtils.setField(param, "enableSharedWithMe", true);
            responder = call -> {
                String q = query(call).getOrDefault("q", "");
                if (q.startsWith("sharedWithMe = true and name = '共享文件夹'")) {
                    return Reply.json(HttpStatus.OK, files(idOnly("shared-folder-id")));
                }
                if (q.equals("sharedWithMe = true and trashed = false")) {
                    return Reply.json(HttpStatus.OK, files(folderJson("共享文件夹")));
                }
                if (q.equals("'shared-folder-id' in parents and trashed = false")) {
                    return Reply.json(HttpStatus.OK, files(folderJson("子目录")));
                }
                return Reply.json(HttpStatus.OK, files(folderJson("我的文件夹")));
            };
        }

        private static String folderJson(String name) {
            return fileJson("folder-" + name, name, "application/vnd.google-apps.folder", null);
        }

        private static List<String> names(List<FileItemResult> items) {
            return items.stream().map(FileItemResult::getName).toList();
        }

        @Test
        @DisplayName("开启后在个人盘根目录列表前注入虚拟目录")
        void fileList_enabledAtRoot_prependsVirtualFolder() throws Exception {
            assertEquals(List.of("与我共享", "我的文件夹"), names(service.fileList("/")));
        }

        @Test
        @DisplayName("关闭时根目录只列出个人盘内容")
        void fileList_disabled_keepsRootListing() throws Exception {
            ReflectionTestUtils.setField(param, "enableSharedWithMe", false);

            assertEquals(List.of("我的文件夹"), names(service.fileList("/")));
        }

        @Test
        @DisplayName("用户根目录不是存储根时不显示虚拟目录")
        void fileList_userRootNotSlash_hidesVirtualFolder() throws Exception {
            useUserBase("/users/demo");

            assertEquals(List.of("我的文件夹"), names(service.fileList("/")));
        }

        @Test
        @DisplayName("连接探测时不将虚拟目录作为可选基路径")
        void fileList_connectionProbe_hidesVirtualFolder() throws Exception {
            try (StorageContextFlag.Scope ignored = StorageContextFlag.CONNECTION_PROBE.enter()) {
                assertEquals(List.of("我的文件夹"), names(service.fileList("/")));
            }
        }

        @Test
        @DisplayName("进入虚拟目录使用 sharedWithMe 查询")
        void fileList_sharedRoot_queriesSharedWithMe() throws Exception {
            assertEquals(List.of("共享文件夹"), names(service.fileList("/与我共享")));
            assertEquals("sharedWithMe = true and trashed = false", query(lastCall()).get("q"));
        }

        @Test
        @DisplayName("共享文件夹子目录按解析出的父 ID 查询")
        void fileList_sharedChild_queriesByParentId() throws Exception {
            assertEquals(List.of("子目录"), names(service.fileList("/与我共享/共享文件夹")));
            assertEquals("'shared-folder-id' in parents and trashed = false", query(lastCall()).get("q"));
        }

    }

    @Nested
    @DisplayName("单个文件查询")
    class SingleItem {

        @Test
        @DisplayName("按路径解析 id 后读取元数据并以父目录作为路径")
        void getFileItem_readsMetadata() {
            responder = call -> {
                if (call.uri().getPath().endsWith("/files/f1")) {
                    return Reply.json(HttpStatus.OK, fileJson("f1", "a.txt", "text/plain", 3L));
                }
                return folderTree().apply(call);
            };

            FileItemResult item = service.getFileItem("/docs/a.txt");

            assertEquals(FILES + "/f1?fields=id,name,mimeType,shortcutDetails,size,modifiedTime", lastCall().uri().toString());
            assertEquals("a.txt", item.getName());
            assertEquals("/docs", item.getPath());
            assertEquals(3L, item.getSize());
        }

        @Test
        @DisplayName("路径不存在时返回空且不请求元数据")
        void getFileItem_missingPath_returnsNull() {
            responder = call -> Reply.json(HttpStatus.OK, files());

            assertNull(service.getFileItem("/nope.txt"));

            assertEquals(1, calls.size());
        }

        @Test
        @DisplayName("元数据 404 返回空，其他错误转换为带响应摘要的系统异常")
        void getFileItem_metadataErrors() {
            responder = call -> call.uri().getPath().endsWith("/files/f1")
                    ? Reply.json(HttpStatus.NOT_FOUND, "{}") : folderTree().apply(call);
            assertNull(service.getFileItem("/a.txt"));

            responder = call -> call.uri().getPath().endsWith("/files/f1")
                    ? Reply.json(HttpStatus.INTERNAL_SERVER_ERROR, "boom") : folderTree().apply(call);
            SystemException e = assertThrows(SystemException.class, () -> service.getFileItem("/a.txt"));
            assertEquals("statusCode: 500, responseBody: 非 JSON 响应, length=4, preview=boom", e.getMessage());
        }

    }

    @Nested
    @DisplayName("增删改")
    class Mutations {

        @Test
        @DisplayName("新建文件夹以父目录 id 和文件夹 MIME 类型创建")
        void newFolder_postsFolderMetadata() {
            responder = folderTree();

            assertTrue(service.newFolder("/docs", "new"));

            Call post = lastCall();
            assertEquals(HttpMethod.POST, post.method());
            assertEquals(FILES + "?supportsAllDrives=true", post.uri().toString());
            assertEquals(MediaType.APPLICATION_JSON, post.headers().getContentType());
            JsonNode body = JsonUtil.parseNode(post.body());
            assertEquals("new", body.path("name").asText());
            assertEquals("application/vnd.google-apps.folder", body.path("mimeType").asText());
            assertEquals("d1", body.path("parents").path(0).asText());
            assertEquals(1, body.path("parents").size());
        }

        @Test
        @DisplayName("新建文件夹被拒绝时抛出带状态码的系统异常")
        void newFolder_rejected_translated() {
            responder = call -> call.method() == HttpMethod.POST
                    ? Reply.json(HttpStatus.FORBIDDEN, "denied") : folderTree().apply(call);

            SystemException e = assertThrows(SystemException.class, () -> service.newFolder("/docs", "new"));

            assertEquals("statusCode: 403, responseBody: 非 JSON 响应, length=6, preview=denied", e.getMessage());
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("删除文件和文件夹按解析出的 id 发送 DELETE")
        void delete_sendsDeleteById(boolean folder) {
            responder = call -> call.method() == HttpMethod.DELETE ? Reply.json(HttpStatus.NO_CONTENT, "") : folderTree().apply(call);

            assertTrue(folder ? service.deleteFolder("/docs", "a.txt") : service.deleteFile("/docs", "a.txt"));

            Call delete = lastCall();
            assertEquals(HttpMethod.DELETE, delete.method());
            assertEquals(FILES + "/f1?supportsAllDrives=true", delete.uri().toString());
        }

        @Test
        @DisplayName("删除不存在的文件时不发出 DELETE")
        void deleteFile_missing_throwsNotExist() {
            responder = folderTree();

            BizException e = assertThrows(BizException.class, () -> service.deleteFile("/docs", "ghost.txt"));

            assertEquals(ErrorCode.BIZ_FILE_NOT_EXIST.getCode(), e.getCode());
            assertTrue(calls.stream().noneMatch(c -> c.method() == HttpMethod.DELETE));
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("重命名 PATCH 新名称")
        void rename_patchesName(boolean folder) {
            responder = folderTree();

            assertTrue(folder ? service.renameFolder("/docs", "a.txt", "z.txt") : service.renameFile("/docs", "a.txt", "z.txt"));

            Call patch = lastCall();
            assertEquals(HttpMethod.PATCH, patch.method());
            assertEquals(FILES + "/f1?supportsAllDrives=true", patch.uri().toString());
            assertEquals("{\"name\":\"z.txt\"}", patch.body());
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("移动通过 addParents 与 removeParents 切换父目录")
        void move_changesParents(boolean folder) {
            responder = call -> {
                String q = query(call).getOrDefault("q", "");
                if (q.contains("name = 'src'")) {
                    return Reply.json(HttpStatus.OK, files(idOnly("s1")));
                }
                if (q.contains("name = 'dst'")) {
                    return Reply.json(HttpStatus.OK, files(idOnly("t1")));
                }
                if (q.contains("'s1' in parents and name = 'a.txt'")) {
                    return Reply.json(HttpStatus.OK, files(idOnly("f1")));
                }
                return Reply.json(HttpStatus.OK, "{}");
            };

            assertTrue(folder ? service.moveFolder("/src", "a.txt", "/dst", "a.txt") : service.moveFile("/src", "a.txt", "/dst", "a.txt"));

            Call patch = lastCall();
            assertEquals(HttpMethod.PATCH, patch.method());
            assertEquals("/drive/v3/files/f1", patch.uri().getPath());
            Map<String, String> q = query(patch);
            assertEquals("t1", q.get("addParents"));
            assertEquals("s1", q.get("removeParents"));
            assertEquals("true", q.get("supportsAllDrives"));
            assertEquals("", patch.body());
        }

        @Test
        @DisplayName("移动到不同名称时同时重命名")
        void moveFile_differentTargetName_renames() {
            responder = call -> {
                String q = query(call).getOrDefault("q", "");
                if (q.contains("name = 'src'")) {
                    return Reply.json(HttpStatus.OK, files(idOnly("s1")));
                }
                if (q.contains("name = 'dst'")) {
                    return Reply.json(HttpStatus.OK, files(idOnly("t1")));
                }
                if (q.contains("name = 'a.txt'")) {
                    return Reply.json(HttpStatus.OK, files(idOnly("f1")));
                }
                return Reply.json(HttpStatus.OK, "{}");
            };

            service.moveFile("/src", "a.txt", "/dst", "y.txt");

            Call patch = lastCall();
            assertEquals(HttpMethod.PATCH, patch.method());
            assertEquals("/drive/v3/files/f1", patch.uri().getPath());
            assertEquals("t1", query(patch).get("addParents"));
            assertEquals("s1", query(patch).get("removeParents"));
            assertEquals("true", query(patch).get("supportsAllDrives"));
            assertEquals(MediaType.APPLICATION_JSON, patch.headers().getContentType());
            assertEquals("{\"name\":\"y.txt\"}", patch.body());
            assertEquals(1, calls.stream().filter(c -> c.method() == HttpMethod.PATCH).count());
        }

        @ParameterizedTest(name = "targetName=[{0}]")
        @NullAndEmptySource
        @ValueSource(strings = " ")
        @DisplayName("目标名称为空时只切换父目录，不发送重命名")
        void moveFile_blankTargetName_keepsName(String targetName) {
            responder = call -> {
                String q = query(call).getOrDefault("q", "");
                if (q.contains("name = 'src'")) {
                    return Reply.json(HttpStatus.OK, files(idOnly("s1")));
                }
                if (q.contains("name = 'dst'")) {
                    return Reply.json(HttpStatus.OK, files(idOnly("t1")));
                }
                if (q.contains("name = 'a.txt'")) {
                    return Reply.json(HttpStatus.OK, files(idOnly("f1")));
                }
                return Reply.json(HttpStatus.OK, "{}");
            };

            service.moveFile("/src", "a.txt", "/dst", targetName);

            Call patch = lastCall();
            assertEquals(HttpMethod.PATCH, patch.method());
            assertEquals("t1", query(patch).get("addParents"));
            assertEquals("", patch.body());
        }

        @Test
        @DisplayName("复制文件 POST copy 并带目标名称和父目录")
        void copyFile_postsCopy() {
            responder = folderTree();

            assertTrue(service.copyFile("/docs", "a.txt", "/docs", "copy.txt"));

            Call post = lastCall();
            assertEquals(HttpMethod.POST, post.method());
            assertEquals(FILES + "/f1/copy?supportsAllDrives=true", post.uri().toString());
            JsonNode body = JsonUtil.parseNode(post.body());
            assertEquals("copy.txt", body.path("name").asText());
            assertEquals("d1", body.path("parents").path(0).asText());
        }

        @Test
        @DisplayName("复制请求以查询参数声明 supportsAllDrives")
        void copyFile_supportsAllDrivesInQuery() {
            responder = folderTree();

            service.copyFile("/docs", "a.txt", "/docs", "copy.txt");

            assertEquals("true", query(lastCall()).get("supportsAllDrives"));
            assertFalse(lastCall().body().contains("supportsAllDrives"));
        }

        @Test
        @DisplayName("复制文件夹不受支持")
        void copyFolder_unsupported() {
            BizException e = assertThrows(BizException.class, () -> service.copyFolder("/a", "x", "/b", "y"));

            assertEquals(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION.getCode(), e.getCode());
            assertTrue(calls.isEmpty());
        }

        @ParameterizedTest
        @CsvSource({"newFolder", "deleteFile", "deleteFolder", "renameFile", "copyFile", "moveFile", "uploadFile",
                "getUploadUrl"})
        @DisplayName("与我共享虚拟目录下的写操作在发出请求前被拒绝")
        void sharedWithMe_writesRejected(String operation) {
            ReflectionTestUtils.setField(param, "enableSharedWithMe", true);
            String shared = "/与我共享";

            BizException e = assertThrows(BizException.class, () -> {
                switch (operation) {
                    case "newFolder" -> service.newFolder(shared, "x");
                    case "deleteFile" -> service.deleteFile(shared, "x");
                    case "deleteFolder" -> service.deleteFolder(shared, "x");
                    case "renameFile" -> service.renameFile(shared, "x", "y");
                    case "copyFile" -> service.copyFile("/a", "x", shared, "y");
                    case "moveFile" -> service.moveFile("/a", "x", shared, "y");
                    case "uploadFile" -> service.uploadFile(shared + "/x.txt", new ByteArrayInputStream(new byte[0]), 0L);
                    default -> service.getUploadUrl(shared, "x.txt", 1L);
                }
            });

            assertEquals(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION.getCode(), e.getCode());
            assertTrue(calls.isEmpty());
        }

    }

    @Nested
    @DisplayName("上传")
    class Upload {

        @Test
        @DisplayName("以 multipart/related 提交元数据和文件内容")
        void uploadFile_postsMultipart() {
            responder = call -> call.method() == HttpMethod.POST ? Reply.json(HttpStatus.OK, "{}") : folderTree().apply(call);

            service.uploadFile("/docs/new.txt", new ByteArrayInputStream("hello-bytes".getBytes(StandardCharsets.UTF_8)), 11L);

            Call post = lastCall();
            assertEquals(HttpMethod.POST, post.method());
            assertEquals("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&supportsAllDrives=true", post.uri().toString());
            assertEquals("related", post.headers().getContentType().getSubtype());
            assertTrue(post.body().contains("\"name\":\"new.txt\""));
            assertTrue(post.body().contains("\"parents\":[\"d1\"]"));
            assertTrue(post.body().contains("hello-bytes"));
        }

        @Test
        @DisplayName("上传目录不存在时报文件不存在且不提交内容")
        void uploadFile_missingFolder_throws() {
            responder = folderTree();

            assertThrows(BizException.class,
                    () -> service.uploadFile("/ghost/new.txt", new ByteArrayInputStream(new byte[]{1}), 1L));

            assertTrue(calls.stream().noneMatch(c -> c.method() == HttpMethod.POST));
        }

        @Test
        @DisplayName("上传被拒绝时抛出带状态码的系统异常")
        void uploadFile_rejected_translated() {
            responder = call -> call.method() == HttpMethod.POST
                    ? Reply.json(HttpStatus.FORBIDDEN, "quota") : folderTree().apply(call);

            SystemException e = assertThrows(SystemException.class,
                    () -> service.uploadFile("/docs/new.txt", new ByteArrayInputStream(new byte[]{1}), 1L));

            assertEquals("statusCode: 403, responseBody: 非 JSON 响应, length=5, preview=quota", e.getMessage());
        }

    }

    @Nested
    @DisplayName("下载")
    class Download {

        private Function<Call, Reply> fileWithMime(String mime, String content) {
            return call -> {
                String path = call.uri().getPath();
                if (call.uri().getRawQuery() != null && call.uri().getRawQuery().startsWith("fields=id,name,mimeType,size")) {
                    return Reply.json(HttpStatus.OK, "{\"id\":\"f1\",\"mimeType\":\"" + mime + "\"}");
                }
                if (path.endsWith("/files/f1") || path.endsWith("/files/f1/export")) {
                    return Reply.octet(HttpStatus.OK, content);
                }
                return folderTree().apply(call);
            };
        }

        @Test
        @DisplayName("普通文件使用 alt=media 下载并转发 Range")
        void downloadToStream_binary_forwardsRange() throws Exception {
            ReflectionTestUtils.setField(param, "enableRange", true);
            MockHttpServletResponse response = new MockHttpServletResponse();
            bindRequest("bytes=0-3", response);
            installDownloadPresentation();
            responder = call -> {
                if (call.uri().getRawQuery() != null && call.uri().getRawQuery().startsWith("alt=media")) {
                    return Reply.partial("0123", "bytes 0-3/10");
                }
                return fileWithMime("text/plain", "").apply(call);
            };

            assertNull(service.downloadToStream("/docs/a.txt"));

            Call media = lastCall();
            assertEquals(FILES + "/f1?alt=media", media.uri().toString());
            assertEquals("bytes=0-3", media.headers().getFirst(HttpHeaders.RANGE));
            assertEquals(206, response.getStatus());
            assertEquals("0123", response.getContentAsString());
            assertEquals("bytes 0-3/10", response.getHeader(HttpHeaders.CONTENT_RANGE));
        }

        @Test
        @DisplayName("原生文档按 Office 格式导出且不转发 Range，文件名补扩展名")
        void downloadToStream_googleDoc_exportsWithoutRange() throws Exception {
            ReflectionTestUtils.setField(param, "enableRange", true);
            MockHttpServletResponse response = new MockHttpServletResponse();
            bindRequest("bytes=0-3", response);
            installDownloadPresentation();
            responder = fileWithMime(DOC_MIME, "docx-bytes");

            service.downloadToStream("/docs/a.txt");

            Call export = lastCall();
            assertEquals("/drive/v3/files/f1/export", export.uri().getPath());
            assertEquals("application/vnd.openxmlformats-officedocument.wordprocessingml.document", query(export).get("mimeType"));
            assertNull(export.headers().getFirst(HttpHeaders.RANGE));
            assertEquals("docx-bytes", response.getContentAsString());
            assertTrue(response.getHeader(HttpHeaders.CONTENT_DISPOSITION).contains("a.txt.docx"));
        }

        @Test
        @DisplayName("不支持导出的 Google Workspace 类型被拒绝且不下载")
        void downloadToStream_unsupportedWorkspaceType_rejected() {
            bindRequest(null, new MockHttpServletResponse());
            responder = fileWithMime("application/vnd.google-apps.form", "");

            BizException e = assertThrows(BizException.class, () -> service.downloadToStream("/docs/a.txt"));

            assertTrue(e.getMessage().contains("application/vnd.google-apps.form"));
            assertTrue(calls.stream().noneMatch(c -> c.uri().getPath().endsWith("/export") || String.valueOf(c.uri().getRawQuery()).startsWith("alt=media")));
        }

        @Test
        @DisplayName("下载路径不拼接用户根目录")
        void downloadToStream_doesNotPrefixUserRoot() {
            useUserBase("/users/alice");
            bindRequest(null, new MockHttpServletResponse());
            responder = call -> Reply.json(HttpStatus.OK, files());

            assertThrows(BizException.class, () -> service.downloadToStream("/users/alice/a.txt"));

            assertEquals("name = 'users' and trashed = false", query(calls.get(0)).get("q"));
        }

        @Test
        @DisplayName("上游下载失败时携带状态码和响应摘要报错")
        void downloadToStream_upstreamError_translated() {
            bindRequest(null, new MockHttpServletResponse());
            responder = call -> {
                if (call.uri().getRawQuery() != null && call.uri().getRawQuery().startsWith("alt=media")) {
                    return Reply.json(HttpStatus.FORBIDDEN, "no access");
                }
                return fileWithMime("text/plain", "").apply(call);
            };

            SystemException e = assertThrows(SystemException.class, () -> service.downloadToStream("/docs/a.txt"));

            assertEquals("下载文件失败, HTTP 状态码: 403, 响应摘要: 非 JSON 响应, length=9, preview=no access", e.getMessage());
        }

        @Test
        @DisplayName("内部文件流读取普通文件内容")
        void consumeDownloadStream_binary() {
            responder = fileWithMime("text/plain", "plain-bytes");
            AtomicReference<String> consumed = new AtomicReference<>();

            service.consumeDownloadStream("/docs/a.txt", in -> consumed.set(new String(in.readAllBytes(), StandardCharsets.UTF_8)));

            assertEquals("plain-bytes", consumed.get());
            assertEquals(FILES + "/f1?alt=media", lastCall().uri().toString());
        }

        @Test
        @DisplayName("按区间读取：以 alt=media 地址带 Range 读取，返回请求位置的内容")
        void openRangeReader_readsMediaRange() throws Exception {
            responder = call -> {
                if (call.uri().getRawQuery() != null && call.uri().getRawQuery().startsWith("alt=media")) {
                    return Reply.partial("3456", "bytes 3-6/10");
                }
                return folderTree().apply(call);
            };
            byte[] buffer = new byte[4];

            try (var reader = service.openRangeReader("/docs/a.txt")) {
                assertEquals(4, reader.read(3, buffer, 0, 4));
            }

            assertEquals("3456", new String(buffer, StandardCharsets.UTF_8));
            Call media = lastCall();
            assertEquals(FILES + "/f1?alt=media", media.uri().toString());
            assertEquals("bytes=3-6", media.headers().getFirst(HttpHeaders.RANGE));
        }

        @Test
        @DisplayName("内部文件流对原生表格走导出")
        void consumeDownloadStream_spreadsheetExport() {
            responder = fileWithMime("application/vnd.google-apps.spreadsheet", "xlsx");
            AtomicReference<String> consumed = new AtomicReference<>();

            service.consumeDownloadStream("/docs/a.txt", in -> consumed.set(new String(in.readAllBytes(), StandardCharsets.UTF_8)));

            assertEquals("xlsx", consumed.get());
            assertEquals("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", query(lastCall()).get("mimeType"));
        }

        @Test
        @DisplayName("内部文件流遇到不支持导出的类型时拒绝")
        void consumeDownloadStream_unsupportedType_rejected() {
            responder = fileWithMime("application/vnd.google-apps.form", "");

            assertThrows(BizException.class, () -> service.consumeDownloadStream("/docs/a.txt", in -> { }));
        }

        @Test
        @DisplayName("内部文件流收到部分内容响应时报错")
        void consumeDownloadStream_partialContent_rejected() {
            responder = call -> {
                if (call.uri().getRawQuery() != null && call.uri().getRawQuery().startsWith("alt=media")) {
                    return Reply.partial("01", "bytes 0-1/10");
                }
                return fileWithMime("text/plain", "").apply(call);
            };

            assertThrows(SystemException.class, () -> service.consumeDownloadStream("/docs/a.txt", in -> in.readAllBytes()));
        }

        @Test
        @DisplayName("元数据读取失败时携带状态码报错")
        void consumeDownloadStream_metadataFails_translated() {
            responder = call -> call.uri().getRawQuery() != null && call.uri().getRawQuery().startsWith("fields=id,name,mimeType,size")
                    ? Reply.json(HttpStatus.NOT_FOUND, "gone") : folderTree().apply(call);

            SystemException e = assertThrows(SystemException.class, () -> service.consumeDownloadStream("/docs/a.txt", in -> { }));

            assertEquals("statusCode: 404, responseBody: 非 JSON 响应, length=4, preview=gone", e.getMessage());
        }

    }

    @Nested
    @DisplayName("令牌")
    class Tokens {

        @Mock
        private StorageSourceConfigService configService;

        private StorageSourceConfig config(String name, String value) {
            StorageSourceConfig config = new StorageSourceConfig();
            config.setName(name);
            config.setValue(value);
            return config;
        }

        @BeforeEach
        void wire() {
            ReflectionTestUtils.setField(service, "storageSourceConfigService", configService);
            ReflectionTestUtils.setField(param, "clientId", "cid");
            ReflectionTestUtils.setField(param, "clientSecret", "secret");
        }

        @Test
        @DisplayName("已保存到期时间时初始化只缓存令牌")
        void init_savedExpiry_cachesToken() {
            int expiredAt = (int) (System.currentTimeMillis() / 1000L + 7200);
            ReflectionTestUtils.setField(param, "accessToken", "a");
            ReflectionTestUtils.setField(param, "refreshToken", "r");
            ReflectionTestUtils.setField(param, "refreshTokenExpiredAt", expiredAt);

            service.init();

            RefreshTokenInfoDTO cached = RefreshTokenCacheBO.getRefreshTokenInfo(STORAGE_ID).getData();
            assertEquals("a", cached.getAccessToken());
            assertEquals(expiredAt, cached.getExpiredAt());
            assertTrue(calls.isEmpty());
        }

        @Test
        @DisplayName("刷新时向 Google 令牌端点提交应用凭据与当前刷新令牌，并缓存返回的访问令牌")
        void refreshAccessToken_postsCredentialsAndCachesToken() {
            when(configService.findByStorageIdAndName(STORAGE_ID, StorageConfigConstant.REFRESH_TOKEN_KEY))
                    .thenReturn(config(StorageConfigConstant.REFRESH_TOKEN_KEY, "old-refresh"));
            when(configService.findByStorageIdAndName(STORAGE_ID, StorageConfigConstant.ACCESS_TOKEN_KEY))
                    .thenReturn(config(StorageConfigConstant.ACCESS_TOKEN_KEY, "old-access"));
            when(configService.findByStorageIdAndName(STORAGE_ID, StorageConfigConstant.REFRESH_TOKEN_EXPIRED_AT_KEY))
                    .thenReturn(config(StorageConfigConstant.REFRESH_TOKEN_EXPIRED_AT_KEY, "1"));
            responder = call -> Reply.json(HttpStatus.OK, "{\"access_token\":\"new-access\",\"expires_in\":3600}");

            service.refreshAccessToken();

            Call call = lastCall();
            assertEquals("https://oauth2.googleapis.com/token", call.uri().toString());
            assertEquals(MediaType.APPLICATION_FORM_URLENCODED, call.headers().getContentType());
            assertTrue(call.body().contains("client_id=cid"));
            assertTrue(call.body().contains("client_secret=secret"));
            assertTrue(call.body().contains("refresh_token=old-refresh"));
            assertTrue(call.body().contains("grant_type=refresh_token"));
            assertEquals("new-access", RefreshTokenCacheBO.getRefreshTokenInfo(STORAGE_ID).getData().getAccessToken());
        }

        @Test
        @DisplayName("令牌端点拒绝时记录失败，抛出的异常信息包含端点返回的 OAuth 错误码与说明")
        void refreshAccessToken_rejected_recordsFailure() {
            when(configService.findByStorageIdAndName(STORAGE_ID, StorageConfigConstant.REFRESH_TOKEN_KEY))
                    .thenReturn(config(StorageConfigConstant.REFRESH_TOKEN_KEY, "old-refresh"));
            responder = call -> Reply.json(HttpStatus.BAD_REQUEST,
                    "{\"error\":\"invalid_grant\",\"error_description\":\"Token has been expired or revoked.\"}");

            SystemException e = assertThrows(SystemException.class, () -> service.refreshAccessToken());

            assertEquals("Google 令牌刷新失败: invalid_grant (Token has been expired or revoked.)", e.getCause().getMessage());
            RefreshTokenCacheBO.RefreshTokenInfo info = RefreshTokenCacheBO.getRefreshTokenInfo(STORAGE_ID);
            assertFalse(info.isSuccess());
            assertTrue(info.getMsg().startsWith("AccessToken 刷新失败: "));
            assertTrue(info.getMsg().contains("invalid_grant"), info.getMsg());
        }

    }

    @Nested
    @DisplayName("能力声明")
    class Capabilities {

        @Test
        @DisplayName("元数据声明代理上传且不支持复制文件夹")
        void metadata_proxyUploadNoFolderCopy() {
            StorageSourceMetadata metadata = service.getStorageSourceMetadata();

            assertEquals(StorageSourceMetadata.UploadType.PROXY, metadata.getUploadType());
            assertFalse(metadata.isSupportCopyFolder());
            assertTrue(service.isProxyUploadEnabled());
        }

        @ParameterizedTest
        @ValueSource(strings = {"https://cdn.example.com", " "})
        @DisplayName("仅在配置非空白加速域名时关闭代理下载入口")
        void proxyDownloadEnabled_dependsOnDomain(String domain) {
            ReflectionTestUtils.setField(param, "domain", domain);

            assertEquals(domain.isBlank(), service.isProxyDownloadEnabled());
        }

        @Test
        @DisplayName("配置加速域名后下载地址视为永久有效")
        void downloadUrlPermanent_withDomain() {
            ReflectionTestUtils.setField(param, "domain", "https://cdn.example.com");

            assertTrue(service.isDownloadUrlPermanent());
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

        static Reply octet(HttpStatus status, String body) {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
            headers.setContentLength(body.getBytes(StandardCharsets.UTF_8).length);
            return new Reply(status, body, headers);
        }

        static Reply partial(String body, String contentRange) {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
            headers.setContentLength(body.length());
            headers.set(HttpHeaders.CONTENT_RANGE, contentRange);
            return new Reply(HttpStatus.PARTIAL_CONTENT, body, headers);
        }

    }

}