package im.zhaojun.zfile.module.storage.model.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * Glob 规则测试请求
 *
 * @author zhaojun
 */
@Data
public class TestGlobPatternRequest {

    /**
     * 规则表达式列表
     */
    @NotEmpty(message = "规则列表不能为空")
    private List<String> expressions;

    /**
     * 测试路径
     */
    @NotBlank(message = "测试路径不能为空")
    private String testPath;

}