package im.zhaojun.zfile;

import im.zhaojun.zfile.core.cli.ResetAdminCli;
import im.zhaojun.zfile.core.cli.UpdateManifestCli;
import im.zhaojun.zfile.core.cli.VersionCli;
import im.zhaojun.zfile.core.util.CryptoProviderInitializer;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.web.server.servlet.context.ServletComponentScan;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.scheduling.annotation.EnableScheduling;


/**
 * @author zhaojun
 */
@SpringBootApplication
@EnableAspectJAutoProxy(exposeProxy = true, proxyTargetClass = true)
@EnableScheduling
@ServletComponentScan(basePackages = "im.zhaojun.zfile.core.filter")
public class ZfileApplication {

    public static void main(String[] args) {
        CryptoProviderInitializer.disableHutoolBouncyCastle();
        // 本地救援子命令：zfile reset-admin。纯 Java 触发器，不启动 Spring 上下文，
        // 避免存储源初始化等启动副作用，由正在运行的主进程经回环地址完成重置。
        if (args.length > 0 && "reset-admin".equals(args[0])) {
            ResetAdminCli.run(args);
            return;
        }
        if (args.length > 0 && VersionCli.isVersionCommand(args[0])) {
            VersionCli.run(args);
            return;
        }
        if (args.length > 0 && UpdateManifestCli.isCommand(args[0])) {
            UpdateManifestCli.run(args);
            return;
        }
        SpringApplication.run(ZfileApplication.class, args);
    }

}