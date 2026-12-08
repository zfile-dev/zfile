package im.zhaojun.zfile.module.password.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.password.mapper.PasswordConfigMapper;
import im.zhaojun.zfile.module.password.model.entity.PasswordConfig;
import im.zhaojun.zfile.module.password.model.enums.PasswordMatchModeEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link PasswordConfigCommandService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PasswordConfigCommandService 单元测试")
class PasswordConfigCommandServiceTest {

    @Mock
    private PasswordConfigMapper passwordConfigMapper;

    @Mock
    private PasswordRuleAssembler passwordRuleAssembler;

    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private PasswordConfigCommandService passwordConfigCommandService;

    @Nested
    @DisplayName("batchSave")
    class BatchSaveTest {

        @Test
        @DisplayName("插入前由组装器补齐匹配元数据")
        void batchSave_legacyExpressionOnly_shouldFillMetadataBeforeInsert() {
            PasswordConfig passwordConfig = createPasswordConfig("/docs/**");
            when(passwordConfigMapper.deleteByStorageId(1)).thenReturn(0);
            doAnswer(invocation -> {
                PasswordConfig target = invocation.getArgument(0);
                target.setMatchMode(PasswordMatchModeEnum.FOLDER_AND_DESCENDANTS);
                target.setMatchTarget("/docs");
                return null;
            }).when(passwordRuleAssembler).fillForPersist(passwordConfig);
            List<PasswordMatchModeEnum> modeAtInsert = new ArrayList<>();
            doAnswer(invocation -> {
                PasswordConfig inserted = invocation.getArgument(0);
                modeAtInsert.add(inserted.getMatchMode());
                return 1;
            }).when(passwordConfigMapper).insert(passwordConfig);

            passwordConfigCommandService.batchSave(1, List.of(passwordConfig));

            assertEquals(List.of(PasswordMatchModeEnum.FOLDER_AND_DESCENDANTS), modeAtInsert);
            assertEquals(1, passwordConfig.getStorageId());
        }


        @Test
        @DisplayName("任一条表达式不合法时应抛出参数错误且整批不写入")
        void batchSave_invalidExpression_shouldThrowAndSkipPersist() {
            List<PasswordConfig> passwordConfigList = List.of(createPasswordConfig("/docs/**"), createPasswordConfig("/secret/{"));

            BizException exception = assertThrows(BizException.class,
                    () -> passwordConfigCommandService.batchSave(1, passwordConfigList));

            assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), exception.getCode());
            assertTrue(exception.getMessage().contains("第 2 条"), exception.getMessage());
            assertTrue(exception.getMessage().contains("/secret/{"), exception.getMessage());
            verifyNoInteractions(passwordConfigMapper, auditLogService);
        }

    }

    @Nested
    @DisplayName("copyToStorageId")
    class CopyToStorageIdTest {

        @Test
        @DisplayName("复制存储源时应复制表达式并为空元数据补齐模式")
        void copyToStorageId_emptyMetadata_shouldCopyExpressionAndFillMetadata() {
            PasswordConfig source = createPasswordConfig("/docs/**/secret");
            source.setId(10);
            source.setStorageId(1);

            passwordConfigCommandService.copyToStorageId(2, List.of(source));

            ArgumentCaptor<PasswordConfig> captor = ArgumentCaptor.forClass(PasswordConfig.class);
            verify(passwordConfigMapper).insert(captor.capture());
            PasswordConfig inserted = captor.getValue();
            verify(passwordRuleAssembler).fillLegacyMetadataOnly(inserted);
            assertNull(inserted.getId());
            assertEquals(2, inserted.getStorageId());
            assertEquals("/docs/**/secret", inserted.getExpression());
        }


        @Test
        @DisplayName("复制存储源时已有模式元数据不应重新解析")
        void copyToStorageId_existingMetadata_shouldKeepMetadata() {
            PasswordConfig source = createPasswordConfig("/docs/**");
            source.setMatchMode(PasswordMatchModeEnum.FOLDER_AND_DESCENDANTS);
            source.setMatchTarget("/docs");

            passwordConfigCommandService.copyToStorageId(2, List.of(source));

            ArgumentCaptor<PasswordConfig> captor = ArgumentCaptor.forClass(PasswordConfig.class);
            verify(passwordConfigMapper).insert(captor.capture());
            PasswordConfig inserted = captor.getValue();
            assertEquals(PasswordMatchModeEnum.FOLDER_AND_DESCENDANTS, inserted.getMatchMode());
            assertEquals("/docs", inserted.getMatchTarget());
            assertEquals("/docs/**", inserted.getExpression());
            verifyNoInteractions(passwordRuleAssembler);
        }

    }

    private PasswordConfig createPasswordConfig(String expression) {
        PasswordConfig passwordConfig = new PasswordConfig();
        passwordConfig.setExpression(expression);
        passwordConfig.setPassword("123456");
        passwordConfig.setDescription("测试密码规则");
        return passwordConfig;
    }

}