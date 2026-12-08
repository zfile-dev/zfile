package im.zhaojun.zfile.module.storage.service.impl;

import com.upyun.UpYunUtils;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupportTestHook;
import im.zhaojun.zfile.module.storage.model.param.UpYunParam;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService.RangeReader;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend.Recorded;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend.Reply;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("又拍云按区间读取")
class UpYunServiceImplRangeReaderTest {

    private static final String FILE_URL = "https://v0.api.upyun.com/bkt/base/docs/视频.mp4";

    private static final String ENCODED_PATH = "/bkt/base/docs/%E8%A7%86%E9%A2%91.mp4";

    private final ScriptedHttpBackend backend = new ScriptedHttpBackend();

    private RestClientSupportTestHook.Restore restore;

    private UpYunServiceImpl service;

    @BeforeEach
    void setUp() {
        restore = RestClientSupportTestHook.replaceManager(backend.restClientManager());
        UpYunParam param = new UpYunParam();
        ReflectionTestUtils.setField(param, "bucketName", "bkt");
        ReflectionTestUtils.setField(param, "username", "operator");
        ReflectionTestUtils.setField(param, "password", "secret");
        ReflectionTestUtils.setField(param, "basePath", "/base");
        service = new UpYunServiceImpl();
        ReflectionTestUtils.setField(service, "param", param);
        service.init();
    }

    @AfterEach
    void tearDown() {
        restore.close();
    }

    @Test
    @DisplayName("按 SDK 规则签名 REST API 文件地址，带 Range 读取请求位置的内容")
    void read_signedRangeRequest_returnsBytesAtPosition() throws Exception {
        backend.on("GET", FILE_URL, request -> Reply.range(request, "0123456789"));
        byte[] buffer = new byte[4];

        try (RangeReader reader = service.openRangeReader("/docs/视频.mp4")) {
            assertEquals(4, reader.read(5, buffer, 0, 4));
        }

        assertEquals("5678", new String(buffer, StandardCharsets.UTF_8));
        Recorded request = backend.requestsTo(FILE_URL).get(0);
        assertEquals(ENCODED_PATH, request.uri().getRawPath());
        assertEquals("bytes=5-8", request.headers().getFirst("Range"));
        String date = request.headers().getFirst("Date");
        assertEquals(UpYunUtils.sign("GET", date, ENCODED_PATH, "operator",
                UpYunUtils.md5("secret"), null), request.headers().getFirst("Authorization"));
    }

}