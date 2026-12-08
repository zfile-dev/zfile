package im.zhaojun.zfile.module.onlyoffice.controller;

import cn.hutool.jwt.JWTUtil;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.config.ZFileProperties;
import im.zhaojun.zfile.core.net.rest.testutil.TestHttpServer;
import im.zhaojun.zfile.core.exception.biz.InvalidStorageSourceBizException;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.testutil.StorageSourceContextTestSupport;
import im.zhaojun.zfile.module.onlyoffice.util.OnlyOfficeKeyCacheUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.onlyoffice.context.OnlyOfficeCallbackContext;
import im.zhaojun.zfile.module.onlyoffice.model.OnlyOfficeCallback;
import im.zhaojun.zfile.module.onlyoffice.model.OnlyOfficeFile;
import im.zhaojun.zfile.module.onlyoffice.model.request.OnlyOfficeConfigRequest;
import im.zhaojun.zfile.module.onlyoffice.service.OnlyOfficeCallbackTokenVerifier;
import im.zhaojun.zfile.module.onlyoffice.service.OnlyOfficeConfigService;
import im.zhaojun.zfile.module.onlyoffice.service.OnlyOfficeDownloadService;
import im.zhaojun.zfile.module.onlyoffice.service.OnlyOfficeHistoryRecorder;
import im.zhaojun.zfile.module.onlyoffice.service.OnlyOfficePreviewAvailabilityService;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.ProxyTransferParam;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.IStorageParam;
import im.zhaojun.zfile.module.storage.model.param.WebdavParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.FileOperationOrchestrator;
import im.zhaojun.zfile.module.storage.service.FilePreviewPasswordCheckService;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.service.impl.WebdavServiceImpl;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link OnlyOfficeController} 控制器测试。
 *
 * @author zhaojun
 */
@DisplayName("OnlyOfficeController 控制器测试")
class OnlyOfficeControllerTest {

    private final StubSystemConfigService systemConfigService = new StubSystemConfigService();

    private final StubStorageSourceService storageSourceService = new StubStorageSourceService();

    private final StubUserStorageSourceService userStorageSourceService = new StubUserStorageSourceService();

    private final StubFilePreviewPasswordCheckService filePreviewPasswordCheckService = new StubFilePreviewPasswordCheckService();

    private final StubFileOperationOrchestrator fileOperationOrchestrator = new StubFileOperationOrchestrator();

    private final OnlyOfficeConfigService onlyOfficeConfigService = mock(OnlyOfficeConfigService.class);

    private final OnlyOfficePreviewAvailabilityService onlyOfficePreviewAvailabilityService = mock(OnlyOfficePreviewAvailabilityService.class);

    private final StubOnlyOfficeHistoryRecorder onlyOfficeHistoryRecorder = new StubOnlyOfficeHistoryRecorder();

    private final ZFileProperties zFileProperties = new ZFileProperties();

    private final OnlyOfficeDownloadService onlyOfficeDownloadService =
            new OnlyOfficeDownloadService(fileOperationOrchestrator);

    private final OnlyOfficeController controller = new OnlyOfficeController(systemConfigService,
            storageSourceService, userStorageSourceService, filePreviewPasswordCheckService,
            new StorageSourceResolver(), onlyOfficeConfigService, onlyOfficePreviewAvailabilityService,
            onlyOfficeDownloadService, onlyOfficeHistoryRecorder, new OnlyOfficeCallbackTokenVerifier(),
            zFileProperties);

    @AfterEach
    void tearDown() {
        StorageSourceContextTestSupport.clear();
        clearOnlyOfficeKeyCache();
        OnlyOfficeCallbackContext.clear();
    }

    /** 清空用例在 local 存储源下创建的 OnlyOffice key 映射，避免用例间同一文件残留的映射相互污染。 */
    private void clearOnlyOfficeKeyCache() {
        OnlyOfficeKeyCacheUtils.removeByFolder(new OnlyOfficeFile("local", "/"));
    }

    @Nested
    @DisplayName("getPreviewFileJSONInfo")
    class GetPreviewFileJsonInfoTest {

        private final FileItemResult fileItem = new FileItemResult();

        @Test
        @DisplayName("按当前用户根目录定位文件，校验密码与预览可用性后按权限生成配置")
        void getPreviewFileJSONInfo_success_createsConfigWithPermissions() {
            onlyOfficeHistoryRecorder.enabled = true;
            givenPreviewFile();
            userStorageSourceService.onlyOfficeEditPermission = true;
            userStorageSourceService.downloadPermission = true;

            AjaxJson<ObjectNode> result = controller.getPreviewFileJSONInfo(request("123456"));

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            verify(onlyOfficePreviewAvailabilityService).verify();
            assertEquals("local", filePreviewPasswordCheckService.lastStorageKey);
            assertEquals("/docs/report.docx", filePreviewPasswordCheckService.lastPath);
            assertEquals("123456", filePreviewPasswordCheckService.lastPassword);
            OnlyOfficeFile file = verifyCreateConfig(true, true, true);
            assertEquals("local", file.getStorageKey());
            assertEquals("/user/docs/report.docx", file.getPathAndName());
            assertEquals("/docs/report.docx", file.getOriginalPath());
            assertEquals("/user/", file.getBasePath());
            assertEquals(100, file.getUserId());
        }

        @ParameterizedTest(name = "历史开关={0} 编辑权限={1} 下载权限={2}")
        @CsvSource({
                "false, true, false, true, false, false",
                "true, false, true, false, true, false"
        })
        @DisplayName("历史入口仅在历史开启且可编辑时启用，下载权限独立传递")
        void getPreviewFileJSONInfo_permissions_passedToConfig(boolean historyEnabled, boolean editPermission,
                                                               boolean downloadPermission, boolean expectedEdit,
                                                               boolean expectedDownload, boolean expectedHistory) {
            onlyOfficeHistoryRecorder.enabled = historyEnabled;
            givenPreviewFile();
            userStorageSourceService.onlyOfficeEditPermission = editPermission;
            userStorageSourceService.downloadPermission = downloadPermission;

            controller.getPreviewFileJSONInfo(request(null));

            verifyCreateConfig(expectedEdit, expectedDownload, expectedHistory);
        }

        @Test
        @DisplayName("演示站预览配置强制只读且不开放历史")
        void getPreviewFileJSONInfo_demoSite_disableEdit() {
            zFileProperties.setDemoSite(true);
            onlyOfficeHistoryRecorder.enabled = true;
            givenPreviewFile();
            userStorageSourceService.onlyOfficeEditPermission = true;

            controller.getPreviewFileJSONInfo(request(null));

            verifyCreateConfig(false, false, false);
        }

        @Test
        @DisplayName("存储源不存在时应抛出无效存储源异常")
        void getPreviewFileJSONInfo_storageMissing_throwInvalidStorageSource() {
            storageSourceService.setStorageId(null);

            OnlyOfficeConfigRequest request = request(null);
            request.setStorageKey("missing");

            assertThrows(InvalidStorageSourceBizException.class, () -> controller.getPreviewFileJSONInfo(request));
            verifyNoInteractions(onlyOfficeConfigService);
        }

        private void givenPreviewFile() {
            DummyFileService fileService = new DummyFileService(1, "/user/");
            fileItem.setName("report.docx");
            fileService.fileItem = fileItem;
            storageSourceService.setStorageId(1);
            registerStorageSource("local", 1, fileService);
            userStorageSourceService.uploadPermission = true;
            OnlyOfficeCallbackContext.set(100, "/user/");
        }

        private OnlyOfficeConfigRequest request(String password) {
            OnlyOfficeConfigRequest request = new OnlyOfficeConfigRequest();
            request.setStorageKey("local");
            request.setPath("/docs/report.docx");
            request.setPassword(password);
            return request;
        }

        private OnlyOfficeFile verifyCreateConfig(boolean allowEdit, boolean download, boolean allowHistory) {
            ArgumentCaptor<OnlyOfficeFile> file = ArgumentCaptor.forClass(OnlyOfficeFile.class);
            verify(onlyOfficeConfigService).createConfig(same(fileItem), file.capture(), eq(allowEdit), eq(download),
                    eq(allowHistory));
            return file.getValue();
        }

    }

    @Nested
    @DisplayName("callBack")
    class CallbackTest {

        @Test
        @DisplayName("演示站忽略 OnlyOffice 保存回调")
        void callBack_demoSite_ignoreSave() throws Exception {
            zFileProperties.setDemoSite(true);
            systemConfigService.onlyOfficeSecret = "secret";
            systemConfigService.onlyOfficeUrl = "http://office.example.com";
            ProxyDummyFileService fileService = new ProxyDummyFileService(1, "/user/");
            registerStorageSource("local", 1, fileService);
            OnlyOfficeCallback callback = createCallback("http://office.example.com/file.docx", true);

            assertEquals("{\"error\":0}", controller.callBack(callback, null));
            assertEquals(0, fileService.uploadCount);
        }

        @ParameterizedTest(name = "secret=[{0}]")
        @ValueSource(strings = {"", "secret"})
        @DisplayName("未配置 Secret 或 body 与 Authorization 头均无 token 时拒绝保存")
        void callBack_secretOrTokenMissing_returnError(String secret) {
            systemConfigService.onlyOfficeSecret = secret;

            OnlyOfficeCallback callback = new OnlyOfficeCallback();
            callback.setKey("key-no-token");
            callback.setStatus(2);

            assertEquals("{\"error\":1}", controller.callBack(callback, null));
        }

        @Test
        @DisplayName("同一 Secret 签发的编辑器配置 token 只含 document.key，不能用于回调保存")
        void callBack_editorConfigToken_returnError() throws Exception {
            ProxyDummyFileService fileService = givenEditableFile();

            try (TestHttpServer server = startContentServer()) {
                OnlyOfficeCallback callback = createCallback(server.url("/file"), true);
                callback.setToken(JWTUtil.createToken(Map.of("document", Map.of("key", callback.getKey())), secretBytes()));

                assertEquals("{\"error\":1}", controller.callBack(callback, null));
                assertEquals(0, fileService.uploadCount);
            }
        }

        @Test
        @DisplayName("请求体中的回调字段与签名内容不一致时，以签名内容为准")
        void callBack_bodyStatusTampered_useSignedStatus() throws Exception {
            systemConfigService.onlyOfficeSecret = "secret";
            systemConfigService.onlyOfficeUrl = "http://office.example.com";
            ProxyDummyFileService fileService = new ProxyDummyFileService(1, "/user/");
            registerStorageSource("local", 1, fileService);
            userStorageSourceService.uploadPermission = true;
            userStorageSourceService.onlyOfficeEditPermission = true;

            OnlyOfficeCallback callback = createCallbackWithoutToken("http://office.example.com/file.docx", true);
            callback.setStatus(1);
            callback.setToken(bodyModeJwt(callback));
            callback.setStatus(2);

            assertEquals("{\"error\":0}", controller.callBack(callback, null));
            assertEquals(0, fileService.uploadCount);
        }

        @Test
        @DisplayName("WebDAV 文档重新打开编辑后保存仍覆盖原路径，用户根目录只拼接一次")
        void callBack_webdavRepeatedEditing_overwritesOriginal() throws Exception {
            systemConfigService.onlyOfficeSecret = "secret";
            userStorageSourceService.grantPermission(100, FileOperatorTypeEnum.UPLOAD);
            userStorageSourceService.grantPermission(100, FileOperatorTypeEnum.ONLYOFFICE_EDIT);
            Map<String, String> remoteFiles = new ConcurrentHashMap<>();
            remoteFiles.put("/dav/user/docs/report.docx", "original");
            List<String> methods = new CopyOnWriteArrayList<>();

            WebdavServiceImpl fileService = new WebdavServiceImpl();
            try (TestHttpServer server = new TestHttpServer()) {
                server.enqueue("/first", "first edit");
                server.enqueue("/second", "second edit");
                server.enqueueHandler("/dav/", exchange -> {
                    methods.add(exchange.getRequestMethod());
                    try {
                        remoteFiles.put(exchange.getRequestURI().getPath(),
                                new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                    return "";
                });
                server.start();
                systemConfigService.onlyOfficeUrl = server.url("");
                WebdavParam param = JsonUtil.convertValue(Map.of("url", server.url(""), "basePath", "/dav"), WebdavParam.class);
                fileService.init("WebDAV", 1, param);
                registerStorageSource("local", 1, fileService);

                assertEquals("{\"error\":0}", controller.callBack(createCallback(server.url("/first"), true), null));
                assertEquals(Map.of("/dav/user/docs/report.docx", "first edit"), remoteFiles);

                assertEquals("{\"error\":0}", controller.callBack(createCallback(server.url("/second"), true), null));
                assertEquals(Map.of("/dav/user/docs/report.docx", "second edit"), remoteFiles);
                assertEquals(List.of("PUT", "PUT"), methods);
            } finally {
                fileService.destroy();
            }
        }

        @Test
        @DisplayName("历史关闭时按缓存用户权限下载新内容覆盖原文件并消费 key")
        void callBack_useCachedUserPermission_uploadFile() throws Exception {
            systemConfigService.onlyOfficeSecret = "secret";
            ProxyDummyFileService fileService = new ProxyDummyFileService(1, "/user/");
            registerStorageSource("local", 1, fileService);
            userStorageSourceService.grantPermission(100, FileOperatorTypeEnum.UPLOAD);
            userStorageSourceService.grantPermission(100, FileOperatorTypeEnum.ONLYOFFICE_EDIT);
            userStorageSourceService.uploadPermission = false;
            userStorageSourceService.onlyOfficeEditPermission = false;

            try (TestHttpServer server = new TestHttpServer()) {
                server.enqueue("/file", "ok");
                server.start();
                systemConfigService.onlyOfficeUrl = server.url("");

                OnlyOfficeCallback callback = createCallback(server.url("/file"), true);

                assertEquals("{\"error\":0}", controller.callBack(callback, null));
                assertEquals(1, fileService.uploadCount);
                assertEquals("/docs/report.docx", fileService.uploadPath);
                assertEquals("ok", fileService.uploadContent);
                assertEquals(0, onlyOfficeHistoryRecorder.saveCallbackCount, "历史未启用时不应进入历史门面");
                assertNull(OnlyOfficeKeyCacheUtils.peekByKey(callback.getKey()), "历史未启用时保存后应消费会话 key");
            }
        }

        @ParameterizedTest(name = "会话允许编辑={0} 用户编辑权限={1}")
        @CsvSource({"false, true", "true, false"})
        @DisplayName("预览会话不允许编辑或用户缺少 OnlyOffice 编辑权限时拒绝保存")
        void callBack_editNotAllowed_returnError(boolean sessionAllowEdit, boolean editPermission) throws Exception {
            ProxyDummyFileService fileService = givenEditableFile();
            userStorageSourceService.onlyOfficeEditPermission = editPermission;

            try (TestHttpServer server = startContentServer()) {
                OnlyOfficeCallback callback = createCallback(server.url("/file"), sessionAllowEdit);

                assertEquals("{\"error\":1}", controller.callBack(callback, null));
                assertEquals(0, fileService.uploadCount);
            }
        }

        @Test
        @DisplayName("Header 优先: header token 验签失败时即使 body token 合法也拒绝")
        void callBack_headerPriorityOverBody_returnError() throws Exception {
            ProxyDummyFileService fileService = givenEditableFile();

            try (TestHttpServer server = startContentServer()) {
                OnlyOfficeCallback callback = createCallback(server.url("/file"), true);
                String badHeader = "Bearer " + JWTUtil.createToken(Map.of("payload", callbackClaims(callback)),
                        "wrong-secret".getBytes(StandardCharsets.UTF_8));

                assertEquals("{\"error\":1}", controller.callBack(callback, badHeader));
                assertEquals(0, fileService.uploadCount);
            }
        }

        @Test
        @DisplayName("历史开启: 连续两次 force-save(6) 同 key 都处理且 key 不被消费, 最终 status=2 处理后 key 被移除")
        void callBack_forceSaveTwiceThenFinalSave_keyLifecycle() throws Exception {
            // force-save(6) 是会话中途保存，过早消费会话 key 会导致后续 force-save 或最终保存丢失。
            systemConfigService.onlyOfficeSecret = "secret";
            onlyOfficeHistoryRecorder.enabled = true;
            ProxyDummyFileService fileService = new ProxyDummyFileService(1, "/user/");
            registerStorageSource("local", 1, fileService);
            userStorageSourceService.grantPermission(100, FileOperatorTypeEnum.UPLOAD);
            userStorageSourceService.grantPermission(100, FileOperatorTypeEnum.ONLYOFFICE_EDIT);

            try (TestHttpServer server = new TestHttpServer()) {
                server.enqueue("/file", "ok");
                server.start();
                systemConfigService.onlyOfficeUrl = server.url("");

                OnlyOfficeCallback firstForce = createCallbackWithoutToken(server.url("/file"), true);
                firstForce.setStatus(6);
                String key = firstForce.getKey();

                // 第一次 force-save(6)：处理后 key 仍在（peek 不消费）
                assertEquals("{\"error\":0}", controller.callBack(firstForce, "Bearer " + headerModeJwt(firstForce)));
                assertEquals(1, onlyOfficeHistoryRecorder.saveCallbackCount);
                assertNotNull(OnlyOfficeKeyCacheUtils.peekByKey(key), "force-save(6) 不应消费会话 key");

                // 第二次 force-save(6)：同 key 仍能处理
                OnlyOfficeCallback secondForce = new OnlyOfficeCallback();
                secondForce.setKey(key);
                secondForce.setStatus(6);
                secondForce.setUrl(server.url("/file"));
                assertEquals("{\"error\":0}", controller.callBack(secondForce, "Bearer " + headerModeJwt(secondForce)));
                assertEquals(2, onlyOfficeHistoryRecorder.saveCallbackCount, "第二次 force-save 仍应找到文件并委托门面");
                assertNotNull(OnlyOfficeKeyCacheUtils.peekByKey(key), "第二次 force-save(6) 仍不应消费会话 key");

                // 最终 status=2（会话结束）：处理后 key 被移除
                OnlyOfficeCallback finalSave = new OnlyOfficeCallback();
                finalSave.setKey(key);
                finalSave.setStatus(2);
                finalSave.setUrl(server.url("/file"));
                assertEquals("{\"error\":0}", controller.callBack(finalSave, "Bearer " + headerModeJwt(finalSave)));
                assertEquals(3, onlyOfficeHistoryRecorder.saveCallbackCount);
                assertNull(OnlyOfficeKeyCacheUtils.peekByKey(key), "终态 status=2 成功后应移除会话 key");
            }
        }

        @Test
        @DisplayName("历史开启: 首次保存失败保留 key, 同 key 重发可再次进入 Facade 并成功")
        void callBack_historySaveFailedThenRetry_selfHealsViaPeek() throws Exception {
            // 保存 IO/落库失败后 DS 会用同 key 重发；失败时必须保留 key，使第二次回调仍能进入 Facade。
            // 若入口提前消费 key，第二次 peek 会返回 null，Facade 无法再次执行。
            systemConfigService.onlyOfficeSecret = "secret";
            onlyOfficeHistoryRecorder.enabled = true;
            ProxyDummyFileService fileService = new ProxyDummyFileService(1, "/user/");
            registerStorageSource("local", 1, fileService);
            userStorageSourceService.grantPermission(100, FileOperatorTypeEnum.UPLOAD);
            userStorageSourceService.grantPermission(100, FileOperatorTypeEnum.ONLYOFFICE_EDIT);

            // 首次门面抛异常（模拟历史保存 IO/落库失败），第二次成功
            onlyOfficeHistoryRecorder.throwOnSaveCallbackTimes = 1;

            try (TestHttpServer server = new TestHttpServer()) {
                server.enqueue("/file", "ok");
                server.start();
                systemConfigService.onlyOfficeUrl = server.url("");

                OnlyOfficeCallback firstSave = createCallbackWithoutToken(server.url("/file"), true);
                firstSave.setStatus(2);
                String key = firstSave.getKey();

                // 阶段一：首次失败 -> 返回 error，且 key 因 peek 未消费而保留
                assertEquals("{\"error\":1}", controller.callBack(firstSave, "Bearer " + headerModeJwt(firstSave)));
                assertEquals(1, onlyOfficeHistoryRecorder.saveCallbackCount);
                assertNotNull(OnlyOfficeKeyCacheUtils.peekByKey(key), "保存失败后应保留 key 供 DS 重发自愈");

                // 阶段二：DS 同 key 重发 -> peek 命中 -> Facade 再次被调用并成功 -> SUCCESS
                OnlyOfficeCallback retrySave = new OnlyOfficeCallback();
                retrySave.setKey(key);
                retrySave.setStatus(2);
                retrySave.setUrl(server.url("/file"));
                assertEquals("{\"error\":0}", controller.callBack(retrySave, "Bearer " + headerModeJwt(retrySave)));
                assertEquals(2, onlyOfficeHistoryRecorder.saveCallbackCount, "重发应进入 Facade 第二次执行(证明 key 未被首次失败消费)");
                assertNull(OnlyOfficeKeyCacheUtils.peekByKey(key), "重发成功(status=2)后应移除会话 key");
            }
        }

        @Test
        @DisplayName("历史开启时失败回调(7)不消费 key, 同会话后续成功保存(2)仍能保存")
        void callBack_failedThenSuccess_sameKeyStillSaves() throws Exception {
            // 失败回调不得消费 key，否则同一编辑会话的后续成功保存会找不到文件。
            systemConfigService.onlyOfficeSecret = "secret";
            onlyOfficeHistoryRecorder.enabled = true;
            ProxyDummyFileService fileService = new ProxyDummyFileService(1, "/user/");
            registerStorageSource("local", 1, fileService);
            userStorageSourceService.grantPermission(100, FileOperatorTypeEnum.UPLOAD);
            userStorageSourceService.grantPermission(100, FileOperatorTypeEnum.ONLYOFFICE_EDIT);

            try (TestHttpServer server = new TestHttpServer()) {
                server.enqueue("/file", "ok");
                server.start();
                systemConfigService.onlyOfficeUrl = server.url("");

                // 同一会话先发失败回调(status=7)，再发成功保存(status=2)，两者共用同一 key
                OnlyOfficeCallback failedCallback = createCallbackWithoutToken(server.url("/file"), true);
                failedCallback.setStatus(7);
                String key = failedCallback.getKey();

                assertEquals("{\"error\":0}", controller.callBack(failedCallback, "Bearer " + headerModeJwt(failedCallback)));
                assertEquals(1, onlyOfficeHistoryRecorder.failedCallbackCount, "失败回调应委托门面记录");

                // 成功保存仍走历史门面（历史开启），key 未被失败回调消费
                OnlyOfficeCallback saveCallback = new OnlyOfficeCallback();
                saveCallback.setKey(key);
                saveCallback.setStatus(2);
                saveCallback.setUrl(server.url("/file"));

                assertEquals("{\"error\":0}", controller.callBack(saveCallback, "Bearer " + headerModeJwt(saveCallback)));
                assertEquals(1, onlyOfficeHistoryRecorder.saveCallbackCount, "成功保存应找到文件并委托门面，而非因 key 丢失返回错误");
            }
        }

        @Test
        @DisplayName("历史关闭: 保存回调等待文件锁期间不消费 key, 取得锁后消费并保存")
        void callBack_waitingForFileLock_consumeKeyAfterLocked() throws Exception {
            // 等锁期间先消费 key 时，先取得锁的打开请求会生成新 key 并加载尚未写回的旧内容，其后的保存会覆盖本次写回。
            systemConfigService.onlyOfficeSecret = "secret";
            ProxyDummyFileService fileService = new ProxyDummyFileService(1, "/user/");
            registerStorageSource("local", 1, fileService);
            userStorageSourceService.grantPermission(100, FileOperatorTypeEnum.UPLOAD);
            userStorageSourceService.grantPermission(100, FileOperatorTypeEnum.ONLYOFFICE_EDIT);

            try (TestHttpServer server = new TestHttpServer()) {
                server.enqueue("/file", "ok");
                server.start();
                systemConfigService.onlyOfficeUrl = server.url("");

                OnlyOfficeCallback callback = createCallbackWithoutToken(server.url("/file"), true);
                String key = callback.getKey();
                FutureTask<String> callbackTask = new FutureTask<>(
                        () -> controller.callBack(callback, "Bearer " + headerModeJwt(callback)));
                ReentrantLock lock = OnlyOfficeKeyCacheUtils.getLock(new OnlyOfficeFile("local", "/user/docs/report.docx"));
                lock.lock();
                try {
                    Thread callbackThread = new Thread(callbackTask);
                    callbackThread.start();
                    awaitQueued(lock, callbackThread);
                    assertNotNull(OnlyOfficeKeyCacheUtils.peekByKey(key), "等待文件锁期间不应消费 key");
                } finally {
                    lock.unlock();
                }

                assertEquals("{\"error\":0}", callbackTask.get(5, TimeUnit.SECONDS));
                assertEquals(1, fileService.uploadCount);
                assertNull(OnlyOfficeKeyCacheUtils.peekByKey(key), "历史关闭时保存回调应消费 key");
            }
        }

        @Test
        @DisplayName("历史开启: 同 key 的终态保存回调排队等锁时, 前一次保存成功移除 key 后不再重复保存")
        void callBack_historyDuplicateFinalSaveWaitingForLock_savedOnce() throws Exception {
            systemConfigService.onlyOfficeSecret = "secret";
            onlyOfficeHistoryRecorder.enabled = true;
            ProxyDummyFileService fileService = new ProxyDummyFileService(1, "/user/");
            registerStorageSource("local", 1, fileService);
            userStorageSourceService.grantPermission(100, FileOperatorTypeEnum.UPLOAD);
            userStorageSourceService.grantPermission(100, FileOperatorTypeEnum.ONLYOFFICE_EDIT);

            try (TestHttpServer server = new TestHttpServer()) {
                server.enqueue("/file", "ok");
                server.start();
                systemConfigService.onlyOfficeUrl = server.url("");

                OnlyOfficeCallback finalSave = createCallbackWithoutToken(server.url("/file"), true);
                OnlyOfficeCallback duplicate = new OnlyOfficeCallback();
                duplicate.setKey(finalSave.getKey());
                duplicate.setStatus(2);
                duplicate.setUrl(server.url("/file"));
                FutureTask<String> duplicateTask = new FutureTask<>(
                        () -> controller.callBack(duplicate, "Bearer " + headerModeJwt(duplicate)));
                Thread duplicateThread = new Thread(duplicateTask);
                ReentrantLock lock = OnlyOfficeKeyCacheUtils.getLock(new OnlyOfficeFile("local", "/user/docs/report.docx"));
                onlyOfficeHistoryRecorder.duringNextSaveCallback = () -> {
                    duplicateThread.start();
                    awaitQueued(lock, duplicateThread);
                };

                assertEquals("{\"error\":0}", controller.callBack(finalSave, "Bearer " + headerModeJwt(finalSave)));
                assertEquals("{\"error\":1}", duplicateTask.get(5, TimeUnit.SECONDS));
                assertEquals(1, onlyOfficeHistoryRecorder.saveCallbackCount);
            }
        }

        private void awaitQueued(ReentrantLock lock, Thread thread) {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (!lock.hasQueuedThread(thread)) {
                assertTrue(System.nanoTime() < deadline, "线程未在 5 秒内进入文件锁等待队列");
                Thread.onSpinWait();
            }
        }

        /** 注册允许缓存用户 100 编辑保存的代理存储源。 */
        private ProxyDummyFileService givenEditableFile() {
            ProxyDummyFileService fileService = new ProxyDummyFileService(1, "/user/");
            registerStorageSource("local", 1, fileService);
            userStorageSourceService.uploadPermission = true;
            userStorageSourceService.onlyOfficeEditPermission = true;
            return fileService;
        }

        /** 启动可下载新内容的 Document Server 桩，守卫失效时保存会真实写入存储源。 */
        private TestHttpServer startContentServer() throws IOException {
            TestHttpServer server = new TestHttpServer();
            server.enqueue("/file", "ok");
            server.start();
            systemConfigService.onlyOfficeUrl = server.url("");
            return server;
        }

        private OnlyOfficeCallback createCallbackWithoutToken(String url, boolean allowEdit) {
            OnlyOfficeFile onlyOfficeFile = new OnlyOfficeFile("local",
                    "/user/docs/report.docx",
                    "/docs/report.docx",
                    "/user/",
                    100,
                    allowEdit);
            String key = OnlyOfficeKeyCacheUtils.getKeyOrPutNew(onlyOfficeFile, 3000);

            OnlyOfficeCallback callback = new OnlyOfficeCallback();
            callback.setKey(key);
            callback.setStatus(2);
            callback.setUrl(url);
            return callback;
        }

        /** 按 DS 的 token-in-header 结构签名：回调字段包裹在 payload claim 下。 */
        private String headerModeJwt(OnlyOfficeCallback callback) {
            return JWTUtil.createToken(Map.of("payload", callbackClaims(callback)), secretBytes());
        }

        /** 按 DS 的 token-in-body 结构签名：回调字段直接作为顶层 claim。 */
        private String bodyModeJwt(OnlyOfficeCallback callback) {
            return JWTUtil.createToken(callbackClaims(callback), secretBytes());
        }

        private Map<String, Object> callbackClaims(OnlyOfficeCallback callback) {
            Map<String, Object> claims = new HashMap<>();
            claims.put("key", callback.getKey());
            claims.put("status", callback.getStatus());
            claims.put("url", callback.getUrl());
            return claims;
        }

        private byte[] secretBytes() {
            return systemConfigService.onlyOfficeSecret.getBytes(StandardCharsets.UTF_8);
        }

        private OnlyOfficeCallback createCallback(String url, boolean allowEdit) {
            OnlyOfficeFile onlyOfficeFile = new OnlyOfficeFile("local",
                    "/user/docs/report.docx",
                    "/docs/report.docx",
                    "/user/",
                    100,
                    allowEdit);
            String key = OnlyOfficeKeyCacheUtils.getKeyOrPutNew(onlyOfficeFile, 3000);

            OnlyOfficeCallback callback = new OnlyOfficeCallback();
            callback.setKey(key);
            callback.setStatus(2);
            callback.setUrl(url);
            callback.setToken(bodyModeJwt(callback));
            return callback;
        }

    }

    private void registerStorageSource(String storageKey, Integer storageId, AbstractBaseFileService<?> fileService) {
        StorageSourceContextTestSupport.register(storageKey, storageId, fileService);
    }

    private static class StubSystemConfigService extends SystemConfigService {

        private final SystemConfigDTO systemConfigDTO = new SystemConfigDTO();

        private String onlyOfficeSecret = "secret";

        private String onlyOfficeUrl = "http://office.example.com";

        @Override
        public SystemConfigDTO getSystemConfig() {
            systemConfigDTO.setOnlyOfficeSecret(onlyOfficeSecret);
            systemConfigDTO.setOnlyOfficeUrl(onlyOfficeUrl);
            return systemConfigDTO;
        }

    }

    /** 历史记录桩：只记录调用次数，不触发 DB / IO，便于验证回调分流与 key 生命周期。 */
    private static class StubOnlyOfficeHistoryRecorder implements OnlyOfficeHistoryRecorder {

        private boolean enabled;

        private int saveCallbackCount;

        private int failedCallbackCount;

        /** 前 N 次 saveWithHistory 调用抛异常，用于验证失败后同 key 重发。 */
        private int throwOnSaveCallbackTimes;

        /** 下一次 saveWithHistory 调用时执行一次，此时回调线程持有文件锁。 */
        private Runnable duringNextSaveCallback;

        @Override
        public boolean isEnabled(SystemConfigDTO systemConfig) {
            return enabled;
        }

        @Override
        public void saveWithHistory(OnlyOfficeFile file, OnlyOfficeCallback callback,
                                    AbstractProxyTransferService<?> fileService, String onlyOfficeUrl) {
            saveCallbackCount++;
            Runnable hook = duringNextSaveCallback;
            duringNextSaveCallback = null;
            if (hook != null) {
                hook.run();
            }
            if (throwOnSaveCallbackTimes > 0) {
                throwOnSaveCallbackTimes--;
                throw new RuntimeException("模拟历史保存失败");
            }
        }

        @Override
        public void recordFailedCallback(OnlyOfficeCallback callback) {
            failedCallbackCount++;
        }

    }

    private static class StubStorageSourceService extends StorageSourceService {

        private Integer storageId;

        private void setStorageId(Integer storageId) {
            this.storageId = storageId;
        }

        @Override
        public Integer findIdByKey(String storageKey) {
            return storageId;
        }

    }

    private static class StubUserStorageSourceService extends UserStorageSourceService {

        private boolean uploadPermission;

        private boolean onlyOfficeEditPermission;

        private boolean downloadPermission;

        private final Map<Integer, List<FileOperatorTypeEnum>> userPermissions = new java.util.HashMap<>();

        private void grantPermission(Integer userId, FileOperatorTypeEnum operatorTypeEnum) {
            userPermissions.computeIfAbsent(userId, ignored -> new java.util.ArrayList<>()).add(operatorTypeEnum);
        }

        @Override
        public UserStorageSource getByUserIdAndStorageId(Integer userId, Integer storageId) {
            return null;
        }

        @Override
        public boolean hasCurrentUserStorageOperatorPermission(Integer storageId, FileOperatorTypeEnum operatorTypeEnum) {
            return switch (operatorTypeEnum) {
                case UPLOAD -> uploadPermission;
                case ONLYOFFICE_EDIT -> onlyOfficeEditPermission;
                case DOWNLOAD -> downloadPermission;
                default -> false;
            };
        }

        @Override
        public boolean hasUserStorageOperatorPermission(Integer userId, Integer storageId, FileOperatorTypeEnum operatorTypeEnum) {
            List<FileOperatorTypeEnum> permissions = userPermissions.get(userId);
            if (permissions != null) {
                return permissions.contains(operatorTypeEnum);
            }
            return hasCurrentUserStorageOperatorPermission(storageId, operatorTypeEnum);
        }

    }

    private static class StubFilePreviewPasswordCheckService extends FilePreviewPasswordCheckService {

        private String lastStorageKey;

        private String lastPath;

        private String lastPassword;

        @Override
        public void verifyPreviewFileAccess(String storageKey, String filePath, String password) {
            this.lastStorageKey = storageKey;
            this.lastPath = filePath;
            this.lastPassword = password;
        }

    }

    private static class StubFileOperationOrchestrator extends FileOperationOrchestrator {

        @Override
        public void uploadFile(AbstractProxyTransferService<?> fileService, String pathAndName,
                               InputStream inputStream, Long size) throws Exception {
            fileService.uploadFile(pathAndName, inputStream, size);
        }

    }

    private static class DummyFileService extends AbstractBaseFileService<DummyStorageParam> {

        private final String basePath;

        private FileItemResult fileItem;

        DummyFileService(Integer storageId, String basePath) {
            this.storageId = storageId;
            this.basePath = basePath;
            this.isInitialized = true;
        }

        @Override
        public void init() {
        }

        @Override
        public StorageSourceMetadata getStorageSourceMetadata() {
            return new StorageSourceMetadata();
        }

        @Override
        public String getCurrentUserBasePath() {
            return basePath;
        }

        @Override
        public List<FileItemResult> fileList(String folderPath) {
            return List.of();
        }

        @Override
        public FileItemResult getFileItem(String pathAndName) {
            return fileItem;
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
        public String getDownloadUrl(String pathAndName) {
            return null;
        }

        @Override
        public StorageTypeEnum getStorageTypeEnum() {
            return StorageTypeEnum.LOCAL;
        }

    }

    private static class ProxyDummyFileService extends AbstractProxyTransferService<ProxyTransferParam> {

        private final String basePath;

        private int uploadCount;

        private String uploadPath;

        private String uploadContent;

        ProxyDummyFileService(Integer storageId, String basePath) {
            this.storageId = storageId;
            this.basePath = basePath;
            this.isInitialized = true;
        }

        @Override
        public void init() {
        }

        @Override
        public StorageSourceMetadata getStorageSourceMetadata() {
            return new StorageSourceMetadata();
        }

        @Override
        public String getCurrentUserBasePath() {
            return basePath;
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
        public String getDownloadUrl(String pathAndName) {
            return null;
        }

        @Override
        public void uploadFile(String pathAndName, InputStream inputStream, Long size) throws IOException {
            uploadCount++;
            uploadPath = pathAndName;
            uploadContent = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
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

    private static class DummyStorageParam implements IStorageParam {
    }

}