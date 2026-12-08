package im.zhaojun.zfile.module.password.service;

import im.zhaojun.zfile.module.password.mapper.PasswordConfigMapper;
import im.zhaojun.zfile.module.password.model.entity.PasswordConfig;
import im.zhaojun.zfile.module.password.model.enums.PasswordMatchModeEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link PasswordConfigMetadataBackfillRunner} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PasswordConfigMetadataBackfillRunner 单元测试")
class PasswordConfigMetadataBackfillRunnerTest {

    @Mock
    private PasswordConfigMapper passwordConfigMapper;

    @Mock
    private PasswordRuleAssembler passwordRuleAssembler;

    @InjectMocks
    private PasswordConfigMetadataBackfillRunner passwordConfigMetadataBackfillRunner;

    @Nested
    @DisplayName("run")
    class RunTest {

        @Test
        @DisplayName("没有待回填规则时不更新")
        void run_noMissingMetadata_shouldNotUpdate() {
            when(passwordConfigMapper.selectList(any())).thenReturn(Collections.emptyList());

            passwordConfigMetadataBackfillRunner.run(null);

            verify(passwordConfigMapper, never()).updateById(any(PasswordConfig.class));
        }


        @Test
        @DisplayName("存在待回填规则时应在更新前补齐元数据")
        void run_missingMetadata_shouldFillMetadataBeforeUpdate() {
            PasswordConfig passwordConfig = new PasswordConfig();
            passwordConfig.setId(1);
            passwordConfig.setExpression("/docs/**/secret");
            when(passwordConfigMapper.selectList(any())).thenReturn(List.of(passwordConfig));
            doAnswer(invocation -> {
                PasswordConfig target = invocation.getArgument(0);
                target.setMatchMode(PasswordMatchModeEnum.FOLDER_AND_DESCENDANTS);
                return null;
            }).when(passwordRuleAssembler).fillLegacyMetadataOnly(passwordConfig);
            List<PasswordMatchModeEnum> modeAtUpdate = new ArrayList<>();
            when(passwordConfigMapper.updateById(passwordConfig)).thenAnswer(invocation -> {
                modeAtUpdate.add(passwordConfig.getMatchMode());
                return 1;
            });

            passwordConfigMetadataBackfillRunner.run(null);

            assertEquals(List.of(PasswordMatchModeEnum.FOLDER_AND_DESCENDANTS), modeAtUpdate);
        }

    }

}