package im.zhaojun.zfile.module.mcp;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class McpCallGate {

    private final McpKeyService keys;

    private final StorageSourceService storages;

    private final McpCallAudit audit;

    public Set<String> excluded(List<McpToolDefinition> tools, McpPrincipal principal, SystemConfigDTO config) {
        McpGrant grant = McpGrant.of(keys.current(principal));
        var policy = McpAccessPolicy.from(config);
        return tools.stream().filter(t -> !McpToolPolicy.allowed(t, principal.userId(), policy, grant))
                .map(McpToolDefinition::name).collect(Collectors.toSet());
    }

    public void authorize(McpExecutionContext context, McpToolDefinition tool,
                          ObjectNode args, SystemConfigDTO config) {
        McpPrincipal principal = context.principal();
        McpGrant grant = McpGrant.of(keys.current(principal));
        var policy = McpAccessPolicy.from(config);
        if (!McpToolPolicy.allowed(tool, principal.userId(), policy, grant)) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN, "当前密钥未获授此工具或站点策略禁止此操作");
        }
        tool.validator().accept(args);
        context.arguments(McpCallSummary.summary(args));
        if (!grant.allStorages()) {
            checkStorage(grant, args);
            context.storageIds(grant.storageIds());
        }
        var required = McpToolPolicy.requiredOperations(tool, args);
        if (!grant.operations().containsAll(required)) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN, "此操作需要额外授权：" + String.join("、", required));
        }
    }

    private void checkStorage(McpGrant grant, ObjectNode args) {
        if (args.has("storageKey") && !grant.covers(storages.findIdByKey(args.get("storageKey").stringValue()))) {
            forbid();
        }
        for (String field : List.of("storageId", "storageSourceId")) {
            if (args.has(field) && !grant.covers(args.get(field).intValue())) {
                forbid();
            }
        }
        if (args.has("policy") && !grant.covers(args.path("policy").path("storageId").intValue())) {
            forbid();
        }
        for (String field : List.of("storageIds", "targetStorageIds")) {
            for (JsonNode id : args.path(field)) {
                if (!id.isIntegralNumber() || !id.canConvertToInt() || !grant.covers(id.intValue())) {
                    forbid();
                }
            }
        }
    }

    private static void forbid() {
        throw new BizException(ErrorCode.BIZ_FORBIDDEN, "目标存储源不在密钥授权范围");
    }

    public void record(McpExecutionContext context, String outcome) {
        audit.call(context, outcome);
    }

}