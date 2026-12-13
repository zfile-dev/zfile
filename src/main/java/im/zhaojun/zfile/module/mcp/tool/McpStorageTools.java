package im.zhaojun.zfile.module.mcp.tool;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.mcp.McpInput;
import im.zhaojun.zfile.module.mcp.McpOutputSanitizer;
import im.zhaojun.zfile.module.mcp.McpProtocolHandler.InvalidArguments;
import im.zhaojun.zfile.module.mcp.McpToolDefinition;
import im.zhaojun.zfile.module.mcp.extension.McpStorageFieldGuard;
import im.zhaojun.zfile.module.mcp.extension.McpToolContributor;
import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.convert.StorageSourceConvert;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceParamDef;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceAllParamDTO;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceDTO;
import im.zhaojun.zfile.module.storage.model.enums.StorageParamTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.request.base.PatchStorageSourceFields;
import im.zhaojun.zfile.module.storage.model.request.base.SaveStorageSourceRequest;
import im.zhaojun.zfile.module.storage.service.StorageConnectionTestService;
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

    private static final List<String> STORAGE_TYPE_KEYS = Arrays.stream(StorageTypeEnum.values())
            .map(StorageTypeEnum::getKey)
            .toList();

    private static final McpInput STORAGE_FIELDS_INPUT = input()
            .choice("type", "存储源类型 key（创建时必填）", STORAGE_TYPE_KEYS)
            .nonBlankString("name", "存储源显示名称")
            .nonBlankString("key", "存储源访问别名（URL 路径标识）")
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

    private final McpStorageFieldGuard storageFieldGuard;

    private final McpRequestBinding requestBinding;

    @Override
    public List<McpToolDefinition> tools() {
        McpInput storageIdInput = input()
                .integer("storageId", "存储源 ID", 1, Integer.MAX_VALUE)
                .required("storageId");
        return List.of(
                readTool("storage_types", "列出全部存储驱动类型，指定 type 时返回该驱动的参数定义列表",
                        ADMIN_READ, input().choice("type", "可选：驱动类型 key，传入时返回该驱动全部参数定义", STORAGE_TYPE_KEYS),
                        this::listStorageTypes),
                readTool("storage_list", "列出全部存储源摘要信息",
                        ADMIN_READ, input(), this::listStorages),
                readTool("storage_get", "查看指定存储源基本属性与脱敏后的驱动参数",
                        ADMIN_READ, storageIdInput, this::getStorage),
                writeTool("storage_save", "创建或局部更新存储源。fields 为基本属性，parameters 为驱动参数（建议先调 zfile_storage_types 查看驱动参数定义）",
                        ADMIN_WRITE, input()
                                .integer("storageId", "可选：编辑已有存储源时传入 ID，省略表示新建", 1, Integer.MAX_VALUE)
                                .object("fields", "存储源基本属性（新建时至少包含 type、name、key）", STORAGE_FIELDS_INPUT)
                                .openObject("parameters", "驱动专属参数对象，键名需匹配该驱动的参数定义")
                                .requireNonEmpty(),
                        this::saveStorage),
                writeTool("storage_toggle", "启用或停用指定存储源",
                        ADMIN_WRITE, input()
                                .integer("storageId", "存储源 ID", 1, Integer.MAX_VALUE)
                                .bool("enable", "true 为启用，false 为停用")
                                .required("storageId", "enable"),
                        this::toggleStorage),
                destructiveWriteTool("storage_delete", "删除指定存储源及其附属规则与权限配置",
                        ADMIN_WRITE, storageIdInput, this::deleteStorage),
                writeTool("storage_test", "测试存储源连接。saved 模式使用 storageId；draft 模式使用 type 和 parameters",
                        ADMIN_WRITE, input()
                                .choice("mode", "测试配置来源", "saved", "draft")
                                .integer("storageId", "仅 saved 模式必填：已保存的存储源 ID", 1, Integer.MAX_VALUE)
                                .choice("type", "仅 draft 模式必填：驱动类型 key", STORAGE_TYPE_KEYS)
                                .openObject("parameters", "仅 draft 模式必填：驱动连接参数")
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
        return storageSourceConvert.entityToAdminResultList(storageSourceService.findAllOrderByOrderNum());
    }

    private Object getStorage(ObjectNode arguments) {
        StorageSourceDTO dto = requireExistingStorage(requireInt(arguments, "storageId"));
        ObjectNode result = (ObjectNode) JsonUtil.toJsonNode(dto);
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

        ObjectNode fieldsNode = optionalObject(arguments, "fields");
        if (fieldsNode != null && !fieldsNode.isEmpty()) {
            applyBaseFields(request, fieldsNode);
        }
        if (request.getType() == null) {
            throw new InvalidArguments("缺少参数 fields.type");
        }
        StorageSourceAllParamDTO parameters = request.getStorageSourceAllParam();
        if (!isUpdate) {
            storageSourceConfigService.applyDefaultValues(request.getType(), parameters);
        }
        ObjectNode parameterPatch = optionalObject(arguments, "parameters");
        if (parameterPatch != null && !parameterPatch.isEmpty()) {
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
        if ("saved".equals(requireString(arguments, "mode"))) {
            rejectUnexpectedFields(arguments, "mode", "storageId");
            StorageSourceDTO existing = requireExistingStorage(requireInt(arguments, "storageId"));
            return storageConnectionTestService.testConnectionForEdit(
                    existing.getId(), existing.getType(), existing.getStorageSourceAllParam());
        }
        rejectUnexpectedFields(arguments, "mode", "type", "parameters");
        StorageTypeEnum storageType = resolveStorageType(requireString(arguments, "type"));
        ObjectNode parameterPatch = requireObject(arguments, "parameters");
        StorageSourceAllParamDTO parameters = new StorageSourceAllParamDTO();
        applyDriverParameters(storageType, parameters, parameterPatch);
        return storageConnectionTestService.testConnection(storageType, parameters);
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

    private void applyDriverParameters(StorageTypeEnum storageType, StorageSourceAllParamDTO target, ObjectNode patch) {
        List<StorageSourceParamDef> definitions = StorageSourceContext.getStorageSourceParamListByType(storageType);
        Map<String, StorageSourceParamDef> allowedKeys = definitions.stream()
                .collect(Collectors.toMap(StorageSourceParamDef::getKey, field -> field));
        for (var entry : patch.properties()) {
            String key = entry.getKey();
            StorageSourceParamDef definition = allowedKeys.get(key);
            if (definition == null) {
                throw new InvalidArguments("未知驱动参数 parameters." + key);
            }
            McpOutputSanitizer.rejectMaskedInput(key, entry.getValue(), "parameters." + key,
                    definition.getType() == StorageParamTypeEnum.PASSWORD);
            if (entry.getValue().isNull()) {
                throw new InvalidArguments("参数 parameters." + key + " 不能为 null");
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