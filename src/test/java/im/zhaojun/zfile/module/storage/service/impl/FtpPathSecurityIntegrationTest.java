package im.zhaojun.zfile.module.storage.service.impl;

import im.zhaojun.zfile.core.exception.biz.FilePathSecurityBizException;
import im.zhaojun.zfile.core.net.rest.throttle.UnlimitedTransferRateLimiter;
import im.zhaojun.zfile.module.storage.model.param.FtpParam;
import cn.hutool.extra.spring.SpringUtil;
import im.zhaojun.zfile.module.storage.service.ActiveContentSecurityService;
import org.springframework.context.support.GenericApplicationContext;
import org.apache.ftpserver.FtpServer;
import org.apache.ftpserver.FtpServerFactory;
import org.apache.ftpserver.listener.ListenerFactory;
import org.apache.ftpserver.usermanager.impl.BaseUser;
import org.apache.ftpserver.usermanager.impl.WritePermission;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("FTP 真实目录边界回归")
class FtpPathSecurityIntegrationTest {

    @TempDir
    private Path ftpRoot;

    private FtpServer server;

    private FtpServiceImpl service;

    private GenericApplicationContext context;

    private Object previousBeanFactory;


    @BeforeEach
    void setUp() throws Exception {
        Files.createDirectories(ftpRoot.resolve("visible/users/alice"));
        Files.writeString(ftpRoot.resolve("visible/allowed.txt"), "ALLOWED");
        Files.writeString(ftpRoot.resolve("visible/users/alice/allowed.txt"), "USER_ALLOWED");
        Files.writeString(ftpRoot.resolve("secret.txt"), "OUTSIDE_BASE");

        FtpServerFactory factory = new FtpServerFactory();
        ListenerFactory listener = new ListenerFactory();
        listener.setServerAddress("127.0.0.1");
        listener.setPort(0);
        factory.addListener("default", listener.createListener());
        BaseUser user = new BaseUser();
        user.setName("fixture");
        user.setPassword("fixture");
        user.setHomeDirectory(ftpRoot.toString());
        user.setAuthorities(List.of(new WritePermission()));
        factory.getUserManager().save(user);
        server = factory.createServer();
        server.start();

        FtpParam param = new FtpParam();
        ReflectionTestUtils.setField(param, "basePath", "/visible/");
        ReflectionTestUtils.setField(param, "host", "127.0.0.1");
        ReflectionTestUtils.setField(param, "port", factory.getListener("default").getPort());
        ReflectionTestUtils.setField(param, "username", "fixture");
        ReflectionTestUtils.setField(param, "password", "fixture");
        ReflectionTestUtils.setField(param, "encoding", "UTF-8");
        ReflectionTestUtils.setField(param, "ftpMode", FtpServiceImpl.FTP_MODE_PASSIVE);
        service = new FtpServiceImpl();
        ReflectionTestUtils.setField(service, "param", param);
        service.init();
        context = new GenericApplicationContext();
        context.registerBean(ActiveContentSecurityService.class);
        context.registerBean(UnlimitedTransferRateLimiter.class);
        context.refresh();
        previousBeanFactory = ReflectionTestUtils.getField(SpringUtil.class, "beanFactory");
        ReflectionTestUtils.setField(SpringUtil.class, "beanFactory", context.getBeanFactory());
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
        if (service != null) {
            service.destroy();
        }
        if (server != null) {
            server.stop();
        }
        if (context != null) {
            ReflectionTestUtils.setField(SpringUtil.class, "beanFactory", previousBeanFactory);
            context.close();
        }
    }

    @Test
    @DisplayName("发布目录和非根用户目录内的文件可正常下载")
    void downloadToStream_allowedPath_returnsContent() throws Exception {
        assertEquals("ALLOWED", download("/allowed.txt"));
        assertEquals("USER_ALLOWED", download("/users/alice/allowed.txt"));
    }

    @Test
    @DisplayName("拒绝越过发布根目录的路径")
    void downloadToStream_outsideBase_rejectsTraversal() throws Exception {
        assertThrows(FilePathSecurityBizException.class, () -> download("/../secret.txt"));

        assertEquals("ALLOWED", download("/allowed.txt"));
    }

    private String download(String path) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest(), response));
        service.downloadToStream(path);
        return response.getContentAsString();
    }

}