package im.zhaojun.zfile.module.monitor.probe;

import im.zhaojun.zfile.core.util.container.ContainerEnvDetector;
import im.zhaojun.zfile.module.monitor.model.enums.DockerMetadataUnavailableReason;
import im.zhaojun.zfile.module.monitor.model.result.DockerMetadataResult;
import im.zhaojun.zfile.module.monitor.model.result.DockerMountInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("DockerMetadataProbe")
class DockerMetadataProbeTest {

    private static final String CONTAINER_ID = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    private static DockerMetadataProbe newProbe(boolean inContainer) {
        ContainerEnvDetector detector = mock(ContainerEnvDetector.class);
        when(detector.isInContainer()).thenReturn(inContainer);
        return new DockerMetadataProbe(detector);
    }

    @Nested
    @DisplayName("probe() 行为")
    class Probe {

        @Test
        @DisplayName("sock 不可用时返回 available=false 且无 containerId")
        void probe_sockUnavailable_returnsUnavailable() {
            DockerMetadataProbe probe = newProbe(true);
            ReflectionTestUtils.setField(probe, "activeSocket", null);
            ReflectionTestUtils.setField(probe, "containerId", null);

            DockerMetadataResult result = probe.probe();

            assertFalse(result.getAvailable());
            assertEquals(DockerMetadataUnavailableReason.SOCKET_UNAVAILABLE, result.getUnavailableReason());
            assertNull(result.getContainerId());
        }

        @Test
        @DisplayName("sock 可用但 containerId 未解析时返回错误信息")
        void probe_containerIdMissing_returnsError() {
            DockerMetadataProbe probe = newProbe(true);
            ReflectionTestUtils.setField(probe, "activeSocket", Path.of("/var/run/docker.sock"));
            ReflectionTestUtils.setField(probe, "containerId", null);

            DockerMetadataResult result = probe.probe();

            assertFalse(result.getAvailable());
            assertEquals(DockerMetadataUnavailableReason.CONTAINER_ID_UNRESOLVED, result.getUnavailableReason());
            assertEquals("无法解析当前容器 id", result.getError());
        }

        @Test
        @DisplayName("未运行在容器中时不查询 socket，返回非容器原因")
        void probe_notInContainer_skipsSocketQuery() {
            DockerMetadataProbe probe = newProbe(false);
            ReflectionTestUtils.setField(probe, "activeSocket", Path.of("/nonexistent/docker.sock"));
            ReflectionTestUtils.setField(probe, "containerId", CONTAINER_ID);

            DockerMetadataResult result = probe.probe();

            assertFalse(result.getAvailable());
            assertEquals(DockerMetadataUnavailableReason.NOT_IN_CONTAINER, result.getUnavailableReason());
            assertNull(result.getSocketPath());
            assertNull(result.getContainerId());
        }

    }

    @Nested
    @DisplayName("启动期探测")
    class Init {

        @Test
        @DisplayName("初始化后 probe() 要么指向候选 socket 的查询结果，要么给出不可用原因，且不抛异常")
        void init_leavesProbeInConsistentState() {
            DockerMetadataProbe probe = newProbe(true);

            probe.init();
            DockerMetadataResult result = probe.probe();

            if (result.getSocketPath() != null) {
                assertTrue(DockerMetadataProbe.CANDIDATE_SOCKETS.contains(Path.of(result.getSocketPath())));
                assertNotNull(result.getContainerId());
            } else {
                assertFalse(result.getAvailable());
                assertNotNull(result.getError());
            }
        }

        @Test
        @DisplayName("选出的 socket 必须是候选路径且可读")
        void pickReadableSocket_returnsReadableCandidateOrNull() {
            Path picked = DockerMetadataProbe.pickReadableSocket();

            if (picked != null) {
                assertTrue(DockerMetadataProbe.CANDIDATE_SOCKETS.contains(picked));
                assertTrue(Files.isReadable(picked));
            } else {
                assertTrue(DockerMetadataProbe.CANDIDATE_SOCKETS.stream().noneMatch(Files::isReadable));
            }
        }

        @Test
        @DisplayName("识别出的容器 id 是 12 到 64 位小写十六进制")
        void detectContainerId_returnsHexOrNull() {
            String id = DockerMetadataProbe.detectContainerId();

            if (id != null) {
                assertTrue(id.matches("[0-9a-f]{12,64}"), id);
            }
        }

    }

    @Nested
    @DisplayName("socket 候选选择")
    class SocketSelection {

        @TempDir
        private Path dir;

        @Test
        @DisplayName("按候选顺序选择第一个存在且可读的路径")
        void pickReadableSocket_returnsFirstReadableCandidate() throws IOException {
            Path missing = dir.resolve("missing.sock");
            Path first = Files.createFile(dir.resolve("first.sock"));
            Path second = Files.createFile(dir.resolve("second.sock"));

            assertEquals(first, DockerMetadataProbe.pickReadableSocket(List.of(missing, first, second)));
            assertEquals(second, DockerMetadataProbe.pickReadableSocket(List.of(missing, second, first)));
        }

        @Test
        @DisplayName("候选路径全部不存在或为空时返回 null")
        void pickReadableSocket_noCandidateExists_returnsNull() {
            assertNull(DockerMetadataProbe.pickReadableSocket(List.of(dir.resolve("a.sock"), dir.resolve("b.sock"))));
            assertNull(DockerMetadataProbe.pickReadableSocket(List.of()));
        }

        @Test
        @DisplayName("存在但不可读的路径被跳过，选择后续可读候选")
        void pickReadableSocket_skipsUnreadableCandidate() throws IOException {
            Path unreadable = Files.createFile(dir.resolve("locked.sock"));
            Path readable = Files.createFile(dir.resolve("open.sock"));
            Files.setPosixFilePermissions(unreadable, Set.of());
            Assumptions.assumeFalse(Files.isReadable(unreadable), "root 用户可读取任意文件，无法构造不可读文件");

            assertEquals(readable, DockerMetadataProbe.pickReadableSocket(List.of(unreadable, readable)));
            assertNull(DockerMetadataProbe.pickReadableSocket(List.of(unreadable)));
        }

    }

    @Nested
    @DisplayName("容器 id 检测")
    class ContainerIdDetection {

        private static final String ID64 = "3f1a9c2b7d4e5f60718293a4b5c6d7e8f9a0b1c2d3e4f5061728394a5b6c7d8e";

        private static final String MOUNT_ID = "aa11bb22cc33dd44ee55ff6600778899aabbccddeeff00112233445566778899";

        @TempDir
        private Path dir;

        private Path write(String name, String content) throws IOException {
            return Files.writeString(dir.resolve(name), content, StandardCharsets.UTF_8);
        }

        private Path missing() {
            return dir.resolve("absent");
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "12:memory:/docker/%s\n11:cpu:/docker/%s\n",
                "0::/system.slice/docker-%s.scope\n",
                "1:name=systemd:/kubepods/burstable/pod1234/crio-%s\n",
                "1:name=systemd:/machine.slice/libpod-%s.scope/container\n",
                "1:name=systemd:/system.slice/containerd-%s.scope\n",
                "0::/docker/%s/init.scope\n"
        })
        @DisplayName("cgroup v1 和 v2 中 docker、containerd、crio、libpod 路径提取 64 位容器 id")
        void detectContainerId_cgroupFormats(String template) throws IOException {
            Path cgroup = write("cgroup", template.replace("%s", ID64));

            assertEquals(ID64, DockerMetadataProbe.detectContainerId(cgroup, missing(), null));
        }

        @Test
        @DisplayName("cgroup 的 id 位于首行开头时也能识别，短 id 保持原样")
        void detectContainerId_cgroupAtStartAndShortId() throws IOException {
            assertEquals("0123456789ab", DockerMetadataProbe.detectContainerId(
                    write("start", "docker/0123456789ab\n"), missing(), null));
        }

        @ParameterizedTest
        @ValueSource(strings = {"0::/\n", "", "0::/user.slice/user-1000.slice/session-3.scope\n",
                "0::/docker/short\n", "0::/docker/ZZZZ0123456789ab\n", "0::/mydocker/%s\n"})
        @DisplayName("cgroup 无容器信息或 id 格式不符时不视为命中")
        void detectContainerId_cgroupWithoutContainerId_returnsNull(String template) throws IOException {
            Path cgroup = write("cgroup", template.replace("%s", ID64));

            assertNull(DockerMetadataProbe.detectContainerId(cgroup, missing(), null));
        }

        @Test
        @DisplayName("cgroup 未命中时从 mountinfo 的 /containers/<id>/ 路径提取")
        void detectContainerId_mountinfoFallback() throws IOException {
            Path cgroup = write("cgroup", "0::/\n");
            Path mountinfo = write("mountinfo", """
                    22 28 0:21 / /sys rw,nosuid shared:7 - sysfs sysfs rw
                    700 650 8:1 /var/lib/docker/containers/%s/resolv.conf /etc/resolv.conf rw,relatime - ext4 /dev/sda1 rw
                    701 650 8:1 /var/lib/docker/containers/%s/hostname /etc/hostname rw,relatime - ext4 /dev/sda1 rw
                    """.formatted(MOUNT_ID, ID64));

            assertEquals(MOUNT_ID, DockerMetadataProbe.detectContainerId(cgroup, mountinfo, null));
        }

        @Test
        @DisplayName("cgroup 与 mountinfo 都命中时优先使用 cgroup")
        void detectContainerId_cgroupTakesPrecedence() throws IOException {
            Path cgroup = write("cgroup", "0::/docker/" + ID64 + "\n");
            Path mountinfo = write("mountinfo", "1 2 8:1 /containers/" + MOUNT_ID + "/hosts /etc/hosts rw - ext4 /dev/sda1 rw\n");

            assertEquals(ID64, DockerMetadataProbe.detectContainerId(cgroup, mountinfo, "abcdef012345"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"/containers/short/hosts", "/containers/%s", "/other/%s/hosts",
                "/containers/ZZ%s/hosts", ""})
        @DisplayName("mountinfo 中不是 /containers/<64 位 hex>/ 的行不命中")
        void detectContainerId_mountinfoMalformed_returnsNull(String path) throws IOException {
            Path mountinfo = write("mountinfo", "1 2 8:1 " + path.replace("%s", MOUNT_ID) + " /etc/hosts rw - ext4 /dev/sda1 rw\n");

            assertNull(DockerMetadataProbe.detectContainerId(missing(), mountinfo, null));
        }

        @ParameterizedTest
        @ValueSource(strings = {"0123456789ab", "abcdefabcdef"})
        @DisplayName("文件均未命中时使用 12 位十六进制 HOSTNAME")
        void detectContainerId_hostnameFallback(String hostname) {
            assertEquals(hostname, DockerMetadataProbe.detectContainerId(missing(), missing(), hostname));
        }

        @ParameterizedTest
        @ValueSource(strings = {"my-host", "0123456789a", "0123456789abc", "0123456789AB", "0123456789ag", ""})
        @DisplayName("HOSTNAME 不是 12 位小写十六进制时不视为容器 id")
        void detectContainerId_hostnameNotContainerId_returnsNull(String hostname) {
            assertNull(DockerMetadataProbe.detectContainerId(missing(), missing(), hostname));
        }

        @Test
        @DisplayName("三处来源都缺失时返回 null")
        void detectContainerId_noSource_returnsNull() {
            assertNull(DockerMetadataProbe.detectContainerId(missing(), missing(), null));
        }

        @Test
        @DisplayName("cgroup 文件内容不是合法 UTF-8 时视为未命中并继续回退")
        void detectContainerId_unreadableCgroupContent_fallsBack() throws IOException {
            Path cgroup = dir.resolve("binary");
            Files.write(cgroup, new byte[]{(byte) 0xff, (byte) 0xfe, (byte) 0xfd});

            assertEquals("0123456789ab", DockerMetadataProbe.detectContainerId(cgroup, missing(), "0123456789ab"));
        }

        @Test
        @DisplayName("cgroup 路径是目录时视为未命中并继续回退")
        void detectContainerId_cgroupIsDirectory_fallsBack() throws IOException {
            Path directory = Files.createDirectory(dir.resolve("cgroup-dir"));

            assertEquals("0123456789ab", DockerMetadataProbe.detectContainerId(directory, directory, "0123456789ab"));
        }

    }

    @Nested
    @DisplayName("Docker API 查询")
    class Inspect {

        private Path socketDir;

        private Path socketPath;

        private ServerSocketChannel server;

        private ExecutorService executor;

        private volatile String requestLine;

        private DockerMetadataProbe probe;

        @BeforeEach
        void setUp() throws IOException {
            // Unix socket 路径长度受系统限制，使用短目录
            socketDir = Files.createTempDirectory("zf");
            socketPath = socketDir.resolve("d.sock");
            server = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
            server.bind(UnixDomainSocketAddress.of(socketPath));
            executor = Executors.newSingleThreadExecutor();
            probe = newProbe(true);
            ReflectionTestUtils.setField(probe, "activeSocket", socketPath);
            ReflectionTestUtils.setField(probe, "containerId", CONTAINER_ID);
        }

        @AfterEach
        void tearDown() throws IOException {
            executor.shutdownNow();
            server.close();
            Files.deleteIfExists(socketPath);
            Files.deleteIfExists(socketDir);
        }

        private CompletableFuture<Void> serve(String rawResponse) {
            return CompletableFuture.runAsync(() -> {
                try (SocketChannel ch = server.accept()) {
                    ByteBuffer buf = ByteBuffer.allocate(4096);
                    StringBuilder request = new StringBuilder();
                    while (!request.toString().contains("\r\n\r\n")) {
                        buf.clear();
                        if (ch.read(buf) < 0) {
                            break;
                        }
                        request.append(new String(buf.array(), 0, buf.position(), StandardCharsets.ISO_8859_1));
                    }
                    requestLine = request.toString().split("\r\n", 2)[0];
                    ch.write(ByteBuffer.wrap(rawResponse.getBytes(StandardCharsets.UTF_8)));
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }, executor);
        }

        private DockerMetadataResult probeWith(String status, String body) throws Exception {
            CompletableFuture<Void> served = serve("HTTP/1.1 " + status + "\r\nContent-Type: application/json\r\n\r\n" + body);
            DockerMetadataResult result = probe.probe();
            served.get(5, TimeUnit.SECONDS);
            return result;
        }

        @Test
        @DisplayName("200 响应映射容器名、镜像、状态、健康检查、重启策略和挂载点")
        void probe_okResponseMapsFields() throws Exception {
            String body = """
                    {"Name":"/zfile","Created":"2024-01-01T00:00:00Z",
                     "Config":{"Image":"zhaojun/zfile:5"},
                     "State":{"Status":"running","Running":true,"StartedAt":"2024-01-02T00:00:00Z",
                              "Health":{"Status":"healthy"}},
                     "HostConfig":{"RestartPolicy":{"Name":"always"}},
                     "Mounts":[{"Type":"bind","Source":"/data","Destination":"/app/data","Mode":"ro","RW":false},
                               {"Type":"volume","Source":"v","Destination":"/v","Mode":"","RW":true},
                               {"Type":"tmpfs","Destination":"/t"}]}""";

            DockerMetadataResult result = probeWith("200 OK", body);

            assertEquals("GET /containers/" + CONTAINER_ID + "/json HTTP/1.1", requestLine);
            assertTrue(result.getAvailable());
            assertNull(result.getUnavailableReason());
            assertEquals(socketPath.toString(), result.getSocketPath());
            assertEquals(CONTAINER_ID, result.getContainerId());
            assertEquals("zfile", result.getContainerName());
            assertEquals("2024-01-01T00:00:00Z", result.getCreated());
            assertEquals("zhaojun/zfile:5", result.getImage());
            assertEquals("running", result.getStatus());
            assertTrue(result.getRunning());
            assertEquals("2024-01-02T00:00:00Z", result.getStartedAt());
            assertEquals("healthy", result.getHealthStatus());
            assertEquals("always", result.getRestartPolicy());
            List<DockerMountInfo> mounts = result.getMounts();
            assertEquals(3, mounts.size());
            assertEquals("/data", mounts.get(0).getSource());
            assertEquals("ro", mounts.get(0).getMode());
            assertEquals(Boolean.FALSE, mounts.get(0).getReadWrite());
            assertNull(mounts.get(1).getMode(), "空字符串视为未提供");
            assertEquals(Boolean.TRUE, mounts.get(1).getReadWrite());
            assertNull(mounts.get(2).getSource());
            assertNull(mounts.get(2).getReadWrite(), "响应未提供 RW 时保持未知");
        }

        @Test
        @DisplayName("Podman 容器名不带斜杠时原样保留，缺省字段不被填充")
        void probe_minimalPodmanResponse() throws Exception {
            DockerMetadataResult result = probeWith("200 OK",
                    "{\"Name\":\"pod-zfile\",\"State\":{\"Health\":null},\"Mounts\":\"not-array\"}");

            assertTrue(result.getAvailable());
            assertEquals("pod-zfile", result.getContainerName());
            assertFalse(result.getRunning());
            assertNull(result.getHealthStatus());
            assertNull(result.getRestartPolicy());
            assertNull(result.getImage());
            assertEquals(List.of(), result.getMounts());
        }

        @Test
        @DisplayName("响应没有 State 时不设置运行状态")
        void probe_missingStateLeavesRunningUnknown() throws Exception {
            DockerMetadataResult result = probeWith("200 OK", "{\"Name\":\"/x\"}");

            assertTrue(result.getAvailable());
            assertNull(result.getRunning());
            assertNull(result.getStatus());
        }

        @Test
        @DisplayName("非 200 响应返回状态码和原因且挂载点为空")
        void probe_non200ReportsStatus() throws Exception {
            DockerMetadataResult result = probeWith("404 Not Found", "{\"message\":\"no such container\"}");

            assertFalse(result.getAvailable());
            assertEquals(DockerMetadataUnavailableReason.QUERY_FAILED, result.getUnavailableReason());
            assertEquals("docker API 返回 404 Not Found", result.getError());
            assertEquals(List.of(), result.getMounts());
            assertEquals(CONTAINER_ID, result.getContainerId());
        }

        @Test
        @DisplayName("响应体为空时报告解析失败")
        void probe_emptyBodyReportsParseFailure() throws Exception {
            DockerMetadataResult result = probeWith("200 OK", "");

            assertFalse(result.getAvailable());
            assertEquals(DockerMetadataUnavailableReason.QUERY_FAILED, result.getUnavailableReason());
            assertEquals("docker API 响应解析失败", result.getError());
            assertEquals(List.of(), result.getMounts());
        }

        @ParameterizedTest
        @ValueSource(strings = {"null", "[]", "[{\"Name\":\"/x\"}]", "\"text\"", "123", "true"})
        @DisplayName("200 响应体是合法 JSON 但不是对象时报告解析失败，而不是返回全空字段的可用结果")
        void probe_nonObjectJsonReportsParseFailure(String body) throws Exception {
            DockerMetadataResult result = probeWith("200 OK", body);

            assertFalse(result.getAvailable());
            assertEquals(DockerMetadataUnavailableReason.QUERY_FAILED, result.getUnavailableReason());
            assertEquals("docker API 响应解析失败", result.getError());
            assertEquals(List.of(), result.getMounts());
            assertEquals(CONTAINER_ID, result.getContainerId());
        }

        @Test
        @DisplayName("响应体不是合法 JSON 时返回错误而不抛异常")
        void probe_malformedBodyReportsError() throws Exception {
            DockerMetadataResult result = probeWith("200 OK", "{not json");

            assertFalse(result.getAvailable());
            assertEquals(DockerMetadataUnavailableReason.QUERY_FAILED, result.getUnavailableReason());
            assertNotNull(result.getError());
            assertEquals(List.of(), result.getMounts());
        }

        @Test
        @DisplayName("socket 文件消失时返回带原因的错误")
        void probe_socketFileMissingReportsIoError() throws IOException {
            Files.delete(socketPath);

            DockerMetadataResult result = probe.probe();

            assertFalse(result.getAvailable());
            assertEquals(DockerMetadataUnavailableReason.QUERY_FAILED, result.getUnavailableReason());
            assertTrue(result.getError().startsWith("IOException: docker.sock 不存在: "), result.getError());
            assertEquals(List.of(), result.getMounts());
        }

        @Test
        @DisplayName("响应不是 HTTP 报文时返回根因并截断过长消息")
        void probe_garbageResponseReportsError() throws Exception {
            CompletableFuture<Void> served = serve("garbage without header terminator");

            DockerMetadataResult result = probe.probe();
            served.get(5, TimeUnit.SECONDS);

            assertFalse(result.getAvailable());
            assertEquals(DockerMetadataUnavailableReason.QUERY_FAILED, result.getUnavailableReason());
            assertTrue(result.getError().startsWith("IOException"), result.getError());
            assertTrue(result.getError().length() <= 203);
        }

    }

}