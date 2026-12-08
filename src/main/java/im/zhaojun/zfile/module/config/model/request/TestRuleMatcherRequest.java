package im.zhaojun.zfile.module.config.model.request;

import im.zhaojun.zfile.core.constant.RuleTypeConstant;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class TestRuleMatcherRequest {

    @Schema(title = "规则类型", allowableValues = {RuleTypeConstant.IP, RuleTypeConstant.REGEX,
            RuleTypeConstant.ANT_PATH, RuleTypeConstant.SPRING_SIMPLE})
    @NotBlank(message = "规则类型不能为空")
    @Pattern(regexp = RuleTypeConstant.IP + "|" + RuleTypeConstant.REGEX + "|"
            + RuleTypeConstant.ANT_PATH + "|" + RuleTypeConstant.SPRING_SIMPLE,
            message = "不支持的规则类型")
    private String ruleType;

    @NotBlank(message = "规则不能为空")
    private String rules;

    @NotBlank(message = "测试值不能为空")
    private String testValue;

}