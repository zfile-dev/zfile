package im.zhaojun.zfile.module.storage.controller.helper;

import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.storage.model.request.TestGlobPatternRequest;
import im.zhaojun.zfile.module.storage.model.result.TestGlobPatternResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Glob 规则测试 Controller")
class GlobPatternTestControllerTest {

    private final GlobPatternTestController controller = new GlobPatternTestController();

    @Test
    @DisplayName("跳过空表达式并返回每条规则的匹配结果")
    void testGlobPattern_skipBlankExpressions() {
        TestGlobPatternRequest request = new TestGlobPatternRequest();
        request.setTestPath("/docs/readme");
        request.setExpressions(List.of("/docs/**", "", "/images/**"));

        AjaxJson<List<TestGlobPatternResult>> result = controller.testGlobPattern(request);

        List<TestGlobPatternResult> data = result.getData();
        assertEquals(2, data.size());
        assertEquals("/docs/**", data.get(0).getExpression());
        assertTrue(data.get(0).isMatched());
        assertEquals("/images/**", data.get(1).getExpression());
        assertFalse(data.get(1).isMatched());
    }

}