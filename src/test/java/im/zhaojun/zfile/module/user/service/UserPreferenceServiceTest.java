package im.zhaojun.zfile.module.user.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.user.mapper.UserPreferenceMapper;
import im.zhaojun.zfile.module.user.model.entity.UserPreference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link UserPreferenceService} 测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("UserPreferenceService 测试")
class UserPreferenceServiceTest {

    @Mock
    private UserPreferenceMapper userPreferenceMapper;

    @Spy
    private ObjectMapper objectMapper = JsonMapper.builderWithJackson2Defaults().build();

    @InjectMocks
    private UserPreferenceService userPreferenceService;

    @Nested
    @DisplayName("listByUserId")
    class ListByUserIdTest {

        @ParameterizedTest
        @CsvSource(value = {
                "zfile-admin-sidebar-collapsed|true",
                "audio.theme|\"day\"",
                "audio.recordStyle|\"cover\"",
                "vueuse-color-scheme|\"auto\"",
                "zfile:newFile:autoOpen|false",
                "zfile-video-episode-expanded|true",
                "zfile-video-memory-scopes|{\"speed\":\"account\"}",
                "zfile-video-speed|1.5",
                "zfile-video-volume|0.4",
                "zfile-group-collapse|{\"time::table::local::/\":{\"today\":true}}",
                "zfile-announcement-preference|{\"hash\":\"announcement-v1\",\"hidden\":true}",
                "zfile-generate-link-qrcode-style|\"a2\""
        }, delimiter = '|')
        @DisplayName("读取偏好时应还原 JSON 类型")
        void listByUserId_validJson_shouldReturnJsonNode(String preferenceKey, String jsonValue) throws Exception {
            UserPreference preference = new UserPreference();
            preference.setPreferenceKey(preferenceKey);
            preference.setPreferenceValue(jsonValue);
            when(userPreferenceMapper.listByUserId(10)).thenReturn(List.of(preference));

            Map<String, JsonNode> result = userPreferenceService.listByUserId(10);

            assertEquals(objectMapper.readTree(jsonValue), result.get(preferenceKey));
        }

        @ParameterizedTest
        @ValueSource(strings = {"zfile-pwd-cache", "zfile-generate-link-qrcode-bg"})
        @DisplayName("读取偏好时应忽略非白名单 key")
        void listByUserId_unknownKey_shouldIgnore(String preferenceKey) {
            UserPreference preference = new UserPreference();
            preference.setPreferenceKey(preferenceKey);
            preference.setPreferenceValue("{\"a\":\"b\"}");
            when(userPreferenceMapper.listByUserId(10)).thenReturn(List.of(preference));

            Map<String, JsonNode> result = userPreferenceService.listByUserId(10);

            assertTrue(result.isEmpty());
        }

    }

    @Nested
    @DisplayName("batchSave")
    class BatchSaveTest {

        @Test
        @DisplayName("新增偏好时应写入当前用户和 JSON 值")
        void batchSave_notExists_shouldInsert() throws Exception {
            JsonNode value = objectMapper.readTree("{\"theme\":\"default\"}");

            userPreferenceService.batchSave(10, Map.of("zfile-audio-player-v2", value));

            ArgumentCaptor<List<UserPreference>> captor = preferenceListCaptor();
            verify(userPreferenceMapper).batchUpsert(captor.capture());
            UserPreference saved = captor.getValue().getFirst();
            assertEquals(10, saved.getUserId());
            assertEquals("zfile-audio-player-v2", saved.getPreferenceKey());
            assertEquals("{\"theme\":\"default\"}", saved.getPreferenceValue());
        }

        @ParameterizedTest
        @CsvSource(value = {
                "zfile-dialog-fullscreen|true",
                "zfile-file-tree-names|\"full\"",
                "zfile-file-tree-names|\"fit\"",
                "zfile-file-tree-desktop-open|false",
                "zfile-file-tree-mobile-open|true",
                "zfile-header-action-custom|{\"enabled\":true,\"primaryGroups\":[],\"more\":[],\"hidden\":[]}",
                "audio.theme|\"day\"",
                "audio.recordStyle|\"cover\"",
                "vueuse-color-scheme|\"auto\"",
                "zfile:newFile:autoOpen|false",
                "zfile-video-episode-expanded|true",
                "zfile-video-memory-scopes|{\"speed\":\"account\"}",
                "zfile-video-speed|1.5",
                "zfile-video-volume|0.4",
                "zfile-group-collapse|{\"time::table::local::/\":{\"today\":true}}",
                "zfile-announcement-preference|{\"hash\":\"announcement-v1\",\"hidden\":true}",
                "zfile-generate-link-qrcode-style|\"a2\""
        }, delimiter = '|')
        @DisplayName("个性化偏好应允许保存")
        void batchSave_supportedPreference_shouldInsert(String preferenceKey, String jsonValue) throws Exception {
            JsonNode value = objectMapper.readTree(jsonValue);

            userPreferenceService.batchSave(10, Map.of(preferenceKey, value));

            ArgumentCaptor<List<UserPreference>> captor = preferenceListCaptor();
            verify(userPreferenceMapper).batchUpsert(captor.capture());
            assertEquals(preferenceKey, captor.getValue().getFirst().getPreferenceKey());
            assertEquals(jsonValue, captor.getValue().getFirst().getPreferenceValue());
        }

        @ParameterizedTest
        @CsvSource(value = {
                "zfile-dialog-fullscreen|\"false\"",
                "zfile-file-tree-names|\"auto\"",
                "zfile-file-tree-desktop-open|1",
                "zfile-file-tree-mobile-open|\"false\"",
                "zfile-video-memory-scopes|[]",
                "zfile-video-memory-scopes|{\"speed\":\"folder\"}",
                "zfile-video-memory-scopes|{\"history\":\"account\"}",
                "zfile-video-speed|1.75",
                "zfile-video-volume|1.2",
                "zfile-video-volume|0"
        }, delimiter = '|')
        @DisplayName("含有无效偏好时整批拒绝写入")
        void batchSave_invalidPreference_shouldRejectBatch(String key, String json) throws Exception {
            Map<String, JsonNode> values = Map.of(key, objectMapper.readTree(json), "audio.theme", objectMapper.readTree("\"day\""));

            assertThrows(BizException.class, () -> userPreferenceService.batchSave(10, values));
            verify(userPreferenceMapper, never()).batchUpsert(anyList());
        }

        @ParameterizedTest
        @ValueSource(strings = {"zfile-pwd-cache", "zfile-generate-link-qrcode-bg"})
        @DisplayName("非白名单 key 应拒绝保存")
        void batchSave_unknownKey_shouldThrow(String preferenceKey) throws Exception {
            JsonNode value = objectMapper.readTree("{}");

            assertThrows(BizException.class, () -> userPreferenceService.batchSave(10, Map.of(preferenceKey, value)));
            verify(userPreferenceMapper, never()).batchUpsert(anyList());
        }

        @Test
        @DisplayName("批量保存应通过一条 upsert 写入")
        void batchSave_validKeys_shouldSaveAll() throws Exception {
            Map<String, JsonNode> preferences = Map.of(
                    "zfile-editor-theme", objectMapper.readTree("\"default\""),
                    "audio.theme", objectMapper.readTree("\"day\""),
                    "audio.recordStyle", objectMapper.readTree("\"cover\"")
            );
            userPreferenceService.batchSave(10, preferences);

            ArgumentCaptor<List<UserPreference>> captor = preferenceListCaptor();
            verify(userPreferenceMapper).batchUpsert(captor.capture());
            assertEquals(3, captor.getValue().size());
            assertEquals(
                    List.of("audio.recordStyle", "audio.theme", "zfile-editor-theme"),
                    captor.getValue().stream().map(UserPreference::getPreferenceKey).sorted().toList());
        }

        @Test
        @DisplayName("批量保存包含非白名单偏好时应整批拒绝")
        void batchSave_unknownKey_shouldRejectAll() throws Exception {
            Map<String, JsonNode> preferences = new LinkedHashMap<>();
            preferences.put("zfile-editor-theme", objectMapper.readTree("\"default\""));
            preferences.put("zfile-pwd-cache", objectMapper.readTree("{}"));

            assertThrows(BizException.class, () -> userPreferenceService.batchSave(10, preferences));

            verify(userPreferenceMapper, never()).batchUpsert(anyList());
        }

    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static ArgumentCaptor<List<UserPreference>> preferenceListCaptor() {
        return ArgumentCaptor.forClass((Class) List.class);
    }

}