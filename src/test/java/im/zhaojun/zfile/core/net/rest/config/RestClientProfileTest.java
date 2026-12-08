package im.zhaojun.zfile.core.net.rest.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("RestClientProfile 测试")
class RestClientProfileTest {

    @ParameterizedTest(name = "storageId={0}, storageKey={1} -> {2}")
    @CsvSource(nullValues = "null", value = {
            "123, test-key, 123",
            "null, test-key, test-key",
            "null, null, -"
    })
    @DisplayName("存储源标签优先取 storageId，其次 storageKey，都未设置时为 -")
    void storageLabel_prefersStorageIdThenStorageKey(Long storageId, String storageKey, String expected) {
        RestClientProfile profile = RestClientProfile.builder()
                .storageId(storageId)
                .storageKey(storageKey)
                .build();

        assertThat(profile.storageLabel()).isEqualTo(expected);
    }

}