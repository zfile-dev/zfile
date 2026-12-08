package im.zhaojun.zfile.module.monitor.service;

import im.zhaojun.zfile.module.monitor.model.enums.DockerMetadataUnavailableReason;
import im.zhaojun.zfile.module.monitor.model.result.DockerMetadataResult;
import im.zhaojun.zfile.module.monitor.probe.DockerMetadataProbe;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("DockerMetadataService")
class DockerMetadataServiceTest {

    @Nested
    @DisplayName("getDockerMetadata 行为")
    class GetDockerMetadata {

        @Test
        @DisplayName("30s 缓存内重复调用只执行探针一次")
        void getDockerMetadata_cached() {
            DockerMetadataProbe dockerProbe = mock(DockerMetadataProbe.class);
            DockerMetadataService dockerMetadataService = new DockerMetadataService(dockerProbe, Runnable::run);
            DockerMetadataResult result = DockerMetadataResult.unavailable(DockerMetadataUnavailableReason.SOCKET_UNAVAILABLE, "test", "hint");
            when(dockerProbe.probe()).thenReturn(result);

            dockerMetadataService.getDockerMetadata();
            DockerMetadataResult second = dockerMetadataService.getDockerMetadata();

            assertSame(result, second);
            verify(dockerProbe, times(1)).probe();
        }

        @Test
        @DisplayName("探针抛出异常时返回查询失败及异常原因")
        void getDockerMetadata_probeFailure_returnsQueryFailed() {
            DockerMetadataProbe dockerProbe = mock(DockerMetadataProbe.class);
            DockerMetadataService dockerMetadataService = new DockerMetadataService(dockerProbe, Runnable::run);
            when(dockerProbe.probe()).thenThrow(new IllegalStateException("socket closed"));

            DockerMetadataResult result = dockerMetadataService.getDockerMetadata();

            assertFalse(result.getAvailable());
            assertEquals(DockerMetadataUnavailableReason.QUERY_FAILED, result.getUnavailableReason());
            assertTrue(result.getError().contains("socket closed"), result.getError());
        }

        @Test
        @DisplayName("探针未在超时内返回时报告探针超时")
        void getDockerMetadata_probeTimeout_returnsTimeout() {
            DockerMetadataService dockerMetadataService = new DockerMetadataService(mock(DockerMetadataProbe.class),
                    command -> {
                    });

            DockerMetadataResult result = dockerMetadataService.getDockerMetadata();

            assertFalse(result.getAvailable());
            assertEquals(DockerMetadataUnavailableReason.QUERY_FAILED, result.getUnavailableReason());
            assertEquals("探针超时", result.getError());
        }

    }

}