package im.zhaojun.zfile.module.storage.support;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@DisplayName("115 ID 缓存服务")
class Open115IdCacheServiceTest {

    private final ObjectMapper objectMapper = JsonMapper.builderWithJackson2Defaults().build();

    @Test
    @DisplayName("清除目录及其子目录时保留同名前缀的兄弟目录")
    void invalidateDirectoryTree() {
        Open115IdCacheService service = new Open115IdCacheService((url, params) -> {
            throw new AssertionError(url);
        });
        service.putPathId("/a/b", "1");
        service.putPathId("/a/bb", "2");
        service.putPathId("/a/b/c", "3");
        service.invalidateDirectory("/a/b/");

        assertNull(service.cachedDirectory("/a/b"));
        assertNull(service.cachedDirectory("/a/b/c"));
        assertEquals("2", service.cachedDirectory("/a/bb/"));
    }

    @Nested
    @DisplayName("目录分页列举")
    class ForEachChildTest {

        @Test
        @DisplayName("单页返回条数少于请求上限时，按实际返回条数推进偏移，不漏项")
        void forEachChild_shortPages_advanceByReturnedSize() {
            List<Object> offsets = new ArrayList<>();
            Open115IdCacheService service = new Open115IdCacheService((url, params) -> {
                int offset = recordOffset(offsets, params);
                return page("0", 3, offset < 3 ? List.of(item("f" + offset, "file" + offset, "1")) : List.of());
            });

            List<String> names = new ArrayList<>();
            service.forEachChild("0", item -> names.add(item.get("fn").asText()));

            assertEquals(List.of("file0", "file1", "file2"), names);
            assertEquals(List.of(0, 1, 2), offsets);
        }

        @Test
        @DisplayName("count 大于实际条目数时，遇到空页结束")
        void forEachChild_countOverstated_stopsOnEmptyPage() {
            List<Object> offsets = new ArrayList<>();
            Open115IdCacheService service = new Open115IdCacheService((url, params) -> {
                int offset = recordOffset(offsets, params);
                return page("0", 5, offset == 0 ? List.of(item("f0", "file0", "1")) : List.of());
            });

            List<String> names = new ArrayList<>();
            service.forEachChild("0", item -> names.add(item.get("fn").asText()));

            assertEquals(List.of("file0"), names);
            assertEquals(List.of(0, 1), offsets);
        }

        private int recordOffset(List<Object> offsets, Map<String, Object> params) {
            offsets.add(params.get("offset"));
            if (offsets.size() > 10) {
                throw new AssertionError("分页请求次数超出预期: " + offsets);
            }
            return (Integer) params.get("offset");
        }

        private ObjectNode page(String cid, int count, List<ObjectNode> items) {
            ObjectNode response = objectMapper.createObjectNode();
            response.put("cid", cid);
            response.put("count", count);
            response.putArray("data").addAll(items);
            return response;
        }

    }

    private ObjectNode item(String fid, String fn, String fc) {
        ObjectNode item = objectMapper.createObjectNode();
        item.put("fid", fid);
        item.put("fn", fn);
        item.put("fc", fc);
        return item;
    }

}