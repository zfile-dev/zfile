package im.zhaojun.zfile.module.update.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("更新检测配置")
class UpdateCheckPropertiesTest {

    private static final URI DEFAULT_URI = new UpdateCheckProperties().getMetadataUri();

    @Test
    @DisplayName("地址首尾空白被去除")
    void urlIsTrimmed() {
        UpdateCheckProperties properties = new UpdateCheckProperties();
        properties.setMetadataUrl("  https://mirror.example.com/latest.json \n");

        assertEquals(URI.create("https://mirror.example.com/latest.json"), properties.getMetadataUri());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"   ", "ftp://mirror.example.com/latest.json", "https:///latest.json"})
    @DisplayName("缺失、非 http(s) 或无主机的地址回退默认地址")
    void invalidUrlFallsBackToDefault(String url) {
        UpdateCheckProperties properties = new UpdateCheckProperties();
        properties.setMetadataUrl(url);

        assertEquals(DEFAULT_URI, properties.getMetadataUri());
    }

}