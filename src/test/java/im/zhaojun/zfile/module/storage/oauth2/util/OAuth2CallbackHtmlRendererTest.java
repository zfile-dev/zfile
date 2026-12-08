package im.zhaojun.zfile.module.storage.oauth2.util;

import im.zhaojun.zfile.module.storage.model.dto.OAuth2TokenDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("OAuth2 回调结果页")
class OAuth2CallbackHtmlRendererTest {

    @Test
    @DisplayName("回调结果页以禁止缓存的 HTML 响应返回令牌")
    void renderResponse_returnsNoStoreHtmlWithTokens() {
        OAuth2TokenDTO token = OAuth2TokenDTO.success("client", "secret", "https://zfile.example/callback",
                "access-token-value", "refresh-token-value", "{}", null);

        ResponseEntity<String> response = OAuth2CallbackHtmlRenderer.renderResponse("Google Drive", token);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("no-store", response.getHeaders().getCacheControl());
        assertEquals(MediaType.TEXT_HTML, response.getHeaders().getContentType());
        assertTrue(response.getBody().contains("access-token-value"));
        assertTrue(response.getBody().contains("refresh-token-value"));
    }

}