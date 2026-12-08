package im.zhaojun.zfile.module.sso.service;

import cn.hutool.core.util.StrUtil;
import im.zhaojun.zfile.module.sso.model.credential.SsoCredentialPurpose;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SSO 短期一次性凭证服务。
 *
 * <p>凭证仅保存在当前 JVM，适用于单实例部署；进程重启后自动失效。</p>
 */
@Service
@RequiredArgsConstructor
public class SsoOneTimeCredentialService {

    private static final int CODE_BYTES_LENGTH = 32;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final Map<String, Credential> credentials = new ConcurrentHashMap<>();

    private final Clock clock;

    /**
     * 创建一次性凭证。
     *
     * @param   purpose
     *          凭证用途
     * @param   payload
     *          凭证载荷
     * @param   timeoutSeconds
     *          有效期秒数
     * @return  随机凭证码
     */
    public String create(SsoCredentialPurpose purpose, Object payload, long timeoutSeconds) {
        cleanupExpired();
        byte[] randomBytes = new byte[CODE_BYTES_LENGTH];
        SECURE_RANDOM.nextBytes(randomBytes);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        credentials.put(code, new Credential(purpose, payload, Instant.now(clock).plusSeconds(timeoutSeconds)));
        return code;
    }

    /**
     * 读取尚未过期且用途匹配的凭证载荷，但不消费凭证。
     *
     * <p>仅用于需要先完成用户交互验证、再原子消费凭证的流程。</p>
     *
     * @param   code
     *          凭证码
     * @param   expectedPurpose
     *          预期用途
     * @param   payloadType
     *          载荷类型
     * @return  有效载荷，无效时返回 null
     */
    public <T> T get(String code, SsoCredentialPurpose expectedPurpose, Class<T> payloadType) {
        if (StrUtil.isBlank(code)) {
            return null;
        }
        Credential credential = credentials.get(code);
        if (!isValid(credential, expectedPurpose, payloadType)) {
            return null;
        }
        return payloadType.cast(credential.payload());
    }

    /**
     * 按预期用途原子消费一次性凭证。
     *
     * @param   code
     *          凭证码
     * @param   expectedPurpose
     *          预期用途
     * @param   payloadType
     *          载荷类型
     * @return  有效载荷，无效时返回 null
     */
    public <T> T consume(String code, SsoCredentialPurpose expectedPurpose, Class<T> payloadType) {
        if (StrUtil.isBlank(code)) {
            return null;
        }
        Credential credential = credentials.remove(code);
        if (!isValid(credential, expectedPurpose, payloadType)) {
            return null;
        }
        return payloadType.cast(credential.payload());
    }

    private boolean isValid(Credential credential, SsoCredentialPurpose expectedPurpose, Class<?> payloadType) {
        return credential != null
                && credential.purpose() == expectedPurpose
                && credential.expiresAt().isAfter(Instant.now(clock))
                && payloadType.isInstance(credential.payload());
    }

    private void cleanupExpired() {
        Instant now = Instant.now(clock);
        credentials.entrySet().removeIf(entry -> !entry.getValue().expiresAt().isAfter(now));
    }

    private record Credential(SsoCredentialPurpose purpose, Object payload, Instant expiresAt) {
    }

}