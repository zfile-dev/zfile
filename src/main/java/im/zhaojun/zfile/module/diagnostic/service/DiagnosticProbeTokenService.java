package im.zhaojun.zfile.module.diagnostic.service;

import cn.hutool.cache.CacheUtil;
import cn.hutool.cache.impl.FIFOCache;
import cn.hutool.core.util.RandomUtil;
import im.zhaojun.zfile.core.util.StringUtils;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 签发短期一次性探测令牌，用于确认预览服务是否回连 ZFile；限制同时存活的令牌数量。
 *
 * @author zhaojun
 */
@Service
public class DiagnosticProbeTokenService {

    /** 探测文件内容 */
    public static final String PROBE_CONTENT = "zfile-diagnostic-reverse-access-probe";

    /**
     * 令牌有效期，只需覆盖一次探测请求的往返时间
     */
    private static final Duration TOKEN_TTL = Duration.ofSeconds(30);

    /**
     * 同时存活的令牌上限，用于限制内存占用；超出后淘汰最早签发的令牌
     */
    private static final int MAX_ACTIVE_TOKENS = 32;

    private final FIFOCache<String, ProbeToken> tokens =
            CacheUtil.newFIFOCache(MAX_ACTIVE_TOKENS, TOKEN_TTL.toMillis());

    /**
     * 签发一个探测令牌。
     *
     * @return  探测令牌，超过容量时淘汰最早令牌后继续签发
     */
    public synchronized String issue() {
        String token = RandomUtil.randomString(16);
        tokens.put(token, new ProbeToken());
        return token;
    }

    /**
     * 校验令牌并记录首次命中来源，有效期内允许重复访问，以兼容 HEAD、GET 和 Range 重取。
     *
     * @param   token
     *          探测令牌
     * @param   sourceAddress
     *          请求来源地址
     * @return  令牌是否有效
     */
    public synchronized boolean consume(String token, String sourceAddress) {
        if (StringUtils.isBlank(token)) {
            return false;
        }
        ProbeToken probeToken = tokens.get(token, false);
        if (probeToken == null) {
            return false;
        }
        probeToken.markHit(sourceAddress);
        return true;
    }

    /**
     * 只读查看令牌状态，不记录命中。
     *
     * @param   token
     *          探测令牌
     * @return  令牌状态，令牌不存在时返回 null
     */
    public synchronized ProbeToken peek(String token) {
        return StringUtils.isBlank(token) ? null : tokens.get(token, false);
    }

    /**
     * 取回令牌的命中情况并注销令牌。
     *
     * @param   token
     *          探测令牌
     * @return  令牌命中情况，令牌不存在时返回未命中结果
     */
    public synchronized ProbeToken revoke(String token) {
        if (StringUtils.isBlank(token)) {
            return new ProbeToken();
        }
        ProbeToken probeToken = tokens.get(token, false);
        tokens.remove(token);
        return probeToken == null ? new ProbeToken() : probeToken;
    }

    /**
     * 单个探测令牌的状态。
     */
    public static final class ProbeToken {

        /** 首次命中的来源地址，用 CAS 保证并发访问下只记录第一次 */
        private final AtomicReference<String> sourceAddress = new AtomicReference<>();

        private void markHit(String address) {
            sourceAddress.compareAndSet(null, StringUtils.isBlank(address) ? "未知来源" : address);
        }

        public boolean isHit() {
            return sourceAddress.get() != null;
        }

        /**
         * @return  来源地址，未命中时为 null
         */
        public String getSourceAddress() {
            return sourceAddress.get();
        }

    }

}