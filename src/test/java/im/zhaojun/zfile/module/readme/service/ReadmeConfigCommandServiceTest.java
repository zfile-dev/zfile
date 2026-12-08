package im.zhaojun.zfile.module.readme.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.readme.mapper.ReadmeConfigMapper;
import im.zhaojun.zfile.module.readme.model.entity.ReadmeConfig;
import im.zhaojun.zfile.module.storage.service.StorageRuleMatchModeAssembler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link ReadmeConfigCommandService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ReadmeConfigCommandService 单元测试")
class ReadmeConfigCommandServiceTest {

    @Mock
    private ReadmeConfigMapper readmeConfigMapper;

    @Mock
    private StorageRuleMatchModeAssembler storageRuleMatchModeAssembler;

    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private ReadmeConfigCommandService readmeConfigCommandService;

    @Test
    @DisplayName("任一条表达式不合法时应抛出参数错误且整批不写入")
    void batchSave_invalidExpression_shouldThrowAndSkipPersist() {
        List<ReadmeConfig> readmeConfigList = List.of(createReadmeConfig("/docs/**"), createReadmeConfig("/docs/{"));

        BizException exception = assertThrows(BizException.class,
                () -> readmeConfigCommandService.batchSave(1, readmeConfigList));

        assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), exception.getCode());
        assertTrue(exception.getMessage().contains("第 2 条"), exception.getMessage());
        assertTrue(exception.getMessage().contains("/docs/{"), exception.getMessage());
        verifyNoInteractions(readmeConfigMapper, auditLogService);
    }

    private ReadmeConfig createReadmeConfig(String expression) {
        ReadmeConfig readmeConfig = new ReadmeConfig();
        readmeConfig.setExpression(expression);
        readmeConfig.setReadmeText("测试内容");
        return readmeConfig;
    }

}