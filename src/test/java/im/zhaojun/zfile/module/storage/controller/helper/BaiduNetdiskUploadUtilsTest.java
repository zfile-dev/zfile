package im.zhaojun.zfile.module.storage.controller.helper;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupportTestHook;
import im.zhaojun.zfile.module.storage.support.BaiduNetdiskApiSupport;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend.Recorded;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend.Reply;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("百度网盘上传工具")
class BaiduNetdiskUploadUtilsTest {

    private final ObjectMapper objectMapper = JsonMapper.builderWithJackson2Defaults().build();

    @TempDir
    Path tempDir;

    /**
     * 生成确定性测试字节序列.
     */
    private byte[] deterministicBytes(int length) {
        byte[] bytes = new byte[length];
        for (int i = 0; i < length; i++) {
            bytes[i] = (byte) ((i * 31 + 7) % 251);
        }
        return bytes;
    }

    private File writeTempFile(byte[] data) throws IOException {
        Path file = tempDir.resolve("upload-" + data.length + ".bin");
        Files.write(file, data);
        return file.toFile();
    }

    private String md5Hex(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Nested
    @DisplayName("分片大小选择")
    class SliceSizeTest {

        @Test
        @DisplayName("普通用户(0)与未知会员类型固定 4MB")
        void getSliceSizeByVipType_normalUser() {
            assertEquals(BaiduNetdiskUploadUtils.SLICE_SIZE_4MB, BaiduNetdiskUploadUtils.getSliceSizeByVipType(0));
            assertEquals(BaiduNetdiskUploadUtils.SLICE_SIZE_4MB, BaiduNetdiskUploadUtils.getSliceSizeByVipType(null));
            assertEquals(BaiduNetdiskUploadUtils.SLICE_SIZE_4MB, BaiduNetdiskUploadUtils.getSliceSizeByVipType(9));
        }

        @Test
        @DisplayName("普通会员(1)为 16MB")
        void getSliceSizeByVipType_vip() {
            assertEquals(BaiduNetdiskUploadUtils.SLICE_SIZE_16MB, BaiduNetdiskUploadUtils.getSliceSizeByVipType(1));
        }

        @Test
        @DisplayName("超级会员(2)为 32MB")
        void getSliceSizeByVipType_superVip() {
            assertEquals(BaiduNetdiskUploadUtils.SLICE_SIZE_32MB, BaiduNetdiskUploadUtils.getSliceSizeByVipType(2));
        }

    }

    @Nested
    @DisplayName("上传摘要计算")
    class DigestTest {

        @Test
        @DisplayName("小于一个分片的文件: 单分片且分片 md5 即整文件 md5")
        void calculateDigest_smallerThanOneSlice() throws IOException {
            byte[] data = deterministicBytes(1024);
            File file = writeTempFile(data);

            BaiduNetdiskUploadUtils.UploadDigest digest =
                    BaiduNetdiskUploadUtils.calculateDigest(file, BaiduNetdiskUploadUtils.SLICE_SIZE_4MB);

            String expectedMd5 = md5Hex(data);
            assertEquals(List.of(expectedMd5), digest.blockList());
            assertEquals(expectedMd5, digest.contentMd5());
            // 文件不足 256KB 时 slice-md5 即整文件 md5
            assertEquals(expectedMd5, digest.sliceMd5());
        }

        @Test
        @DisplayName("跨分片文件: 各分片 md5 按边界切割且整文件 md5 正确")
        void calculateDigest_crossSliceBoundary() throws IOException {
            // 2.5 个分片(分片大小 1KB): 1024 + 1024 + 512
            byte[] data = deterministicBytes(2560);
            File file = writeTempFile(data);

            BaiduNetdiskUploadUtils.UploadDigest digest = BaiduNetdiskUploadUtils.calculateDigest(file, 1024);

            assertEquals(List.of(
                    md5Hex(Arrays.copyOfRange(data, 0, 1024)),
                    md5Hex(Arrays.copyOfRange(data, 1024, 2048)),
                    md5Hex(Arrays.copyOfRange(data, 2048, 2560))
            ), digest.blockList());
            assertEquals(md5Hex(data), digest.contentMd5());
        }

        @Test
        @DisplayName("文件大小恰为分片整数倍: 不产生空尾片")
        void calculateDigest_exactMultipleOfSliceSize() throws IOException {
            byte[] data = deterministicBytes(2048);
            File file = writeTempFile(data);

            BaiduNetdiskUploadUtils.UploadDigest digest = BaiduNetdiskUploadUtils.calculateDigest(file, 1024);

            assertEquals(List.of(
                    md5Hex(Arrays.copyOfRange(data, 0, 1024)),
                    md5Hex(Arrays.copyOfRange(data, 1024, 2048))
            ), digest.blockList());
        }

        @Test
        @DisplayName("超过 256KB 的文件: slice-md5 仅取前 256KB")
        void calculateDigest_sliceMd5At256KBoundary() throws IOException {
            // 300KB 文件, 分片大小 1MB(单分片), slice-md5 应只覆盖前 256KB
            byte[] data = deterministicBytes(300 * 1024);
            File file = writeTempFile(data);

            BaiduNetdiskUploadUtils.UploadDigest digest =
                    BaiduNetdiskUploadUtils.calculateDigest(file, 1024 * 1024);

            String expectedSliceMd5 = md5Hex(Arrays.copyOfRange(data, 0, BaiduNetdiskUploadUtils.SLICE_MD5_BYTES));
            assertEquals(expectedSliceMd5, digest.sliceMd5());
            assertEquals(md5Hex(data), digest.contentMd5());
            assertNotEquals(digest.contentMd5(), digest.sliceMd5());
            assertEquals(1, digest.blockList().size());
        }

    }

    @Nested
    @DisplayName("待传分片序号解析")
    class PendingSeqListTest {

        @Test
        @DisplayName("正常返回待传序号列表")
        void parsePendingSeqList_normal() {
            ObjectNode response = objectMapper.createObjectNode();
            response.putArray("block_list").add(0).add(2);

            assertEquals(List.of(0, 2), BaiduNetdiskUploadUtils.parsePendingSeqList(response));
        }

        @Test
        @DisplayName("空数组等价于 [0]")
        void parsePendingSeqList_emptyArray() {
            ObjectNode response = objectMapper.createObjectNode();
            response.putArray("block_list");

            assertEquals(List.of(0), BaiduNetdiskUploadUtils.parsePendingSeqList(response));
        }

        @Test
        @DisplayName("缺失 block_list 字段时等价于 [0]")
        void parsePendingSeqList_missingField() {
            ObjectNode response = objectMapper.createObjectNode();

            assertEquals(List.of(0), BaiduNetdiskUploadUtils.parsePendingSeqList(response));
        }

    }

    @Nested
    @DisplayName("请求流程")
    class RequestFlowTest {

        private static final String FILE_API = "https://pan.baidu.com/rest/2.0/xpan/file";

        private static final String LOCATE_API = "https://d.pcs.baidu.com/rest/2.0/pcs/file";

        private static final String FALLBACK_SUPERFILE = "https://d.pcs.baidu.com/rest/2.0/pcs/superfile2";

        private static final String LOCATED_SUPERFILE = "https://c.pcs.test/rest/2.0/pcs/superfile2";

        private static final String REMOTE_PATH = "/apps/zfile/dir/a b.bin";

        @TempDir
        Path tempDir;

        private ScriptedHttpBackend backend;

        private RestClientSupportTestHook.Restore restore;

        private final List<String> precreateForms = new ArrayList<>();

        private Function<Recorded, Reply> precreateReply;

        private Function<Recorded, Reply> createReply;

        private Function<Recorded, Reply> locateReply;

        private Function<Recorded, Reply> superfileReply;

        @BeforeEach
        void setUp() {
            precreateReply = request -> Reply.ok("{\"errno\":0,\"return_type\":1,\"uploadid\":\"U1\",\"block_list\":[0]}");
            createReply = request -> Reply.ok("{\"errno\":0}");
            locateReply = request -> Reply.ok("{\"servers\":[{\"server\":\"https://c.pcs.test/\"}]}");
            superfileReply = request -> Reply.ok("{\"md5\":\"" + md5Hex(sliceContent(request)) + "\"}");
            backend = new ScriptedHttpBackend();
            backend.on("POST", FILE_API, request -> "precreate".equals(request.query("method"))
                    ? precreateReply.apply(request) : createReply.apply(request));
            backend.on("GET", LOCATE_API, request -> locateReply.apply(request));
            backend.on("POST", LOCATED_SUPERFILE, request -> superfileReply.apply(request));
            backend.on("POST", FALLBACK_SUPERFILE, request -> superfileReply.apply(request));
            restore = RestClientSupportTestHook.replaceManager(backend.restClientManager());
        }

        @AfterEach
        void tearDown() {
            restore.close();
        }

        /**
         * 默认的分片应答按请求体中的文件内容计算 md5，模拟百度对收到分片的回执。
         */
        private static byte[] sliceContent(Recorded request) {
            String body = request.body();
            int start = body.indexOf("\r\n\r\n") + 4;
            int end = body.lastIndexOf("\r\n--");
            return body.substring(start, end).getBytes(StandardCharsets.ISO_8859_1);
        }

        private static String md5Hex(byte[] data) {
            try {
                return HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(data));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }

        private File file(String content) throws Exception {
            return file(content.getBytes(StandardCharsets.ISO_8859_1));
        }

        private File file(byte[] content) throws Exception {
            Path path = tempDir.resolve("upload-" + System.nanoTime() + ".bin");
            Files.write(path, content);
            return path.toFile();
        }

        private static byte[] patterned(int length) {
            byte[] bytes = new byte[length];
            for (int i = 0; i < length; i++) {
                bytes[i] = (byte) ('a' + (i * 7 + i / 13) % 26);
            }
            return bytes;
        }


        @Test
        @DisplayName("秒传命中: 只发送携带整文件与前 256KB 摘要的 precreate，不再定位域名、传分片或合并")
        void rapidUpload_stopsAfterPrecreate() throws Exception {
            precreateReply = request -> Reply.ok("{\"errno\":0,\"return_type\":2}");
            byte[] content = "hello baidu".getBytes(StandardCharsets.UTF_8);

            BaiduNetdiskUploadUtils.uploadFile(file(content), REMOTE_PATH, 0, () -> "tok");

            assertEquals(1, backend.requests().size());
            Recorded precreate = backend.requests().getFirst();
            assertEquals("precreate", precreate.query("method"));
            assertEquals("tok", precreate.query("access_token"));
            assertEquals(BaiduNetdiskApiSupport.USER_AGENT, precreate.headers().getFirst(HttpHeaders.USER_AGENT));
            assertEquals(REMOTE_PATH, precreate.form("path"));
            assertEquals("11", precreate.form("size"));
            assertEquals("0", precreate.form("isdir"));
            assertEquals("1", precreate.form("autoinit"));
            assertEquals("3", precreate.form("rtype"));
            assertEquals("[\"" + md5Hex(content) + "\"]", precreate.form("block_list"));
            assertEquals(md5Hex(content), precreate.form("content-md5"));
            assertEquals(md5Hex(content), precreate.form("slice-md5"));
        }

        @Test
        @DisplayName("完整流程: 依次 precreate、locateupload、superfile2、create，create 复用 precreate 的参数与 uploadid")
        void fullUpload_stepsInOrderWithConsistentParameters() throws Exception {
            byte[] content = patterned(1000);
            AtomicInteger tokens = new AtomicInteger();

            BaiduNetdiskUploadUtils.uploadFile(file(content), REMOTE_PATH, 0, () -> "t" + tokens.incrementAndGet());

            List<Recorded> sent = backend.requests();
            assertEquals(4, sent.size());
            Recorded precreate = sent.get(0);
            Recorded locate = sent.get(1);
            Recorded slice = sent.get(2);
            Recorded create = sent.get(3);
            assertEquals("precreate", precreate.query("method"));
            assertEquals("locateupload", locate.query("method"));
            assertEquals("create", create.query("method"));
            assertEquals("t1", precreate.query("access_token"));
            assertEquals("t2", locate.query("access_token"));
            assertEquals("t3", slice.query("access_token"));
            assertEquals("t4", create.query("access_token"));

            assertEquals("250528", locate.query("appid"));
            assertEquals("2.0", locate.query("upload_version"));
            assertEquals(REMOTE_PATH, locate.query("path"));
            assertEquals("U1", locate.query("uploadid"));
            assertEquals(BaiduNetdiskApiSupport.USER_AGENT, locate.headers().getFirst(HttpHeaders.USER_AGENT));

            assertEquals("https://c.pcs.test/rest/2.0/pcs/superfile2", slice.endpoint());
            assertEquals("upload", slice.query("method"));
            assertEquals("tmpfile", slice.query("type"));
            assertEquals(REMOTE_PATH, slice.query("path"));
            assertEquals("U1", slice.query("uploadid"));
            assertEquals("0", slice.query("partseq"));
            assertTrue(slice.headers().getContentType().toString().startsWith("multipart/form-data"));
            assertTrue(slice.body().contains("name=\"file\""));
            assertEquals(new String(content, StandardCharsets.ISO_8859_1),
                    new String(sliceContent(slice), StandardCharsets.ISO_8859_1));

            assertEquals(precreate.form("path"), create.form("path"));
            assertEquals(precreate.form("size"), create.form("size"));
            assertEquals(precreate.form("isdir"), create.form("isdir"));
            assertEquals(precreate.form("rtype"), create.form("rtype"));
            assertEquals(precreate.form("block_list"), create.form("block_list"));
            assertEquals("U1", create.form("uploadid"));
        }

        @ParameterizedTest
        @CsvSource({"0,2", "null,2", "1,1", "2,1"})
        @DisplayName("分片大小随会员类型变化: 4MB+10 字节的文件在普通用户下为两片，会员下为一片")
        void sliceCount_followsVipType(String vipType, int expectedBlocks) throws Exception {
            byte[] content = patterned(4 * 1024 * 1024 + 10);
            precreateReply = request -> Reply.ok("{\"errno\":0,\"return_type\":2}");

            BaiduNetdiskUploadUtils.uploadFile(file(content), REMOTE_PATH, "null".equals(vipType) ? null : Integer.valueOf(vipType),
                    () -> "tok");

            String blockList = backend.requests().getFirst().form("block_list");
            assertEquals(expectedBlocks, blockList.split(",").length);
        }

        @Test
        @DisplayName("只上传 precreate 返回的待传分片，并且按返回顺序，内容取自对应偏移")
        void pendingSlices_uploadedInReturnedOrderFromTheirOffsets() throws Exception {
            byte[] content = patterned(4 * 1024 * 1024 + 10);
            byte[] tail = java.util.Arrays.copyOfRange(content, 4 * 1024 * 1024, content.length);
            precreateReply = request -> Reply.ok("{\"errno\":0,\"return_type\":1,\"uploadid\":\"U1\",\"block_list\":[1]}");

            BaiduNetdiskUploadUtils.uploadFile(file(content), REMOTE_PATH, 0, () -> "tok");

            List<Recorded> slices = backend.requestsTo(LOCATED_SUPERFILE);
            assertEquals(1, slices.size());
            assertEquals("1", slices.getFirst().query("partseq"));
            assertEquals(new String(tail, StandardCharsets.ISO_8859_1),
                    new String(sliceContent(slices.getFirst()), StandardCharsets.ISO_8859_1));
            List<String> blocks = List.of(backend.requests().getLast().form("block_list").replace("[", "").replace("]", "")
                    .replace("\"", "").split(","));
            assertEquals(List.of(md5Hex(java.util.Arrays.copyOf(content, 4 * 1024 * 1024)), md5Hex(tail)), blocks);
        }

        @Test
        @DisplayName("precreate 未返回 block_list 时上传第 0 片")
        void missingBlockList_uploadsFirstSlice() throws Exception {
            precreateReply = request -> Reply.ok("{\"errno\":0,\"return_type\":1,\"uploadid\":\"U1\"}");

            BaiduNetdiskUploadUtils.uploadFile(file("abc"), REMOTE_PATH, 0, () -> "tok");

            assertEquals("0", backend.requestsTo(LOCATED_SUPERFILE).getFirst().query("partseq"));
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "{\"servers\":[{\"server\":\"http://insecure.test\"}]}",
                "{\"servers\":[]}",
                "{\"servers\":\"x\"}",
                "{\"error_code\":31001}",
                "[]",
                ""
        })
        @DisplayName("locateupload 没有可用的 https 服务器时回退默认上传域名")
        void locateWithoutHttpsServer_fallsBackToDefaultDomain(String body) throws Exception {
            locateReply = request -> Reply.ok(body);

            BaiduNetdiskUploadUtils.uploadFile(file("abc"), REMOTE_PATH, 0, () -> "tok");

            assertEquals(1, backend.requestsTo(FALLBACK_SUPERFILE).size());
            assertTrue(backend.requestsTo(LOCATED_SUPERFILE).isEmpty());
        }

        @Test
        @DisplayName("locateupload 请求失败(HTTP 500)时回退默认上传域名并继续完成上传")
        void locateHttpError_fallsBackToDefaultDomain() throws Exception {
            locateReply = request -> new Reply(500, "{\"error\":\"busy\"}");

            BaiduNetdiskUploadUtils.uploadFile(file("abc"), REMOTE_PATH, 0, () -> "tok");

            assertEquals(1, backend.requestsTo(FALLBACK_SUPERFILE).size());
            assertEquals("create", backend.requests().getLast().query("method"));
        }

        @Test
        @DisplayName("locateupload 返回多个服务器时跳过非 https 项，取第一个 https 项并去掉末尾斜杠")
        void locateServers_firstHttpsWins() throws Exception {
            locateReply = request -> Reply.ok("{\"servers\":[{\"server\":\"http://a.test\"},{\"server\":\"https://c.pcs.test///\"},"
                    + "{\"server\":\"https://other.test\"}]}");

            BaiduNetdiskUploadUtils.uploadFile(file("abc"), REMOTE_PATH, 0, () -> "tok");

            assertEquals(1, backend.requestsTo(LOCATED_SUPERFILE).size());
        }

        @Test
        @DisplayName("precreate 未返回 uploadid 时抛出系统异常，不继续后续步骤")
        void precreateWithoutUploadId_throws() throws Exception {
            precreateReply = request -> Reply.ok("{\"errno\":0,\"return_type\":1}");
            File file = file("abc");

            assertThrows(SystemException.class, () -> BaiduNetdiskUploadUtils.uploadFile(file, REMOTE_PATH, 0, () -> "tok"));

            assertEquals(1, backend.requests().size());
        }

        @ParameterizedTest(name = "vipType={0}")
        @CsvSource({"0,4", "null,4", "1,16", "2,32"})
        @DisplayName("分片数超过 1024 片时在读取文件和发起请求之前拒绝")
        void sliceCountOverLimit_rejectedBeforeReadingFileOrSendingRequest(String vipType, long sliceMegabytes) throws Exception {
            long sliceSize = sliceMegabytes * 1024 * 1024;
            // 只重写 length()：校验先于读取，文件内容不会被访问，也无需真实占用磁盘
            File oversized = new File(file("x").getPath()) {
                @Override
                public long length() {
                    return sliceSize * BaiduNetdiskUploadUtils.MAX_SLICE_COUNT + 1;
                }
            };

            BizException e = assertThrows(BizException.class, () -> BaiduNetdiskUploadUtils.uploadFile(oversized, REMOTE_PATH,
                    "null".equals(vipType) ? null : Integer.valueOf(vipType), () -> "tok"));

            assertTrue(e.getMessage().contains("1024 片 × " + sliceMegabytes + "MB"), e.getMessage());
            assertTrue(e.getMessage().contains(REMOTE_PATH), e.getMessage());
            assertTrue(backend.requests().isEmpty());
        }

        @Test
        @DisplayName("precreate 返回已知 errno 时抛出对应业务异常")
        void precreateKnownErrno_throwsBizException() throws Exception {
            precreateReply = request -> Reply.ok("{\"errno\":-10}");
            File file = file("abc");

            BizException e = assertThrows(BizException.class, () -> BaiduNetdiskUploadUtils.uploadFile(file, REMOTE_PATH, 0, () -> "tok"));

            assertTrue(e.getMessage().contains("容量不足"));
            assertEquals(1, backend.requests().size());
        }

        @Test
        @DisplayName("precreate 返回未知 errno 时系统异常携带 errno 与 errmsg")
        void precreateUnknownErrno_systemExceptionCarriesCodeAndMessage() throws Exception {
            precreateReply = request -> Reply.ok("{\"errno\":2,\"errmsg\":\"bad param\"}");
            File file = file("abc");

            SystemException e = assertThrows(SystemException.class,
                    () -> BaiduNetdiskUploadUtils.uploadFile(file, REMOTE_PATH, 0, () -> "tok"));

            assertTrue(e.getMessage().contains("errno: 2"));
            assertTrue(e.getMessage().contains("bad param"));
        }

        @Test
        @DisplayName("precreate 返回 HTTP 错误状态时异常信息包含阶段、状态码，并保留原始异常")
        void precreateHttpError_wrapsWithStatusAndCause() throws Exception {
            precreateReply = request -> new Reply(503, "{\"error\":\"down\"}");
            File file = file("abc");

            SystemException e = assertThrows(SystemException.class,
                    () -> BaiduNetdiskUploadUtils.uploadFile(file, REMOTE_PATH, 0, () -> "tok"));

            assertTrue(e.getMessage().contains("预上传(precreate)"));
            assertTrue(e.getMessage().contains("503"));
            assertTrue(e.getCause() instanceof org.springframework.web.client.RestClientResponseException);
        }

        @Test
        @DisplayName("precreate 响应体为空时抛出解析失败的系统异常")
        void precreateEmptyBody_throwsParseFailure() throws Exception {
            precreateReply = request -> Reply.ok("");
            File file = file("abc");

            SystemException e = assertThrows(SystemException.class,
                    () -> BaiduNetdiskUploadUtils.uploadFile(file, REMOTE_PATH, 0, () -> "tok"));

            assertTrue(e.getMessage().contains("响应解析失败"));
        }

        @Test
        @DisplayName("分片响应 md5 与本地分片不一致时中止，不执行 create")
        void sliceMd5Mismatch_abortsBeforeCreate() throws Exception {
            superfileReply = request -> Reply.ok("{\"md5\":\"" + md5Hex("other".getBytes(StandardCharsets.UTF_8)) + "\"}");
            File file = file("abc");

            SystemException e = assertThrows(SystemException.class,
                    () -> BaiduNetdiskUploadUtils.uploadFile(file, REMOTE_PATH, 0, () -> "tok"));

            assertTrue(e.getMessage().contains("md5 校验不一致"));
            assertTrue(backend.requests().stream().noneMatch(r -> "create".equals(r.query("method"))));
        }

        @Test
        @DisplayName("分片响应 md5 大小写不同时仍视为一致")
        void sliceMd5Comparison_ignoresCase() throws Exception {
            superfileReply = request -> Reply.ok("{\"md5\":\"" + md5Hex(sliceContent(request)).toUpperCase() + "\"}");

            BaiduNetdiskUploadUtils.uploadFile(file("abc"), REMOTE_PATH, 0, () -> "tok");

            assertEquals("create", backend.requests().getLast().query("method"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"{\"request_id\":1}", "{\"md5\":null}", ""})
        @DisplayName("分片响应缺少 md5 时抛出响应异常并终止")
        void sliceWithoutMd5_throws(String body) throws Exception {
            superfileReply = request -> Reply.ok(body);
            File file = file("abc");

            SystemException e = assertThrows(SystemException.class,
                    () -> BaiduNetdiskUploadUtils.uploadFile(file, REMOTE_PATH, 0, () -> "tok"));

            assertTrue(e.getMessage().contains("响应异常"));
            assertEquals(3, backend.requests().size());
        }

        @Test
        @DisplayName("分片上传 HTTP 失败时异常带分片序号与状态码并保留原始异常")
        void sliceHttpError_wrapsWithPartseqAndCause() throws Exception {
            superfileReply = request -> new Reply(500, "oops");
            File file = file("abc");

            SystemException e = assertThrows(SystemException.class,
                    () -> BaiduNetdiskUploadUtils.uploadFile(file, REMOTE_PATH, 0, () -> "tok"));

            assertTrue(e.getMessage().contains("partseq: 0"));
            assertTrue(e.getMessage().contains("500"));
            assertTrue(e.getCause() instanceof org.springframework.web.client.RestClientResponseException);
        }

        @Test
        @DisplayName("待传分片序号超出文件范围时抛出越界异常，不发送分片")
        void pendingSliceBeyondFile_throws() throws Exception {
            precreateReply = request -> Reply.ok("{\"errno\":0,\"return_type\":1,\"uploadid\":\"U1\",\"block_list\":[3]}");
            File file = file("abc");

            SystemException e = assertThrows(SystemException.class,
                    () -> BaiduNetdiskUploadUtils.uploadFile(file, REMOTE_PATH, 0, () -> "tok"));

            assertTrue(e.getMessage().contains("越界"));
            assertTrue(backend.requestsTo(LOCATED_SUPERFILE).isEmpty());
        }

        @ParameterizedTest(name = "{0} 返回非 JSON 响应体")
        @CsvSource({"precreate, 预上传(precreate)响应解析失败", "superfile2, 分片上传响应解析失败, partseq: 0", "create, 合并创建(create)响应解析失败"})
        @DisplayName("各接口响应体不是 JSON 时抛出带响应摘要与解析原因的系统异常")
        void nonJsonBody_throwsSystemExceptionWithCause(String endpoint, String expectedMessage) throws Exception {
            String html = "<html>502 Bad Gateway</html>";
            switch (endpoint) {
                case "precreate" -> precreateReply = request -> Reply.ok(html);
                case "superfile2" -> superfileReply = request -> Reply.ok(html);
                default -> createReply = request -> Reply.ok(html);
            }
            File file = file("abc");

            SystemException e = assertThrows(SystemException.class,
                    () -> BaiduNetdiskUploadUtils.uploadFile(file, REMOTE_PATH, 0, () -> "tok"));

            assertTrue(e.getMessage().contains(expectedMessage), e.getMessage());
            assertTrue(e.getMessage().contains("502 Bad Gateway"), e.getMessage());
            assertTrue(e.getCause() instanceof tools.jackson.core.JacksonException
                    || e.getCause().getCause() instanceof tools.jackson.core.JacksonException);
        }

        @Test
        @DisplayName("create 返回 errno 时按错误码翻译抛出")
        void createErrno_translated() throws Exception {
            createReply = request -> Reply.ok("{\"errno\":31061}");
            File file = file("abc");

            BizException e = assertThrows(BizException.class,
                    () -> BaiduNetdiskUploadUtils.uploadFile(file, REMOTE_PATH, 0, () -> "tok"));

            assertTrue(e.getMessage().contains("已存在"));
        }

    }

}