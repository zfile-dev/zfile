package im.zhaojun.zfile.module.storage.controller.helper;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.PatternMatcherUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.model.request.TestGlobPatternRequest;
import im.zhaojun.zfile.module.storage.model.result.TestGlobPatternResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

/**
 * @author zhaojun
 */
@Tag(name = "存储路径规则测试 Controller")
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin")
@RestController
public class GlobPatternTestController {

    /**
     * 测试 Glob 规则匹配，返回每个规则的匹配结果
     *
     * @param   request
     *          测试请求，包含规则列表和测试路径
     * @return  每个规则的匹配结果列表
     */
    @Operation(summary = "测试 Glob 规则匹配")
    @PostMapping("/glob-pattern-test")
    public AjaxJson<List<TestGlobPatternResult>> testGlobPattern(@RequestBody @Valid TestGlobPatternRequest request) {
        List<TestGlobPatternResult> results = new ArrayList<>();

        String testPath = request.getTestPath();
        for (String expression : request.getExpressions()) {
            if (StringUtils.isBlank(expression)) {
                continue;
            }
            boolean matched = PatternMatcherUtils.testCompatibilityGlobPattern(expression, testPath);
            results.add(new TestGlobPatternResult(expression, matched));
        }

        return AjaxJson.getSuccessData(results);
    }

}