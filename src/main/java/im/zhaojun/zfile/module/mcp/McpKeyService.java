package im.zhaojun.zfile.module.mcp;

import cn.hutool.cache.CacheUtil;
import cn.hutool.cache.impl.LRUCache;
import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.RateLimiter;
import im.zhaojun.zfile.core.util.crypto.SystemKeySigner;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.mcp.extension.McpLicenseEvaluator;
import im.zhaojun.zfile.module.mcp.mapper.McpKeyMapper;
import im.zhaojun.zfile.module.mcp.model.entity.McpKey;
import im.zhaojun.zfile.module.user.event.UserDeleteEvent;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class McpKeyService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private static final String PREFIX = "zfmcp_";

    private final McpKeyMapper mapper;

    private final AuditLogService audit;

    private final ApplicationEventPublisher events;

    private final SystemConfigService configs;

    private final UserQueryService users;

    private final McpLicenseEvaluator licenses;

    private final LRUCache<String, RateLimiter> failures = CacheUtil.newLRUCache(4096, Duration.ofMinutes(15).toMillis());

    private final LRUCache<McpPrincipal, Boolean> recentUsage = CacheUtil.newLRUCache(4096, Duration.ofMinutes(1).toMillis());

    public record KeyRevoked(int keyId, Set<McpScope> removed) {

        public KeyRevoked(int keyId) {
            this(keyId, Set.of(McpScope.FILE_READ, McpScope.FILE_WRITE));
        }

    }

    public record Spec(String name, Long expiresAt, McpGrant grant, Integer revision) {

    }

    public record CreatedKey(int id, String plainKey, String keyMasked) {

        @Override
        public String toString() {
            return "CreatedKey[" + id + "]";
        }

    }

    public boolean admitted(int userId) {
        if (!User.isEnabled(users.getById(userId))) {
            return false;
        }
        return UserConstant.ADMIN_ID.equals(userId) || (licenses.satisfies(McpLicenseTier.PRO)
                && McpAccessPolicy.from(configs.getSystemConfig()).allows(userId));
    }

    public List<McpKey> list(int actor) {
        return mapper.selectList(Wrappers.<McpKey>lambdaQuery()
                .eq(!UserConstant.ADMIN_ID.equals(actor), McpKey::getUserId, actor)
                .orderByDesc(McpKey::getId));
    }

    public McpKey require(int id, int actor, boolean ownerOnly) {
        McpKey key = mapper.selectById(id);
        if (key == null || (key.getUserId() != actor && (ownerOnly || !UserConstant.ADMIN_ID.equals(actor)))) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN, "不能访问该密钥");
        }
        return key;
    }

    public McpKey current(McpPrincipal principal) {
        McpKey key = mapper.selectById(principal.keyId());
        if (!matches(key, principal) || key.getRevision() != principal.revision()) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN, "MCP 密钥已失效");
        }
        return key;
    }

    private boolean usable(McpKey key) {
        return key != null && key.isEnabled() && !key.isRevoked() && !expired(key)
                && Boolean.TRUE.equals(configs.getSystemConfig().getMcpEnabled()) && admitted(key.getUserId());
    }

    public static boolean expired(McpKey key) {
        return key.getExpiresAt() != 0 && key.getExpiresAt() <= System.currentTimeMillis();
    }

    // 登记任务时请求已通过鉴权，普通编辑不应打断它，仍需拦截已失效或轮换的密钥。
    public boolean isActive(McpPrincipal principal) {
        return matches(mapper.selectById(principal.keyId()), principal);
    }

    private boolean matches(McpKey key, McpPrincipal principal) {
        return usable(key) && key.getUserId() == principal.userId()
                && key.getKeyPrefix().equals(principal.keyPrefix());
    }

    public McpPrincipal authenticate(String credential) {
        if (credential == null || credential.length() != 49 || !credential.startsWith(PREFIX)) {
            return null;
        }
        String digest = DigestUtil.sha256Hex(credential);
        McpKey key = mapper.findByDigest(digest);
        if (key == null || !SystemKeySigner.constantTimeEquals(key.getKeyHash(), digest) || !usable(key)) {
            return null;
        }
        var principal = new McpPrincipal(key.getUserId(), key.getId(), key.getKeyPrefix(), key.getRevision());
        recordUsage(principal);
        return principal;
    }

    @Transactional
    public CreatedKey create(int owner, Spec spec) {
        lock();
        validate(owner, null, spec);
        var key = new McpKey();
        key.setUserId(owner);
        key.setName(spec.name().trim());
        key.setGrantJson(JsonUtil.toJson(spec.grant()));
        key.setExpiresAt(spec.expiresAt());
        key.setCreateTime(new Date());
        key.setRevision(1);
        key.setEnabled(true);
        var plain = issue(key);
        mapper.insert(key);
        audit.success(AuditLogActionEnum.MCP_KEY_CREATE, "MCP_KEY", key.getId(), key.getName(), "创建 MCP 密钥",
                Map.of("keyPrefix", key.getKeyPrefix()));
        return new CreatedKey(key.getId(), plain, key.masked());
    }

    @Transactional
    public void edit(int owner, int id, Spec spec) {
        lock();
        var key = require(id, owner, true);
        validate(owner, key, spec);
        key.setName(spec.name().trim());
        if (spec.grant() != null) {
            key.setGrantJson(JsonUtil.toJson(spec.grant()));
        }
        key.setExpiresAt(spec.expiresAt());
        save(key, spec.revision(), "编辑 MCP 密钥", false);
    }

    private void validate(int owner, McpKey old, Spec spec) {
        var config = configs.getSystemConfig();
        var policy = McpAccessPolicy.from(config);
        if (!Boolean.TRUE.equals(config.getMcpEnabled()) || !policy.allows(owner)) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN, "当前未开放 MCP 密钥");
        }
        long now = System.currentTimeMillis();
        boolean personal = !UserConstant.ADMIN_ID.equals(owner);
        if (old != null && (old.isRevoked() || expired(old))) {
            throw new BizException(ErrorCode.BIZ_CONFLICT, "已撤销或已过期的密钥不能编辑");
        }
        if (spec == null || spec.name() == null || spec.name().isBlank() || spec.name().length() > 64
                || spec.name().chars().anyMatch(Character::isISOControl) || spec.expiresAt() == null
                || old == null && spec.grant() == null
                || spec.grant() != null && (spec.grant().tools() == null || spec.grant().tools().isEmpty())
                || spec.expiresAt() != 0 && spec.expiresAt() <= now
                || spec.expiresAt() > 253402300799999L
                || personal && (spec.expiresAt() == 0 || (old == null || spec.expiresAt() != old.getExpiresAt())
                && spec.expiresAt() > now + Duration.ofDays(policy.days()).toMillis())) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "密钥名称、工具或有效期无效");
        }
        var active = mapper.selectList(Wrappers.<McpKey>lambdaQuery()
                .eq(McpKey::getUserId, owner).eq(McpKey::isRevoked, false));
        if (active.stream().anyMatch(k -> (old == null || !k.getId().equals(old.getId()))
                && k.getName().equalsIgnoreCase(spec.name().trim()))) {
            throw new BizException(ErrorCode.BIZ_CONFLICT, "此账户已有同名密钥");
        }
        if (old == null && personal && active.stream().filter(k -> !expired(k)).count() >= policy.limit()) {
            throw new BizException(ErrorCode.BIZ_CONFLICT, "已达到个人密钥数量上限");
        }
    }

    public void lock() {
        if (mapper.lockPolicy() == null) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "MCP 配置不存在");
        }
    }

    private String issue(McpKey key) {
        byte[] random = new byte[32];
        RANDOM.nextBytes(random);
        String plain = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        key.setKeyPrefix(plain.substring(0, PREFIX.length() + 4));
        key.setKeyHint(plain.substring(plain.length() - 4));
        key.setKeyHash(DigestUtil.sha256Hex(plain));
        return plain;
    }

    @Transactional
    public CreatedKey rotate(int owner, int id, int revision) {
        var key = require(id, owner, true);
        String plain = issue(key);
        save(key, revision, "轮换 MCP 密钥", true);
        return new CreatedKey(id, plain, key.masked());
    }

    @Transactional
    public void changeState(int actor, int id, int revision, String action) {
        var key = require(id, actor, "enable".equals(action));
        switch (action) {
            case "enable" -> key.setEnabled(true);
            case "disable" -> key.setEnabled(false);
            case "revoke" -> {
                key.setEnabled(false);
                key.setRevoked(true);
            }
            default -> throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "不支持的密钥操作");
        }
        save(key, revision, switch (action) {
            case "enable" -> "启用 MCP 密钥";
            case "disable" -> "停用 MCP 密钥";
            default -> "撤销 MCP 密钥";
        }, false);
    }

    private void save(McpKey key, Integer revision, String action, boolean rotated) {
        if (revision == null || revision < 1 || key.getRevision() != revision || (!key.isRevoked() && expired(key))) {
            throw new BizException(ErrorCode.BIZ_CONFLICT, "密钥已变更或已失效，请刷新后重试");
        }
        key.setRevision(revision + 1);
        // 不能用读出的旧时间覆盖同时发生的调用。轮换则明确清空旧凭据的使用时间。
        key.setLastUsedTime(null);
        var update = Wrappers.<McpKey>lambdaUpdate().eq(McpKey::getId, key.getId())
                .eq(McpKey::getRevision, revision).eq(McpKey::isRevoked, false)
                .set(rotated, McpKey::getLastUsedTime, null);
        if (mapper.update(key, update) != 1) {
            throw new BizException(ErrorCode.BIZ_CONFLICT, "密钥已变更或已撤销");
        }
        if (rotated || !key.isEnabled() || key.isRevoked()) {
            invalidate(key.getId());
        }
        audit.success(key.isRevoked() ? AuditLogActionEnum.MCP_KEY_DELETE : AuditLogActionEnum.MCP_KEY_UPDATE,
                "MCP_KEY", key.getId(), key.getName(), action, Map.of("ownerId", key.getUserId()));
    }

    public void invalidate(int keyId) {
        events.publishEvent(new KeyRevoked(keyId));
    }

    void restrict(int keyId, Set<McpScope> removed) {
        if (removed.contains(McpScope.FILE_WRITE) || removed.contains(McpScope.FILE_READ)) {
            events.publishEvent(new KeyRevoked(keyId, Set.copyOf(removed)));
        }
    }

    @EventListener
    @Transactional
    public void onUserDeleted(UserDeleteEvent event) {
        for (var key : mapper.selectList(Wrappers.<McpKey>lambdaQuery().eq(McpKey::getUserId, event.getId())
                .eq(McpKey::isRevoked, false))) {
            changeState(key.getUserId(), key.getId(), key.getRevision(), "revoke");
        }
    }

    public synchronized boolean allowFailure(String ip) {
        RateLimiter limiter = failures.get(ip);
        if (limiter == null) {
            limiter = RateLimiter.create(1);
            failures.put(ip, limiter);
        }
        return limiter.tryAcquire();
    }

    private void recordUsage(McpPrincipal principal) {
        synchronized (recentUsage) {
            if (recentUsage.get(principal, false) != null) {
                return;
            }
            recentUsage.put(principal, true);
        }
        Date usedAt = new Date();
        Thread.startVirtualThread(() -> {
            try {
                mapper.recordUsage(principal.keyId(), principal.revision(), usedAt);
            } catch (RuntimeException e) {
                log.warn("更新 MCP 密钥最近使用时间失败，keyId={}，{}", principal.keyId(), e.getClass().getSimpleName());
            }
        });
    }

}