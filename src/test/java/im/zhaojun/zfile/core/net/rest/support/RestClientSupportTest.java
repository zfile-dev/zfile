package im.zhaojun.zfile.core.net.rest.support;

import im.zhaojun.zfile.core.net.rest.config.RestClientProfile;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.manager.RestClientManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.FormHttpMessageConverter;
import org.springframework.mock.http.MockHttpOutputMessage;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("RestClient 通用支持")
class RestClientSupportTest {

    @Nested
    @DisplayName("Query 参数编码")
    class QueryParams {

        @Test
        @DisplayName("严格编码路径中的特殊字符")
        void toQueryParams_specialCharacters() {
            Map<String, Object> params = new LinkedHashMap<>();
            params.put("method", "list");
            params.put("dir", "/apps/demo/中文 +#&=?;%[]");

            String query = RestClientSupport.toQueryParams(params);

            assertEquals("method=list&dir=%2Fapps%2Fdemo%2F%E4%B8%AD%E6%96%87%20%2B%23%26%3D%3F%3B%25%5B%5D", query);
        }

        @Test
        @DisplayName("忽略空值并保留参数顺序")
        void toQueryParams_nullValue() {
            Map<String, Object> params = new LinkedHashMap<>();
            params.put("first", "a+b");
            params.put("ignored", null);
            params.put("last", 1);

            String query = RestClientSupport.toQueryParams(params);

            assertEquals("first=a%2Bb&last=1", query);
        }

        @Test
        @DisplayName("追加参数时保留已有 Query 和 Fragment")
        void appendQueryParams_existingQueryAndFragment() {
            Map<String, Object> params = new LinkedHashMap<>();
            params.put("redirect_uri", "https://zfile.example/callback?a=1&b=2");
            params.put("state", "a+b");

            String result = RestClientSupport.appendQueryParams(
                    "https://example.com/callback?fixed=1#result",
                    params);

            assertEquals("https://example.com/callback?fixed=1&redirect_uri=https%3A%2F%2Fzfile.example%2Fcallback%3Fa%3D1%26b%3D2&state=a%2Bb#result", result);
        }

        @Test
        @DisplayName("构造 URI 时查询参数只编码一次")
        void toUri_queryEncodedOnce() {
            Map<String, Object> params = new LinkedHashMap<>();
            params.put("q", "'root' in parents");
            params.put("pageToken", "next+page/token==");
            URI uri = RestClientSupport.toUri(
                    "https://example.com/files?fixed=1",
                    params);

            assertEquals(
                    "https://example.com/files?fixed=1&q=%27root%27%20in%20parents&pageToken=next%2Bpage%2Ftoken%3D%3D",
                    uri.toASCIIString());
        }

    }

    @Nested
    @DisplayName("表单参数编码")
    class FormData {

        @Test
        @DisplayName("HTTP 表单写出时编码特殊字符")
        void toFormData_specialCharacters() throws IOException {
            Map<String, Object> form = new LinkedHashMap<>();
            form.put("redirect_uri", "https://x.test/cb?a=1&b=2");
            form.put("value", "a+b&c=1");
            MockHttpOutputMessage outputMessage = new MockHttpOutputMessage();
            new FormHttpMessageConverter().write(
                    RestClientSupport.toFormData(form),
                    MediaType.APPLICATION_FORM_URLENCODED,
                    outputMessage);

            String body = outputMessage.getBodyAsString(StandardCharsets.UTF_8);

            assertEquals("redirect_uri=https%3A%2F%2Fx.test%2Fcb%3Fa%3D1%26b%3D2&value=a%2Bb%26c%3D1", body);
        }

    }

    @Nested
    @DisplayName("管理器替换")
    class ReplaceManager {

        @Test
        @DisplayName("替换期间三种 createHandle 都经替换后的管理器，关闭后还原")
        void replaceManager_routesAllCreateHandleVariantsAndRestores() {
            RestClientManager fake = mock(RestClientManager.class);
            RestClientHandle fakeHandle = mock(RestClientHandle.class);
            when(fake.create(any(Consumer.class))).thenReturn(fakeHandle);
            when(fake.create(any(RestClientProfile.class))).thenReturn(fakeHandle);

            try (RestClientSupportTestHook.Restore ignored = RestClientSupportTestHook.replaceManager(fake)) {
                assertSame(fakeHandle, RestClientSupport.createHandle());
                assertSame(fakeHandle, RestClientSupport.createHandle(builder -> builder.followRedirects(true)));
                assertSame(fakeHandle, RestClientSupport.createHandle(RestClientProfile.builder().build()));
            }

            assertNotSame(fakeHandle, RestClientSupport.createHandle());
        }

    }

}