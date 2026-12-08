package im.zhaojun.zfile.core.util.container;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 容器环境探测器测试.
 *
 * <p>通过 fixture 文本注入 mountinfo 解析逻辑，验证过滤、去重、ro 识别、单文件 bind
 * 及深路径优先排序行为；同时验证启动期探测异常退化为非容器。
 *
 * @author zhaojun
 */
@DisplayName("ContainerEnvDetector 容器环境探测器测试")
class ContainerEnvDetectorTest {

    @Nested
    @DisplayName("parseMountInfo 解析行为")
    class ParseMountInfoTest {

        @Test
        @DisplayName("标准 ext4 bind 挂载应被保留")
        void parseMountInfo_keepStandardBind() {
            ContainerEnvDetector detector = new ContainerEnvDetector();
            List<String> lines = Collections.singletonList(
                    "1234 5678 8:1 / /root/.zfile-v4/db rw,relatime shared:1 - ext4 /dev/sda1 rw,errors=remount-ro"
            );

            List<MountPoint> result = detector.parseMountInfo(lines);

            assertThat(result).hasSize(1);
            MountPoint mp = result.get(0);
            assertThat(mp.getPath()).isEqualTo("/root/.zfile-v4/db");
            assertThat(mp.getFsType()).isEqualTo("ext4");
            assertThat(mp.isReadOnly()).isFalse();
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "1 2 0:1 / / rw,relatime - overlay overlay rw,lowerdir=/var/lib/docker",
                "10 1 0:5 / /tmp rw,nosuid,nodev - tmpfs tmpfs rw,size=65536k",
                "20 1 0:6 / /proc/sys/kernel/random rw,relatime - tmpfs tmpfs rw",
                "21 1 0:7 / /sys/fs/cgroup rw,relatime - cgroup2 cgroup2 rw",
                "22 1 0:8 / /proc/self rw,relatime - proc proc rw",
                "1 0 8:1 / / rw,relatime - ext4 /dev/sda1 rw"
        })
        @DisplayName("overlay、tmpfs、/proc 与 /sys 下的挂载及根挂载点被过滤")
        void parseMountInfo_filterNonUserMounts(String line) {
            ContainerEnvDetector detector = new ContainerEnvDetector();

            assertThat(detector.parseMountInfo(List.of(line))).isEmpty();
        }

        @Test
        @DisplayName("带 ro 选项的 bind 应识别为只读")
        void parseMountInfo_detectReadOnly() {
            ContainerEnvDetector detector = new ContainerEnvDetector();
            List<String> lines = Collections.singletonList(
                    "100 1 8:1 / /etc/zfile/cert ro,relatime - ext4 /dev/sda1 ro"
            );

            List<MountPoint> result = detector.parseMountInfo(lines);

            assertThat(result).hasSize(1);
            assertThat(result.get(0).isReadOnly()).isTrue();
            assertThat(result.get(0).getPath()).isEqualTo("/etc/zfile/cert");
        }

        @Test
        @DisplayName("单文件 bind 应被识别")
        void parseMountInfo_singleFileBind() {
            ContainerEnvDetector detector = new ContainerEnvDetector();
            List<String> lines = Collections.singletonList(
                    "200 1 8:1 /application.properties /root/application.properties rw,relatime - ext4 /dev/sda1 rw"
            );

            List<MountPoint> result = detector.parseMountInfo(lines);

            assertThat(result).hasSize(1);
            assertThat(result.get(0).getPath()).isEqualTo("/root/application.properties");
            assertThat(result.get(0).getFsType()).isEqualTo("ext4");
            assertThat(result.get(0).isReadOnly()).isFalse();
        }

        @Test
        @DisplayName("同路径重复行应去重")
        void parseMountInfo_deduplicate() {
            ContainerEnvDetector detector = new ContainerEnvDetector();
            List<String> lines = Arrays.asList(
                    "300 1 8:1 / /root/.zfile-v4/db rw,relatime - ext4 /dev/sda1 rw",
                    "301 1 8:1 / /root/.zfile-v4/db rw,relatime - ext4 /dev/sda1 rw"
            );

            List<MountPoint> result = detector.parseMountInfo(lines);

            assertThat(result).hasSize(1);
            assertThat(result.get(0).getPath()).isEqualTo("/root/.zfile-v4/db");
        }

        @Test
        @DisplayName("多挂载点应按路径长度倒序，深路径在前")
        void parseMountInfo_sortByDepthDesc() {
            ContainerEnvDetector detector = new ContainerEnvDetector();
            List<String> lines = Arrays.asList(
                    "400 1 8:1 / /root rw,relatime - ext4 /dev/sda1 rw",
                    "401 1 8:1 / /root/.zfile-v4/db rw,relatime - ext4 /dev/sda1 rw",
                    "402 1 8:1 / /root/.zfile-v4 rw,relatime - ext4 /dev/sda1 rw"
            );

            List<MountPoint> result = detector.parseMountInfo(lines);

            assertThat(result).extracting(MountPoint::getPath)
                    .containsExactly("/root/.zfile-v4/db", "/root/.zfile-v4", "/root");
        }

        @Test
        @DisplayName("非法或空行应被忽略，不抛异常")
        void parseMountInfo_skipInvalidLines() {
            ContainerEnvDetector detector = new ContainerEnvDetector();
            List<String> lines = Arrays.asList(
                    "",
                    "garbage-without-separator",
                    "500 1 8:1 / /data/file rw,relatime - ext4 /dev/sda1 rw"
            );

            List<MountPoint> result = detector.parseMountInfo(lines);

            assertThat(result).hasSize(1);
            assertThat(result.get(0).getPath()).isEqualTo("/data/file");
        }

        @Test
        @DisplayName("空 / null 输入应返回空列表")
        void parseMountInfo_nullOrEmptyInput() {
            ContainerEnvDetector detector = new ContainerEnvDetector();

            assertThat(detector.parseMountInfo(null)).isEmpty();
            assertThat(detector.parseMountInfo(Collections.emptyList())).isEmpty();
        }

    }

    @Nested
    @DisplayName("卷类型判别（mountinfo root 字段）")
    class VolumeTypeTest {

        @ParameterizedTest(name = "[{index}] {0} -> {2}")
        @CsvSource(delimiter = '|', value = {
                "/root/zfile/logs | /root/zfile/logs | BIND",
                "/var/lib/docker/volumes/a1b2c3d4e5f60718293a4b5c6d7e8f90112233445566778899aabbccddeeff00/_data"
                        + " | /var/lib/docker/volumes/a1b2c3d4e5f60718293a4b5c6d7e8f90112233445566778899aabbccddeeff00/_data"
                        + " | ANON_VOLUME",
                "/var/lib/docker/volumes/myvol/_data | /var/lib/docker/volumes/myvol/_data | NAMED_VOLUME",
                // data-root 位于独立分区时 root 相对该分区，没有 /var/lib/docker 前缀
                "/volumes/0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef/_data"
                        + " | /volumes/0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef/_data"
                        + " | ANON_VOLUME",
                "/home/user/.local/share/containers/storage/volumes/"
                        + "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff/_data"
                        + " | /home/user/.local/share/containers/storage/volumes/"
                        + "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff/_data"
                        + " | ANON_VOLUME",
                "/home/user/.local/share/containers/storage/volumes/mydata/_data"
                        + " | /home/user/.local/share/containers/storage/volumes/mydata/_data | NAMED_VOLUME",
                "/var/lib/docker/volumes/my\\040vol/_data | /var/lib/docker/volumes/my vol/_data | NAMED_VOLUME",
                "/srv/volumes/project/config | /srv/volumes/project/config | BIND",
                "/ | / | BIND",
                // 匿名卷名要求 64 位小写 hex，含大写时按命名卷处理
                "/var/lib/docker/volumes/A1B2C3D4E5F60718293A4B5C6D7E8F90112233445566778899AABBCCDDEEFF00/_data"
                        + " | /var/lib/docker/volumes/A1B2C3D4E5F60718293A4B5C6D7E8F90112233445566778899AABBCCDDEEFF00/_data"
                        + " | NAMED_VOLUME",
                "/var/lib/docker/volumes/zfile-db-vol/_data/ | /var/lib/docker/volumes/zfile-db-vol/_data/ | NAMED_VOLUME"
        })
        @DisplayName("按 root 字段区分宿主路径 bind、匿名卷和命名卷，root 中的转义字符先反转义")
        void parseMountInfo_classifiesVolumeTypeByRoot(String root, String expectedMountRoot, VolumeType expectedType) {
            ContainerEnvDetector detector = new ContainerEnvDetector();

            List<MountPoint> result = detector.parseMountInfo(List.of(
                    "1234 5678 8:1 " + root + " /root/.zfile-v4/db rw,relatime - ext4 /dev/sda1 rw"));

            assertThat(result).singleElement().satisfies(mountPoint -> {
                assertThat(mountPoint.getPath()).isEqualTo("/root/.zfile-v4/db");
                assertThat(mountPoint.getMountRoot()).isEqualTo(expectedMountRoot);
                assertThat(mountPoint.getVolumeType()).isEqualTo(expectedType);
            });
        }

    }

}