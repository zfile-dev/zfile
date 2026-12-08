package im.zhaojun.zfile.module.diagnostic.service;

import im.zhaojun.zfile.module.diagnostic.model.enums.DiagnosticStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("在线预览地址拓扑分析器测试")
class PreviewAddressAnalyzerTest {

    private final PreviewAddressAnalyzer analyzer = new PreviewAddressAnalyzer();

    @Nested
    @DisplayName("地址作用域")
    class AddressScopeTest {

        @Test
        @DisplayName("环回地址识别为 LOOPBACK")
        void analyze_loopbackAddress() {
            PreviewAddressAnalyzer.AddressInfo result = analyzer.analyze("http://127.0.0.1:8080");

            assertTrue(result.valid());
            assertEquals(PreviewAddressAnalyzer.AddressScope.LOOPBACK, result.scope());
        }

        @Test
        @DisplayName("局域网地址识别为 PRIVATE")
        void analyze_privateAddress() {
            PreviewAddressAnalyzer.AddressInfo result = analyzer.analyze("http://192.168.1.20:8080");

            assertTrue(result.valid());
            assertTrue(result.literalHost());
            assertEquals(PreviewAddressAnalyzer.AddressScope.PRIVATE, result.scope());
        }

        @Test
        @DisplayName("本地域名识别为 PRIVATE")
        void analyze_localHostname() {
            PreviewAddressAnalyzer.AddressInfo result = analyzer.analyze("http://onlyoffice.local");

            assertTrue(result.valid());
            assertEquals(PreviewAddressAnalyzer.AddressScope.PRIVATE, result.scope());
        }

        @Test
        @DisplayName("公网地址识别为 PUBLIC")
        void analyze_publicAddress() {
            PreviewAddressAnalyzer.AddressInfo result = analyzer.analyze("https://1.1.1.1");

            assertTrue(result.valid());
            assertEquals(PreviewAddressAnalyzer.AddressScope.PUBLIC, result.scope());
        }

    }

    @Nested
    @DisplayName("解析地址")
    class ResolvedAddressesTest {

        @ParameterizedTest
        @CsvSource({
                "http://192.168.1.20:8080, 192.168.1.20",
                "http://[fd00::1]:8080, fd00:0:0:0:0:0:0:1",
                "http://onlyoffice.local, onlyoffice.local"
        })
        @DisplayName("IP 字面量保留原始地址，内网主机名不做解析直接为主机名")
        void analyze_resolvedAddresses(String url, String expected) {
            assertEquals(expected, analyzer.analyze(url).resolvedAddresses());
        }

    }

    @Nested
    @DisplayName("双向访问风险")
    class AssessmentTest {

        @Test
        @DisplayName("公网预览服务访问局域网 ZFile 判定失败")
        void assess_publicServiceWithPrivateBackend() {
            PreviewAddressAnalyzer.PreviewAddressAssessment result = analyzer.assess(
                    "OnlyOffice", "https://1.1.1.1", "http://192.168.1.20:8080",
                    "http://192.168.1.20:8080", true);

            assertEquals(DiagnosticStatus.FAILED, result.status());
            assertTrue(result.message().contains("无法从公网反向"));
        }

        @Test
        @DisplayName("kkFileView 遇到 ZFile 环回地址给出代理下载风险警告")
        void assess_loopbackBackend() {
            PreviewAddressAnalyzer.PreviewAddressAssessment result = analyzer.assess(
                    "kkFileView", "https://1.1.1.1", "http://localhost:8080",
                    "http://localhost:8080", false);

            assertEquals(DiagnosticStatus.WARNING, result.status());
            assertTrue(result.message().contains("环回地址"));
        }

        @Test
        @DisplayName("HTTPS 页面加载 HTTP 预览服务给出警告")
        void assess_mixedContent() {
            PreviewAddressAnalyzer.PreviewAddressAssessment result = analyzer.assess(
                    "kkFileView", "http://8.8.8.8", "https://1.1.1.1", "https://1.1.1.1", false);

            assertEquals(DiagnosticStatus.WARNING, result.status());
            assertTrue(result.message().contains("混合内容"));
        }

        @Test
        @DisplayName("公网 HTTPS 地址结构判定正常")
        void assess_publicHttpsAddresses() {
            PreviewAddressAnalyzer.PreviewAddressAssessment result = analyzer.assess(
                    "OnlyOffice", "https://8.8.8.8", "https://1.1.1.1", "https://1.1.1.1", true);

            assertEquals(DiagnosticStatus.HEALTHY, result.status());
        }

    }

}