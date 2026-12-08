package im.zhaojun.zfile.module.user.controller;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.onlyoffice.context.OnlyOfficeCallbackContext;
import im.zhaojun.zfile.module.user.model.request.BatchSaveUserPreferenceRequest;
import im.zhaojun.zfile.module.user.service.UserPreferenceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link UserPreferenceController} 控制器测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("UserPreferenceController 控制器测试")
class UserPreferenceControllerTest {

    @Mock
    private UserPreferenceService userPreferenceService;

    @InjectMocks
    private UserPreferenceController controller;

    private final ObjectMapper objectMapper = JsonMapper.builderWithJackson2Defaults().build();

    @BeforeEach
    void setUp() {
        OnlyOfficeCallbackContext.set(20, "/users/demo/");
    }

    @AfterEach
    void tearDown() {
        OnlyOfficeCallbackContext.clear();
    }

    @Test
    @DisplayName("查询偏好应使用当前用户 ID")
    void list_shouldUseCurrentUserId() {
        Map<String, JsonNode> preferences = Map.of("zfile-admin-sidebar-collapsed", objectMapper.valueToTree(true));
        when(userPreferenceService.listByUserId(20)).thenReturn(preferences);

        AjaxJson<Map<String, JsonNode>> result = controller.list();

        assertSame(preferences, result.getData());
    }

    @Test
    @DisplayName("批量保存偏好应使用当前用户 ID")
    void batchSave_shouldUseCurrentUserId() {
        BatchSaveUserPreferenceRequest request = new BatchSaveUserPreferenceRequest();
        Map<String, JsonNode> preferences = Map.of("zfile-editor-theme", objectMapper.valueToTree("default"));
        request.setPreferences(preferences);

        AjaxJson<Void> result = controller.batchSave(request);

        assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
        verify(userPreferenceService).batchSave(20, preferences);
    }

}