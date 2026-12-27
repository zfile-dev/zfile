package im.zhaojun.zfile.module.mcp.tool;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.filter.model.request.FilterConfigPreviewRequest;
import im.zhaojun.zfile.module.filter.service.FilterConfigPreviewService;
import im.zhaojun.zfile.module.mcp.McpProtocolHandler.InvalidArguments;
import im.zhaojun.zfile.module.password.model.request.PasswordConfigPreviewRequest;
import im.zhaojun.zfile.module.password.service.PasswordConfigPreviewService;
import im.zhaojun.zfile.module.readme.model.request.ReadmeConfigPreviewRequest;
import im.zhaojun.zfile.module.readme.service.ReadmeConfigPreviewService;
import im.zhaojun.zfile.module.storage.service.StorageRuleMatchModeAssembler;
import im.zhaojun.zfile.module.storage.service.StorageRuleMatcher;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.ObjectNode;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;

@Component
@RequiredArgsConstructor
class McpStorageRulePreview {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);

    private final UserQueryService users;

    private final UserStorageSourceService grants;

    private final FilterConfigPreviewService filters;

    private final PasswordConfigPreviewService passwords;

    private final ReadmeConfigPreviewService readmes;

    private final StorageRuleMatchModeAssembler assembler;

    private final McpRequestBinding binding;

    static void validateTime(ObjectNode request) {
        if (request.has("at")) {
            try {
                LocalDateTime.parse(request.get("at").stringValue(), TIME);
            } catch (DateTimeParseException e) {
                throw new InvalidArguments("at 应为有效的 yyyy-MM-dd HH:mm:ss 时间", e);
            }
        }
    }

    ObjectNode evaluate(int storageId, String type, ObjectNode request) {
        int userId = request.get("userId").intValue();
        FileUtils.checkPathSecurity(request.path("path").stringValue("/"));
        validateTime(request);
        // 后台预览对缺失的授权根默认使用 /，MCP 必须有明确的访问范围。
        var grant = grants.getByUserIdAndStorageId(userId, storageId);
        if (grant == null || !Boolean.TRUE.equals(grant.getEnable()) || StringUtils.isBlank(grant.getRootPath())
                || !User.isEnabled(users.getById(userId))) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN, "预览用户没有已启用的存储源授权");
        }
        Object result = switch (type) {
            case "filter" -> {
                var draft = binding.validated(request, FilterConfigPreviewRequest.class);
                draft.getRules().forEach(assembler::fillForPersist);
                StorageRuleMatcher.validateExpressions(draft.getRules(), "过滤规则");
                yield filters.preview(storageId, draft);
            }
            case "password" -> passwords.preview(storageId, binding.validated(request, PasswordConfigPreviewRequest.class));
            case "readme" -> readmes.preview(storageId, binding.validated(request, ReadmeConfigPreviewRequest.class));
            default -> throw new InvalidArguments("未知规则类型");
        };
        var response = (ObjectNode) JsonUtil.toJsonNode(result);
        if (!grant.getRootPath().equals(response.path("rootPath").stringValue(null))) {
            throw new BizException(ErrorCode.BIZ_CONFLICT, "用户授权根已变更，请重新预览");
        }
        response.remove("rootPath");
        return response;
    }

}