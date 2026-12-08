package im.zhaojun.zfile.module.storage.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import im.zhaojun.zfile.core.util.CollectionUtils;
import im.zhaojun.zfile.module.filter.mapper.FilterConfigMapper;
import im.zhaojun.zfile.module.filter.model.entity.FilterConfig;
import im.zhaojun.zfile.module.readme.mapper.ReadmeConfigMapper;
import im.zhaojun.zfile.module.readme.model.entity.ReadmeConfig;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 存储源规则匹配模式元数据回填器。
 *
 * @author zhaojun
 */
@Slf4j
@Component
public class StorageRuleMetadataBackfillRunner implements ApplicationRunner {

    @Resource
    private ReadmeConfigMapper readmeConfigMapper;

    @Resource
    private FilterConfigMapper filterConfigMapper;

    @Resource
    private StorageRuleMatchModeAssembler storageRuleMatchModeAssembler;


    /**
     * 启动时回填历史目录文档与文件过滤规则的匹配模式元数据。
     *
     * @param   args
     *          启动参数
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        int readmeUpdateSize = backfillReadmeConfig();
        int filterUpdateSize = backfillFilterConfig();
        if (readmeUpdateSize > 0 || filterUpdateSize > 0) {
            log.info("存储源规则匹配模式元数据回填完成, 目录文档更新 {} 条, 文件过滤更新 {} 条",
                    readmeUpdateSize, filterUpdateSize);
        }
    }


    private int backfillReadmeConfig() {
        List<ReadmeConfig> missingMetadataList = readmeConfigMapper.selectList(
                new QueryWrapper<ReadmeConfig>()
                        .isNull("match_mode"));

        if (CollectionUtils.isEmpty(missingMetadataList)) {
            return 0;
        }

        int updateSize = 0;
        for (ReadmeConfig readmeConfig : missingMetadataList) {
            String expression = readmeConfig.getExpression();
            storageRuleMatchModeAssembler.fillLegacyMetadataOnly(readmeConfig);
            readmeConfig.setExpression(expression);
            updateSize += readmeConfigMapper.updateById(readmeConfig);
        }
        return updateSize;
    }


    private int backfillFilterConfig() {
        List<FilterConfig> missingMetadataList = filterConfigMapper.selectList(
                new QueryWrapper<FilterConfig>()
                        .isNull("match_mode"));

        if (CollectionUtils.isEmpty(missingMetadataList)) {
            return 0;
        }

        int updateSize = 0;
        for (FilterConfig filterConfig : missingMetadataList) {
            String expression = filterConfig.getExpression();
            storageRuleMatchModeAssembler.fillLegacyMetadataOnly(filterConfig);
            filterConfig.setExpression(expression);
            updateSize += filterConfigMapper.updateById(filterConfig);
        }
        return updateSize;
    }

}