package im.zhaojun.zfile.module.config.controller;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import im.zhaojun.zfile.core.constant.RuleTypeConstant;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.GlobalExceptionHandler;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.config.model.request.TestRuleMatcherRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("规则匹配测试 Controller")
class RuleMatcherTestControllerTest {

    private final RuleMatcherTestController controller = new RuleMatcherTestController();

    @Nested
    @DisplayName("规则匹配测试")
    class TestRule {

        @Test
        @DisplayName("返回第一个匹配的规则")
        void testRule_firstMatchedRule() {
            TestRuleMatcherRequest request = new TestRuleMatcherRequest();
            request.setRuleType(RuleTypeConstant.REGEX);
            request.setRules(".*\\.png\n.*\\.zip\n.*\\.txt");
            request.setTestValue("backup.zip");

            AjaxJson<String> result = controller.testRule(request);

            assertEquals(".*\\.zip", result.getData());
        }

    }

    @Nested
    @DisplayName("接口规则类型校验")
    class RuleTypeValidation {

        private final ObjectMapper objectMapper = JsonMapper.builderWithJackson2Defaults().build();

        private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        @ParameterizedTest
        @CsvSource({
                "ip, 192.168.1.0/24, 192.168.1.10",
                "regex, .*\\.zip, backup.zip",
                "antPath, /files/**, /files/backup.zip",
                "springSimple, *curl*, curl/8.0.1"
        })
        @DisplayName("支持的规则类型返回匹配结果")
        void testRule_supportedRuleType(String ruleType, String rule, String testValue) throws Exception {
            TestRuleMatcherRequest request = new TestRuleMatcherRequest();
            request.setRuleType(ruleType);
            request.setRules(rule);
            request.setTestValue(testValue);

            mockMvc.perform(post("/api/admin/rule-test")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsBytes(request)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data").value(rule));
        }

        @ParameterizedTest
        @ValueSource(strings = {"ipSubnet", "unknown", "IP", "ip "})
        @DisplayName("不支持的规则类型返回参数错误")
        void testRule_unsupportedRuleType(String ruleType) throws Exception {
            TestRuleMatcherRequest request = new TestRuleMatcherRequest();
            request.setRuleType(ruleType);
            request.setRules("192.168.1.0/24");
            request.setTestValue("192.168.1.10");

            mockMvc.perform(post("/api/admin/rule-test")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsBytes(request)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.BIZ_BAD_REQUEST.getCode()))
                    .andExpect(jsonPath("$.data.ruleType").value("不支持的规则类型"));
        }

    }

}