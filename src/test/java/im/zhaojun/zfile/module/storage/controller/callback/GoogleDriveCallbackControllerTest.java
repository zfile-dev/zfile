package im.zhaojun.zfile.module.storage.controller.callback;

import im.zhaojun.zfile.module.storage.oauth2.service.IOAuth2Service;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

@DisplayName("Google Drive 授权回调")
class GoogleDriveCallbackControllerTest {

    @Test
    @DisplayName("粘贴模式回调只提示返回 ZFile，不在回调页换取令牌")
    void pasteCallbackDoesNotExchangeCode() {
        var provider = mock(IOAuth2Service.class);
        var controller = new GoogleDriveCallbackController(provider);

        assertTrue(controller.googleDriveCallback("code", "zfile-paste.random").getBody().contains("返回 ZFile 完成授权"));
        verifyNoInteractions(provider);
    }

}