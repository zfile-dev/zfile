package im.zhaojun.zfile.module.user.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * UserDisplayNameUtils 工具类测试
 *
 * @author zhaojun
 */
@DisplayName("UserDisplayNameUtils 工具类测试")
class UserDisplayNameUtilsTest {

    @Test
    @DisplayName("用户名与昵称都为空返回占位符")
    void resolveDisplayName_bothEmpty() {
        assertEquals("-", UserDisplayNameUtils.resolveDisplayName(null, null));
        assertEquals("-", UserDisplayNameUtils.resolveDisplayName("", ""));
    }

    @Test
    @DisplayName("昵称为空返回用户名")
    void resolveDisplayName_emptyNickname() {
        assertEquals("admin", UserDisplayNameUtils.resolveDisplayName("admin", null));
    }

    @Test
    @DisplayName("昵称与用户名相同返回用户名")
    void resolveDisplayName_sameNicknameAndUsername() {
        assertEquals("admin", UserDisplayNameUtils.resolveDisplayName("admin", "admin"));
    }

    @Test
    @DisplayName("用户名为空返回昵称")
    void resolveDisplayName_emptyUsername() {
        assertEquals("管理员", UserDisplayNameUtils.resolveDisplayName(null, "管理员"));
    }

    @Test
    @DisplayName("昵称与用户名都存在返回组合显示名")
    void resolveDisplayName_bothPresent() {
        assertEquals("管理员(admin)", UserDisplayNameUtils.resolveDisplayName("admin", "管理员"));
    }

}