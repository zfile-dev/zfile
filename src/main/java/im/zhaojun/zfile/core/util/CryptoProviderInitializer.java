package im.zhaojun.zfile.core.util;

import cn.hutool.crypto.GlobalBouncyCastleProvider;

/**
 * 进程级加密 Provider 配置，须在任何 Hutool 加密调用之前执行。
 *
 * @author zhaojun
 */
public final class CryptoProviderInitializer {

    private CryptoProviderInitializer() {
    }

    /**
     * 让 Hutool 加密回到不指定 Provider 的 JCA 查找。
     *
     * <p>SMB 客户端依赖 BouncyCastle，类路径上存在 BouncyCastle 时 Hutool 默认把 {@code BouncyCastleProvider}
     * 显式传给 {@code Cipher.getInstance} 等方法。Native 镜像未登记 BouncyCastle 的算法映射类，该 Provider
     * 不含任何算法，Hutool 加密会抛 {@code NoSuchAlgorithmException}。关闭后 JDK 已有的算法仍由 JDK Provider 解析；
     * 开关触发的类初始化仍会把 BouncyCastle 追加到 JCA 列表末尾，只承接 JDK 没有的算法。
     * 应用入口和测试会话监听器都调用此方法，保证测试与生产使用同一 Provider 配置。</p>
     */
    public static void disableHutoolBouncyCastle() {
        GlobalBouncyCastleProvider.setUseBouncyCastle(false);
    }

}