package im.zhaojun.zfile.core.util;

import im.zhaojun.zfile.core.constant.ZFileConstant;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.net.rest.testutil.TestHttpServer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * HttpUtil 工具类单元测试
 *
 * @author zhaojun
 */
@DisplayName("HttpUtil 工具类单元测试")
class HttpUtilTest {

    /**
     * 代理下载等「已编码」回环 URL 不能被 Spring RestClient 二次百分号编码。
     * <p>
     * {@code getTextContent} 传入已编码 URL 时若被
     * DefaultUriBuilderFactory(TEMPLATE_AND_VALUES) 再编码一次(%E5 -> %25E5)，服务端解码一层后仍
     * 残留一层编码，导致代理下载提取出的 filePath 与签名内明文路径不一致、签名校验失败(仅中文/
     * 特殊字符路径暴露)。测试通过本地 HTTP 服务断言服务端收到的原始 path 仍是「一层编码」。
     */
    @Test
    @DisplayName("getTextContent 不对已编码 URL 二次编码")
    void getTextContent_encodedUrlNotDoubleEncoded() throws Exception {
        List<String> receivedRawPaths = new CopyOnWriteArrayList<>();

        try (TestHttpServer server = new TestHttpServer()) {
            server.enqueueHandler("/", exchange -> {
                receivedRawPaths.add(exchange.getRequestURI().getRawPath());
                return "# readme";
            });
            server.start();

            // 模拟代理下载链接：中文目录「图片预览」已被一层百分号编码
            String encodedPath = "/01-%E5%9B%BE%E7%89%87%E9%A2%84%E8%A7%88/readme.md";
            String content = HttpUtil.getTextContent(server.url(encodedPath));

            assertEquals("# readme", content);
            assertFalse(receivedRawPaths.isEmpty(), "服务端应至少收到一次请求");
            for (String rawPath : receivedRawPaths) {
                assertEquals(encodedPath, rawPath, "已编码 URL 不应被二次编码");
                assertFalse(rawPath.contains("%25"), "出现 %25 说明 % 被二次编码");
            }
        }
    }

    /**
     * 响应不带 charset 时仍按 UTF-8 解码响应体，避免中文 readme/m3u8 乱码。
     * <p>
     * StringHttpMessageConverter 对不带 charset 的响应默认使用 ISO-8859-1，会把 UTF-8 中文读成乱码
     * (· 读成 Â·)，因此必须读取字节并按 UTF-8 解码。
     */
    @Test
    @DisplayName("getTextContent 按 UTF-8 解码响应体(响应不带 charset 时不乱码)")
    void getTextContent_decodesBodyAsUtf8() throws Exception {
        try (TestHttpServer server = new TestHttpServer()) {
            // 故意不带 charset，覆盖 StringHttpMessageConverter 默认使用 ISO-8859-1 的场景
            server.enqueueWithoutCharset("/readme.md", "# 图片预览 · 说明", "text/markdown");
            server.start();

            String content = HttpUtil.getTextContent(server.url("/readme.md"));

            assertEquals("# 图片预览 · 说明", content);
        }
    }

    /**
     * 3221225472 (3 GiB) 按 int 读取会溢出为负数，用于确认 Content-Length 按 long 参与比较。
     */
    @ParameterizedTest(name = "[{index}] Content-Length={0}")
    @MethodSource("declaredLengthsOverLimit")
    @DisplayName("getTextContent 在声明的 Content-Length 超出预览限制时拒绝且不读取正文")
    void getTextContent_rejectsDeclaredLengthOverLimit(long declaredLength) throws Exception {
        try (TestHttpServer server = new TestHttpServer()) {
            TestHttpServer.RequestCounter counter = server.enqueueDeclaredLength("/large.txt", declaredLength);
            server.start();

            BizException exception = assertThrows(BizException.class,
                    () -> HttpUtil.getTextContent(server.url("/large.txt")));

            assertEquals(ErrorCode.BIZ_PREVIEW_FILE_SIZE_EXCEED.getCode(), exception.getCode());
            assertEquals(1, counter.getCount(), "只应发起一次请求");
        }
    }

    @Test
    @DisplayName("getTextContent 读取未声明长度且恰好等于预览限制的正文")
    void getTextContent_acceptsChunkedBodyAtLimit() throws Exception {
        String body = "a".repeat((int) (1024 * ZFileConstant.TEXT_MAX_FILE_SIZE_KB));
        try (TestHttpServer server = new TestHttpServer()) {
            server.enqueueChunked("/limit.txt", body);
            server.start();

            assertEquals(body, HttpUtil.getTextContent(server.url("/limit.txt")));
        }
    }

    @Test
    @DisplayName("getTextContent 在未声明长度的正文超出预览限制时拒绝")
    void getTextContent_rejectsChunkedBodyOverLimit() throws Exception {
        try (TestHttpServer server = new TestHttpServer()) {
            server.enqueueChunked("/large.txt", "a".repeat((int) (1024 * ZFileConstant.TEXT_MAX_FILE_SIZE_KB) + 1));
            server.start();

            BizException exception = assertThrows(BizException.class,
                    () -> HttpUtil.getTextContent(server.url("/large.txt")));

            assertEquals(ErrorCode.BIZ_PREVIEW_FILE_SIZE_EXCEED.getCode(), exception.getCode());
        }
    }

    static LongStream declaredLengthsOverLimit() {
        return LongStream.of(1024 * ZFileConstant.TEXT_MAX_FILE_SIZE_KB + 1, 3221225472L);
    }

}