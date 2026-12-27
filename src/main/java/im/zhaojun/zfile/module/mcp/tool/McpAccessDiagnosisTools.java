package im.zhaojun.zfile.module.mcp.tool;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.mcp.McpErrors;
import im.zhaojun.zfile.module.mcp.McpToolDefinition;
import im.zhaojun.zfile.module.mcp.extension.McpToolContributor;
import im.zhaojun.zfile.module.storage.chain.FileContext;
import im.zhaojun.zfile.module.storage.chain.command.FileAccessPermissionVerifyCommand;
import im.zhaojun.zfile.module.storage.context.AccessRuleTrace;
import im.zhaojun.zfile.module.storage.context.StorageAccessScope;
import im.zhaojun.zfile.module.storage.extension.FileListAccessFilter;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.request.base.FileListRequest;
import im.zhaojun.zfile.module.storage.model.request.operator.UploadFileRequest;
import im.zhaojun.zfile.module.storage.service.FileContentService;
import im.zhaojun.zfile.module.storage.service.FileOperationPasswordCheckService;
import im.zhaojun.zfile.module.storage.service.StoragePermissionService;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
import im.zhaojun.zfile.module.user.context.UserExecutionContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;

import static im.zhaojun.zfile.module.mcp.McpInput.*;
import static im.zhaojun.zfile.module.mcp.McpScope.ADMIN_READ;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.readTool;

@Component
@RequiredArgsConstructor
class McpAccessDiagnosisTools implements McpToolContributor {

    private final FileContentService content;

    private final StorageSourceResolver storages;

    private final StoragePermissionService permissions;

    private final FileAccessPermissionVerifyCommand directoryAccess;

    private final FileOperationPasswordCheckService passwords;

    private final FileListAccessFilter accessFilter;

    @Override
    public List<McpToolDefinition> tools() {
        return List.of(readTool("user_access_diagnose", "按用户授权根检查访问权限，不判断存在性和同名冲突",
                ADMIN_READ, McpFileTools.storagePathInput().integer("userId", null, 1, Integer.MAX_VALUE)
                        .choice("operation", "list 传目录，下载、上传传完整文件路径", "list", "download", "upload")
                        .required("userId", "storageKey", "path", "operation"), this::diagnose));
    }

    private Object diagnose(ObjectNode args) {
        String path = requireString(args, "path");
        FileUtils.checkPathSecurity(path);
        String key = requireString(args, "storageKey");
        String password = optionalString(args, "password", null);
        String operation = requireString(args, "operation");
        return UserExecutionContext.runAs(requireInt(args, "userId"), () -> {
            var result = JsonUtil.createObject();
            var matches = AccessRuleTrace.collect(() -> {
                try (var ignored = StorageAccessScope.open()) {
                    switch (operation) {
                        case "download" -> content.resolveDownload(key, path, password);
                        case "upload" -> {
                            var request = new UploadFileRequest();
                            request.setStorageKey(key);
                            request.setPath(FileUtils.getParentPath(path));
                            request.setName(FileUtils.getName(path));
                            request.setPassword(password);
                            content.prepareUpload(request);
                        }
                        case "list" -> checkList(key, path, password);
                        default -> throw new IllegalArgumentException();
                    }
                    result.put("allowed", true);
                } catch (BizException e) {
                    if (e.getHttpStatus() >= 500 || e.getHttpStatus() == 429) {
                        throw e;
                    }
                    result.put("allowed", false).set("error", McpErrors.from(e, "password"));
                }
            });
            var rules = result.putArray("matchedRules");
            matches.forEach(hit -> rules.addObject().put("type", hit.type()).put("ruleId", hit.ruleId())
                    .put("decision", hit.decision()));
            return result;
        });
    }

    private void checkList(String key, String path, String password) {
        var storage = storages.getByStorageKey(key);
        if (storage == null) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_FOUND);
        }
        permissions.check(storage, FileOperatorTypeEnum.AVAILABLE);
        var request = new FileListRequest();
        request.setPath(StringUtils.concat(path));
        request.setStorageKey(key);
        var context = FileContext.builder().storageId(storage.getStorageId())
                .fileService(storage).fileListRequest(request).fileItemList(List.of()).build();
        directoryAccess.execute(context);
        passwords.verifyDirectoryPassword(storage, request.getPath(), password);
        accessFilter.execute(context);
    }

}