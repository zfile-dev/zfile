package im.zhaojun.zfile.module.user.service;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.user.mapper.UserPreferenceMapper;
import im.zhaojun.zfile.module.user.model.entity.UserPreference;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 用户个人偏好 Service。
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class UserPreferenceService {

    private static final Set<Double> VIDEO_SPEEDS = Set.of(0.5, 0.75, 1.0, 1.25, 1.5, 2.0);

    private static final Set<String> VIDEO_SETTINGS = Set.of("speed", "volume", "auto", "next");

    private static final Set<String> VIDEO_SCOPES = Set.of("once", "file", "browser", "account");

    private static final Set<String> ALLOWED_KEYS = Set.of(
            "zfile-setting-cache-pc",
            "zfile-setting-cache-mobile",
            "zfile-admin-sidebar-collapsed",
            "zfile-dialog-fullscreen",
            "zfile-file-tree-names",
            "zfile-file-tree-desktop-open",
            "zfile-file-tree-mobile-open",
            "zfile-upload-drop-paste-mode-v2",
            "zfile-audio-player-v2",
            "audio.theme",
            "audio.recordStyle",
            "zfile-editor-theme",
            "zfile-editor-line-wrapping",
            "zfile-editor-line-numbers",
            "zfile-pdf-viewer-zoom",
            "zfile-pdf-viewer-show-all-pages",
            "zfile-pdf-viewer-key-scroll-preset",
            "zfile-video-sidebar-visible",
            "zfile-video-auto-player-next",
            "zfile-video-auto-player",
            "zfile-video-memory-scopes",
            "zfile-video-speed",
            "zfile-video-volume",
            "zfile-3d-color",
            "zfile-context-menu-custom",
            "zfile-header-action-custom",
            "zfile-action-bar-custom",
            "vueuse-color-scheme",
            "zfile:newFile:autoOpen",
            "zfile-video-episode-expanded",
            "zfile-group-collapse",
            "zfile-announcement-preference",
            "zfile-generate-link-qrcode-style"
    );

    @Resource
    private UserPreferenceMapper userPreferenceMapper;

    @Resource
    private ObjectMapper objectMapper;

    /**
     * 偏好写入在进程内串行执行。SQLite 同一时间只允许一个写事务，多个标签页同时批量保存时，并发的 upsert 事务会触发写锁错误；
     * SQLite 的写锁作用于整个数据库，按用户分锁仍会让不同用户的写入互相冲突，因此使用全局锁。
     */
    private final Lock writeLock = new ReentrantLock();

    /**
     * 查询指定用户所有可同步偏好。
     *
     * @param   userId
     *          用户 ID
     * @return  偏好键值映射
     */
    public Map<String, JsonNode> listByUserId(Integer userId) {
        List<UserPreference> preferences = userPreferenceMapper.listByUserId(userId);
        Map<String, JsonNode> result = new LinkedHashMap<>();
        for (UserPreference preference : preferences) {
            String preferenceKey = preference.getPreferenceKey();
            if (!ALLOWED_KEYS.contains(preferenceKey)) {
                continue;
            }
            try {
                result.put(preferenceKey, objectMapper.readTree(preference.getPreferenceValue()));
            } catch (JacksonException e) {
                log.warn("用户偏好 JSON 解析失败, userId: {}, key: {}", userId, preferenceKey, e);
            }
        }
        return result;
    }

    /**
     * 批量保存用户偏好。
     *
     * @param   userId
     *          用户 ID
     * @param   preferences
     *          偏好键值映射
     */
    public void batchSave(Integer userId, Map<String, JsonNode> preferences) {
        preferences.forEach(this::checkPreference);
        List<UserPreference> preferenceList = preferences.entrySet().stream()
                .map(entry -> buildPreference(userId, entry.getKey(), entry.getValue()))
                .toList();
        savePreferences(preferenceList);
    }

    private void checkPreference(String preferenceKey, JsonNode value) {
        if (!ALLOWED_KEYS.contains(preferenceKey)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "不支持同步该偏好: " + preferenceKey);
        }
        boolean valid = switch (preferenceKey) {
            case "zfile-file-tree-names" -> value != null && value.isTextual() && Set.of("fit", "full").contains(value.textValue());
            case "zfile-dialog-fullscreen", "zfile-file-tree-desktop-open", "zfile-file-tree-mobile-open" -> value != null && value.isBoolean();
            case "zfile-video-speed" -> value != null && value.isNumber() && VIDEO_SPEEDS.contains(value.doubleValue());
            case "zfile-video-volume" -> value != null && value.isNumber() && value.doubleValue() > 0 && value.doubleValue() <= 1;
            case "zfile-video-memory-scopes" -> value != null && value.isObject() && value.properties().stream().allMatch(entry ->
                    VIDEO_SETTINGS.contains(entry.getKey()) && entry.getValue().isTextual() && VIDEO_SCOPES.contains(entry.getValue().textValue()));
            default -> true;
        };
        if (!valid) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "无效的偏好值: " + preferenceKey);
        }
    }

    private void savePreferences(List<UserPreference> preferences) {
        writeLock.lock();
        try {
            userPreferenceMapper.batchUpsert(preferences);
        } finally {
            writeLock.unlock();
        }
    }

    private UserPreference buildPreference(Integer userId, String preferenceKey, JsonNode value) {
        Date now = new Date();
        UserPreference preference = new UserPreference();
        preference.setUserId(userId);
        preference.setPreferenceKey(preferenceKey);
        preference.setPreferenceValue(value.toString());
        preference.setCreateTime(now);
        preference.setUpdateTime(now);
        return preference;
    }

}