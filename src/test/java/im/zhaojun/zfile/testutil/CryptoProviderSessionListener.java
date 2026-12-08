package im.zhaojun.zfile.testutil;

import im.zhaojun.zfile.core.util.CryptoProviderInitializer;
import org.junit.platform.launcher.LauncherSession;
import org.junit.platform.launcher.LauncherSessionListener;

/**
 * 在测试发现和执行之前应用与生产入口相同的加密 Provider 配置，不启动 Spring 的单元测试同样生效。
 */
public class CryptoProviderSessionListener implements LauncherSessionListener {

    @Override
    public void launcherSessionOpened(LauncherSession session) {
        CryptoProviderInitializer.disableHutoolBouncyCastle();
    }

}