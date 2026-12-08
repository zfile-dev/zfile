package im.zhaojun.zfile.module.storage.model.enums;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("FileOperatorTypeEnum 单元测试")
class FileOperatorTypeEnumTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({"AVAILABLE, true", "DOWNLOAD, false"})
    @DisplayName("标注废弃的权限识别为已废弃，其余权限有效")
    void isDeprecated(FileOperatorTypeEnum type, boolean expected) {
        assertEquals(expected, type.isDeprecated());
    }

}