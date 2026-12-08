package im.zhaojun.zfile.module.storage.service.impl;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.module.storage.constant.StorageConfigConstant;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.model.bo.RefreshTokenCacheBO;
import im.zhaojun.zfile.module.storage.model.dto.RefreshTokenInfoDTO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.BaiduNetdiskParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.ProxyDownloadLimitResolver;
import im.zhaojun.zfile.module.storage.service.StorageSourceConfigService;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend.Recorded;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend.Reply;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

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
@DisplayName("百度网盘存储 Service 业务流程")
class BaiduNetdiskServiceImplFlowTest {

    private static final String FILE_API = "https://pan.baidu.com/rest/2.0/xpan/file";

    private static final String MULTIMEDIA_API = "https://pan.baidu.com/rest/2.0/xpan/multimedia";

    private static final String TOKEN_API = "https://openapi.baidu.com/oauth/2.0/token";

    private static final String DLINK = "https://d.pcs.test/file/abc?fid=1";

    private static final int STORAGE_ID = 91151;

    @Mock
    private StorageSourceConfigService storageSourceConfigService;

    @Mock
    private ProxyDownloadLimitResolver proxyDownloadLimitResolver;

    private ScriptedHttpBackend backend;

    private BaiduNetdiskServiceImpl service;

    private BaiduNetdiskParam param;

    private StorageContextFlag.Scope rootIoScope;

    private StorageContextFlag.Scope rootBrowseScope;

    /**
     * 目录绝对路径到其条目 JSON 的映射，模拟 list 接口；未登记的目录返回 errno -9。
     */
    private final Map<String, List<String>> dirs = new HashMap<>();

    @BeforeEach
    void setUp() {
        backend = new ScriptedHttpBackend();
        backend.on("GET", FILE_API, this::fileApi);
        backend.on("POST", FILE_API, this::fileApi);

        param = new BaiduNetdiskParam();
        ReflectionTestUtils.setField(param, "appKey", "ak");
        ReflectionTestUtils.setField(param, "secretKey", "sk");
        ReflectionTestUtils.setField(param, "basePath", "/");
        ReflectionTestUtils.setField(param, "accessToken", "at-1");
        ReflectionTestUtils.setField(param, "refreshToken", "rt-1");
        ReflectionTestUtils.setField(param, "refreshTokenExpiredAt", (int) (System.currentTimeMillis() / 1000) + 86400);

        service = new BaiduNetdiskServiceImpl();
        ReflectionTestUtils.setField(service, "restClientManager", backend.restClientManager());
        ReflectionTestUtils.setField(service, "storageSourceConfigService", storageSourceConfigService);
        ReflectionTestUtils.setField(service, "proxyDownloadLimitResolver", proxyDownloadLimitResolver);
        service.init("baidu", STORAGE_ID, param);
        rootIoScope = StorageContextFlag.ROOT_IO.enter();
        rootBrowseScope = StorageContextFlag.ROOT_BROWSE.enter();
    }

    @AfterEach
    void tearDown() {
        rootBrowseScope.close();
        rootIoScope.close();
        RefreshTokenCacheBO.removeRefreshTokenInfo(STORAGE_ID);
    }

    private static String file(long fsId, String name, long size) {
        return "{\"fs_id\":" + fsId + ",\"server_filename\":\"" + name + "\",\"isdir\":0,\"size\":" + size
                + ",\"server_mtime\":1700000000}";
    }

    private static String dir(long fsId, String name) {
        return "{\"fs_id\":" + fsId + ",\"server_filename\":\"" + name + "\",\"isdir\":1,\"server_mtime\":1700000000}";
    }

    /**
     * 按 method（filemanager 时为 method:opera）覆盖 file 接口的响应。
     */
    private final Map<String, Reply> overrides = new HashMap<>();

    private Reply fileApi(Recorded request) {
        String method = request.query("method");
        String key = "filemanager".equals(method) ? method + ":" + request.query("opera") : method;
        if (overrides.containsKey(key)) {
            return overrides.get(key);
        }
        if ("list".equals(method)) {
            List<String> all = dirs.get(request.query("dir"));
            if (all == null) {
                return Reply.ok("{\"errno\":-9}");
            }
            int start = Integer.parseInt(request.query("start"));
            int limit = Integer.parseInt(request.query("limit"));
            List<String> page = all.subList(Math.min(start, all.size()), Math.min(start + limit, all.size()));
            return Reply.ok("{\"errno\":0,\"list\":[" + String.join(",", page) + "]}");
        }
        return Reply.ok("{\"errno\":0,\"info\":[]}");
    }

    private List<Recorded> calls(String method) {
        return backend.requestsTo(FILE_API).stream().filter(r -> method.equals(r.query("method"))).toList();
    }

    private Recorded fileManagerCall(String opera) {
        List<Recorded> matched = calls("filemanager").stream().filter(r -> opera.equals(r.query("opera"))).toList();
        assertEquals(1, matched.size(), "filemanager " + opera + " 调用次数");
        return matched.get(0);
    }

    private void docsWithFile() {
        dirs.put("/docs", List.of(file(123, "a.txt", 10), dir(7, "sub")));
    }

    private void stubDownload(String body) {
        backend.on("GET", MULTIMEDIA_API, "{\"errno\":0,\"list\":[{\"dlink\":\"" + DLINK + "\"}]}");
        backend.on("GET", "https://d.pcs.test/file/abc", body);
    }

    private ScriptedHttpBackend.Recorded onlyDownloadRequest() {
        List<Recorded> list = backend.requestsTo("https://d.pcs.test/file/abc");
        assertEquals(1, list.size());
        return list.get(0);
    }

    private String download(String path) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.consumeDownloadStream(path, in -> in.transferTo(out));
        return out.toString();
    }

    private void expireToken() {
        RefreshTokenCacheBO.putRefreshTokenInfo(STORAGE_ID, RefreshTokenCacheBO.RefreshTokenInfo.success(
                RefreshTokenInfoDTO.success("stale", "rt-1", (int) (System.currentTimeMillis() / 1000) + 60)));
    }

    private static StorageSourceConfig config(String name, String value) {
        StorageSourceConfig config = new StorageSourceConfig();
        config.setName(name);
        config.setValue(value);
        return config;
    }

    private void stubRefreshTokenConfig() {
        when(storageSourceConfigService.findByStorageIdAndName(STORAGE_ID, StorageConfigConstant.REFRESH_TOKEN_KEY))
                .thenReturn(config(StorageConfigConstant.REFRESH_TOKEN_KEY, "rt-db"));
    }

    @Test
    @DisplayName("非 2xx 响应携带 errno 时优先按 errno 翻译（频控）")
    void httpErrorWithErrno_isTranslatedByErrno() {
        overrides.put("list", new Reply(429, "{\"errno\":31034}"));

        BizException e = assertThrows(BizException.class, () -> service.fileList("/"));

        assertTrue(e.getMessage().contains("31034"), e.getMessage());
    }

    @Test
    @DisplayName("非 2xx 且无 errno 时保留状态码与响应摘要")
    void httpErrorWithoutErrno_keepsStatusAndBody() {
        overrides.put("list", new Reply(500, "{\"error\":\"down\"}"));

        SystemException e = assertThrows(SystemException.class, () -> service.fileList("/"));

        assertTrue(e.getMessage().contains("状态码: 500"), e.getMessage());
    }

    @Test
    @DisplayName("非 2xx 且响应体不是 JSON 时仍抛出带状态码的系统异常")
    void httpErrorWithNonJsonBody_keepsStatus() {
        overrides.put("list", new Reply(502, "<html>Bad Gateway</html>"));

        SystemException e = assertThrows(SystemException.class, () -> service.fileList("/"));

        assertTrue(e.getMessage().contains("502"), e.getMessage());
        assertNotNull(e.getCause());
    }

    @Test
    @DisplayName("2xx 响应体不是合法 JSON 时抛出系统异常并保留解析失败原因")
    void invalidJsonBody_keepsParseCause() {
        overrides.put("list", new Reply(200, "<html>gateway</html>"));

        SystemException e = assertThrows(SystemException.class, () -> service.fileList("/"));

        assertTrue(e.getMessage().contains("响应体解析失败"), e.getMessage());
        assertNotNull(e.getCause());
    }

    @Test
    @DisplayName("2xx 响应体为空时抛出响应解析失败")
    void emptyBody_throwsParseFailure() {
        overrides.put("list", new Reply(200, ""));

        SystemException e = assertThrows(SystemException.class, () -> service.fileList("/"));

        assertTrue(e.getMessage().contains("响应体解析失败"), e.getMessage());
    }

    @Test
    @DisplayName("查询根路径直接返回根文件夹且不发起请求")
    void getFileItem_root_noRequest() {
        FileItemResult root = service.getFileItem("//");

        assertEquals(FileTypeEnum.FOLDER, root.getType());
        assertEquals("/", root.getPath());
        assertEquals("", root.getName());
        assertTrue(backend.requests().isEmpty());
    }

    @Test
    @DisplayName("查询文件在父目录后续分页中精确匹配文件名")
    void getFileItem_findsItemOnLaterPage() {
        List<String> many = new ArrayList<>();
        for (int i = 0; i < BaiduNetdiskServiceImpl.FILE_LIST_LIMIT; i++) {
            many.add(file(1000 + i, "f" + i + ".bin", 1));
        }
        many.add(file(55, "A.txt", 3));
        many.add(file(56, "a.txt", 4));
        dirs.put("/docs", many);

        FileItemResult item = service.getFileItem("/docs/a.txt");

        assertEquals(4L, item.getSize());
        assertEquals("/docs", item.getPath());
        assertEquals(List.of("0", "1000"), calls("list").stream().map(r -> r.query("start")).toList());
    }

    @Test
    @DisplayName("查询不存在的文件、或其父目录不存在时返回 null")
    void getFileItem_missingFileOrParent_returnsNull() {
        docsWithFile();

        assertNull(service.getFileItem("/docs/none.txt"));
        assertNull(service.getFileItem("/ghost/a.txt"));
    }

    @Test
    @DisplayName("新建文件夹以 create 接口提交目录标记，路径含基路径")
    void newFolder_postsCreate() {
        ReflectionTestUtils.setField(param, "basePath", "/base");

        assertTrue(service.newFolder("/docs", "n"));

        Recorded create = calls("create").get(0);
        assertEquals("POST", create.method().name());
        assertEquals("/base/docs/n", create.form("path"));
        assertEquals("1", create.form("isdir"));
        assertEquals("0", create.form("size"));
        assertEquals("0", create.form("rtype"));
        assertEquals("at-1", create.query("access_token"));
    }

    @ParameterizedTest
    @CsvSource({"255,true", "256,false"})
    @DisplayName("文件夹名称最长 255 个字符")
    void newFolder_nameLengthLimit(int length, boolean allowed) {
        String name = "x".repeat(length);

        if (allowed) {
            assertTrue(service.newFolder("/", name));
        } else {
            BizException e = assertThrows(BizException.class, () -> service.newFolder("/", name));
            assertEquals(ErrorCode.BIZ_FOLDER_NAME_TOO_LONG.getCode(), e.getCode());
            assertTrue(backend.requests().isEmpty());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("删除文件与文件夹都以 delete 操作提交完整路径且不带冲突策略")
    void delete_postsFullPathWithoutOndup(boolean folder) {
        assertTrue(folder ? service.deleteFolder("/docs", "x") : service.deleteFile("/docs", "x"));

        Recorded delete = fileManagerCall("delete");
        assertEquals("[\"/docs/x\"]", delete.form("filelist"));
        assertEquals("0", delete.form("async"));
        assertNull(delete.form("ondup"));
    }

    @Test
    @DisplayName("filemanager 逐文件 errno 非 0 时按错误码翻译，即使外层 errno 为 0")
    void fileManager_perItemErrno_isTranslated() {
        overrides.put("filemanager:delete", Reply.ok("{\"errno\":0,\"info\":[{\"errno\":-9,\"path\":\"/docs/x\"}]}"));

        assertThrows(NotFoundAccessException.class, () -> service.deleteFile("/docs", "x"));
    }

    @ParameterizedTest
    @CsvSource({"a.txt,a.txt", "b.txt,b.txt", "'',a.txt"})
    @DisplayName("复制/移动文件的新名称取目标名称，为空时沿用原名；目标目录含基路径")
    void copyMoveFile_filelistStructure(String targetName, String expectedNewName) {
        ReflectionTestUtils.setField(param, "basePath", "/base");

        service.copyFile("/docs", "a.txt", "/archive", targetName);
        service.moveFile("/docs", "a.txt", "/archive", targetName);

        for (String opera : List.of("copy", "move")) {
            Recorded call = fileManagerCall(opera);
            assertEquals("[{\"path\":\"/base/docs/a.txt\",\"dest\":\"/base/archive\",\"newname\":\"" + expectedNewName + "\"}]",
                    call.form("filelist"));
            assertEquals("fail", call.form("ondup"));
            assertEquals("0", call.form("async"));
        }
    }

    @Test
    @DisplayName("复制/移动文件夹与文件使用同一 filemanager 结构")
    void copyMoveFolder_filelistStructure() {
        service.copyFolder("/docs", "sub", "/archive", null);
        service.moveFolder("/docs", "sub", "/archive", "sub2");

        assertEquals("[{\"path\":\"/docs/sub\",\"dest\":\"/archive\",\"newname\":\"sub\"}]",
                fileManagerCall("copy").form("filelist"));
        assertEquals("[{\"path\":\"/docs/sub\",\"dest\":\"/archive\",\"newname\":\"sub2\"}]",
                fileManagerCall("move").form("filelist"));
    }

    @Test
    @DisplayName("目标已存在 (errno -8) 时复制失败并提示已存在")
    void copy_conflict_isTranslated() {
        overrides.put("filemanager:copy", Reply.ok("{\"errno\":0,\"info\":[{\"errno\":-8,\"path\":\"/archive/a.txt\"}]}"));

        BizException e = assertThrows(BizException.class, () -> service.copyFile("/docs", "a.txt", "/archive", "a.txt"));

        assertTrue(e.getMessage().contains("已存在"), e.getMessage());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("重命名以 rename 操作提交纯新文件名")
    void rename_postsPlainNewName(boolean folder) {
        assertTrue(folder ? service.renameFolder("/docs", "x", "y") : service.renameFile("/docs", "x", "y"));

        Recorded rename = fileManagerCall("rename");
        assertEquals("[{\"path\":\"/docs/x\",\"newname\":\"y\"}]", rename.form("filelist"));
        assertEquals("fail", rename.form("ondup"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("重命名名称最长 255 个字符，文件与文件夹规则一致")
    void rename_nameTooLong_rejectedBeforeAnyRequest(boolean folder) {
        String tooLong = "n".repeat(256);

        BizException e = assertThrows(BizException.class, () -> {
            if (folder) {
                service.renameFolder("/docs", "x", tooLong);
            } else {
                service.renameFile("/docs", "x", tooLong);
            }
        });

        assertEquals(ErrorCode.BIZ_FOLDER_NAME_TOO_LONG.getCode(), e.getCode());
        assertTrue(backend.requests().isEmpty());
    }

    @Test
    @DisplayName("流式下载：定位 fs_id、取 dlink、带令牌与专用 UA 下载，响应体交给消费者")
    void consumeDownloadStream_resolvesDlinkAndStreams() {
        docsWithFile();
        stubDownload("payload");

        assertEquals("payload", download("/docs/a.txt"));

        Recorded meta = backend.requestsTo(MULTIMEDIA_API).get(0);
        assertEquals("filemetas", meta.query("method"));
        assertEquals("[123]", meta.query("fsids"));
        assertEquals("1", meta.query("dlink"));
        Recorded dl = onlyDownloadRequest();
        assertEquals("1", dl.query("fid"));
        assertEquals("at-1", dl.query("access_token"));
        assertEquals("pan.baidu.com", dl.headers().getFirst("User-Agent"));
    }

    @Test
    @DisplayName("dlink 在缓存期内复用，删除文件后失效并重新解析")
    void consumeDownloadStream_dlinkCachedUntilFileDeleted() {
        docsWithFile();
        stubDownload("payload");

        download("/docs/a.txt");
        download("/docs/a.txt");
        assertEquals(1, backend.requestsTo(MULTIMEDIA_API).size());
        service.deleteFile("/docs", "a.txt");
        download("/docs/a.txt");

        assertEquals(2, backend.requestsTo(MULTIMEDIA_API).size());
    }

    @Test
    @DisplayName("移动文件夹清空全部 dlink 缓存，移动文件仅使该文件失效")
    void dlinkCache_invalidationScope() {
        dirs.put("/docs", List.of(file(123, "a.txt", 10), file(124, "b.txt", 10)));
        stubDownload("payload");
        download("/docs/a.txt");
        download("/docs/b.txt");
        assertEquals(2, backend.requestsTo(MULTIMEDIA_API).size());

        service.moveFile("/docs", "a.txt", "/archive", "a.txt");
        download("/docs/b.txt");
        assertEquals(2, backend.requestsTo(MULTIMEDIA_API).size());

        service.moveFolder("/docs", "sub", "/archive", "sub");
        download("/docs/b.txt");
        assertEquals(3, backend.requestsTo(MULTIMEDIA_API).size());
    }

    @ParameterizedTest
    @CsvSource({"missing.txt", "sub"})
    @DisplayName("下载不存在的文件或目录时抛出文件不存在且不请求 dlink")
    void consumeDownloadStream_missingOrDirectory_throwsNotFound(String name) {
        docsWithFile();

        assertThrows(NotFoundAccessException.class, () -> download("/docs/" + name));

        assertTrue(backend.requestsTo(MULTIMEDIA_API).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"errno\":0,\"list\":[]}", "{\"errno\":0,\"list\":[{\"dlink\":null}]}", "{\"errno\":0}"})
    @DisplayName("filemetas 未返回 dlink 时抛出文件不存在")
    void consumeDownloadStream_noDlink_throwsNotFound(String body) {
        docsWithFile();
        backend.on("GET", MULTIMEDIA_API, body);

        assertThrows(NotFoundAccessException.class, () -> download("/docs/a.txt"));
    }

    @Test
    @DisplayName("按区间读取：dlink 只解析一次，每次读取带 Range 请求 dlink")
    void openRangeReader_readsRangesFromDlink() throws Exception {
        docsWithFile();
        backend.on("GET", MULTIMEDIA_API, "{\"errno\":0,\"list\":[{\"dlink\":\"" + DLINK + "\"}]}");
        backend.on("GET", "https://d.pcs.test/file/abc", request -> Reply.range(request, "0123456789"));
        byte[] buffer = new byte[4];

        try (var reader = service.openRangeReader("/docs/a.txt")) {
            assertEquals(3, reader.read(2, buffer, 0, 3));
            assertEquals("234", new String(buffer, 0, 3, StandardCharsets.UTF_8));
            assertEquals(2, reader.read(8, buffer, 0, 4));
            assertEquals("89", new String(buffer, 0, 2, StandardCharsets.UTF_8));
        }

        assertEquals(1, backend.requestsTo(MULTIMEDIA_API).size());
        List<Recorded> reads = backend.requestsTo("https://d.pcs.test/file/abc");
        assertEquals(List.of("bytes=2-4", "bytes=8-11"),
                reads.stream().map(r -> r.headers().getFirst("Range")).toList());
    }

    @Test
    @DisplayName("dlink 返回非 2xx 时流式下载抛出带状态码与响应摘要的异常")
    void consumeDownloadStream_upstreamError_throws() {
        docsWithFile();
        backend.on("GET", MULTIMEDIA_API, "{\"errno\":0,\"list\":[{\"dlink\":\"" + DLINK + "\"}]}");
        backend.on("GET", "https://d.pcs.test/file/abc", _ -> new Reply(403, "errno 31326"));

        SystemException e = assertThrows(SystemException.class, () -> download("/docs/a.txt"));

        assertTrue(e.getMessage().contains("HTTP 状态码: 403"), e.getMessage());
        assertTrue(e.getMessage().contains("31326"), e.getMessage());
    }

    @Test
    @DisplayName("令牌临近过期时用数据库刷新令牌换新令牌，业务请求使用新令牌并持久化")
    void expiredToken_refreshesAndPersists() throws Exception {
        expireToken();
        dirs.put("/", List.of());
        stubRefreshTokenConfig();
        when(storageSourceConfigService.findByStorageIdAndName(STORAGE_ID, StorageConfigConstant.ACCESS_TOKEN_KEY))
                .thenReturn(config(StorageConfigConstant.ACCESS_TOKEN_KEY, "old"));
        when(storageSourceConfigService.findByStorageIdAndName(STORAGE_ID, StorageConfigConstant.REFRESH_TOKEN_EXPIRED_AT_KEY))
                .thenReturn(config(StorageConfigConstant.REFRESH_TOKEN_EXPIRED_AT_KEY, "0"));
        backend.on("GET", TOKEN_API, "{\"access_token\":\"at-2\",\"refresh_token\":\"rt-2\",\"expires_in\":2592000}");

        service.fileList("/");

        Recorded refresh = backend.requestsTo(TOKEN_API).get(0);
        assertEquals("refresh_token", refresh.query("grant_type"));
        assertEquals("rt-db", refresh.query("refresh_token"));
        assertEquals("ak", refresh.query("client_id"));
        assertEquals("sk", refresh.query("client_secret"));
        assertNull(refresh.query("access_token"));
        assertEquals("pan.baidu.com", refresh.headers().getFirst("User-Agent"));
        assertEquals("at-2", calls("list").get(0).query("access_token"));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<StorageSourceConfig>> saved = ArgumentCaptor.forClass(List.class);
        verify(storageSourceConfigService).updateBatch(eq(STORAGE_ID), saved.capture());
        Map<String, String> values = new HashMap<>();
        saved.getValue().forEach(c -> values.put(c.getName(), c.getValue()));
        assertEquals("at-2", values.get(StorageConfigConstant.ACCESS_TOKEN_KEY));
        assertEquals("rt-2", values.get(StorageConfigConstant.REFRESH_TOKEN_KEY));
        long expiredAt = Long.parseLong(values.get(StorageConfigConstant.REFRESH_TOKEN_EXPIRED_AT_KEY));
        assertTrue(Math.abs(expiredAt - (System.currentTimeMillis() / 1000 + 2592000)) < 120);
    }

    @Test
    @DisplayName("令牌响应未返回 expires_in 时按百度公布的 30 天有效期计算到期时间")
    void expiredToken_refreshWithoutExpiresIn_expiresInThirtyDays() throws Exception {
        expireToken();
        dirs.put("/", List.of());
        stubRefreshTokenConfig();
        StorageSourceConfig expiredAtConfig = config(StorageConfigConstant.REFRESH_TOKEN_EXPIRED_AT_KEY, "0");
        when(storageSourceConfigService.findByStorageIdAndName(STORAGE_ID, StorageConfigConstant.ACCESS_TOKEN_KEY))
                .thenReturn(config(StorageConfigConstant.ACCESS_TOKEN_KEY, "old"));
        when(storageSourceConfigService.findByStorageIdAndName(STORAGE_ID, StorageConfigConstant.REFRESH_TOKEN_EXPIRED_AT_KEY))
                .thenReturn(expiredAtConfig);
        backend.on("GET", TOKEN_API, "{\"access_token\":\"at-2\",\"refresh_token\":\"rt-2\"}");

        long before = System.currentTimeMillis() / 1000;
        service.fileList("/");
        long after = System.currentTimeMillis() / 1000;

        long expiredAt = Long.parseLong(expiredAtConfig.getValue());
        assertTrue(expiredAt >= before + 30 * 24 * 3600 && expiredAt <= after + 30 * 24 * 3600, expiredAtConfig.getValue());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "200|{\"error\":\"invalid_grant\"}|刷新令牌失败: invalid_grant",
            "400|{\"error\":\"expired_token\",\"error_description\":\"refresh token has been used\"}|刷新令牌失败: expired_token (refresh token has been used)",
            "400|gateway busy|statusCode: 400, responseBody: 非 JSON 响应, length=12, preview=gateway busy"})
    @DisplayName("刷新令牌被拒绝时业务请求失败并在缓存记录失败原因")
    void expiredToken_refreshRejected_recordsFailure(int status, String body, String expectedMessage) {
        expireToken();
        stubRefreshTokenConfig();
        backend.on("GET", TOKEN_API, _ -> new Reply(status, body));

        assertThrows(SystemException.class, () -> service.fileList("/"));

        RefreshTokenCacheBO.RefreshTokenInfo info = RefreshTokenCacheBO.getRefreshTokenInfo(STORAGE_ID);
        assertFalse(info.isSuccess());
        assertTrue(info.getMsg().startsWith("AccessToken 刷新失败: "), info.getMsg());
        assertTrue(info.getMsg().contains(expectedMessage), info.getMsg());
        assertTrue(calls("list").isEmpty());
    }

    @Test
    @DisplayName("上传空文件（声明大小为 0）被拒绝，不发起请求")
    void uploadFile_declaredEmpty_rejectedWithoutRequest() {
        ByteArrayInputStream in = new ByteArrayInputStream(new byte[0]);

        BizException e = assertThrows(BizException.class, () -> service.uploadFile("/docs/a.txt", in, 0L));

        assertTrue(e.getMessage().contains("/docs/a.txt"), e.getMessage());
        assertTrue(backend.requests().isEmpty());
    }

    @Test
    @DisplayName("未声明大小但读出内容为空时同样拒绝上传，输入流保持打开")
    void uploadFile_actuallyEmpty_rejectedAndLeavesStreamOpen() {
        AtomicBoolean closed = new AtomicBoolean();
        ByteArrayInputStream in = new ByteArrayInputStream(new byte[0]) {
            @Override
            public void close() {
                closed.set(true);
            }
        };

        assertThrows(BizException.class, () -> service.uploadFile("/docs/a.txt", in, null));

        assertFalse(closed.get());
        assertTrue(backend.requests().isEmpty());
    }

    @Test
    @DisplayName("下载地址是否永久取决于是否需要代理签名或用户级限速")
    void isDownloadUrlPermanent_followsSignatureRequirement() {
        when(proxyDownloadLimitResolver.hasCustomLimitConfig(STORAGE_ID)).thenReturn(false, true);

        assertTrue(service.isDownloadUrlPermanent());
        assertFalse(service.isDownloadUrlPermanent());
    }

    @Test
    @DisplayName("私有签名下载地址非永久")
    void isDownloadUrlPermanent_privateSignature() {
        ReflectionTestUtils.setField(param, "proxyPrivate", true);

        assertFalse(service.isDownloadUrlPermanent());
    }

}