package im.zhaojun.zfile.module.storage.service.impl;

import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.util.Lazy;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.model.bo.RefreshTokenCacheBO;
import im.zhaojun.zfile.module.storage.model.dto.RefreshTokenInfoDTO;
import im.zhaojun.zfile.module.storage.model.param.SharePointParam;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("SharePoint 存储服务")
class SharePointServiceImplTest {

    private static final int STORAGE_ID = 911781;

    @AfterEach
    void tearDown() {
        RefreshTokenCacheBO.removeRefreshTokenInfo(STORAGE_ID);
    }

    @ParameterizedTest(name = "listId={0}")
    @CsvSource(delimiter = '|', value = {
            "lib-guid | /v1.0/sites/host.sharepoint.com,site-guid,web-guid/lists/lib-guid/drive/root/children",
            "'' | /v1.0/sites/host.sharepoint.com,site-guid,web-guid/drive/root/children",
    })
    @DisplayName("文件列表访问所选文档库的驱动器，未保存文档库时访问网站默认文档库")
    void fileList_usesSelectedDocumentLibrary(String listId, String expectedPath) {
        List<URI> requests = new CopyOnWriteArrayList<>();
        SharePointServiceImpl service = new SharePointServiceImpl();
        SharePointParam param = new SharePointParam();
        ReflectionTestUtils.setField(param, "basePath", "/");
        ReflectionTestUtils.setField(param, "siteId", "host.sharepoint.com,site-guid,web-guid");
        ReflectionTestUtils.setField(param, "listId", listId);
        ReflectionTestUtils.setField(service, "param", param);
        ReflectionTestUtils.setField(service, "storageId", STORAGE_ID);
        int farFuture = (int) (System.currentTimeMillis() / 1000L + 86400L);
        RefreshTokenCacheBO.putRefreshTokenInfo(STORAGE_ID,
                RefreshTokenCacheBO.RefreshTokenInfo.success(RefreshTokenInfoDTO.success("access-token", "refresh-token", farFuture)));
        RestClient client = RestClient.builder().requestInterceptor((request, body, execution) -> {
            requests.add(request.getURI());
            MockClientHttpResponse response = new MockClientHttpResponse("{\"value\":[]}".getBytes(StandardCharsets.UTF_8), HttpStatus.OK);
            response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
            return response;
        }).build();
        RestClientHandle handle = new RestClientHandle(client, null, profile -> client);
        ReflectionTestUtils.setField(service, "restClientHandle", new Lazy<>(() -> handle));

        try (StorageContextFlag.Scope ignored = StorageContextFlag.ROOT_IO.enter()) {
            assertTrue(service.fileList("/").isEmpty());
        }

        assertEquals(1, requests.size());
        assertEquals("graph.microsoft.com", requests.getFirst().getHost());
        assertEquals(expectedPath, requests.getFirst().getPath());
    }

}