package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.module.filter.mapper.FilterConfigMapper;
import im.zhaojun.zfile.module.filter.model.entity.FilterConfig;
import im.zhaojun.zfile.module.readme.mapper.ReadmeConfigMapper;
import im.zhaojun.zfile.module.readme.model.entity.ReadmeConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link StorageRuleMetadataBackfillRunner} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("StorageRuleMetadataBackfillRunner 单元测试")
class StorageRuleMetadataBackfillRunnerTest {

    @Mock
    private ReadmeConfigMapper readmeConfigMapper;

    @Mock
    private FilterConfigMapper filterConfigMapper;

    @Mock
    private StorageRuleMatchModeAssembler storageRuleMatchModeAssembler;

    @InjectMocks
    private StorageRuleMetadataBackfillRunner storageRuleMetadataBackfillRunner;

    @Nested
    @DisplayName("run")
    class RunTest {

        @Test
        @DisplayName("没有待回填规则时不更新")
        void run_noMissingMetadata_shouldNotUpdate() {
            when(readmeConfigMapper.selectList(any())).thenReturn(Collections.emptyList());
            when(filterConfigMapper.selectList(any())).thenReturn(Collections.emptyList());

            storageRuleMetadataBackfillRunner.run(null);

            verify(readmeConfigMapper, never()).updateById(any(ReadmeConfig.class));
            verify(filterConfigMapper, never()).updateById(any(FilterConfig.class));
        }


        @Test
        @DisplayName("存在待回填规则时应保留 expression 并更新元数据")
        void run_missingMetadata_shouldKeepExpressionAndUpdateMetadata() {
            ReadmeConfig readmeConfig = new ReadmeConfig();
            readmeConfig.setId(1);
            readmeConfig.setExpression("/docs/**/intro");
            FilterConfig filterConfig = new FilterConfig();
            filterConfig.setId(2);
            filterConfig.setExpression("/**/*.tmp");
            when(readmeConfigMapper.selectList(any())).thenReturn(List.of(readmeConfig));
            when(filterConfigMapper.selectList(any())).thenReturn(List.of(filterConfig));
            when(readmeConfigMapper.updateById(readmeConfig)).thenReturn(1);
            when(filterConfigMapper.updateById(filterConfig)).thenReturn(1);
            doAnswer(invocation -> {
                invocation.<ReadmeConfig>getArgument(0).setExpression("/rewritten");
                return null;
            }).when(storageRuleMatchModeAssembler).fillLegacyMetadataOnly(readmeConfig);
            doAnswer(invocation -> {
                invocation.<FilterConfig>getArgument(0).setExpression("/rewritten");
                return null;
            }).when(storageRuleMatchModeAssembler).fillLegacyMetadataOnly(filterConfig);

            storageRuleMetadataBackfillRunner.run(null);

            verify(storageRuleMatchModeAssembler).fillLegacyMetadataOnly(readmeConfig);
            verify(storageRuleMatchModeAssembler).fillLegacyMetadataOnly(filterConfig);
            verify(readmeConfigMapper).updateById(readmeConfig);
            verify(filterConfigMapper).updateById(filterConfig);
            assertEquals("/docs/**/intro", readmeConfig.getExpression());
            assertEquals("/**/*.tmp", filterConfig.getExpression());
        }

    }

}