package im.zhaojun.zfile.module.mcp.tool;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.mcp.McpExecutionContext;
import im.zhaojun.zfile.module.mcp.McpInput;
import im.zhaojun.zfile.module.mcp.McpOutputSanitizer;
import im.zhaojun.zfile.module.mcp.McpProtocolHandler.InvalidArguments;
import im.zhaojun.zfile.module.mcp.McpToolDefinition;
import im.zhaojun.zfile.module.mcp.extension.McpStorageFieldGuard;
import im.zhaojun.zfile.module.mcp.extension.McpToolContributor;
import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.convert.StorageSourceConvert;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceParamDef;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceAllParamDTO;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceDTO;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.request.admin.CopyStorageSourceRequest;
import im.zhaojun.zfile.module.storage.model.request.base.PatchStorageSourceFields;
import im.zhaojun.zfile.module.storage.model.request.base.SaveStorageSourceRequest;
import im.zhaojun.zfile.module.storage.service.StorageConnectionTestService;
import im.zhaojun.zfile.module.storage.service.StorageSourceCapabilityService;
import im.zhaojun.zfile.module.storage.service.StorageSourceConfigService;
import im.zhaojun.zfile.module.storage.service.StorageSourceQueryService;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.ObjectNode;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static im.zhaojun.zfile.module.mcp.McpInput.input;
import static im.zhaojun.zfile.module.mcp.McpInput.optionalObject;
import static im.zhaojun.zfile.module.mcp.McpInput.rejectUnexpectedFields;
import static im.zhaojun.zfile.module.mcp.McpInput.requireInt;
import static im.zhaojun.zfile.module.mcp.McpInput.requireObject;
import static im.zhaojun.zfile.module.mcp.McpInput.requireString;
import static im.zhaojun.zfile.module.mcp.McpScope.ADMIN_READ;
import static im.zhaojun.zfile.module.mcp.McpScope.ADMIN_WRITE;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.destructiveWriteTool;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.ok;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.readTool;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.writeTool;

/**
 * 存储源类型发现、管理与连通性测试工具。
 */
@Component
@RequiredArgsConstructor
class McpStorageTools implements McpToolContributor {

    private static final Set<String> TEST_TUNING = Set.of(
            "connectTimeoutSecond", "readTimeoutSecond", "qps", "encoding", "limitSpeed", "proxyLimitSpeed",
            "proxyUploadLimitSpeed", "enableRange", "copyFallbackLevel", "maxConnections", "chunkedEncodingEnabled");

    private static final Set<String> TRANSFER_SETTINGS = Set.of(
            "isPrivate", "proxyPrivate", "tokenTime", "proxyTokenTime", "enableSharedWithMe",
            "enableProxyUpload", "enableProxyDownload", "redirectMode", "proxyLinkForceDownload", "corsConfigList");

    private static final List<String> STORAGE_TYPE_KEYS = Arrays.stream(StorageTypeEnum.values())
            .map(StorageTypeEnum::getKey)
            .toList();

    private static final McpInput STORAGE_FIELDS_INPUT = input()
            .choice("type", "存储源类型 key（创建时必填）", STORAGE_TYPE_KEYS)
            .nonBlankString("name", "存储源显示名称")
            .nonBlankString("key", "存储源访问别名（URL 路径标识）")
            .string("mountPath", "挂载路径，空字符串取消挂载")
            .string("remark", "管理员备注")
            .bool("enable", "是否启用该存储源")
            .bool("searchEnable", "是否开启搜索")
            .choice("searchMode", "搜索模式", "SEARCH_CACHE", "SEARCH_ALL")
            .integer("orderNum", "排序值")
            .choice("galleryMode", "画廊自动切换模式", "OFF", "STORAGE", "DIRECTORY_RATIO")
            .integer("galleryAutoRatio", "自动进入画廊的图片占比阈值（0-100）", 0, 100)
            .integer("galleryAutoMinImageCount", "自动进入画廊的最少图片数量", 0, Integer.MAX_VALUE)
            .bool("compatibilityReadme", "无文档规则时是否读取目录内 readme.md")
            .bool("reauthorized", "OAuth 存储源编辑时是否重新授权了新令牌");

    private final StorageSourceService storageSourceService;

    private final StorageSourceQueryService storageSourceQueryService;

    private final StorageSourceConfigService storageSourceConfigService;

    private final StorageSourceConvert storageSourceConvert;

    private final StorageConnectionTestService storageConnectionTestService;

    private final StorageSourceCapabilityService capabilities;

    private final McpStorageFieldGuard storageFieldGuard;

    private final McpRequestBinding requestBinding;

    @Override
    public List<McpToolDefinition> tools() {
        McpInput storageIdInput = input()
                .integer("storageId", null, 1, Integer.MAX_VALUE)
                .required("storageId");
        return List.of(
                readTool("storage_types", "列出全部存储驱动类型，指定 type 时返回该驱动的参数定义列表",
                        ADMIN_READ, input().choice("type", "可选：驱动类型 key，传入时返回该驱动全部参数定义", STORAGE_TYPE_KEYS),
                        this::listStorageTypes),
                readTool("storage_list", "列出全部存储源摘要信息",
                        ADMIN_READ, McpToolFactory.window(input(), List.of("id", "key", "name", "type", "mountPath",
                                "enable", "remark", "orderNum", "searchEnable", "searchMode", "initializationInfo",
                                "storageProxyLimitSpeed", "storageProxyUploadLimitSpeed")), this::listStorages),
                readTool("storage_get", "查看指定存储源基本属性与脱敏后的驱动参数",
                        ADMIN_READ, storageIdInput, this::getStorage),
                writeTool("storage_copy", "复制存储源配置为新存储源，挂载路径不继承",
                        ADMIN_WRITE, input()
                                .integer("fromId", "来源存储源 ID", 1, Integer.MAX_VALUE)
                                .nonBlankString("toName", "新存储源名称")
                                .nonBlankString("toKey", "新存储源别名")
                                .required("fromId", "toName", "toKey"),
                        args -> McpToolFactory.idResult(storageSourceService.copy(
                                requestBinding.validated(args, CopyStorageSourceRequest.class)))),
                writeTool("storage_save", "创建或局部更新存储源。fields 为基本属性，parameters 为驱动参数（建议先调 zfile_storage_types 查看驱动参数定义）",
                        ADMIN_WRITE, input()
                                .integer("storageId", "可选：编辑已有存储源时传入 ID，省略表示新建", 1, Integer.MAX_VALUE)
                                .object("fields", "存储源基本属性（新建时至少包含 type、name、key）", STORAGE_FIELDS_INPUT)
                                .openObject("parameters", "驱动专属参数。修改连接目标、协议或信任设置时须显式提供新凭据，OAuth 需重新授权")
                                .requireNonEmpty(),
                        this::saveStorage),
                writeTool("storage_toggle", "启用或停用指定存储源",
                        ADMIN_WRITE, input()
                                .integer("storageId", null, 1, Integer.MAX_VALUE)
                                .bool("enable", "true 为启用，false 为停用")
                                .required("storageId", "enable"),
                        this::toggleStorage),
                destructiveWriteTool("storage_delete", "删除指定存储源及其附属规则与权限配置",
                        ADMIN_WRITE, storageIdInput, this::deleteStorage),
                writeTool("storage_test", "测试连接、浏览可选基础目录、检测文件名编码，或实测 WebDAV 复制（会创建和清理临时文件）",
                        ADMIN_WRITE, input()
                                .choice("mode", "测试配置来源", "saved", "draft")
                                .choice("action", "默认 connect，encoding 仅限 FTP/SFTP", "connect", "browse", "webdavCopy", "encoding")
                                .string("path", "仅 browse 可传，默认 /")
                                .integer("storageId", "仅 saved 模式必填：已保存的存储源 ID", 1, Integer.MAX_VALUE)
                                .choice("type", "仅 draft 模式必填：驱动类型 key", STORAGE_TYPE_KEYS)
                                .openObject("parameters", "draft 必填。saved 仅允许调整基路径、超时、限速等参数，修改连接或认证信息请用 draft")
                                .required("mode"),
                        this::testConnection));
    }

    private Object listStorageTypes(ObjectNode arguments) {
        if (arguments.has("type")) {
            return StorageSourceContext.getStorageSourceParamListByType(resolveStorageType(requireString(arguments, "type")));
        }
        return StorageTypeEnum.values();
    }

    private Object listStorages(ObjectNode arguments) {
        var sourceList = storageSourceService.findAllOrderByOrderNum();
        var ids = McpExecutionContext.permittedStorageIds();
        if (ids != null) {
            sourceList = sourceList.stream().filter(s -> ids.contains(s.getId())).toList();
        }
        return McpToolFactory.windowResult(arguments, storageSourceConvert.entityToAdminResultList(sourceList));
    }

    private Object getStorage(ObjectNode arguments) {
        StorageSourceDTO dto = requireExistingStorage(requireInt(arguments, "storageId"));
        ObjectNode result = (ObjectNode) JsonUtil.toJsonNode(dto);
        var source = storageSourceService.findById(dto.getId());
        if (source != null) {
            var info = storageSourceService.getInitializationInfo(source);
            result.put("initialized", info != null && info.isSuccess());
            if (info != null && info.getMsg() != null) {
                result.put("initializationMessage", LogSanitizer.sanitizeAuditMessage(info.getMsg()));
            }
            result.set("proxyLimits", JsonUtil.toJsonNode(capabilities.proxyLimits(dto.getId())));
        }
        result.set("storageSourceAllParam", McpOutputSanitizer.sanitizeStorage(
                result.get("storageSourceAllParam"),
                StorageSourceContext.getStorageSourceParamListByType(dto.getType())));
        return result;
    }

    private Object saveStorage(ObjectNode arguments) {
        boolean isUpdate = arguments.has("storageId");
        SaveStorageSourceRequest request;
        if (isUpdate) {
            StorageSourceDTO existing = requireExistingStorage(requireInt(arguments, "storageId"));
            request = storageSourceConvert.dtoToSaveRequest(existing);
            if (request.getStorageSourceAllParam() == null) {
                request.setStorageSourceAllParam(new StorageSourceAllParamDTO());
            }
        } else {
            request = new SaveStorageSourceRequest();
            request.setStorageSourceAllParam(new StorageSourceAllParamDTO());
        }

        StorageTypeEnum previousType = request.getType();
        ObjectNode fieldsNode = optionalObject(arguments, "fields");
        if (fieldsNode != null && !fieldsNode.isEmpty()) {
            applyBaseFields(request, fieldsNode);
        }
        if (request.getType() == null) {
            throw InvalidArguments.missing(List.of("fields.type"));
        }
        if (isUpdate && previousType != request.getType()) {
            throw new InvalidArguments("不能沿用原存储源的配置切换驱动类型，请新建存储源");
        }
        StorageSourceAllParamDTO parameters = request.getStorageSourceAllParam();
        if (!isUpdate) {
            storageSourceConfigService.applyDefaultValues(request.getType(), parameters);
        }
        ObjectNode parameterPatch = optionalObject(arguments, "parameters");
        if (parameterPatch != null && !parameterPatch.isEmpty()) {
            if (isUpdate) {
                checkConnectionChange(request, parameterPatch);
            }
            applyDriverParameters(request.getType(), parameters, parameterPatch);
        }

        var saved = storageSourceService.saveStorageSource(requestBinding.validate(request));
        var info = saved.getInitializationInfo();
        ObjectNode result = JsonUtil.createObject()
                .put("id", saved.getId())
                .put("initialized", info != null && info.isSuccess());
        String message = "配置已保存，存储源未启用";
        if (info != null) {
            message = info.isSuccess() ? "初始化成功" : "配置已保存，但初始化失败";
            if (info.getMsg() != null && !info.getMsg().isBlank()) {
                message += "：" + LogSanitizer.sanitizeAuditMessage(info.getMsg());
            }
        }
        return result.put("initializationMessage", message);
    }

    private Object toggleStorage(ObjectNode arguments) {
        int storageId = requireInt(arguments, "storageId");
        if (arguments.get("enable").booleanValue()) {
            storageSourceService.enable(storageId);
        } else {
            storageSourceService.disable(storageId);
        }
        return ok();
    }

    private Object deleteStorage(ObjectNode arguments) {
        storageSourceService.deleteById(requireInt(arguments, "storageId"));
        return ok();
    }

    private Object testConnection(ObjectNode arguments) {
        String action = McpInput.optionalString(arguments, "action", "connect");
        if (arguments.has("path") && !action.equals("browse")) {
            throw new InvalidArguments("仅 browse 操作支持 path");
        }
        String path = McpInput.optionalString(arguments, "path", "/");
        if ("saved".equals(requireString(arguments, "mode"))) {
            rejectUnexpectedFields(arguments, "mode", "storageId", "parameters", "action", "path");
            StorageSourceDTO existing = requireExistingStorage(requireInt(arguments, "storageId"));
            var params = existing.getStorageSourceAllParam();
            if (arguments.has("parameters")) {
                ObjectNode patch = requireObject(arguments, "parameters");
                var definitions = StorageSourceContext.getStorageSourceParamListByType(existing.getType());
                if (definitions.stream().anyMatch(field -> patch.has(field.getKey()) && !canReuseConnection(field))) {
                    throw new InvalidArguments("saved 仅可调整基路径或传输参数，修改连接或认证信息请使用 draft 并单独提供凭据");
                }
                params = params == null ? new StorageSourceAllParamDTO() : storageSourceConvert.copyAllParam(params);
                applyDriverParameters(existing.getType(), params, patch);
            }
            return probe(action, path, existing.getId(), existing.getType(), params);
        }
        rejectUnexpectedFields(arguments, "mode", "type", "parameters", "action", "path");
        StorageTypeEnum storageType = resolveStorageType(requireString(arguments, "type"));
        ObjectNode parameterPatch = requireObject(arguments, "parameters");
        StorageSourceAllParamDTO parameters = new StorageSourceAllParamDTO();
        applyDriverParameters(storageType, parameters, parameterPatch);
        return probe(action, path, null, storageType, parameters);
    }

    private Object probe(String action, String path, Integer id, StorageTypeEnum type, StorageSourceAllParamDTO params) {
        return switch (action) {
            case "browse" -> id == null ? storageConnectionTestService.browsePath(type, params, path)
                    : storageConnectionTestService.browsePathForEdit(id, type, params, path);
            case "webdavCopy" -> storageConnectionTestService.probeWebdavCopyCapability(type, params);
            case "encoding" -> storageConnectionTestService.detectFilenameEncoding(type, params);
            default -> id == null ? storageConnectionTestService.testConnection(type, params)
                    : storageConnectionTestService.testConnectionForEdit(id, type, params);
        };
    }

    private void applyBaseFields(SaveStorageSourceRequest target, ObjectNode fieldsNode) {
        ObjectNode copy = fieldsNode.deepCopy();
        StorageTypeEnum resolvedType = null;
        if (copy.has("type")) {
            resolvedType = resolveStorageType(copy.get("type").stringValue());
            copy.remove("type");
        }
        PatchStorageSourceFields patch = requestBinding.read(copy, PatchStorageSourceFields.class, "fields");
        patch.setType(resolvedType);
        storageSourceConvert.applyFields(patch, target);
    }

    private static boolean canReuseConnection(StorageSourceParamDef field) {
        return TEST_TUNING.contains(field.getKey())
                || "basePath".equals(field.getKey()) && StorageParamItem.GROUP_PATH.equals(field.getGroup());
    }

    private static void checkConnectionChange(SaveStorageSourceRequest request, ObjectNode patch) {
        var current = JsonUtil.toJsonNode(request.getStorageSourceAllParam());
        var definitions = StorageSourceContext.getStorageSourceParamListByType(request.getType());
        // 未分类的新驱动字段按连接参数处理，避免驱动扩展后默认把旧凭据发往新目标。
        boolean changed = definitions.stream().anyMatch(field -> {
            String key = field.getKey();
            return patch.has(key) && !canReuseConnection(field) && !TRANSFER_SETTINGS.contains(key)
                    && !McpOutputSanitizer.isStorageCredential(field) && !patch.get(key).equals(current.path(key));
        });
        if (!changed) {
            return;
        }
        if (request.getType().isOAuthToken() && (!request.isReauthorized()
                || patch.path("accessToken").stringValue("").isBlank() || patch.path("refreshToken").stringValue("").isBlank())) {
            throw new InvalidArguments("更换连接设置需重新授权并显式提供新的访问令牌和刷新令牌", null,
                    List.of("fields.reauthorized", "parameters.accessToken", "parameters.refreshToken"), false);
        }
        for (var field : definitions) {
            String key = field.getKey();
            if ((McpOutputSanitizer.isStorageCredential(field) || key.equals("username"))
                    && !current.path(key).stringValue("").isBlank() && patch.path(key).stringValue("").isBlank()) {
                throw InvalidArguments.missing(List.of("parameters." + key));
            }
        }
    }

    private void applyDriverParameters(StorageTypeEnum storageType, StorageSourceAllParamDTO target, ObjectNode patch) {
        List<StorageSourceParamDef> definitions = StorageSourceContext.getStorageSourceParamListByType(storageType);
        Map<String, StorageSourceParamDef> allowedKeys = definitions.stream()
                .collect(Collectors.toMap(StorageSourceParamDef::getKey, field -> field));
        for (var entry : patch.properties()) {
            String key = entry.getKey();
            StorageSourceParamDef definition = allowedKeys.get(key);
            if (definition == null) {
                throw InvalidArguments.invalid("parameters." + key, "未知驱动参数");
            }
            McpOutputSanitizer.rejectMaskedInput(key, entry.getValue(), "parameters." + key,
                    McpOutputSanitizer.isStorageCredential(definition));
            if (entry.getValue().isNull()) {
                throw InvalidArguments.invalid("parameters." + key, "驱动参数不能为 null");
            }
        }
        storageFieldGuard.check(definitions, Set.copyOf(patch.propertyNames()));
        requestBinding.update(target, patch, "parameters");
    }

    private StorageSourceDTO requireExistingStorage(int storageId) {
        StorageSourceDTO dto = storageSourceQueryService.loadStoredDTO(storageId);
        if (dto == null || dto.getId() == null) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_FOUND);
        }
        return dto;
    }

    private static StorageTypeEnum resolveStorageType(String key) {
        return Arrays.stream(StorageTypeEnum.values())
                .filter(type -> type.getKey().equalsIgnoreCase(key))
                .findFirst()
                .orElseThrow(() -> new InvalidArguments("未知存储类型：" + key));
    }

}