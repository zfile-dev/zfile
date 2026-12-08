package im.zhaojun.zfile.module.storage.service.base;

import im.zhaojun.zfile.module.storage.model.param.RestClientParam;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("AbstractProxyTransferService 服务端代理下载判定")
class AbstractProxyTransferServiceTest {

    @ParameterizedTest
    @CsvSource(value = {"NULL, true", "'', true", "'   ', true", "https://cdn.example.com, false"}, nullValues = "NULL")
    @DisplayName("开启代理下载时下载域名为空或只含空白视为未配置，使用服务端代理下载")
    void isProxyDownloadEnabled_proxyDownloadOn_dependsOnBlankDomain(String domain, boolean expected) {
        RestClientParam param = new RestClientParam();
        ReflectionTestUtils.setField(param, "enableProxyDownload", true);
        ReflectionTestUtils.setField(param, "domain", domain);
        AbstractProxyTransferServiceProxyTest.StubRestClientService service =
                new AbstractProxyTransferServiceProxyTest.StubRestClientService();
        service.param = param;

        assertEquals(expected, service.isProxyDownloadEnabled());
    }

}