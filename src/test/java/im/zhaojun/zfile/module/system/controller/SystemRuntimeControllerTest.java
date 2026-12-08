package im.zhaojun.zfile.module.system.controller;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.container.ContainerEnvDetector;
import im.zhaojun.zfile.core.util.container.CriticalPathInspector;
import im.zhaojun.zfile.core.util.container.DirSizeCalculator;
import im.zhaojun.zfile.core.util.container.MountTableAssembler;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.system.model.result.DbVacuumResult;
import im.zhaojun.zfile.module.system.service.DbMaintenanceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.eq;

/**
 * 系统运行时环境 Controller 测试.
 *
 * <p>聚焦外置配置文件下载端点 {@code downloadConfigFile()} 的放行 / 拒绝条件与文件流响应。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("SystemRuntimeController 系统运行时环境控制器测试")
class SystemRuntimeControllerTest {

    @Mock
    private ContainerEnvDetector containerEnvDetector;

    @Mock
    private CriticalPathInspector criticalPathInspector;

    @Mock
    private MountTableAssembler mountTableAssembler;

    @Mock
    private DirSizeCalculator dirSizeCalculator;

    @Mock
    private DbMaintenanceService dbMaintenanceService;

    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private SystemRuntimeController controller;

    @Nested
    @DisplayName("外置配置文件下载")
    class DownloadConfigFileTest {

        @Test
        @DisplayName("未使用外置配置文件(路径解析为 null) → 抛 BIZ_CONFIG_FILE_NOT_EXIST")
        void downloadConfigFile_nullPathThrowsBizException() {
            when(criticalPathInspector.resolveConfigFilePath()).thenReturn(null);

            BizException ex = assertThrows(BizException.class,
                    () -> controller.downloadConfigFile());
            assertEquals(ErrorCode.BIZ_CONFIG_FILE_NOT_EXIST.getCode(), ex.getCode());
        }

        @Test
        @DisplayName("解析路径指向不存在的文件 → 抛 BIZ_CONFIG_FILE_NOT_EXIST")
        void downloadConfigFile_nonExistentPathThrowsBizException(@TempDir Path tempDir) {
            String missing = tempDir.resolve("application.properties").toString();
            when(criticalPathInspector.resolveConfigFilePath()).thenReturn(missing);

            BizException ex = assertThrows(BizException.class,
                    () -> controller.downloadConfigFile());
            assertEquals(ErrorCode.BIZ_CONFIG_FILE_NOT_EXIST.getCode(), ex.getCode());
        }

        @Test
        @DisplayName("解析路径指向目录而非文件 → 抛 BIZ_CONFIG_FILE_NOT_EXIST")
        void downloadConfigFile_directoryPathThrowsBizException(@TempDir Path tempDir) {
            when(criticalPathInspector.resolveConfigFilePath()).thenReturn(tempDir.toString());

            BizException ex = assertThrows(BizException.class,
                    () -> controller.downloadConfigFile());
            assertEquals(ErrorCode.BIZ_CONFIG_FILE_NOT_EXIST.getCode(), ex.getCode());
        }

        @Test
        @DisplayName("解析路径指向可读文件 → 返回 attachment 文件流，内容与文件名正确")
        void downloadConfigFile_validFileReturnsAttachment(@TempDir Path tempDir) throws IOException {
            Path configFile = tempDir.resolve("application.properties");
            String content = "server.port=8080\nzfile.foo=bar\n";
            Files.writeString(configFile, content, StandardCharsets.UTF_8);

            when(criticalPathInspector.resolveConfigFilePath()).thenReturn(configFile.toString());

            ResponseEntity<Resource> response = controller.downloadConfigFile();

            assertEquals(200, response.getStatusCode().value());
            assertEquals("attachment; filename=\"application.properties\"",
                    response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION));
            Resource body = response.getBody();
            assertTrue(body != null && body.isReadable());
            String downloaded = new String(body.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertEquals(content, downloaded);
            verify(auditLogService).success(AuditLogActionEnum.CONFIG_FILE_DOWNLOAD,
                    "CONFIG_FILE", "application.properties", "application.properties", "下载当前外置配置文件");
        }

    }

    @Nested
    @DisplayName("数据库压缩")
    class VacuumDbTest {

        @Test
        @DisplayName("压缩成功应记录容量和耗时")
        void vacuumDb_success_shouldRecordResultDetail() {
            DbVacuumResult result = new DbVacuumResult();
            result.setBeforeBytes(1000L);
            result.setAfterBytes(600L);
            result.setReclaimedBytes(400L);
            result.setDurationMs(25L);
            when(dbMaintenanceService.getDatabaseProductNameForDisplay()).thenReturn("SQLite");
            when(dbMaintenanceService.vacuumSqlite()).thenReturn(result);

            controller.vacuumDb();

            verify(auditLogService).success(AuditLogActionEnum.DATABASE_VACUUM, "DATABASE", "SQLite",
                    "SQLite", "压缩 SQLite 数据库", Map.of(
                            "beforeBytes", 1000L,
                            "afterBytes", 600L,
                            "reclaimedBytes", 400L,
                            "durationMs", 25L));
        }

        @Test
        @DisplayName("压缩失败应记录脱敏原因并继续抛出")
        void vacuumDb_failure_shouldRecordSanitizedFailure() {
            RuntimeException failure = new RuntimeException("请求 https://example.com/db?token=raw-secret 失败");
            when(dbMaintenanceService.getDatabaseProductNameForDisplay()).thenReturn("SQLite");
            when(dbMaintenanceService.vacuumSqlite()).thenThrow(failure);

            assertThrows(RuntimeException.class, () -> controller.vacuumDb());

            ArgumentCaptor<Object> detailCaptor = ArgumentCaptor.forClass(Object.class);
            verify(auditLogService).fail(eq(AuditLogActionEnum.DATABASE_VACUUM), eq("DATABASE"), eq("SQLite"),
                    eq("SQLite"), eq("压缩 SQLite 数据库失败"), detailCaptor.capture());
            String detailText = detailCaptor.getValue().toString();
            assertTrue(detailText.contains("message"));
            assertFalse(detailText.contains("raw-secret"));
        }

    }

}