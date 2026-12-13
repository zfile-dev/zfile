package im.zhaojun.zfile.module.mcp;

import cn.hutool.cache.CacheUtil;
import cn.hutool.cache.impl.LRUCache;
import cn.hutool.crypto.digest.DigestUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.RateLimiter;
import im.zhaojun.zfile.core.util.crypto.SystemKeySigner;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.mcp.mapper.McpKeyMapper;
import im.zhaojun.zfile.module.mcp.model.entity.McpKey;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Date;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class McpKeyService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private static final String PREFIX = "zfmcp_";

    private final McpKeyMapper mapper;

    private final AuditLogService audit;

    private final LRUCache<String, RateLimiter> failures = CacheUtil.newLRUCache(4096, Duration.ofMinutes(15).toMillis());

    private final LRUCache<Integer, Boolean> recentUsage = CacheUtil.newLRUCache(4096, Duration.ofMinutes(5).toMillis());

    public McpKey adminKey() {
        return mapper.findByUserId(UserConstant.ADMIN_ID);
    }

    @Transactional
    public CreatedKey create() {
        if (adminKey() != null) {
            throw new BizException(ErrorCode.BIZ_CONFLICT, "MCP Key 已存在，请先删除再创建");
        }
        byte[] random = new byte[32];
        RANDOM.nextBytes(random);
        String plain = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        McpKey key = new McpKey();
        key.setUserId(UserConstant.ADMIN_ID);
        key.setName("admin-default");
        key.setKeyPrefix(plain.substring(0, PREFIX.length() + 4));
        key.setKeyHint(plain.substring(plain.length() - 4));
        key.setKeyHash(DigestUtil.sha256Hex(plain));
        key.setCreateTime(new Date());
        try {
            mapper.insert(key);
        } catch (DuplicateKeyException e) {
            throw new BizException(ErrorCode.BIZ_CONFLICT, "MCP Key 已存在，请先删除再创建", e);
        }
        audit.success(AuditLogActionEnum.MCP_KEY_CREATE, "MCP_KEY", key.getId(), key.getName(), "创建 MCP Key",
                Map.of("keyPrefix", key.getKeyPrefix()));
        return new CreatedKey(plain, key.masked(), key.getCreateTime());
    }

    @Transactional
    public void delete() {
        if (mapper.deleteByUserId(UserConstant.ADMIN_ID) > 0) {
            audit.success(AuditLogActionEnum.MCP_KEY_DELETE, "MCP_KEY", null, "admin-default", "删除 MCP Key", null);
        }
    }

    public McpPrincipal authenticate(String credential) {
        if (credential == null || credential.length() != 49 || !credential.startsWith(PREFIX)) {
            return null;
        }
        McpKey key = adminKey();
        if (key == null || !SystemKeySigner.constantTimeEquals(key.getKeyHash(), DigestUtil.sha256Hex(credential))) {
            return null;
        }
        recordUsage(key.getId());
        return new McpPrincipal(key.getUserId(), key.getId(), key.getKeyPrefix());
    }

    public synchronized boolean allowFailure(String ip) {
        RateLimiter limiter = failures.get(ip);
        if (limiter == null) {
            limiter = RateLimiter.create(1);
            failures.put(ip, limiter);
        }
        return limiter.tryAcquire();
    }

    private void recordUsage(int keyId) {
        synchronized (recentUsage) {
            if (recentUsage.get(keyId, false) != null) {
                return;
            }
            recentUsage.put(keyId, true);
        }
        Date usedAt = new Date();
        Thread.startVirtualThread(() -> {
            try {
                mapper.recordUsage(keyId, usedAt);
            } catch (RuntimeException e) {
                log.warn("更新 MCP Key 最近使用时间失败，keyId={}", keyId, e);
            }
        });
    }

    public record CreatedKey(String plainKey, String keyMasked, Date keyCreateTime) {
        @Override
        public String toString() {
            return "CreatedKey[" + keyMasked + "]";
        }
    }

}