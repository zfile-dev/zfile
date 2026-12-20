package im.zhaojun.zfile.module.sso.service;

import cn.hutool.core.util.StrUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.ErrorPageBizException;
import im.zhaojun.zfile.module.sso.model.entity.SsoConfig;
import im.zhaojun.zfile.module.sso.model.enums.SsoAuthorizationIntent;
import im.zhaojun.zfile.module.sso.model.enums.SsoProtocolType;
import im.zhaojun.zfile.module.sso.model.transaction.SsoAuthorizationTransaction;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SSO 授权事务服务，负责 state、PKCE 和 nonce 的创建与原子消费。
 *
 * <p>授权事务仅保存在当前 JVM，适用于单实例部署；进程重启后自动失效。</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SsoAuthorizationTransactionService {

    private static final int RANDOM_BYTES = 32;

    private static final long TIMEOUT_SECONDS = 300;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final Map<String, SsoAuthorizationTransaction> transactions = new ConcurrentHashMap<>();

    private final Clock clock;

    private final SsoLicenseDomain licenseDomain;

    /**
     * 创建授权事务。
     *
     * @param   config
     *          SSO 配置
     * @param   intent
     *          授权意图
     * @param   targetUserId
     *          主动绑定目标用户 ID
     * @return  授权事务
     */
    public SsoAuthorizationTransaction create(SsoConfig config, SsoAuthorizationIntent intent, Integer targetUserId) {
        cleanupExpired();
        String state = randomValue();
        String codeVerifier = randomValue();
        String nonce = config.getProtocolType() == SsoProtocolType.OIDC ? randomValue() : null;
        SsoAuthorizationTransaction transaction = new SsoAuthorizationTransaction(
                state,
                config.getId(),
                config.getProvider(),
                intent,
                targetUserId,
                codeVerifier,
                nonce,
                licenseDomain.capture(),
                Instant.now(clock).plusSeconds(TIMEOUT_SECONDS)
        );
        transactions.put(state, transaction);
        log.info("创建 SSO 授权事务, provider: {}, intent: {}, stateHash: {}, pending: {}",
                config.getProvider(), intent, stateHash(state), transactions.size());
        return transaction;
    }

    /**
     * 原子消费授权事务。
     *
     * @param   state
     *          回调 state
     * @param   provider
     *          回调 provider
     * @return  已消费的授权事务
     */
    public SsoAuthorizationTransaction consume(String state, String provider) {
        if (StrUtil.isBlank(state)) {
            throw new ErrorPageBizException(ErrorCode.BIZ_SSO_AUTH_TRANSACTION_INVALID);
        }
        SsoAuthorizationTransaction transaction = transactions.remove(state);
        if (transaction == null
                || !transaction.expiresAt().isAfter(Instant.now(clock))
                || !transaction.provider().equals(provider)) {
            log.warn("SSO 授权事务消费失败, provider: {}, stateHash: {}, pending: {}, reason: {}",
                    provider, stateHash(state), transactions.size(), transaction == null ? "NOT_FOUND" : "INVALID");
            throw new ErrorPageBizException(ErrorCode.BIZ_SSO_AUTH_TRANSACTION_INVALID);
        }
        licenseDomain.restore(transaction.licenseDomain());
        return transaction;
    }

    /**
     * 计算 PKCE S256 challenge。
     *
     * @param   codeVerifier
     *          PKCE verifier
     * @return  Base64URL 编码 challenge
     */
    public String createCodeChallenge(String codeVerifier) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(codeVerifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("当前运行环境不支持 SHA-256", e);
        }
    }

    private String randomValue() {
        byte[] randomBytes = new byte[RANDOM_BYTES];
        SECURE_RANDOM.nextBytes(randomBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    }

    private void cleanupExpired() {
        Instant now = Instant.now(clock);
        transactions.entrySet().removeIf(entry -> !entry.getValue().expiresAt().isAfter(now));
    }

    private String stateHash(String state) {
        return Integer.toHexString(state == null ? 0 : state.hashCode());
    }

}