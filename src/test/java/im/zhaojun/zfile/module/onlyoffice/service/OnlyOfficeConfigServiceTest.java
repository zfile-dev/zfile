package im.zhaojun.zfile.module.onlyoffice.service;

import cn.hutool.jwt.JWTUtil;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.onlyoffice.context.OnlyOfficeCallbackContext;
import im.zhaojun.zfile.module.onlyoffice.model.OnlyOfficeFile;
import im.zhaojun.zfile.module.onlyoffice.util.OnlyOfficeKeyCacheUtils;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * {@link OnlyOfficeConfigService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OnlyOfficeConfigService 单元测试")
class OnlyOfficeConfigServiceTest {

    @Mock
    private SystemConfigService systemConfigService;

    @InjectMocks
    private OnlyOfficeConfigService configService;

    private SystemConfigDTO systemConfig;

    @BeforeEach
    void setUp() throws Exception {
        // 注入静态 userService 桩，避免 ZFileAuthUtil 触发 SpringUtil.getBean
        setStaticUserService(new StubUserQueryService());
        // 提供回调上下文用户 ID，使 ZFileAuthUtil.getCurrentUser() 走上下文分支
        OnlyOfficeCallbackContext.set(100, "/user/");

        systemConfig = new SystemConfigDTO();
        when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);
        when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.example.com");
    }

    @AfterEach
    void tearDown() throws Exception {
        OnlyOfficeKeyCacheUtils.removeByFolder(new OnlyOfficeFile("local", "/"));
        OnlyOfficeCallbackContext.clear();
        setStaticUserService(null);
    }

    private void setStaticUserService(UserQueryService userService) throws Exception {
        Field field = ZFileAuthUtil.class.getDeclaredField("userQueryService");
        field.setAccessible(true);
        field.set(null, userService);
    }

    private static class StubUserQueryService extends UserQueryService {

        @Override
        public User getById(Integer id) {
            User user = new User();
            user.setId(id);
            user.setUsername("tester");
            user.setNickname("测试用户");
            return user;
        }

    }

    private FileItemResult fileItem() {
        FileItemResult fileItemResult = new FileItemResult();
        fileItemResult.setName("doc.docx");
        fileItemResult.setUrl("https://zfile.example.com/download/doc.docx");
        return fileItemResult;
    }

    private OnlyOfficeFile onlyOfficeFile() {
        return new OnlyOfficeFile("local", "/user/doc.docx", "/doc.docx", "/user/", 100);
    }

    @ParameterizedTest(name = "allowEdit={0} allowHistory={1} secret=[{2}] -> edit={3} history={4}")
    @CsvSource(value = {
            "true, true, only-office-secret, true, true",
            "true, false, only-office-secret, true, false",
            "false, true, only-office-secret, false, false",
            "true, true, null, false, false"
    }, nullValues = "null")
    @DisplayName("未配置 Secret 时关闭编辑，历史入口仅在允许历史且可编辑时开启")
    void createConfig_permissions(boolean allowEdit, boolean allowHistory, String secret,
                                  boolean expectedEdit, boolean expectedHistory) {
        systemConfig.setOnlyOfficeSecret(secret);
        OnlyOfficeFile file = onlyOfficeFile();

        ObjectNode config = configService.createConfig(fileItem(), file, allowEdit, true, allowHistory);

        JsonNode permissions = config.get("document").get("permissions");
        assertEquals(expectedEdit, permissions.get("edit").asBoolean());
        assertEquals(expectedHistory, permissions.get("history").asBoolean());
        assertEquals(expectedEdit, file.isAllowEdit(), "回调保存依据缓存会话的编辑标记");
    }

    @Test
    @DisplayName("配置包含文档信息、下载打印权限、当前用户和回调地址，并用 Secret 签名")
    void createConfig_payloadSignedWithSecret() {
        systemConfig.setOnlyOfficeSecret("only-office-secret");
        OnlyOfficeFile file = onlyOfficeFile();

        ObjectNode config = configService.createConfig(fileItem(), file, true, false, false);

        JsonNode document = config.get("document");
        assertEquals("docx", document.get("fileType").asText());
        assertEquals("doc.docx", document.get("title").asText());
        assertEquals("https://zfile.example.com/download/doc.docx", document.get("url").asText());
        assertEquals(OnlyOfficeKeyCacheUtils.getKeyOrPutNew(file, 3000), document.get("key").asText());
        assertFalse(document.get("permissions").get("download").asBoolean());
        assertFalse(document.get("permissions").get("print").asBoolean());
        assertEquals("测试用户", config.at("/editorConfig/user/name").asText());
        assertEquals("https://zfile.example.com/onlyOffice/callback", config.at("/editorConfig/callbackUrl").asText());
        String token = config.get("token").asText();
        assertTrue(JWTUtil.verify(token, "only-office-secret".getBytes(StandardCharsets.UTF_8)));
        assertEquals("doc.docx", JWTUtil.parseToken(token).getPayloads().getJSONObject("document").getStr("title"));
    }

}