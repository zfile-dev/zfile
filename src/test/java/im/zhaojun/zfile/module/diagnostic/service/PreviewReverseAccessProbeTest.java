package im.zhaojun.zfile.module.diagnostic.service;

import im.zhaojun.zfile.core.net.rest.testutil.TestHttpServer;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class PreviewReverseAccessProbeTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"instance-key", "密钥 &+=/#?%"})
    void kkFileViewShouldEncodeKeyAndKeepProbeDownloadUrl(String accessKey) throws Exception {
        DiagnosticProbeTokenService tokens = new DiagnosticProbeTokenService();
        PreviewReverseAccessProbe probe = new PreviewReverseAccessProbe(tokens);
        AtomicReference<Map<String, String>> received = new AtomicReference<>();
        try (TestHttpServer server = new TestHttpServer()) {
            server.enqueueHandler("/kkview/onlinePreview", exchange -> {
                Map<String, String> params = Arrays.stream(exchange.getRequestURI().getRawQuery().split("&"))
                        .map(part -> part.split("=", 2))
                        .collect(Collectors.toMap(part -> part[0],
                                part -> URLDecoder.decode(part[1], StandardCharsets.UTF_8)));
                received.set(params);
                String fileUrl = new String(Base64.getDecoder().decode(params.get("url")), StandardCharsets.UTF_8);
                String path = URI.create(fileUrl).getPath();
                tokens.consume(path.substring(path.lastIndexOf('/') + 1), "127.0.0.1");
                return "ok";
            });
            server.start();

            var result = probe.probeKkFileView(server.url("/kkview///"), accessKey, "https://zfile.example.com/");

            assertEquals(PreviewReverseAccessProbe.ReverseAccessOutcome.CONFIRMED, result.outcome());
            assertNotNull(received.get());
            if (accessKey == null || accessKey.isEmpty()) {
                assertFalse(received.get().containsKey("key"));
            } else {
                assertEquals(accessKey, received.get().get("key"));
            }
            String fileUrl = new String(Base64.getDecoder().decode(received.get().get("url")), StandardCharsets.UTF_8);
            assertEquals("zfile.example.com", URI.create(fileUrl).getHost());
        }
    }

}