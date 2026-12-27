package im.zhaojun.zfile.module.mcp;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.mcp.extension.McpLicenseEvaluator;
import im.zhaojun.zfile.module.mcp.model.entity.McpKey;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.mapper.UserStorageSourceMapper;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class McpConsoleService {

    private final McpKeyService keys;

    private final SystemConfigService configs;

    private final UserMapper users;

    private final StorageSourceService storages;

    private final UserStorageSourceMapper userStores;

    private final McpToolRegistry registry;

    private final McpLicenseEvaluator licenses;

    public record Member(int id, String username, String nickname, boolean enabled) {

    }

    public record Store(int id, String name, String type) {

    }

    public record Entry(int id, String name, int userId, String masked, long createdAt, Long lastUsedAt,
                        long expiresAt, boolean enabled, boolean revoked, boolean limited, int revision,
                        McpGrant grant, Map<String, List<String>> unavailableTools) {

    }

    public record Tool(String name, String description, String scope, boolean scoped, Set<String> operations) {

    }

    public record Workspace(int actorId, boolean enabled, String endpointPath, String forceBackendAddress,
                            boolean personalAvailable, boolean auditAvailable, int limit, int days,
                            List<Member> users, List<Store> storages,
                            List<Entry> keys, List<Tool> tools) {

    }

    public boolean available() {
        int id = StpUtil.getLoginIdAsInt();
        return keys.admitted(id) && (UserConstant.ADMIN_ID.equals(id)
                || Boolean.TRUE.equals(configs.getSystemConfig().getMcpEnabled()));
    }

    public int actor() {
        if (!available()) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN, "当前账号未开放 MCP 服务");
        }
        return StpUtil.getLoginIdAsInt();
    }

    public Workspace workspace(int id) {
        boolean admin = UserConstant.ADMIN_ID.equals(id);
        var config = configs.getSystemConfig();
        var policy = McpAccessPolicy.from(config);
        boolean pro = licenses.satisfies(McpLicenseTier.PRO);
        var members = users.selectList(Wrappers.<User>lambdaQuery()
                        .select(User::getId, User::getUsername, User::getNickname, User::getEnable)
                        .eq(!admin || !pro, User::getId, id)
                        .notIn(User::getId, UserConstant.VIRTUAL_USER_IDS)
                        .orderByAsc(User::getId)).stream()
                .map(u -> new Member(u.getId(), u.getUsername(), u.getNickname(), User.isEnabled(u))).toList();
        var storeList = stores(id).stream().map(s -> new Store(s.getId(), s.getName(), s.getType().getKey())).toList();
        var storeIds = storeList.stream().map(Store::id).collect(Collectors.toSet());
        var catalog = catalog(id, config);
        var openTools = catalog.stream().map(McpToolDefinition::name).collect(Collectors.toSet());
        var tools = catalog.stream().map(t -> new Tool(t.name(), t.description(), t.scope().value(),
                McpToolPolicy.supportsStorageScope(t), McpToolPolicy.optionalOperations(t))).toList();
        var enabledMembers = members.stream().filter(Member::enabled).map(Member::id).collect(Collectors.toSet());
        var allKeys = keys.list(id);
        var memberStores = admin ? memberStores(allKeys) : Map.<Integer, Set<Integer>>of();
        var entries = allKeys.stream().map(k -> {
            var grant = McpGrant.of(k);
            var ownerStores = k.getUserId() == id ? storeIds : memberStores.getOrDefault(k.getUserId(), Set.of());
            boolean admitted = enabledMembers.contains(k.getUserId()) && policy.allows(k.getUserId());
            var unavailable = unavailableTools(k, grant, config, openTools, admitted);
            boolean limited = !grant.allStorages() && !ownerStores.containsAll(grant.storageIds())
                    || unavailable.values().stream().mapToInt(List::size).sum() == grant.tools().size();
            return entry(k, grant, limited, unavailable);
        }).toList();
        return new Workspace(id, Boolean.TRUE.equals(config.getMcpEnabled()), McpEndpointFilter.PATH,
                config.getForceBackendAddress(), pro, licenses.satisfies(McpLicenseTier.MAX),
                policy.limit(), policy.days(), members, storeList, entries, tools);
    }

    private Map<Integer, Set<Integer>> memberStores(List<McpKey> entries) {
        var owners = entries.stream().filter(k -> !k.isRevoked() && !McpKeyService.expired(k))
                .map(McpKey::getUserId).filter(id -> !UserConstant.ADMIN_ID.equals(id)).distinct().toList();
        Map<Integer, Set<Integer>> result = new HashMap<>();
        for (int from = 0; from < owners.size(); from += 400) {
            var ids = owners.subList(from, Math.min(from + 400, owners.size()));
            for (var grant : userStores.getDTOListByUserIds(ids)) {
                if (Boolean.TRUE.equals(grant.getEnable()) && Boolean.TRUE.equals(grant.getStorageSourceEnable())) {
                    result.computeIfAbsent(grant.getUserId(), ignored -> new HashSet<>()).add(grant.getStorageSourceId());
                }
            }
        }
        return result;
    }

    private Map<String, List<String>> unavailableTools(McpKey key, McpGrant grant, SystemConfigDTO config,
                                                         Set<String> openTools, boolean admitted) {
        if (!Boolean.TRUE.equals(config.getMcpEnabled())) {
            return Map.of("service", List.copyOf(grant.tools()));
        }
        if (!admitted) {
            return Map.of("account", List.copyOf(grant.tools()));
        }
        var policy = McpAccessPolicy.from(config);
        Map<String, List<String>> unavailable = new LinkedHashMap<>();
        for (String name : grant.tools().stream().sorted().toList()) {
            var tool = registry.find(name);
            String reason;
            if (tool == null) {
                reason = "missing";
            } else if (config.getMcpScopes() == null || !config.getMcpScopes().contains(tool.scope().value())) {
                reason = tool.scope().value();
            } else if (!McpToolPolicy.allowed(tool, key.getUserId(), policy, grant)) {
                reason = "policy";
            } else if (!openTools.contains(name)) {
                reason = "license";
            } else {
                continue;
            }
            unavailable.computeIfAbsent(reason, ignored -> new ArrayList<>()).add(name);
        }
        return unavailable;
    }

    private Entry entry(McpKey k, McpGrant grant, boolean limited, Map<String, List<String>> unavailable) {
        return new Entry(k.getId(), k.getName(), k.getUserId(), k.masked(), k.getCreateTime().getTime(),
                k.getLastUsedTime() == null ? null : k.getLastUsedTime().getTime(), k.getExpiresAt(),
                k.isEnabled(), k.isRevoked(), limited, k.getRevision(), grant, unavailable);
    }

    private List<StorageSource> stores(int actor) {
        return UserConstant.ADMIN_ID.equals(actor) ? storages.findAllOrderByOrderNum()
                : storages.findAllEnableOrderByOrderNum(actor);
    }

    private List<McpToolDefinition> catalog(int actor, SystemConfigDTO config) {
        var policy = McpAccessPolicy.from(config);
        return registry.catalog().stream()
                .filter(t -> config.getMcpScopes() != null && config.getMcpScopes().contains(t.scope().value()))
                .filter(t -> UserConstant.ADMIN_ID.equals(actor) || McpToolPolicy.personal(t)
                        && (!t.scope().isWrite() || policy.allowWrite()))
                .toList();
    }

    public void validate(int actor, McpKeyService.Spec spec) {
        var grant = spec == null ? null : spec.grant();
        if (grant == null || grant.tools() == null || grant.tools().isEmpty() || grant.storageIds() == null
                || grant.operations() == null || grant.allStorages() != grant.storageIds().isEmpty()) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "请明确指定工具、操作和存储源范围");
        }
        if (!grant.allStorages() && !stores(actor).stream().map(StorageSource::getId).collect(Collectors.toSet())
                .containsAll(grant.storageIds())) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN, "选择了未授权的存储源");
        }
        var config = configs.getSystemConfig();
        var policy = McpAccessPolicy.from(config);
        var chosen = catalog(actor, config).stream().filter(t -> McpToolPolicy.allowed(t, actor, policy, grant)).toList();
        if (chosen.size() != grant.tools().size()
                || !chosen.stream().flatMap(t -> McpToolPolicy.optionalOperations(t).stream()).collect(Collectors.toSet())
                .containsAll(grant.operations())) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN, "存在未开放的工具、操作或不适用的存储源范围，请刷新后重试");
        }
    }

}