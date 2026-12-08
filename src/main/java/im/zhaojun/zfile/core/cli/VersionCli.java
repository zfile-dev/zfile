package im.zhaojun.zfile.core.cli;

import java.io.InputStream;
import java.util.Properties;

/**
 * 读取 git.properties 中的构建信息，供命令行版本查询和运行期各处共用，无需启动 Spring。
 *
 * @author zhaojun
 */
public final class VersionCli {

    private static final String GIT_PROPERTIES = "git.properties";

    private static final String UNKNOWN = "unknown";

    private VersionCli() {
    }

    /**
     * 判断参数是否为版本查询命令.
     *
     * @param   argument
     *          命令行参数
     * @return  是否为版本查询命令
     */
    public static boolean isVersionCommand(String argument) {
        return "version".equals(argument) || "--version".equals(argument) || "-v".equals(argument);
    }

    /**
     * 输出当前程序版本号或详细构建信息.
     *
     * @param   arguments
     *          命令行参数；第二个参数为 --details 时输出 key=value 格式的构建信息
     */
    public static void run(String... arguments) {
        BuildInfo buildInfo = buildInfo();
        if (arguments.length > 1 && "--details".equals(arguments[1])) {
            System.out.println("version=" + buildInfo.version());
            System.out.println("gitCommitId=" + buildInfo.gitCommitId());
            System.out.println("buildTime=" + buildInfo.buildTime());
            return;
        }
        System.out.println(buildInfo.version());
    }

    /**
     * 读取当前程序版本号.
     *
     * @return  当前版本；构建信息缺失时返回 unknown
     */
    public static String currentVersion() {
        return buildInfo().version();
    }

    /**
     * 读取 git.properties 中的构建信息。文件不存在、读取失败或某项为空时，对应字段为 unknown。
     *
     * @return  构建信息
     */
    public static BuildInfo buildInfo() {
        Properties properties = loadBuildProperties();
        return new BuildInfo(
                property(properties, "git.build.version"),
                property(properties, "git.commit.id.abbrev"),
                property(properties, "git.commit.time"),
                property(properties, "git.build.time"));
    }

    private static Properties loadBuildProperties() {
        Properties properties = new Properties();
        try (InputStream inputStream = VersionCli.class.getClassLoader().getResourceAsStream(GIT_PROPERTIES)) {
            if (inputStream == null) {
                return properties;
            }
            properties.load(inputStream);
        } catch (Exception e) {
            System.err.println("读取程序版本失败: " + e.getMessage());
        }
        return properties;
    }

    private static String property(Properties properties, String key) {
        String value = properties.getProperty(key);
        return value == null || value.isBlank() ? UNKNOWN : value.trim();
    }

    /**
     * git.properties 中的构建信息.
     *
     * @param   version
     *          程序版本号
     * @param   gitCommitId
     *          Git 短提交号
     * @param   gitCommitTime
     *          Git 提交时间
     * @param   buildTime
     *          构建时间
     */
    public record BuildInfo(String version, String gitCommitId, String gitCommitTime, String buildTime) {

    }

}