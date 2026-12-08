package im.zhaojun.zfile.module.filter.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.filter.mapper.FilterConfigMapper;
import im.zhaojun.zfile.module.filter.model.entity.FilterConfig;
import im.zhaojun.zfile.module.filter.model.enums.FilterConfigHiddenModeEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.storage.service.StorageRuleMatchModeAssembler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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
 * {@link FilterConfigCommandService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("FilterConfigCommandService 单元测试")
class FilterConfigCommandServiceTest {

    @Mock
    private FilterConfigMapper filterConfigMapper;

    @Mock
    private StorageRuleMatchModeAssembler storageRuleMatchModeAssembler;

    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private FilterConfigCommandService filterConfigCommandService;

    @Nested
    @DisplayName("batchSave")
    class BatchSaveTest {

        @Test
        @DisplayName("任一条表达式不合法时应抛出参数错误且整批不写入")
        void batchSave_invalidExpression_shouldThrowAndSkipPersist() {
            List<FilterConfig> filterConfigList = List.of(createFilterConfig("*.tmp"), createFilterConfig("/logs/["));

            BizException exception = assertThrows(BizException.class,
                    () -> filterConfigCommandService.batchSave(1, filterConfigList));

            assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), exception.getCode());
            assertTrue(exception.getMessage().contains("第 2 条"), exception.getMessage());
            assertTrue(exception.getMessage().contains("/logs/["), exception.getMessage());
            verifyNoInteractions(filterConfigMapper, auditLogService);
        }

    }

    private FilterConfig createFilterConfig(String expression) {
        FilterConfig filterConfig = new FilterConfig();
        filterConfig.setExpression(expression);
        filterConfig.setMode(FilterConfigHiddenModeEnum.HIDDEN);
        filterConfig.setDescription("测试规则");
        return filterConfig;
    }

}