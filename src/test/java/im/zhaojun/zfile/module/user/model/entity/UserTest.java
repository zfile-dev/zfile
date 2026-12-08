package im.zhaojun.zfile.module.user.model.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * {@link User} 启用状态判断测试。
 */
@DisplayName("用户启用状态判断")
class UserTest {

    @ParameterizedTest
    @CsvSource(value = {"true,true", "false,false", "NULL,false"}, nullValues = "NULL")
    @DisplayName("仅 enable 为 true 的用户视为已启用，enable 缺失按禁用处理")
    void isEnabled_followsEnableFlag(Boolean enable, boolean expected) {
        User user = new User();
        user.setEnable(enable);

        assertEquals(expected, User.isEnabled(user));
    }

    @Test
    @DisplayName("用户不存在时视为未启用")
    void isEnabled_missingUser_returnsFalse() {
        assertFalse(User.isEnabled(null));
    }

}