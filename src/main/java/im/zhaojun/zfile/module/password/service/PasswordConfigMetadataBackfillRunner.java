package im.zhaojun.zfile.module.password.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import im.zhaojun.zfile.core.util.CollectionUtils;
import im.zhaojun.zfile.module.password.mapper.PasswordConfigMapper;
import im.zhaojun.zfile.module.password.model.entity.PasswordConfig;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 密码规则匹配模式元数据回填器。
 *
 * @author zhaojun
 */
@Slf4j
@Component
public class PasswordConfigMetadataBackfillRunner implements ApplicationRunner {

    @Resource
    private PasswordConfigMapper passwordConfigMapper;

    @Resource
    private PasswordRuleAssembler passwordRuleAssembler;


    /**
     * 启动时回填历史密码规则的匹配模式元数据。
     *
     * @param   args
     *          启动参数
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        List<PasswordConfig> missingMetadataList = passwordConfigMapper.selectList(
                new QueryWrapper<PasswordConfig>()
                        .isNull("match_mode"));

        if (CollectionUtils.isEmpty(missingMetadataList)) {
            return;
        }

        int updateSize = 0;
        for (PasswordConfig passwordConfig : missingMetadataList) {
            String expression = passwordConfig.getExpression();
            passwordRuleAssembler.fillLegacyMetadataOnly(passwordConfig);
            passwordConfig.setExpression(expression);
            updateSize += passwordConfigMapper.updateById(passwordConfig);
        }

        log.info("密码规则匹配模式元数据回填完成, 待处理 {} 条, 更新 {} 条",
                missingMetadataList.size(), updateSize);
    }

}