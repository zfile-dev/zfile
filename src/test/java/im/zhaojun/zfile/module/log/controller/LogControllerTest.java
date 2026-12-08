package im.zhaojun.zfile.module.log.controller;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.service.LogFileService;
import im.zhaojun.zfile.module.log.service.LogTailReader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
@DisplayName("LogController 日志级别设置")
class LogControllerTest {

    private static final String LOGGER_NAME = "im.zhaojun.zfile.test.LogControllerTest";

    @Mock
    private LogFileService logFileService;

    @Mock
    private LogTailReader logTailReader;

    @Mock
    private AuditLogService auditLogService;

    private Logger logger() {
        return ((LoggerContext) LoggerFactory.getILoggerFactory()).getLogger(LOGGER_NAME);
    }

    @AfterEach
    void tearDown() {
        logger().setLevel(null);
    }

    @Test
    @DisplayName("按名称设置日志级别，大小写不敏感")
    void setLogLevel_validLevel_appliesLevel() {
        LogController controller = new LogController(logFileService, logTailReader, auditLogService);

        controller.setLogLevel(LOGGER_NAME, Map.of("level", "warn"));

        assertEquals(Level.WARN, logger().getLevel());
    }

    @Test
    @DisplayName("未知日志级别报错且不修改 Logger")
    void setLogLevel_unknownLevel_throwsBadRequest() {
        LogController controller = new LogController(logFileService, logTailReader, auditLogService);

        BizException exception = assertThrows(BizException.class,
                () -> controller.setLogLevel(LOGGER_NAME, Map.of("level", "verbose")));

        assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), exception.getCode());
        assertNull(logger().getLevel());
        verifyNoInteractions(auditLogService);
    }

}