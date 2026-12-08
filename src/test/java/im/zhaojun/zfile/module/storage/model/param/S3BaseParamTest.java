package im.zhaojun.zfile.module.storage.model.param;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("S3 通用参数")
class S3BaseParamTest {

    @ParameterizedTest(name = "configured={0}")
    @CsvSource(value = {"NULL, 0", "0, 100", "99, 100", "100, 100", "5000, 5000", "102400, 102400", "102401, 102400"},
            nullValues = "NULL")
    @DisplayName("单连接限速未配置时为 0，配置值限制在 100 到 102400 KB/s 之间")
    void clampLimitSpeed(Integer configured, Integer expected) {
        assertEquals(expected, S3BaseParam.clampLimitSpeed(configured));
    }

}