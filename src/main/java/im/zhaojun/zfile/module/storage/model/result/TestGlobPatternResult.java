package im.zhaojun.zfile.module.storage.model.result;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Glob 规则测试结果
 *
 * @author zhaojun
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TestGlobPatternResult {

    /**
     * 规则表达式
     */
    private String expression;

    /**
     * 是否匹配
     */
    private boolean matched;

}