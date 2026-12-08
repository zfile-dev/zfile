package im.zhaojun.zfile.module.storage.oauth2.service;

import im.zhaojun.zfile.core.config.ZFileProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("OAuth2 授权地址编码")
class OAuth2AuthorizationUrlEncodingTest {

    @Nested
    @DisplayName("Microsoft")
    class Microsoft {

        @Test
        @DisplayName("严格编码客户端、回调地址和 scope")
        void generateAuthorizationUrl_specialCharacters() {
            OneDriveOAuth2ServiceImpl service = new OneDriveOAuth2ServiceImpl();
            ZFileProperties properties = new ZFileProperties();
            properties.getOnedrive().setScope("files.read offline_access");
            ReflectionTestUtils.setField(service, "zFileProperties", properties);

            String url = service.generateAuthorizationUrl(
                    "client+id", "secret&value", "https://zfile.example/callback?a=1&b=2");

            assertTrue(url.contains("client_id=client%2Bid"));
            assertTrue(url.contains("redirect_uri=https%3A%2F%2Fzfile.example%2Fcallback%3Fa%3D1%26b%3D2"));
            assertTrue(url.contains("scope=files.read%20offline_access"));
        }

    }

    @Nested
    @DisplayName("Google Drive")
    class GoogleDrive {

        @Test
        @DisplayName("严格编码客户端、回调地址和 scope")
        void generateAuthorizationUrl_specialCharacters() {
            GoogleDriveOAuth2ServiceImpl service = new GoogleDriveOAuth2ServiceImpl();
            ZFileProperties properties = new ZFileProperties();
            properties.getGd().setScope("drive.readonly offline");
            ReflectionTestUtils.setField(service, "zFileProperties", properties);

            String url = service.generateAuthorizationUrl(
                    "client+id", "secret&value", "https://zfile.example/callback?a=1&b=2");

            assertTrue(url.contains("client_id=client%2Bid"));
            assertTrue(url.contains("redirect_uri=https%3A%2F%2Fzfile.example%2Fcallback%3Fa%3D1%26b%3D2"));
            assertTrue(url.contains("scope=drive.readonly%20offline"));
        }

    }

}