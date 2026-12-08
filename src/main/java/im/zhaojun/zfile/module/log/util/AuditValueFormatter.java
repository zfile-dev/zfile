package im.zhaojun.zfile.module.log.util;

import cn.hutool.core.util.StrUtil;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.json.JsonUtil;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 构造审计变更明细，并对字段值脱敏和截断。
 *
 * @author zhaojun
 */
public final class AuditValueFormatter {

    /** 审计明细中单个字段值的最大预览长度，超出则截断并追加省略号。 */
    private static final int AUDIT_DETAIL_VALUE_PREVIEW_LENGTH = 200;

    /** detail 超限截断 stub 中为 JSON 结构与转义预留的字节数。 */
    private static final int DETAIL_PREVIEW_RESERVE_BYTES = 256;

    private AuditValueFormatter() {
    }

    /**
     * 构建单个字段的审计变更项，对新旧值做脱敏与截断。
     *
     * @param   fieldName
     *          字段名
     *
     * @param   oldValue
     *          旧值
     *
     * @param   newValue
     *          新值
     *
     * @return  形如 {@code {field, oldValue, newValue}} 的有序 Map
     */
    public static Map<String, Object> buildChange(String fieldName, Object oldValue, Object newValue) {
        Map<String, Object> change = new LinkedHashMap<>();
        change.put("field", fieldName);
        change.put("oldValue", sanitize(fieldName, oldValue));
        change.put("newValue", sanitize(fieldName, newValue));
        return change;
    }

    /**
     * 字段值实际变化时追加标准审计变更项。
     *
     * @param   changes
     *          变更项列表
     * @param   fieldName
     *          字段名
     * @param   oldValue
     *          旧值
     * @param   newValue
     *          新值
     */
    public static void addChange(List<Map<String, Object>> changes, String fieldName,
                                 Object oldValue, Object newValue) {
        if (!Objects.equals(oldValue, newValue)) {
            changes.add(buildChange(fieldName, oldValue, newValue));
        }
    }

    /**
     * 将标准变更项列表封装为审计明细。
     *
     * @param   changes
     *          变更项列表
     * @return  包含 changedFields 与 changes 的审计明细
     */
    public static Map<String, Object> buildChangeDetail(List<Map<String, Object>> changes) {
        List<String> changedFields = changes.stream()
                .map(change -> String.valueOf(change.get("field")))
                .toList();
        return detail("changedFields", changedFields, "changes", changes);
    }

    /**
     * 构建单字段标准审计明细，字段未变化时返回空变更列表。
     *
     * @param   fieldName
     *          字段名
     * @param   oldValue
     *          旧值
     * @param   newValue
     *          新值
     * @return  标准审计明细
     */
    public static Map<String, Object> buildChangeDetail(String fieldName, Object oldValue, Object newValue) {
        List<Map<String, Object>> changes = new java.util.ArrayList<>();
        addChange(changes, fieldName, oldValue, newValue);
        return buildChangeDetail(changes);
    }

    /**
     * 对字段值做脱敏与截断；对未被改写的布尔 / 数值保留其原始类型。
     *
     * @param   fieldName
     *          字段名（用于按字段策略脱敏）
     *
     * @param   value
     *          原始值
     *
     * @return  脱敏截断后的值
     */
    public static Object sanitize(String fieldName, Object value) {
        if (value == null) {
            return null;
        }
        String rawValue = String.valueOf(value);
        String sanitizedValue = truncate(LogSanitizer.sanitizeAuditValue(fieldName, rawValue));
        if (Objects.equals(rawValue, sanitizedValue) && (value instanceof Boolean || value instanceof Number)) {
            return value;
        }
        return sanitizedValue;
    }

    /**
     * 按预览长度截断字符串，超长则追加省略号。
     *
     * @param   value
     *          原始字符串
     *
     * @return  截断后的字符串
     */
    public static String truncate(String value) {
        return StrUtil.maxLength(value, AUDIT_DETAIL_VALUE_PREVIEW_LENGTH);
    }

    /**
     * 以键值对序列构建审计明细，值为 null 的键值对跳过。
     *
     * @param   keyValues
     *          键值对序列（key1, value1, key2, value2, ...）
     *
     * @return  保持插入顺序的明细 Map
     */
    public static Map<String, Object> detail(Object... keyValues) {
        Map<String, Object> detail = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            Object value = keyValues[i + 1];
            if (value != null) {
                detail.put(String.valueOf(keyValues[i]), value);
            }
        }
        return detail;
    }

    /**
     * 构建操作失败的审计明细，只含按 error 字段脱敏并截断的异常消息。
     *
     * @param   error
     *          导致操作失败的异常
     *
     * @return  含 error 键的明细 Map；异常消息为 null 时为空 Map
     */
    public static Map<String, Object> errorDetail(Throwable error) {
        return detail("error", sanitize("error", error.getMessage()));
    }

    /**
     * 在已有明细基础上追加扩展键值对与脱敏后的 message。
     * 扩展值为 null 或空白字符串时跳过；message 为 null 时不追加。
     *
     * @param   source
     *          原始明细（不被修改）
     *
     * @param   message
     *          追加的消息，写入前经审计消息脱敏
     *
     * @param   extraKeyValues
     *          扩展键值对序列（key1, value1, ...）
     *
     * @return  合并后的新明细 Map
     */
    public static Map<String, Object> detailWithMessage(Map<String, Object> source, String message, Object... extraKeyValues) {
        Map<String, Object> detail = new LinkedHashMap<>(source);
        for (int i = 0; i + 1 < extraKeyValues.length; i += 2) {
            Object value = extraKeyValues[i + 1];
            if (value == null || (value instanceof CharSequence sequence && sequence.toString().isBlank())) {
                continue;
            }
            detail.put(String.valueOf(extraKeyValues[i]), value);
        }
        if (message != null) {
            detail.put("message", LogSanitizer.sanitizeAuditMessage(message));
        }
        return detail;
    }

    /**
     * 超出 UTF-8 字节上限时返回可解析的 JSON 摘要，保留原大小、上限和内容前缀。
     * 按转义后的大小缩短前缀；若上限小于空摘要本身，仍返回完整摘要。
     *
     * @param   json
     *          已脱敏的 detail JSON 文本
     * @param   maxBytes
     *          UTF-8 字节上限，与 audit_log.detail 列宽对齐
     * @return  原始内容或截断后的 stub JSON
     */
    public static String toSafeDetailJson(String json, int maxBytes) {
        if (json == null) {
            return null;
        }
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= maxBytes) {
            return json;
        }

        int previewBudget = Math.max(0, maxBytes - DETAIL_PREVIEW_RESERVE_BYTES);
        String preview = utf8SafeSubstring(json, previewBudget);
        String stubJson = buildTruncatedDetailJson(bytes.length, maxBytes, preview);
        // JSON 转义可能放大 stub 体积，必要时缩短 preview 直至 stub 不超限或 preview 被清空
        while (stubJson.getBytes(StandardCharsets.UTF_8).length > maxBytes && !preview.isEmpty()) {
            previewBudget = previewBudget / 2;
            preview = utf8SafeSubstring(preview, previewBudget);
            stubJson = buildTruncatedDetailJson(bytes.length, maxBytes, preview);
        }
        return stubJson;
    }

    /**
     * 按 UTF-8 字节上限截取字符串前缀，保证不切断多字节码点。
     *
     * @param   value
     *          原始字符串
     * @param   maxBytes
     *          UTF-8 字节上限
     * @return  不超过字节上限的前缀
     */
    public static String utf8SafeSubstring(String value, int maxBytes) {
        if (value == null) {
            return null;
        }
        if (maxBytes <= 0) {
            return "";
        }

        StringBuilder result = new StringBuilder(value.length());
        int byteCount = 0;
        for (int i = 0; i < value.length(); ) {
            int codePoint = value.codePointAt(i);
            String current = new String(Character.toChars(codePoint));
            int currentBytes = current.getBytes(StandardCharsets.UTF_8).length;
            if (byteCount + currentBytes > maxBytes) {
                break;
            }
            result.append(current);
            byteCount += currentBytes;
            i += Character.charCount(codePoint);
        }
        return result.toString();
    }

    private static String buildTruncatedDetailJson(int originalSizeBytes, int maxBytes, String preview) {
        Map<String, Object> stub = new LinkedHashMap<>();
        stub.put("truncated", true);
        stub.put("originalSizeBytes", originalSizeBytes);
        stub.put("limitBytes", maxBytes);
        stub.put("preview", preview);
        return JsonUtil.toJson(stub);
    }

}