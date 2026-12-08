package im.zhaojun.zfile.module.storage.context;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("存储源调用场景标记")
class StorageContextFlagTest {

    @ParameterizedTest
    @EnumSource(StorageContextFlag.class)
    @DisplayName("作用域内只开启对应标记，关闭后恢复为未开启")
    void enter_activatesOnlyThisFlagUntilClosed(StorageContextFlag flag) {
        try (StorageContextFlag.Scope ignored = flag.enter()) {
            for (StorageContextFlag other : StorageContextFlag.values()) {
                assertEquals(other == flag, other.isActive(), other.name());
            }
        }

        assertFalse(flag.isActive());
    }

    @Test
    @DisplayName("嵌套开启时内层关闭后外层仍然生效")
    void enter_nested_innerCloseKeepsOuterActive() {
        try (StorageContextFlag.Scope outer = StorageContextFlag.ROOT_IO.enter()) {
            try (StorageContextFlag.Scope inner = StorageContextFlag.ROOT_IO.enter()) {
                assertTrue(StorageContextFlag.ROOT_IO.isActive());
            }
            assertTrue(StorageContextFlag.ROOT_IO.isActive());
        }

        assertFalse(StorageContextFlag.ROOT_IO.isActive());
    }

    @Test
    @DisplayName("已关闭的作用域再次关闭不影响之后开启的作用域")
    void close_repeated_keepsLaterScopeActive() {
        StorageContextFlag.Scope first = StorageContextFlag.ROOT_IO.enter();
        first.close();

        try (StorageContextFlag.Scope second = StorageContextFlag.ROOT_IO.enter()) {
            first.close();
            assertTrue(StorageContextFlag.ROOT_IO.isActive());
        }
    }

}