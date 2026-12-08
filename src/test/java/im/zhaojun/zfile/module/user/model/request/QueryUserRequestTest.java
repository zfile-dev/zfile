package im.zhaojun.zfile.module.user.model.request;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@link QueryUserRequest} 排序字段安全测试.
 *
 * @author zhaojun
 */
@DisplayName("用户列表排序字段安全")
class QueryUserRequestTest {

    @Test
    @DisplayName("允许的前端排序字段应保留")
    void getSortField_allowedField_shouldKeepOriginal() {
        QueryUserRequest request = new QueryUserRequest();
        request.setSortField("createTime");

        assertEquals("createTime", request.getSortField());
    }

    @Test
    @DisplayName("注入排序字段应回退为 ID")
    void getSortField_injectionField_shouldUseId() {
        QueryUserRequest request = new QueryUserRequest();
        request.setSortField("id,(select sqlite_version())");

        assertEquals("id", request.getSortField());
    }

}