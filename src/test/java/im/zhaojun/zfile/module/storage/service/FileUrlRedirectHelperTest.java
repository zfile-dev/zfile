package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.module.storage.driver.StoragePath;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseDirectory;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.storage.model.param.LocalParam;
import im.zhaojun.zfile.module.storage.service.impl.LocalServiceImpl;
import im.zhaojun.zfile.module.storage.testutil.SignatureKeyTestSupport;
import im.zhaojun.zfile.module.storage.util.ProxyDownloadUrlUtils;
import cn.hutool.crypto.SecureUtil;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.storage.extension.FileAccessRules;
import im.zhaojun.zfile.module.storage.model.bo.FileRedirectSignPayload;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.ProxyTransferParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link FileUrlRedirectHelper} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("FileUrlRedirectHelper 单元测试")
class FileUrlRedirectHelperTest {

    private static final String AES_HEX_KEY = "00112233445566778899aabbccddeeff";

    private static final String BACKEND_ADDRESS = "http://127.0.0.1:8889";

    private static final Integer RULE_USER_ID = 77;

    private final FileAccessRules fileAccessRules = mock(FileAccessRules.class);

    private final FileUrlRedirectHelper helper = new FileUrlRedirectHelper(new StubSystemConfigService(), fileAccessRules);

    private SignatureKeyTestSupport.Restore signatureKey;

    @AfterEach
    void restoreSignatureKey() {
        if (signatureKey != null) {
            signatureKey.close();
        }
    }

    @Test
    @DisplayName("新 redirect 签名不应再暴露 spl")
    void processFileItemUrl_newSign_shouldNotExposeSpl() {
        FileItemResult item = new FileItemResult();
        item.setType(FileTypeEnum.FILE);
        item.setPath("/docs/");
        item.setName("a.txt");
        item.setUrl("http://127.0.0.1:8889/pd/local/docs/a.txt?signature=legacy-token&spl=10");

        StubProxyTransferService fileService = new StubProxyTransferService();
        fileService.resolvedLimitSpeed = 10;

        helper.processFileItemUrl(item, "local", fileService, RULE_USER_ID, BACKEND_ADDRESS, new StoragePath(item.getFullPath()));

        assertFalse(item.getUrl().contains("spl="));

        String sign = extractQueryParam(item.getUrl(), "sign");
        FileRedirectSignPayload payload = helper.validateAndGetPayload("local", "/docs/a.txt", sign);
        assertNotNull(payload);
        assertEquals(3, payload.getVersion());
        assertEquals(77, payload.getUserId());
        assertEquals(10, payload.getEffectiveProxyLimitSpeed());
    }

    @Test
    @DisplayName("目录元数据应重建虚拟重定向地址")
    void issueMetadataUrls_emptyOldUrl_shouldBuildRedirectUrl() {
        FileItemResult item = new FileItemResult();
        item.setType(FileTypeEnum.FILE);
        item.setPath("/docs/");
        item.setName("a.txt");

        StubProxyTransferService fileService = new StubProxyTransferService();

        helper.issueMetadataUrls(List.of(item), "local", fileService, RULE_USER_ID, BACKEND_ADDRESS, new BrowseDirectory("/user/", "/docs/"));

        assertNotNull(item.getUrl());
        String sign = extractQueryParam(item.getUrl(), "sign");
        FileRedirectSignPayload payload = helper.validateAndGetPayload("local", "/user/docs/a.txt", sign);
        assertNotNull(payload);
    }

    @Test
    @DisplayName("重定向地址应以传入的后端地址为前缀")
    void processFileItemUrls_backendAddress_shouldBuildAbsoluteUrl() {
        FileItemResult item = new FileItemResult();
        item.setType(FileTypeEnum.FILE);
        item.setPath("/docs/");
        item.setName("a.txt");
        item.setUrl("https://temporary.example/a.txt");

        StubProxyTransferService fileService = new StubProxyTransferService();
        helper.processFileItemUrls(List.of(item), "local", fileService, RULE_USER_ID, "https://backend.example.com",
                new BrowseDirectory("/", "/docs/"));

        assertTrue(item.getUrl().startsWith(
                "https://backend.example.com/api/file/redirect/local/docs/a.txt?sign="));
    }

    @Test
    @DisplayName("旧 redirect 签名应继续兼容")
    void validateAndGetPayload_legacySign_shouldCompatible() {
        String filePath = "/docs/a.txt";
        String legacySign = SecureUtil.hmacSha256(AES_HEX_KEY.getBytes(StandardCharsets.UTF_8))
                .digestHex("local:" + filePath);

        FileRedirectSignPayload payload = helper.validateAndGetPayload("local", filePath, legacySign);

        assertNotNull(payload);
        assertEquals(1, payload.getVersion());
        assertEquals(0, payload.getEffectiveProxyLimitSpeed());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("永久直链仅在访问规则实际生效时改为带签名的中转地址")
    void processFileItemUrl_permanentUrl_followsEnforcement(boolean enforced) {
        when(fileAccessRules.isEnforced()).thenReturn(enforced);
        StubProxyTransferService fileService = new StubProxyTransferService();
        fileService.permanent = true;
        FileItemResult item = new FileItemResult();
        item.setType(FileTypeEnum.FILE);
        item.setPath("/docs/");
        item.setName("a.txt");
        String originalUrl = "https://download.example/a.txt";
        item.setUrl(originalUrl);

        helper.processFileItemUrl(item, "local", fileService, RULE_USER_ID, BACKEND_ADDRESS, new StoragePath(item.getFullPath()));

        if (enforced) {
            String sign = extractQueryParam(item.getUrl(), "sign");
            assertEquals(77, helper.validateAndGetPayload("local", "/docs/a.txt", sign).getUserId());
        } else {
            assertEquals(originalUrl, item.getUrl());
        }
    }

    @ParameterizedTest
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    @DisplayName("仅为本站代理文件签发附件链接，覆盖永久和临时链接")
    void processFileItemUrl_nativeDownload(boolean permanent, boolean local) {
        StubProxyTransferService fileService = new StubProxyTransferService();
        fileService.permanent = permanent;
        FileItemResult item = new FileItemResult();
        item.setType(FileTypeEnum.FILE);
        item.setPath("/docs/");
        item.setName("工作簿.xlsx");
        String source = local ? BACKEND_ADDRESS + "/pd/local/docs/%E5%B7%A5.xlsx?signature=abc"
                : "https://external.example/file.xlsx?sign=xyz";
        item.setUrl(source);

        helper.processFileItemUrl(item, "local", fileService, RULE_USER_ID, BACKEND_ADDRESS, new StoragePath(item.getFullPath()));

        if (local) {
            assertEquals(item.getUrl() + "&download=true", item.getDownloadUrl());
        } else {
            assertNull(item.getDownloadUrl());
        }
        if (permanent) {
            assertEquals(source, item.getUrl());
        }
    }

    @Test
    @DisplayName("读取目录元数据时依据当前代理配置签发附件链接")
    void issueMetadataUrls_proxyDownload_buildsAttachmentUrl() {
        StubProxyTransferService fileService = new StubProxyTransferService();
        fileService.proxyEnabled = true;
        FileItemResult item = new FileItemResult();
        item.setType(FileTypeEnum.FILE);
        item.setPath("/docs/");
        item.setName("report.xlsx");

        helper.issueMetadataUrls(List.of(item), "local", fileService, RULE_USER_ID, "https://public.example", new BrowseDirectory("/", "/docs/"));

        assertTrue(item.getDownloadUrl().startsWith("https://public.example/api/file/redirect/"));
        assertEquals(item.getUrl() + "&download=true", item.getDownloadUrl());
        assertEquals(0, fileService.downloadUrlCalls);
    }

    @Test
    @DisplayName("文件已无访问地址时移除旧附件链接")
    void processFileItemUrl_noContent_clearsAttachmentUrl() {
        FileItemResult item = new FileItemResult();
        item.setType(FileTypeEnum.FILE);
        item.setDownloadUrl("/pd/local/private?download=true");
        helper.processFileItemUrl(item, "local", new StubProxyTransferService(), RULE_USER_ID, BACKEND_ADDRESS, new StoragePath(item.getFullPath()));
        assertNull(item.getDownloadUrl());
    }

    @ParameterizedTest
    @CsvSource({"'',true", "/zfile,false"})
    @DisplayName("本地限时代理列表复用限速和签名密钥，并按同源代理路径提供附件地址")
    void issueLocalListUrls_proxyRedirect(String contextPath, boolean attachment) {
        SystemConfigService config = mock(SystemConfigService.class);
        when(config.getAesHexKeyOrGenerate()).thenReturn(AES_HEX_KEY);
        var issuer = new FileUrlRedirectHelper(config, fileAccessRules);
        LocalServiceImpl local = mock(LocalServiceImpl.class);
        when(local.isProxyDownloadEnabled()).thenReturn(true);
        when(local.resolveCurrentProxyLimitSpeed()).thenReturn(37);
        var items = List.of(localFile(".a"), localFile("b.txt"));

        issuer.issueLocalListUrls(items, "local", local, RULE_USER_ID, BACKEND_ADDRESS + contextPath, new BrowseDirectory("/tenant", "/docs/"));

        verify(local).resolveCurrentProxyLimitSpeed();
        verify(config).getAesHexKeyOrGenerate();
        for (var item : items) {
            var payload = issuer.validateAndGetPayload("local", "/tenant/docs/" + item.getName(),
                    extractQueryParam(item.getUrl(), "sign"));
            assertNotNull(payload);
            assertEquals(37, payload.getEffectiveProxyLimitSpeed());
            assertEquals(RULE_USER_ID, payload.getUserId());
            assertEquals(attachment ? item.getUrl() + "&download=true" : null, item.getDownloadUrl());
        }
    }

    @Test
    @DisplayName("本地永久代理地址保留点文件名参数和可校验的用户签名")
    void issueLocalListUrls_permanentProxy() {
        LocalServiceImpl local = mock(LocalServiceImpl.class);
        when(local.isProxyDownloadEnabled()).thenReturn(true);
        when(local.isDownloadUrlPermanent()).thenReturn(true);
        when(local.getStorageId()).thenReturn(12);
        FileItemResult file = localFile(".note");

        helper.issueLocalListUrls(List.of(file), "local", local, RULE_USER_ID, BACKEND_ADDRESS, new BrowseDirectory("/tenant", "/docs/"));

        assertTrue(file.getUrl().startsWith(BACKEND_ADDRESS + "/pd/local/tenant/docs?filename=.note&signature="));
        assertEquals(file.getUrl() + "&download=true", file.getDownloadUrl());
        signatureKey = SignatureKeyTestSupport.use(new StubSystemConfigService());
        var payload = ProxyDownloadUrlUtils.parseAndValidate(12, "/tenant/docs/.note",
                extractQueryParam(file.getUrl(), "signature"));
        assertNotNull(payload);
        assertFalse(payload.getExpireRequired());
        assertEquals(RULE_USER_ID, payload.getUserId());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("配置独立域名的本地列表按访问规则返回直链或重定向，不标为本站附件")
    void issueLocalListUrls_customDomain(boolean enforced) {
        LocalServiceImpl local = mock(LocalServiceImpl.class);
        when(local.isDownloadUrlPermanent()).thenReturn(true);
        when(local.getParam()).thenReturn(JsonUtil.convertValue(Map.of("domain", "https://cdn.example"), LocalParam.class));
        when(fileAccessRules.isEnforced()).thenReturn(enforced);
        FileItemResult item = localFile("a b.txt");

        helper.issueLocalListUrls(List.of(item), "local", local, RULE_USER_ID, BACKEND_ADDRESS, new BrowseDirectory("/tenant", "/docs/"));

        if (enforced) {
            assertTrue(item.getUrl().startsWith(BACKEND_ADDRESS + "/api/file/redirect/local/tenant/docs/a%20b.txt?sign="));
        } else {
            assertEquals("https://cdn.example/tenant/docs/a%20b.txt", item.getUrl());
        }
        assertNull(item.getDownloadUrl());
    }

    private static FileItemResult localFile(String name) {
        FileItemResult item = new FileItemResult();
        item.setPath("/docs/");
        item.setName(name);
        item.setType(FileTypeEnum.FILE);
        return item;
    }

    private String extractQueryParam(String url, String paramName) {
        String query = url.substring(url.indexOf('?') + 1);
        for (String pair : query.split("&")) {
            String[] parts = pair.split("=", 2);
            if (parts.length == 2 && paramName.equals(parts[0])) {
                return parts[1];
            }
        }
        return null;
    }

    private static class StubSystemConfigService extends SystemConfigService {

        @Override
        public String getAesHexKeyOrGenerate() {
            return AES_HEX_KEY;
        }

    }

    private static class StubProxyTransferService extends AbstractProxyTransferService<ProxyTransferParam> {

        private boolean permanent;

        private boolean proxyEnabled;

        private int downloadUrlCalls;

        @Override
        public boolean isProxyDownloadEnabled() {
            return proxyEnabled;
        }

        @Override
        public String getDownloadUrl(String pathAndName) {
            downloadUrlCalls++;
            return BACKEND_ADDRESS + "/pd/local" + pathAndName + "?signature=abc";
        }

        @Override
        public boolean isDownloadUrlPermanent() {
            return permanent;
        }

        private Integer resolvedLimitSpeed = 0;

        @Override
        public Integer resolveCurrentProxyLimitSpeed() {
            return resolvedLimitSpeed;
        }

        @Override
        public void init() {
        }

        @Override
        public StorageSourceMetadata getStorageSourceMetadata() {
            return new StorageSourceMetadata();
        }

        @Override
        public List<FileItemResult> fileList(String folderPath) {
            return List.of();
        }

        @Override
        public FileItemResult getFileItem(String pathAndName) {
            return null;
        }

        @Override
        public boolean newFolder(String path, String name) {
            return false;
        }

        @Override
        public boolean deleteFile(String path, String name) {
            return false;
        }

        @Override
        public boolean deleteFolder(String path, String name) {
            return false;
        }

        @Override
        public boolean copyFile(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean copyFolder(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean moveFile(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean moveFolder(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean renameFile(String path, String name, String newName) {
            return false;
        }

        @Override
        public boolean renameFolder(String path, String name, String newName) {
            return false;
        }

        @Override
        public String getUploadUrl(String path, String name, Long size) {
            return null;
        }

        @Override
        public void uploadFile(String pathAndName, InputStream inputStream, Long size) {
        }

        @Override
        public ResponseEntity<Resource> downloadToStream(String pathAndName) {
            return null;
        }

        @Override
        public StorageTypeEnum getStorageTypeEnum() {
            return StorageTypeEnum.LOCAL;
        }

    }

}