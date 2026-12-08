package im.zhaojun.zfile.core.cli;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.web.server.context.WebServerInitializedEvent;
import org.springframework.boot.web.server.WebServer;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("管理员重置入口写入器测试")
class ResetAdminEndpointWriterTest {

    @TempDir
    private Path tempDir;

    private final String previousEndpoint = System.getProperty(ResetAdminEndpointPathResolver.ENDPOINT_PATH_PROPERTY);

    @AfterEach
    void restoreEndpointProperty() {
        if (previousEndpoint == null) {
            System.clearProperty(ResetAdminEndpointPathResolver.ENDPOINT_PATH_PROPERTY);
        } else {
            System.setProperty(ResetAdminEndpointPathResolver.ENDPOINT_PATH_PROPERTY, previousEndpoint);
        }
    }

    @Test
    @DisplayName("受限运行目录的入口可被救援命令读取，重启后旧令牌失效")
    void writesRuntimeEndpointAndRotatesToken() throws Exception {
        Path endpoint = tempDir.resolve(".reset-admin-endpoint");
        System.setProperty(ResetAdminEndpointPathResolver.ENDPOINT_PATH_PROPERTY, endpoint.toString());
        ResetAdminEndpointWriter writer = new ResetAdminEndpointWriter();
        WebServer server = mock(WebServer.class);
        when(server.getPort()).thenReturn(18080);
        WebServerInitializedEvent event = mock(WebServerInitializedEvent.class);
        when(event.getWebServer()).thenReturn(server);

        assertFalse(writer.verifyToken(null));
        assertFalse(writer.verifyToken("invalid"));
        writer.writeEndpoint(event);

        ResetAdminCli.Endpoint first = ResetAdminCli.readEndpoint(ResetAdminEndpointPathResolver.resolveEndpointFile(), -1);
        assertEquals(18080, first.port());
        assertTrue(writer.verifyToken(first.token()));
        assertFalse(writer.verifyToken("invalid"));
        writer.writeEndpoint(event);
        ResetAdminCli.Endpoint second = ResetAdminCli.readEndpoint(endpoint, -1);
        assertTrue(writer.verifyToken(second.token()));
        assertFalse(writer.verifyToken(first.token()));
        assertFalse(writer.verifyToken(null));
    }

}