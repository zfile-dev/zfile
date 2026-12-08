package im.zhaojun.zfile.module.storage.service.impl;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.share.context.ShareAccessContext;
import im.zhaojun.zfile.module.storage.constant.StorageConfigConstant;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.model.bo.RefreshTokenCacheBO;
import im.zhaojun.zfile.module.storage.model.dto.RefreshTokenInfoDTO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.Open115Param;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.ProxyDownloadLimitResolver;
import im.zhaojun.zfile.module.storage.service.StorageSourceConfigService;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.support.Open115IdCacheService;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend.Recorded;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend.Reply;
import im.zhaojun.zfile.module.storage.util.ProxyDownloadUrlUtils;
import im.zhaojun.zfile.module.user.context.UserExecutionContext;
import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import im.zhaojun.zfile.module.user.service.UserStorageRootPathResolver;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("115 存储 Service 业务流程")
class Open115ServiceImplFlowTest {

    private static final String FILES = "https://proapi.115.com/open/ufile/files";

    private static final String GET_INFO = "https://proapi.115.com/open/folder/get_info";

    private static final String FOLDER_ADD = "https://proapi.115.com/open/folder/add";

    private static final String DELETE = "https://proapi.115.com/open/ufile/delete";

    private static final String COPY = "https://proapi.115.com/open/ufile/copy";

    private static final String MOVE = "https://proapi.115.com/open/ufile/move";

    private static final String UPDATE = "https://proapi.115.com/open/ufile/update";

    private static final String DOWN_URL = "https://proapi.115.com/open/ufile/downurl";

    private static final String REFRESH = "https://passportapi.115.com/open/refreshToken";

    private static final String OK = "{\"state\":true,\"data\":{}}";

    private static final int STORAGE_ID = 91150;

    @Mock
    private StorageSourceConfigService storageSourceConfigService;

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private ProxyDownloadLimitResolver proxyDownloadLimitResolver;

    private ScriptedHttpBackend backend;

    private Open115ServiceImpl service;

    private Open115Param param;

    private StorageContextFlag.Scope rootIoScope;

    private StorageContextFlag.Scope rootBrowseScope;

    /**
     * 目录 ID 到其直接子项 JSON 的映射，模拟 115 的目录列举接口。
     */
    private final Map<String, List<String>> children = new HashMap<>();

    /**
     * 请求的目录 ID 到响应中回显的 cid 的覆盖，模拟 115 对无效目录回退返回根目录。
     */
    private final Map<String, String> echoedCid = new HashMap<>();

    @BeforeEach
    void setUp() {
        backend = new ScriptedHttpBackend();
        backend.on("GET", FILES, this::listFolder);
        backend.on("POST", GET_INFO, request -> detail.apply(request));

        param = new Open115Param();
        ReflectionTestUtils.setField(param, "basePath", "/");
        ReflectionTestUtils.setField(param, "accessToken", "at-1");
        ReflectionTestUtils.setField(param, "refreshToken", "rt-1");
        ReflectionTestUtils.setField(param, "refreshTokenExpiredAt", (int) (System.currentTimeMillis() / 1000) + 86400);

        initialize(new Open115ServiceImpl());
        rootIoScope = StorageContextFlag.ROOT_IO.enter();
    }

    private void initialize(Open115ServiceImpl driver) {
        service = driver;
        ReflectionTestUtils.setField(service, "restClientManager", backend.restClientManager());
        ReflectionTestUtils.setField(service, "storageSourceConfigService", storageSourceConfigService);
        ReflectionTestUtils.setField(service, "systemConfigService", systemConfigService);
        ReflectionTestUtils.setField(service, "proxyDownloadLimitResolver", proxyDownloadLimitResolver);
        service.init("115", STORAGE_ID, param);
    }

    @AfterEach
    void tearDown() {
        if (rootBrowseScope != null) {
            rootBrowseScope.close();
        }
        rootIoScope.close();
        ShareAccessContext.clear();
        RequestContextHolder.resetRequestAttributes();
        RefreshTokenCacheBO.removeRefreshTokenInfo(STORAGE_ID);
    }

    private static String file(String fid, String name, String pickCode, long size) {
        return "{\"fid\":\"" + fid + "\",\"fn\":\"" + name + "\",\"fc\":\"1\",\"fs\":" + size
                + ",\"upt\":1700000000,\"pc\":\"" + pickCode + "\"}";
    }

    private static String folder(String fid, String name) {
        return "{\"fid\":\"" + fid + "\",\"fn\":\"" + name + "\",\"fc\":\"0\",\"upt\":1700000000}";
    }

    private Function<Recorded, Reply> detail = this::treeDetail;

    private Reply treeDetail(Recorded request) {
        String id = "0";
        var item = JsonUtil.parseObjectNode(folder(id, "/"));
        for (String segment : request.form("path").substring(1).split("/")) {
            if (segment.isEmpty()) {
                continue;
            }
            item = children.getOrDefault(id, List.of()).stream().map(JsonUtil::parseObjectNode)
                    .filter(node -> node.path("fn").asText().equals(segment)).findFirst().orElse(null);
            if (item == null) {
                return new Reply(404, "{}");
            }
            id = item.get("fid").asText();
        }
        var data = JsonUtil.parseObjectNode("{}");
        data.put("file_id", id).put("file_category", item.path("fc").asText()).put("file_name", item.path("fn").asText())
                .put("pick_code", item.path("pc").asText()).put("size_byte", item.path("fs").asLong()).put("utime", 1700000000);
        return Reply.ok("{\"state\":true,\"data\":" + data + "}");
    }

    private Reply listFolder(Recorded request) {
        String cid = request.query("cid");
        int offset = Integer.parseInt(request.query("offset"));
        int limit = Integer.parseInt(request.query("limit"));
        List<String> all = children.getOrDefault(cid, List.of());
        List<String> page = all.subList(Math.min(offset, all.size()), Math.min(offset + limit, all.size()));
        return Reply.ok("{\"state\":true,\"cid\":\"" + echoedCid.getOrDefault(cid, cid) + "\",\"count\":" + all.size()
                + ",\"data\":[" + String.join(",", page) + "]}");
    }

    @Test
    @DisplayName("目录列表跨页读取全部条目")
    void fileList_paginatesAcrossPages() throws Exception {
        List<String> items = new ArrayList<>();
        for (int i = 0; i < Open115IdCacheService.FILE_LIST_LIMIT + 2; i++) {
            items.add(folder("d" + i, "dir" + i));
        }
        children.put("0", items);
        rootBrowseScope = StorageContextFlag.ROOT_BROWSE.enter();

        List<FileItemResult> result = service.fileList("/");

        assertEquals(Open115IdCacheService.FILE_LIST_LIMIT + 2, result.size());
        List<Recorded> pages = backend.requestsTo(FILES);
        assertEquals(2, pages.size());
        assertEquals("0", pages.get(0).query("offset"));
        assertEquals(String.valueOf(Open115IdCacheService.FILE_LIST_LIMIT), pages.get(1).query("offset"));
        assertEquals(String.valueOf(Open115IdCacheService.FILE_LIST_LIMIT), pages.get(0).query("limit"));
    }

    @Test
    @DisplayName("目录列表区分文件与文件夹并换算时间，仅文件生成下载地址")
    void fileList_mapsItemsAndBuildsDownloadUrlForFilesOnly() throws Exception {
        children.put("0", List.of(folder("d1", "docs"), file("f1", "a.txt", "pc-a", 2048)));
        when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.test");

        List<FileItemResult> result = service.fileList("/");

        assertEquals(2, result.size());
        FileItemResult dir = result.get(0);
        assertEquals(FileTypeEnum.FOLDER, dir.getType());
        assertEquals("docs", dir.getName());
        assertNull(dir.getUrl());
        FileItemResult doc = result.get(1);
        assertEquals(FileTypeEnum.FILE, doc.getType());
        assertEquals(2048L, doc.getSize());
        assertEquals(1700000000_000L, doc.getTime().getTime());
        assertEquals("https://zfile.test/open115/url/" + STORAGE_ID + "/pc-a", doc.getUrl());
        assertEquals("/", doc.getPath());
    }

    @Test
    @DisplayName("列表优先展示图片缩略图，缺省时使用视频分辨率图标")
    void fileList_mapsThumbnailFromImageThenVideoField() throws Exception {
        children.put("0", List.of(
                withFields(file("f1", "a.jpg", "pc-a", 1),
                        "\"thumb\":\"https://thumb.test/a\",\"v_img\":\"https://thumb.test/a-video\""),
                withFields(file("f2", "b.mp4", "pc-b", 1), "\"thumb\":\"\",\"v_img\":\"https://thumb.test/b\""),
                file("f3", "c.txt", "pc-c", 1)));
        rootBrowseScope = StorageContextFlag.ROOT_BROWSE.enter();

        List<FileItemResult> result = service.fileList("/");

        assertEquals("https://thumb.test/a", result.get(0).getThumbnailUrl());
        assertEquals("https://thumb.test/b", result.get(1).getThumbnailUrl());
        assertNull(result.get(2).getThumbnailUrl());
    }

    private static String withFields(String itemJson, String fields) {
        return itemJson.substring(0, itemJson.length() - 1) + "," + fields + "}";
    }

    @Test
    @DisplayName("管理员浏览上下文下列表不生成文件下载地址")
    void fileList_browseContext_skipsDownloadUrl() throws Exception {
        children.put("0", List.of(file("f1", "a.txt", "pc-a", 1)));
        rootBrowseScope = StorageContextFlag.ROOT_BROWSE.enter();

        List<FileItemResult> result = service.fileList("/");

        assertNull(result.get(0).getUrl());
    }

    @Test
    @DisplayName("分享访问时按分享绝对路径取得目录 ID")
    void fileList_resolvesPathThroughShareBasePath() throws Exception {
        rootIoScope.close();
        ShareAccessContext.setShareAccess("k", "/share", 1);
        children.put("0", List.of(folder("s1", "share")));
        children.put("s1", List.of(folder("s2", "docs")));
        children.put("s2", List.of(file("f9", "x.bin", "pc-x", 5)));
        rootBrowseScope = StorageContextFlag.ROOT_BROWSE.enter();

        List<FileItemResult> result = service.fileList("/docs");

        assertEquals(1, result.size());
        assertEquals("x.bin", result.get(0).getName());
        assertEquals("/docs", result.get(0).getPath());
        assertEquals("/share/docs", only(GET_INFO).form("path"));
        assertEquals(List.of("s2"),
                backend.requestsTo(FILES).stream().map(r -> r.query("cid")).toList());
    }

    private void docsTree() {
        children.put("0", List.of(folder("d1", "docs")));
        children.put("d1", List.of(file("f1", "a.txt", "pc1", 10), folder("d2", "sub")));
        children.put("d2", List.of());
    }

    private Recorded only(String endpoint) {
        List<Recorded> list = backend.requestsTo(endpoint);
        assertEquals(1, list.size(), "对 " + endpoint + " 的请求次数");
        return list.get(0);
    }

    private void stubTokenConfigs(String storedRefreshToken) {
        StorageSourceConfig refresh = config(StorageConfigConstant.REFRESH_TOKEN_KEY, storedRefreshToken);
        when(storageSourceConfigService.findByStorageIdAndName(STORAGE_ID, StorageConfigConstant.REFRESH_TOKEN_KEY))
                .thenReturn(refresh);
    }

    private void stubTokenPersistTargets() {
        when(storageSourceConfigService.findByStorageIdAndName(STORAGE_ID, StorageConfigConstant.ACCESS_TOKEN_KEY))
                .thenReturn(config(StorageConfigConstant.ACCESS_TOKEN_KEY, "old"));
        when(storageSourceConfigService.findByStorageIdAndName(STORAGE_ID, StorageConfigConstant.REFRESH_TOKEN_EXPIRED_AT_KEY))
                .thenReturn(config(StorageConfigConstant.REFRESH_TOKEN_EXPIRED_AT_KEY, "0"));
    }

    private static StorageSourceConfig config(String name, String value) {
        StorageSourceConfig config = new StorageSourceConfig();
        config.setName(name);
        config.setValue(value);
        return config;
    }

    private void expireToken() {
        RefreshTokenCacheBO.putRefreshTokenInfo(STORAGE_ID, RefreshTokenCacheBO.RefreshTokenInfo.success(
                RefreshTokenInfoDTO.success("stale", "rt-1", (int) (System.currentTimeMillis() / 1000) + 60)));
    }

    private void withRequest(String userAgent) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (userAgent != null) {
            request.addHeader("User-Agent", userAgent);
        }
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @Test
    @DisplayName("115 对未知目录回退返回根目录时按文件不存在处理")
    void fileList_serverFallsBackToRoot_throwsNotFound() {
        children.put("0", List.of(folder("d1", "docs")));
        echoedCid.put("d1", "0");

        assertThrows(NotFoundAccessException.class, () -> service.fileList("/docs"));
    }

    static List<org.junit.jupiter.params.provider.Arguments> apiErrors() {
        return List.of(
                org.junit.jupiter.params.provider.Arguments.of(200, "{\"state\":false,\"message\":\"quota\",\"code\":911}",
                        List.of("响应消息: quota", "响应码: 911")),
                org.junit.jupiter.params.provider.Arguments.of(200, "{\"data\":{}}",
                        List.of("响应消息: null", "响应码: null")),
                org.junit.jupiter.params.provider.Arguments.of(200, "", List.of("响应体解析失败")),
                org.junit.jupiter.params.provider.Arguments.of(500, "{\"boom\":1}", List.of("statusCode: 500", "boom")));
    }

    @ParameterizedTest
    @MethodSource("apiErrors")
    @DisplayName("接口业务失败、响应异常或非 2xx 状态码均转为携带原因的系统异常")
    void apiFailure_isTranslatedWithReason(int status, String body, List<String> expectedFragments) {
        backend.on("POST", FOLDER_ADD, _ -> new Reply(status, body));

        SystemException e = assertThrows(SystemException.class, () -> service.newFolder("/", "x"));

        for (String fragment : expectedFragments) {
            assertTrue(e.getMessage().contains(fragment), e.getMessage());
        }
    }

    @Test
    @DisplayName("2xx 响应体不是合法 JSON 时抛出系统异常并保留解析失败原因")
    void invalidJsonBody_keepsParseCause() {
        backend.on("POST", FOLDER_ADD, "<html>gateway</html>");

        SystemException e = assertThrows(SystemException.class, () -> service.newFolder("/", "x"));

        assertTrue(e.getMessage().contains("响应体解析失败"), e.getMessage());
        assertNotNull(e.getCause());
    }

    @Test
    @DisplayName("新建文件夹携带认证头和表单参数，并缓存新目录 ID 供后续直接使用")
    void newFolder_postsFormAndCachesNewId() {
        backend.on("POST", FOLDER_ADD, "{\"state\":true,\"data\":{\"file_id\":\"new1\"}}");

        assertTrue(service.newFolder("/", "n"));
        assertTrue(service.newFolder("/n", "m"));

        List<Recorded> adds = backend.requestsTo(FOLDER_ADD);
        assertEquals("0", adds.get(0).form("pid"));
        assertEquals("n", adds.get(0).form("file_name"));
        assertEquals("Bearer at-1", adds.get(0).headers().getFirst("Authorization"));
        assertEquals("application/x-www-form-urlencoded", adds.get(0).headers().getContentType().toString());
        assertEquals("new1", adds.get(1).form("pid"));
        assertTrue(backend.requestsTo(FILES).isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"255,true", "256,false"})
    @DisplayName("文件夹名称最长 255 个字符")
    void newFolder_nameLengthLimit(int length, boolean allowed) {
        backend.on("POST", FOLDER_ADD, "{\"state\":true,\"data\":{\"file_id\":\"n1\"}}");
        String name = "x".repeat(length);

        if (allowed) {
            assertTrue(service.newFolder("/", name));
        } else {
            BizException e = assertThrows(BizException.class, () -> service.newFolder("/", name));
            assertEquals(ErrorCode.BIZ_FOLDER_NAME_TOO_LONG.getCode(), e.getCode());
            assertTrue(backend.requests().isEmpty());
        }
    }

    @Test
    @DisplayName("删除文件按路径定位一次并提交文件 ID")
    void deleteFile_resolvesSourceOnce() {
        docsTree();
        backend.on("POST", DELETE, OK);
        assertTrue(service.deleteFile("/docs", "a.txt"));
        assertEquals("/docs/a.txt", only(GET_INFO).form("path"));
        assertEquals("f1", only(DELETE).form("file_ids"));
        assertTrue(backend.requestsTo(FILES).isEmpty());
    }

    @Test
    @DisplayName("文件按路径查询不存在时抛出文件不存在且不发起删除")
    void deleteFile_missingPath_throwsNotFound() {
        children.put("0", List.of(folder("d1", "docs")));
        children.put("d1", List.of());

        assertThrows(NotFoundAccessException.class, () -> service.deleteFile("/docs", "a.txt"));

        assertTrue(backend.requestsTo(DELETE).isEmpty());
        assertEquals(1, backend.requestsTo(GET_INFO).size());
    }

    @Test
    @DisplayName("文件夹删除入口校验路径详情的类型")
    void deleteFolder_rejectsFile() {
        docsTree();
        assertThrows(NotFoundAccessException.class, () -> service.deleteFolder("/docs", "a.txt"));
        assertTrue(backend.requestsTo(DELETE).isEmpty());
    }

    @Test
    @DisplayName("复制文件允许同名或空目标名，提交目标目录 ID、源文件 ID 并禁止重名覆盖")
    void copyFile_sameOrBlankTargetName() {
        docsTree();
        backend.on("POST", COPY, OK);

        assertTrue(service.copyFile("/docs", "a.txt", "/docs/sub", "a.txt"));
        assertTrue(service.copyFile("/docs", "a.txt", "/docs/sub", ""));

        for (Recorded copy : backend.requestsTo(COPY)) {
            assertEquals("d2", copy.form("pid"));
            assertEquals("f1", copy.form("file_id"));
            assertEquals("1", copy.form("nodupli"));
        }
        assertEquals(2, backend.requestsTo(COPY).size());
    }

    @Test
    @DisplayName("复制文件夹允许空目标名，源文件夹 ID 作为 file_id 提交")
    void copyFolder_postsFolderIds() {
        docsTree();
        backend.on("POST", COPY, OK);

        assertTrue(service.copyFolder("/docs", "sub", "/", null));

        Recorded copy = only(COPY);
        assertEquals("0", copy.form("pid"));
        assertEquals("d2", copy.form("file_id"));
        assertEquals("1", copy.form("nodupli"));
    }

    @Test
    @DisplayName("批量移动一次提交找到的同类型条目并逐项标记缺失")
    void moveBatch_groupsIds() {
        children.put("0", List.of(file("f1", "a.txt", "pc1", 10), file("f2", "b.txt", "pc2", 3), folder("d2", "target")));
        backend.on("POST", MOVE, OK);
        Map<String, String> failed = service.moveBatch("/", List.of("b.txt", "gone", "a.txt"), "/target", FileTypeEnum.FILE);
        assertEquals(Map.of("gone", ErrorCode.BIZ_FILE_NOT_EXIST.getMessage()), failed);
        assertEquals("d2", only(MOVE).form("to_cid"));
        assertEquals("f1,f2", only(MOVE).form("file_ids"));
        assertEquals("/target", only(GET_INFO).form("path"));
    }

    @Test
    @DisplayName("移动文件并指定不同目标名时同时重命名")
    void moveFile_withDifferentTargetName_renamesFile() {
        docsTree();
        backend.on("POST", MOVE, OK);
        backend.on("POST", UPDATE, OK);

        service.moveFile("/docs", "a.txt", "/docs/sub", "b.txt");

        assertEquals("b.txt", only(UPDATE).form("file_name"));
    }

    @Test
    @DisplayName("移动目录并改名后，新路径可直接用于列目录")
    void moveFolder_withDifferentTargetName() {
        docsTree();
        backend.on("POST", MOVE, OK);
        backend.on("POST", UPDATE, OK);
        service.moveFolder("/docs", "sub", "/", "sub2");
        assertEquals("d2", only(UPDATE).form("file_id"));
        assertEquals("sub2", only(UPDATE).form("file_name"));
        backend.on("POST", FOLDER_ADD, "{\"state\":true,\"data\":{\"file_id\":\"n1\"}}");
        assertTrue(service.newFolder("/sub2", "nested"));
        assertEquals("d2", only(FOLDER_ADD).form("pid"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("移动时目标名与原名相同不发起改名请求")
    void move_sameTargetName_noRenameRequest(boolean folder) {
        docsTree();
        backend.on("POST", MOVE, OK);

        if (folder) {
            service.moveFolder("/docs", "sub", "/", "sub");
        } else {
            service.moveFile("/docs", "a.txt", "/docs/sub", "a.txt");
        }

        assertEquals(1, backend.requestsTo(MOVE).size());
        assertTrue(backend.requestsTo(UPDATE).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("移动时目标名超过 255 个字符，在发起任何请求前被拒绝")
    void move_targetNameTooLong_rejectedBeforeAnyRequest(boolean folder) {
        String tooLong = "n".repeat(256);

        BizException e = assertThrows(BizException.class, () -> {
            if (folder) {
                service.moveFolder("/docs", "sub", "/", tooLong);
            } else {
                service.moveFile("/docs", "a.txt", "/docs/sub", tooLong);
            }
        });

        assertEquals(ErrorCode.BIZ_FOLDER_NAME_TOO_LONG.getCode(), e.getCode());
        assertTrue(backend.requests().isEmpty());
    }

    @Test
    @DisplayName("文件改名按路径取得源 ID 后提交新名称")
    void renameFile_submitsId() {
        docsTree();
        backend.on("POST", UPDATE, OK);
        assertTrue(service.renameFile("/docs", "a.txt", "b.txt"));
        assertEquals("f1", only(UPDATE).form("file_id"));
        assertEquals("b.txt", only(UPDATE).form("file_name"));
    }

    @Test
    @DisplayName("目录改名后旧子目录路径重新查询")
    void renameFolder_invalidatesOldSubdirectories() {
        children.put("0", List.of(folder("d1", "docs")));
        children.put("d1", List.of(folder("d2", "sub")));
        backend.on("POST", UPDATE, request -> {
            children.put("0", List.of(folder("d1", "archive")));
            return Reply.ok(OK);
        });
        backend.on("POST", FOLDER_ADD, "{\"state\":true,\"data\":{\"file_id\":\"new\"}}");
        service.newFolder("/docs/sub", "old");
        service.renameFolder("/", "docs", "archive");
        assertThrows(NotFoundAccessException.class, () -> service.newFolder("/docs/sub", "new"));
        assertEquals("d1", only(UPDATE).form("file_id"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("重命名名称最长 255 个字符，文件与文件夹规则一致")
    void rename_nameTooLong_rejectedBeforeAnyRequest(boolean folder) {
        String tooLong = "n".repeat(256);

        BizException e = assertThrows(BizException.class, () -> {
            if (folder) {
                service.renameFolder("/docs", "sub", tooLong);
            } else {
                service.renameFile("/docs", "a.txt", tooLong);
            }
        });

        assertEquals(ErrorCode.BIZ_FOLDER_NAME_TOO_LONG.getCode(), e.getCode());
        assertTrue(backend.requests().isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"9.96KB, 10203", "19.70KB, 20170", "4.00GB, 4294967297"})
    @DisplayName("查询文件信息：使用精确字节数而非展示大小并生成下载地址")
    void getFileItem_file(String displaySize, long exactBytes) {
        docsTree();
        detail = _ -> Reply.ok("{\"state\":true,\"data\":{\"file_name\":\"a.txt\",\"size\":\"" + displaySize + "\",\"size_byte\":" + exactBytes + ","
                + "\"utime\":1700000000,\"file_category\":\"1\",\"file_id\":\"f1\",\"pick_code\":\"pc1\"}}");
        when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.test");

        FileItemResult item = service.getFileItem("/docs/a.txt");

        assertEquals("/docs/a.txt", only(GET_INFO).form("path"));
        assertTrue(MediaType.MULTIPART_FORM_DATA.includes(only(GET_INFO).headers().getContentType()));
        assertTrue(backend.requestsTo(FILES).isEmpty());
        assertEquals(FileTypeEnum.FILE, item.getType());
        assertEquals(exactBytes, item.getSize());
        assertEquals("/docs", item.getPath());
        assertEquals("https://zfile.test/open115/url/" + STORAGE_ID + "/pc1", item.getUrl());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"null", "-1", "1.5", "\"10203\"", "9223372036854775808"})
    @DisplayName("文件详情缺少精确大小或大小非法时报告服务商响应错误")
    void getFileItem_invalidExactSize(String sizeBytes) {
        docsTree();
        String sizeField = sizeBytes == null ? "" : "\"size_byte\":" + sizeBytes + ",";
        detail = _ -> Reply.ok("{\"state\":true,\"data\":{\"file_name\":\"a.txt\",\"size\":\"9.96KB\","
                + sizeField + "\"file_id\":\"f1\"}}");

        assertThrows(SystemException.class, () -> service.getFileItem("/docs/a.txt"));
    }

    @Test
    @DisplayName("查询文件信息：按路径查询文件夹时只返回目录信息")
    void getFileItem_folder() {
        docsTree();
        detail = _ -> Reply.ok("{\"state\":true,\"data\":{\"file_name\":\"docs\",\"size\":\"0B\",\"size_byte\":0,"
                + "\"utime\":1700000000,\"file_category\":\"0\",\"file_id\":\"d1\"}}");

        FileItemResult item = service.getFileItem("/docs");

        assertEquals("/docs", only(GET_INFO).form("path"));
        assertEquals(FileTypeEnum.FOLDER, item.getType());
        assertNull(item.getUrl());
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 404})
    @DisplayName("路径详情返回成功空数组或 HTTP 404 时，按文件不存在处理")
    void getFileItem_missing_throwsNotFound(int status) {
        detail = _ -> new Reply(status, status == 200 ? "{\"state\":true,\"code\":0,\"data\":[]}" : "{}");

        NotFoundAccessException error = assertThrows(NotFoundAccessException.class, () -> service.getFileItem("/更新记录.md"));

        assertEquals(ErrorCode.BIZ_FILE_NOT_EXIST.getCode(), error.getCode());
        assertEquals("/更新记录.md", only(GET_INFO).form("path"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"state\":true}", "{\"state\":true,\"data\":null}", "{\"state\":true,\"data\":[{}]}"})
    @DisplayName("缺失、空值或非空数组的路径详情保留为上游响应错误")
    void getFileItem_malformedDetail_throwsSystemError(String response) {
        detail = _ -> Reply.ok(response);

        assertThrows(SystemException.class, () -> service.getFileItem("/更新记录.md"));
    }

    @Test
    @DisplayName("非代理下载取文件自身的下载地址，目标为文件夹时抛出文件不存在")
    void getDownloadUrl_nonProxy() {
        docsTree();
        when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.test");

        assertEquals("https://zfile.test/open115/url/" + STORAGE_ID + "/pc1", service.getDownloadUrl("/docs/a.txt"));
        NotFoundAccessException e = assertThrows(NotFoundAccessException.class, () -> service.getDownloadUrl("/docs/sub"));
        assertEquals(ErrorCode.BIZ_FILE_NOT_EXIST.getCode(), e.getCode());
    }

    @Test
    @DisplayName("非代理模式或代理模式未启用签名/限速时下载地址永久有效")
    void isDownloadUrlPermanent_permanentCases() {
        assertTrue(service.isDownloadUrlPermanent());

        ReflectionTestUtils.setField(param, "enableProxyDownload", true);
        when(proxyDownloadLimitResolver.hasCustomLimitConfig(STORAGE_ID)).thenReturn(false);

        assertTrue(service.isDownloadUrlPermanent());
    }

    @Test
    @DisplayName("代理下载启用私有签名时下载地址非永久")
    void isDownloadUrlPermanent_privateSignature() {
        ReflectionTestUtils.setField(param, "enableProxyDownload", true);
        ReflectionTestUtils.setField(param, "proxyPrivate", true);

        assertFalse(service.isDownloadUrlPermanent());
    }

    @Test
    @DisplayName("代理下载存在用户级限速配置时下载地址非永久")
    void isDownloadUrlPermanent_customLimit() {
        ReflectionTestUtils.setField(param, "enableProxyDownload", true);
        when(proxyDownloadLimitResolver.hasCustomLimitConfig(STORAGE_ID)).thenReturn(true);

        assertFalse(service.isDownloadUrlPermanent());
    }

    @Test
    @DisplayName("按取件码获取直链：以请求 UA 为缓存维度，相同 UA 复用，新 UA 重新请求")
    void getOpen115DownloadUrlByPickCode_cachesPerUserAgent() {
        backend.on("POST", DOWN_URL, r -> Reply.ok("{\"state\":true,\"data\":{\"9\":{\"url\":{\"url\":\"https://cdn.test/"
                + r.headers().getFirst("User-Agent") + "\"}}}}"));

        withRequest("UA-1");
        assertEquals("https://cdn.test/UA-1", service.getOpen115DownloadUrlByPickCode("pc1"));
        assertEquals("https://cdn.test/UA-1", service.getOpen115DownloadUrlByPickCode("pc1"));
        withRequest("UA-2");
        assertEquals("https://cdn.test/UA-2", service.getOpen115DownloadUrlByPickCode("pc1"));

        List<Recorded> requests = backend.requestsTo(DOWN_URL);
        assertEquals(2, requests.size());
        assertEquals("pc1", requests.get(0).form("pick_code"));
    }

    @Test
    @DisplayName("持续访问的下载直链仍在固定期限后重新申请")
    void hotDownloadUrlExpiresFromIssuance() {
        initialize(new Open115ServiceImpl(400));
        withRequest("UA");
        backend.on("POST", DOWN_URL, request -> Reply.ok("{\"state\":true,\"data\":{\"1\":{\"url\":{\"url\":\"https://cdn.test/"
                + backend.requestsTo(DOWN_URL).size() + "\"}}}}"));
        String first = service.getOpen115DownloadUrlByPickCode("pc");
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (System.nanoTime() < deadline) {
            if (!first.equals(service.getOpen115DownloadUrlByPickCode("pc"))) {
                return;
            }
            LockSupport.parkNanos(5_000_000);
        }
        fail("持续访问使直链超过有效期仍未更换");
    }

    @Test
    @DisplayName("请求未携带 User-Agent 时使用默认浏览器 UA 请求直链")
    void getOpen115DownloadUrlByPickCode_blankUserAgentUsesDefault() {
        backend.on("POST", DOWN_URL, "{\"state\":true,\"data\":{\"9\":{\"url\":{\"url\":\"https://cdn.test/f\"}}}}");
        withRequest(null);

        service.getOpen115DownloadUrlByPickCode("pc1");

        assertTrue(only(DOWN_URL).headers().getFirst("User-Agent").startsWith("Mozilla/5.0"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"state\":true,\"data\":{}}", "{\"state\":true,\"data\":{\"9\":{}}}", "{\"state\":true}"})
    @DisplayName("接口未返回直链时抛出文件不存在")
    void getOpen115DownloadUrlByPickCode_noUrl_throwsNotFound(String body) {
        backend.on("POST", DOWN_URL, body);
        withRequest("UA");

        BizException e = assertThrows(BizException.class, () -> service.getOpen115DownloadUrlByPickCode("pc1"));

        assertEquals(ErrorCode.BIZ_FILE_NOT_EXIST.getCode(), e.getCode());
    }

    @Test
    @DisplayName("流式消费下载内容：先查取件码再请求直链并把响应体交给消费者")
    void consumeDownloadStream_streamsBody() {
        docsTree();
        detail = _ -> Reply.ok("{\"state\":true,\"data\":{\"pick_code\":\"pc1\"}}");
        backend.on("POST", DOWN_URL, "{\"state\":true,\"data\":{\"9\":{\"url\":{\"url\":\"https://cdn.test/f.bin\"}}}}");
        backend.on("GET", "https://cdn.test/f.bin", "payload");
        withRequest("UA");
        ByteArrayOutputStream received = new ByteArrayOutputStream();

        service.consumeDownloadStream("/docs/a.txt", in -> in.transferTo(received));

        assertEquals("payload", received.toString());
        assertEquals("/docs/a.txt", only(GET_INFO).form("path"));
        assertEquals("pc1", only(DOWN_URL).form("pick_code"));
        assertTrue(only("https://cdn.test/f.bin").headers().getFirst("User-Agent").startsWith("Mozilla/5.0"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "Browser-UA")
    @DisplayName("服务端内部读取不依赖请求上下文，申请直链与下载使用同一个默认 UA")
    void consumeDownloadStream_usesDefaultUserAgentForUrlAndDownload(String requestUserAgent) {
        docsTree();
        detail = _ -> Reply.ok("{\"state\":true,\"data\":{\"pick_code\":\"pc1\"}}");
        backend.on("POST", DOWN_URL, "{\"state\":true,\"data\":{\"9\":{\"url\":{\"url\":\"https://cdn.test/f.bin\"}}}}");
        backend.on("GET", "https://cdn.test/f.bin", "payload");
        if (requestUserAgent != null) {
            withRequest(requestUserAgent);
        }

        service.consumeDownloadStream("/docs/a.txt", in -> in.readAllBytes());

        String downloadUserAgent = only("https://cdn.test/f.bin").headers().getFirst("User-Agent");
        assertTrue(downloadUserAgent.startsWith("Mozilla/5.0"), downloadUserAgent);
        assertEquals(downloadUserAgent, only(DOWN_URL).headers().getFirst("User-Agent"));
    }

    @Test
    @DisplayName("按区间读取：直链只申请一次，每次读取以申请直链时的 UA 和 Range 请求直链")
    void openRangeReader_readsRangesWithUrlUserAgent() throws Exception {
        docsTree();
        detail = _ -> Reply.ok("{\"state\":true,\"data\":{\"pick_code\":\"pc1\"}}");
        backend.on("POST", DOWN_URL, "{\"state\":true,\"data\":{\"9\":{\"url\":{\"url\":\"https://cdn.test/f.bin\"}}}}");
        backend.on("GET", "https://cdn.test/f.bin", request -> Reply.range(request, "0123456789"));
        byte[] buffer = new byte[4];

        try (var reader = service.openRangeReader("/docs/a.txt")) {
            assertEquals(4, reader.read(3, buffer, 0, 4));
            assertEquals("3456", new String(buffer, StandardCharsets.UTF_8));
            assertEquals(-1, reader.read(10, buffer, 0, 4));
        }

        assertEquals("pc1", only(DOWN_URL).form("pick_code"));
        List<Recorded> reads = backend.requestsTo("https://cdn.test/f.bin");
        assertEquals(List.of("bytes=3-6", "bytes=10-13"), reads.stream().map(r -> r.headers().getFirst("Range")).toList());
        assertEquals(only(DOWN_URL).headers().getFirst("User-Agent"), reads.get(0).headers().getFirst("User-Agent"));
    }

    @Test
    @DisplayName("直链返回非 2xx 时流式下载抛出带状态码的系统异常")
    void consumeDownloadStream_upstreamError_throws() {
        docsTree();
        detail = _ -> Reply.ok("{\"state\":true,\"data\":{\"pick_code\":\"pc1\"}}");
        backend.on("POST", DOWN_URL, "{\"state\":true,\"data\":{\"9\":{\"url\":{\"url\":\"https://cdn.test/f.bin\"}}}}");
        backend.on("GET", "https://cdn.test/f.bin", _ -> new Reply(403, "denied"));
        withRequest("UA");

        SystemException e = assertThrows(SystemException.class,
                () -> service.consumeDownloadStream("/docs/a.txt", in -> in.readAllBytes()));

        assertTrue(e.getMessage().contains("HTTP 状态码: 403"), e.getMessage());
        assertTrue(e.getMessage().contains("denied"), e.getMessage());
    }

    @ParameterizedTest
    @CsvSource({"200,40140125", "401,40140126"})
    @DisplayName("115 拒绝旧令牌时重新读取已保存的凭证，并用新令牌重试一次")
    void rejectedAccessUsesRotatedCredentials(int status, int code) {
        backend.on("POST", FOLDER_ADD, request -> {
            if ("Bearer at-1".equals(request.headers().getFirst("Authorization"))) {
                return new Reply(status, "{\"state\":false,\"code\":" + code + "}");
            }
            return Reply.ok("{\"state\":true,\"data\":{\"file_id\":\"n\"}}");
        });
        when(storageSourceConfigService.reloadStorageConfig(STORAGE_ID)).thenReturn(List.of(
                config(StorageConfigConstant.ACCESS_TOKEN_KEY, "saved-access"),
                config(StorageConfigConstant.REFRESH_TOKEN_KEY, "saved-refresh"),
                config(StorageConfigConstant.REFRESH_TOKEN_EXPIRED_AT_KEY, Long.toString(System.currentTimeMillis() / 1000 + 7200))));
        assertTrue(service.newFolder("/", "new"));
        assertEquals(List.of("Bearer at-1", "Bearer saved-access"), backend.requestsTo(FOLDER_ADD).stream()
                .map(request -> request.headers().getFirst("Authorization")).toList());
        assertTrue(backend.requestsTo(REFRESH).isEmpty());
    }

    @Test
    @DisplayName("令牌临近过期时先用数据库中的刷新令牌换取新令牌，再以新令牌发起业务请求并持久化")
    void expiredToken_refreshesBeforeRequestAndPersists() throws Exception {
        children.put("0", List.of());
        expireToken();
        stubTokenConfigs("rt-db");
        stubTokenPersistTargets();
        backend.on("POST", REFRESH, "{\"state\":true,\"data\":{\"access_token\":\"at-2\",\"refresh_token\":\"rt-2\",\"expires_in\":7200}}");
        rootBrowseScope = StorageContextFlag.ROOT_BROWSE.enter();

        service.fileList("/");

        Recorded refresh = only(REFRESH);
        assertEquals("rt-db", refresh.form("refresh_token"));
        assertNull(refresh.headers().getFirst("Authorization"));
        assertEquals("Bearer at-2", only(FILES).headers().getFirst("Authorization"));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<StorageSourceConfig>> saved = ArgumentCaptor.forClass(List.class);
        verify(storageSourceConfigService).updateBatch(eq(STORAGE_ID), saved.capture());
        Map<String, String> values = new HashMap<>();
        saved.getValue().forEach(c -> values.put(c.getName(), c.getValue()));
        assertEquals("at-2", values.get(StorageConfigConstant.ACCESS_TOKEN_KEY));
        assertEquals("rt-2", values.get(StorageConfigConstant.REFRESH_TOKEN_KEY));
        long expiredAt = Long.parseLong(values.get(StorageConfigConstant.REFRESH_TOKEN_EXPIRED_AT_KEY));
        assertTrue(Math.abs(expiredAt - (System.currentTimeMillis() / 1000 + 7200)) < 120);
        assertTrue(RefreshTokenCacheBO.getRefreshTokenInfo(STORAGE_ID).isSuccess());
    }

    @ParameterizedTest
    @ValueSource(ints = {40140116, 40140119, 40140120, 40140137})
    @DisplayName("刷新令牌终态失败后记录重新授权提示，后续访问复用该失败状态")
    void expiredToken_refreshRejected_failsRequestAndRecordsReason(int code) {
        expireToken();
        stubTokenConfigs("rt-db");
        backend.on("POST", REFRESH, "{\"state\":false,\"message\":\"invalid refresh_token\",\"code\":" + code + "}");

        assertThrows(SystemException.class, () -> service.fileList("/"));

        RefreshTokenCacheBO.RefreshTokenInfo info = RefreshTokenCacheBO.getRefreshTokenInfo(STORAGE_ID);
        assertFalse(info.isSuccess());
        assertThrows(SystemException.class, () -> service.fileList("/"));
        assertEquals(1, backend.requestsTo(REFRESH).size());
        assertTrue(info.getMsg().contains("重新授权"));
        assertTrue(info.getMsg().startsWith("AccessToken 刷新失败: "), info.getMsg());
        assertTrue(info.getMsg().contains("invalid refresh_token"), info.getMsg());
        assertTrue(backend.requestsTo(FILES).isEmpty());
    }

    @Test
    @DisplayName("驱动重建后识别已失效的刷新令牌，更换授权后恢复刷新")
    void rejectedRefreshSurvivesDriverReinitialization() {
        expireToken();
        StorageSourceConfig stored = config(StorageConfigConstant.REFRESH_TOKEN_KEY, "old-refresh");
        when(storageSourceConfigService.findByStorageIdAndName(STORAGE_ID, StorageConfigConstant.REFRESH_TOKEN_KEY))
                .thenReturn(stored);
        backend.on("POST", REFRESH, request -> "old-refresh".equals(request.form("refresh_token"))
                ? Reply.ok("{\"state\":false,\"message\":\"expired\",\"code\":40140119}")
                : Reply.ok("{\"state\":true,\"data\":{\"access_token\":\"new-access\",\"refresh_token\":\"rotated\",\"expires_in\":7200}}"));

        assertThrows(SystemException.class, () -> service.fileList("/"));
        ArgumentCaptor<String> fingerprint = ArgumentCaptor.forClass(String.class);
        verify(storageSourceConfigService).saveValue(eq(STORAGE_ID), eq(StorageTypeEnum.OPEN115),
                eq("rejectedRefreshTokenFingerprint"), eq("已失效刷新令牌指纹"), fingerprint.capture());
        assertTrue(fingerprint.getValue().matches("[a-f0-9]{64}"));
        ReflectionTestUtils.setField(param, "rejectedRefreshTokenFingerprint", fingerprint.getValue());
        initialize(new Open115ServiceImpl());
        assertThrows(SystemException.class, service::refreshAccessToken);
        assertEquals(1, backend.requestsTo(REFRESH).size());

        stored.setValue("replacement");
        stubTokenPersistTargets();
        service.refreshAccessToken();
        assertEquals(List.of("old-refresh", "replacement"), backend.requestsTo(REFRESH).stream()
                .map(request -> request.form("refresh_token")).toList());
    }

    @Test
    @DisplayName("初始化时未记录令牌到期时间则立即刷新令牌")
    void init_withoutExpiry_refreshesImmediately() {
        RefreshTokenCacheBO.removeRefreshTokenInfo(STORAGE_ID);
        ReflectionTestUtils.setField(param, "refreshTokenExpiredAt", null);
        stubTokenConfigs("rt-db");
        stubTokenPersistTargets();
        backend.on("POST", REFRESH, "{\"state\":true,\"data\":{\"access_token\":\"at-3\",\"refresh_token\":\"rt-3\",\"expires_in\":7200}}");
        Open115ServiceImpl fresh = new Open115ServiceImpl();
        ReflectionTestUtils.setField(fresh, "restClientManager", backend.restClientManager());
        ReflectionTestUtils.setField(fresh, "storageSourceConfigService", storageSourceConfigService);

        fresh.init("115", STORAGE_ID, param);

        assertEquals("rt-db", only(REFRESH).form("refresh_token"));
        assertEquals("at-3", RefreshTokenCacheBO.getRefreshTokenInfo(STORAGE_ID).getData().getAccessToken());
    }

    @Test
    @DisplayName("销毁后目录 ID 重新按路径获取")
    void destroy_clearsDirectoryIds() {
        docsTree();
        backend.on("POST", FOLDER_ADD, "{\"state\":true,\"data\":{\"file_id\":\"n\"}}");
        service.newFolder("/docs", "one");
        service.destroy();
        service.newFolder("/docs", "two");
        assertEquals(2, backend.requestsTo(GET_INFO).size());
    }

    /**
     * 用户根目录由真实的 {@link UserStorageRootPathResolver} 按当前用户的存储源授权解析。
     */
    @Nested
    @DisplayName("按用户根目录访问")
    class UserView {

        private static final int USER_ID = 7;

        @Mock
        private UserStorageSourceService userStorageSourceService;

        @Mock
        private StorageSourceService storageSourceService;

        private Object previousUrlUtilsConfigService;

        @BeforeEach
        void setUpUserView() {
            rootIoScope.close();
            // 存储源 basePath 为 /base，其下 /docs/a.txt 与 /u/docs/a.txt 是两个不同文件
            children.put("0", List.of(folder("b1", "base")));
            children.put("b1", List.of(folder("d1", "docs"), folder("u1", "u")));
            children.put("d1", List.of(file("f1", "a.txt", "pc1", 1)));
            children.put("u1", List.of(folder("ud1", "docs")));
            children.put("ud1", List.of(file("f2", "a.txt", "pc2", 1)));
            ReflectionTestUtils.setField(param, "basePath", "/base");
            ReflectionTestUtils.setField(service, "userStorageSourceService", userStorageSourceService);
            ReflectionTestUtils.setField(service, "userStorageRootPathResolver", new UserStorageRootPathResolver());
            ReflectionTestUtils.setField(service, "storageSourceService", storageSourceService);
            // 连接测试通过后存储源才按当前用户解析根目录
            service.testConnection();

            previousUrlUtilsConfigService = ReflectionTestUtils.getField(ProxyDownloadUrlUtils.class, "systemConfigService");
            ReflectionTestUtils.setField(ProxyDownloadUrlUtils.class, "systemConfigService", systemConfigService);
        }

        @AfterEach
        void tearDownUserView() {
            ReflectionTestUtils.setField(ProxyDownloadUrlUtils.class, "systemConfigService", previousUrlUtilsConfigService);
        }

        private void userRoot(String rootPath) {
            UserStorageSource permission = new UserStorageSource();
            permission.setRootPath(rootPath);
            when(userStorageSourceService.getByUserIdAndStorageId(USER_ID, STORAGE_ID)).thenReturn(permission);
        }

        @ParameterizedTest(name = "用户根目录 {0}")
        @ValueSource(strings = {"/", "/u"})
        @DisplayName("文件详情的代理下载地址与目录列表中同一文件的地址一致")
        void getFileItem_proxyUrlMatchesFileList(String rootPath) {
            ReflectionTestUtils.setField(param, "enableProxyDownload", true);
            userRoot(rootPath);
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.test");
            when(systemConfigService.getAesHexKeyOrGenerate()).thenReturn("00112233445566778899aabbccddeeff");
            when(storageSourceService.findStorageKeyById(STORAGE_ID)).thenReturn("115");

            List<FileItemResult> listed = UserExecutionContext.runAs(USER_ID, () -> {
                try {
                    return service.fileList("/docs");
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            FileItemResult item = UserExecutionContext.runAs(USER_ID, () -> service.getFileItem("/docs/a.txt"));

            assertEquals(URI.create(listed.getFirst().getUrl()).getRawPath(), URI.create(item.getUrl()).getRawPath());
        }

        @Test
        @DisplayName("非代理模式按含用户根的路径取下载地址后，用户视角下不存在的同名路径仍按不存在处理")
        void getDownloadUrl_nonProxy_usesAbsoluteUserPath() {
            userRoot("/u");
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.test");

            UserExecutionContext.runAs(USER_ID, () -> {
                assertEquals("https://zfile.test/open115/url/" + STORAGE_ID + "/pc2", service.getDownloadUrl("/u/docs/a.txt"));
                // 用户根 /u 视角下的 /u/docs/a.txt 对应 /base/u/u/docs/a.txt，该路径不存在
                assertThrows(NotFoundAccessException.class, () -> service.getFileItem("/u/docs/a.txt"));
                return null;
            });
        }

    }

}