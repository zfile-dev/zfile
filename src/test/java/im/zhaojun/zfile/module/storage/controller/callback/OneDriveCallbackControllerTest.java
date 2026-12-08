package im.zhaojun.zfile.module.storage.controller.callback;

import im.zhaojun.zfile.module.storage.model.dto.OAuth2TokenDTO;
import im.zhaojun.zfile.module.storage.oauth2.service.OneDriveChinaOAuth2ServiceImpl;
import im.zhaojun.zfile.module.storage.oauth2.service.OneDriveOAuth2ServiceImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("OneDrive 授权回调")
class OneDriveCallbackControllerTest {

    private final OneDriveOAuth2ServiceImpl provider = mock(OneDriveOAuth2ServiceImpl.class);

    private final OneDriveChinaOAuth2ServiceImpl chinaProvider = mock(OneDriveChinaOAuth2ServiceImpl.class);

    private final OneDriveCallbackController controller = new OneDriveCallbackController(provider, chinaProvider);

    @ParameterizedTest(name = "china={0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("粘贴模式回调以禁止缓存的页面提示返回 ZFile，授权码留给管理端换取")
    void pasteCallbackLeavesCodeForAdminExchange(boolean china) {
        var response = china ? controller.oneDriveChinaCallback("code", "zfile-paste.random")
                : controller.oneDriveCallback("code", "zfile-paste.random");

        assertTrue(response.getBody().contains("返回 ZFile 完成授权"));
        assertEquals("no-store", response.getHeaders().getCacheControl());
        verifyNoInteractions(provider, chinaProvider);
    }

    @Test
    @DisplayName("独立回调在回调页换取并展示令牌")
    void standaloneCallbackStillExchangesAndDisplaysTokens() {
        when(provider.getTokenByCallback("legacy-code", "legacy-state"))
                .thenReturn(OAuth2TokenDTO.success("client", "secret", "redirect", "access", "refresh", "{}", 100));

        var response = controller.oneDriveCallback("legacy-code", "legacy-state");

        assertTrue(response.getBody().contains("OneDrive 国际版令牌获取结果"));    }

}