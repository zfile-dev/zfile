package im.zhaojun.zfile.module.storage.support;

import cn.hutool.cache.CacheUtil;
import cn.hutool.cache.impl.LRUCache;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.StringUtils;
import lombok.extern.slf4j.Slf4j;

import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * 115 目录分页与短期目录 ID 缓存
 *
 * @author zhaojun
 */
@Slf4j
public class Open115IdCacheService {

    public static final int FILE_LIST_LIMIT = 1150;

    private static final String FILE_LIST_URL = "https://proapi.115.com/open/ufile/files";

    private final LRUCache<String, String> directories = CacheUtil.newLRUCache(1024, 5 * 60 * 1000L);

    private final BiFunction<String, Map<String, Object>, ObjectNode> sendGetRequestWithAuth;

    private long revision;

    public Open115IdCacheService(BiFunction<String, Map<String, Object>, ObjectNode> sendGetRequestWithAuth) {
        this.sendGetRequestWithAuth = sendGetRequestWithAuth;
    }

    public synchronized long revision() {
        return revision;
    }

    /** 目录变更前发出的列表或详情请求可能较晚返回，只缓存当前版本的查询结果。 */
    public synchronized void rememberLookup(long observed, String path, String id) {
        if (revision == observed) {
            putPathId(path, id);
        }
    }

    public synchronized String cachedDirectory(String path) {
        String key = StringUtils.trimEndSlashes(path);
        return StringUtils.isEmpty(key) ? "0" : directories.get(key, false);
    }

    public synchronized void putPathId(String path, String id) {
        directories.put(StringUtils.trimEndSlashes(path), id);
    }

    public synchronized void invalidateDirectory(String path) {
        revision++;
        String key = StringUtils.trimEndSlashes(path);
        for (String cached : directories.keySet()) {
            if (cached.equals(key) || cached.startsWith(key + "/")) {
                directories.remove(cached);
            }
        }
    }

    /**
     * 分页列出目录的全部直接子项，逐项交给调用方处理。
     *
     * <p>偏移量按上一页实际返回的条数推进，遇到空页或已读满 count 时结束：115 单页返回的条数可能少于请求的上限，
     * count 也可能与实际条目数不一致，按固定上限推进会漏项，只按 count 判断结束会在空页上无限请求。
     *
     * @param   pathId
     *          目录 ID
     *
     * @param   itemConsumer
     *          子项处理逻辑
     *
     * @throws  NotFoundAccessException
     *          115 对无效目录回退返回根目录时
     */
    public void forEachChild(String pathId, Consumer<JsonNode> itemConsumer) {
        int offset = 0;
        while (true) {
            // https://www.yuque.com/115yun/open/kz9ft9a7s57ep868
            Map<String, Object> params = new HashMap<>();
            params.put("cid", pathId);
            params.put("offset", offset);
            params.put("limit", FILE_LIST_LIMIT);
            params.put("show_dir", 1);
            ObjectNode response = sendGetRequestWithAuth.apply(FILE_LIST_URL, params);

            String cid = requireField(response, "cid").asText();
            if (!Objects.equals(cid, pathId)) {
                log.warn("请求的路径 ID '{}' 与返回的路径 ID '{}' 不符, 可能是 115 做了兼容处理, 返回了根目录.", pathId, cid);
                throw new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST);
            }

            JsonNode page = requireField(response, "data");
            if (!page.isArray()) {
                throw new SystemException("115 目录列举响应的 data 不是数组: " + LogSanitizer.summarize(response.toString()));
            }
            page.forEach(itemConsumer);
            offset += page.size();
            if (page.isEmpty() || offset >= requireField(response, "count").asInt()) {
                return;
            }
        }
    }

    private static JsonNode requireField(ObjectNode response, String fieldName) {
        JsonNode value = response.get(fieldName);
        if (value == null || value.isNull()) {
            throw new SystemException("115 目录列举响应缺少 " + fieldName + " 字段: " + LogSanitizer.summarize(response.toString()));
        }
        return value;
    }

    public synchronized void clear() {
        revision++;
        directories.clear();
    }

}