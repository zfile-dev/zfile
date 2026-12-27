package im.zhaojun.zfile.module.mcp.tool;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.mcp.McpErrors;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.link.model.request.BatchGenerateLinkRequest;
import im.zhaojun.zfile.module.link.service.FileLinkCreationService;
import im.zhaojun.zfile.module.mcp.McpExecutionContext;
import im.zhaojun.zfile.module.mcp.McpInput;
import im.zhaojun.zfile.module.mcp.McpProtocolHandler.InvalidArguments;
import im.zhaojun.zfile.module.mcp.McpToolDefinition;
import im.zhaojun.zfile.module.mcp.McpToolResult;
import im.zhaojun.zfile.module.mcp.extension.McpToolContributor;
import im.zhaojun.zfile.module.share.model.request.CreateShareLinkRequest;
import im.zhaojun.zfile.module.share.service.ShareCreationService;
import im.zhaojun.zfile.module.share.util.ShareLinkFormatUtils;
import im.zhaojun.zfile.module.storage.convert.StorageSourceConvert;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.UploadConflictStrategyEnum;
import im.zhaojun.zfile.module.storage.model.request.operator.BatchDeleteRequest;
import im.zhaojun.zfile.module.storage.model.request.operator.BatchMoveOrCopyFileRequest;
import im.zhaojun.zfile.module.storage.model.request.operator.NewFolderRequest;
import im.zhaojun.zfile.module.storage.model.request.operator.RenameFileRequest;
import im.zhaojun.zfile.module.storage.model.request.operator.RenameFolderRequest;
import im.zhaojun.zfile.module.storage.model.request.operator.UploadFileRequest;
import im.zhaojun.zfile.module.storage.model.result.operator.BatchOperatorResult;
import im.zhaojun.zfile.module.storage.service.FileOperatorService;
import im.zhaojun.zfile.module.storage.service.FileTextService;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.service.query.FileQueryAppService;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseItemAppRequest;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseListAppRequest;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseSceneTypeEnum;
import im.zhaojun.zfile.module.storage.service.upload.UploadConflictStrategyContext;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static im.zhaojun.zfile.module.mcp.McpInput.input;
import static im.zhaojun.zfile.module.mcp.McpInput.optionalInt;
import static im.zhaojun.zfile.module.mcp.McpInput.optionalString;
import static im.zhaojun.zfile.module.mcp.McpInput.rejectUnexpectedFields;
import static im.zhaojun.zfile.module.mcp.McpInput.requireString;
import static im.zhaojun.zfile.module.mcp.McpInput.titled;
import static im.zhaojun.zfile.module.mcp.McpScope.FILE_READ;
import static im.zhaojun.zfile.module.mcp.McpScope.FILE_WRITE;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.destructiveWriteTool;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.ok;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.pageResult;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.readTool;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.writeTool;

/**
 * 前台文件浏览、文本读写、目录操作、分享及链接生成工具。
 */
@Component
@RequiredArgsConstructor
class McpFileTools implements McpToolContributor {

    static final List<String> FILE_FIELDS = List.of("name", "displayName", "path", "fullPath", "size", "time", "type",
            "url", "downloadUrl", "thumbnailUrl", "passwordProtected", "favorited", "favoriteId");

    private static final String BATCH_OUTCOME = "。返回 successCount、failCount、partialFailure 和逐项结果 items，全部失败时 isError 为 true";

    private static final McpInput DELETE_ITEM_INPUT = titled("deleteItem")
            .nonBlankString("path", "条目所在父目录路径")
            .nonBlankString("name", null)
            .choice("type", null, "FILE", "FOLDER")
            .string("password", "删除文件时所在目录的访问密码")
            .string("parentPathPassword", "删除目录时父目录的访问密码")
            .string("sourceFolderPassword", "删除目录时该目录自身的访问密码")
            .required("path", "name", "type");

    private static final McpInput SHARE_ENTRY_INPUT = titled("shareEntry")
            .nonBlankString("name", "要分享的文件或目录名称")
            .choice("type", null, "FILE", "FOLDER")
            .required("name", "type");

    static final McpInput SHARE_PERMISSION_INPUT = titled("sharePermission")
            .bool("preview", null)
            .bool("download", null)
            .bool("batchDownload", "是否允许批量下载，要求 download=true")
            .bool("packageDownload", "是否允许打包下载，要求 download=true")
            .required("preview", "download", "batchDownload", "packageDownload");

    private static final McpInput MOVE_OR_COPY_INPUT = input()
            .choice("fileType", "同批类型一致", "FILE", "FOLDER")
            .nonBlankString("storageKey", null)
            .string("path", "源目录路径")
            .string("targetPath", "目标目录路径")
            .choice("conflictStrategy", "同名时 fail 报错，overwrite 覆盖目标", "fail", "overwrite")
            .stringArray("nameList", "源名称列表，与 targetNameList 按索引一一对应")
            .stringArray("targetNameList", "目标名称列表，长度必须与 nameList 一致")
            .string("srcPathPassword", "源目录访问密码")
            .string("sourceFolderPassword", "单个源文件夹自身的访问密码")
            .stringArray("sourceFolderPasswordList", "多个源文件夹各自的访问密码列表")
            .string("targetPathPassword", "目标目录访问密码")
            .required("fileType", "storageKey", "path", "targetPath", "nameList", "targetNameList", "conflictStrategy");

    private final FileQueryAppService fileQueryAppService;

    private final StorageSourceService storageSourceService;

    private final StorageSourceConvert storageSourceConvert;

    private final FileOperatorService fileOperatorService;

    private final FileTextService fileTextService;

    private final FileLinkCreationService fileLinkCreationService;

    private final ShareCreationService shareCreationService;

    private final SystemConfigService systemConfigService;

    private final McpRequestBinding requestBinding;

    @Override
    public List<McpToolDefinition> tools() {
        return List.of(
                readTool("file_list", "省略 storageKey 列出可用存储源。浏览目录时按类型筛选、排序后分页，hasMore 为 true 时用 nextOffset 继续",
                        FILE_READ, storagePathInput()
                                .choice("fileType", "仅返回文件或目录，省略返回全部", "FILE", "FOLDER")
                                .choice("orderBy", "排序字段，默认 name，沿用站点目录优先设置", "name", "size", "time")
                                .choice("orderDirection", "排序方向，默认 asc", "asc", "desc")
                                .choiceArray("fields", "仅返回指定条目字段，省略返回完整信息", FILE_FIELDS)
                                .integer("offset", "偏移量，默认 0", 0, Integer.MAX_VALUE)
                                .integer("limit", "返回条数，默认 200，上限 500", 1, 500),
                        this::listFiles),
                readTool("file_info", "读取指定文件的元信息与访问地址",
                        FILE_READ, storagePathInput().choiceArray("fields", null, FILE_FIELDS).required("storageKey", "path"),
                        args -> fileInfo(args, requireString(args, "path"))),
                readTool("file_info_batch", "同源文件按顺序返回 data 或 error，默认仅名称、类型、大小、时间",
                        FILE_READ, input().nonBlankString("storageKey", null)
                                .stringArray("paths", "相对授权根的文件路径").itemLimit("paths", 32)
                                .string("password", "共用目录密码")
                                .choiceArray("fields", null, FILE_FIELDS)
                                .required("storageKey", "paths"), this::batchInfo),
                readTool("file_read_text", "分段读取 UTF-8，使用 nextOffset 续读至 eof。指定行号时仅支持整文件不超过 maxBytes",
                        FILE_READ, storagePathInput()
                                .longInt("offset", "字节偏移，与行号互斥", 0, Long.MAX_VALUE)
                                .integer("maxBytes", "默认 16384", 4, FileTextService.MAX_BYTES)
                                .integer("startLine", "默认 1", 1, Integer.MAX_VALUE)
                                .integer("maxLines", null, 1, Integer.MAX_VALUE)
                                .required("storageKey", "path"),
                        this::readTextFile),
                destructiveWriteTool("file_write_text", "在指定目录写入 UTF-8 文本文件，须指定同名策略",
                        FILE_WRITE, uploadInput()
                                .string("text", "UTF-8 文本内容，最大 1 MB")
                                .required("text"),
                        this::writeTextFile),
                writeTool("file_mkdir", "在指定目录创建新文件夹",
                        FILE_WRITE, storagePathInput()
                                .nonBlankString("name", "新目录名称")
                                .required("storageKey", "name"),
                        this::createDirectory),
                destructiveWriteTool("file_rename", "重命名文件或目录，须指定同名策略",
                        FILE_WRITE, storagePathInput()
                                .choice("fileType", null, "FILE", "FOLDER")
                                .nonBlankString("name", null)
                                .nonBlankString("newName", null)
                                .choice("conflictStrategy", "同名时 fail 报错，overwrite 覆盖目标", "fail", "overwrite")
                                .string("parentPathPassword", "重命名目录时的父目录密码")
                                .string("sourceFolderPassword", "重命名目录时的源目录自身密码")
                                .required("storageKey", "fileType", "name", "newName", "conflictStrategy"),
                        this::renameEntry),
                destructiveWriteTool("file_move", "在同一存储源内批量移动文件或目录，须指定同名策略" + BATCH_OUTCOME,
                        FILE_WRITE, MOVE_OR_COPY_INPUT, arguments -> moveOrCopy(arguments, "move")),
                destructiveWriteTool("file_copy", "在同一存储源内批量复制文件或目录，须指定同名策略" + BATCH_OUTCOME,
                        FILE_WRITE, MOVE_OR_COPY_INPUT, arguments -> moveOrCopy(arguments, "copy")),
                destructiveWriteTool("file_delete", "批量删除指定存储源中的文件或目录" + BATCH_OUTCOME,
                        FILE_WRITE, input()
                                .nonBlankString("storageKey", null)
                                .objectArray("deleteItems", "要删除的条目列表", DELETE_ITEM_INPUT)
                                .required("storageKey", "deleteItems"),
                        this::deleteEntries),
                writeTool("file_share_create", "为指定路径下的文件或目录创建分享链接并返回访问地址与提取码",
                        FILE_WRITE, input()
                                .nonBlankString("storageKey", null)
                                .nonBlankString("sharePath", "分享条目所在的父目录路径")
                                .objectArray("shareEntries", "分享条目列表", SHARE_ENTRY_INPUT)
                                .choice("shareType", null, "FILE", "FOLDER", "MULTIPLE")
                                .string("shareKey", "可选：自定义分享 key")
                                .string("password", "可选：自定义提取码")
                                .string("expireDate", "ISO 8601 时间，缺少时区按 UTC+08:00，省略时跟随站点默认有效期")
                                .bool("permanent", "明确设为 true 表示永久分享，与 expireDate 互斥")
                                .object("permission", "可选：分享权限配置", SHARE_PERMISSION_INPUT)
                                .bool("ignoreFolderPassword", "可选：是否忽略分享范围内的目录密码")
                                .required("storageKey", "sharePath", "shareEntries", "shareType"),
                        this::createShare),
                writeTool("file_link_create", "批量生成路径直链（无独立有效期，不传 expireTime 和 customKey）或短链",
                        FILE_WRITE, input()
                                .choice("type", "链接类型：direct 路径直链，short 短链", "direct", "short")
                                .nonBlankString("storageKey", null)
                                .stringArray("paths", null)
                                .longInt("expireTime", "仅短链必填，使用 zfile_config_get 的 link 分组中 linkExpireTimes 的 seconds，-1 表示永久", -1L, Long.MAX_VALUE)
                                .string("customKey", "可选：自定义短链 key（仅单路径短链支持）")
                                .required("type", "storageKey", "paths"),
                        this::createLinks));
    }

    static McpInput storagePathInput() {
        return input()
                .nonBlankString("storageKey", null)
                .string("path", "目录或文件路径，默认 /")
                .string("password", "目录访问密码（有密码保护时传入）");
    }

    static McpInput uploadInput() {
        return storagePathInput()
                .nonBlankString("name", null)
                .choice("conflictStrategy", "同名时 fail 报错，overwrite 覆盖，rename 自动改名，skip 跳过", "fail", "overwrite", "rename", "skip")
                .required("storageKey", "name", "conflictStrategy");
    }

    private Object listFiles(ObjectNode arguments) throws Exception {
        int offset = optionalInt(arguments, "offset", 0);
        int limit = optionalInt(arguments, "limit", 200);
        List<?> items;
        int total;
        if (!arguments.has("storageKey")) {
            rejectUnexpectedFields(arguments, "offset", "limit");
            Integer userId = ZFileAuthUtil.getCurrentUserId();
            var visible = storageSourceService.findAllEnableOrderByOrderNum(userId);
            var permitted = McpExecutionContext.permittedStorageIds();
            if (permitted != null) {
                visible = visible.stream().filter(s -> permitted.contains(s.getId())).toList();
            }
            var sources = storageSourceConvert.entityToResultList(visible);
            if (!UserConstant.ADMIN_ID.equals(userId)) {
                sources.forEach(source -> source.setId(null));
            }
            total = sources.size();
            int start = Math.min(offset, total);
            items = sources.subList(start, start + Math.min(total - start, limit));
        } else {
            String path = optionalString(arguments, "path", "/");
            FileUtils.checkPathSecurity(path);
            var type = arguments.has("fileType") ? FileTypeEnum.valueOf(requireString(arguments, "fileType")) : null;
            var page = fileQueryAppService.list(BrowseListAppRequest.builder()
                    .sceneType(BrowseSceneTypeEnum.NORMAL)
                    .storageKey(requireString(arguments, "storageKey"))
                    .path(path)
                    .folderPassword(optionalString(arguments, "password", null))
                    .foldersOnly(type == FileTypeEnum.FOLDER)
                    .orderBy(optionalString(arguments, "orderBy", "name"))
                    .orderDirection(optionalString(arguments, "orderDirection", "asc"))
                    .page(new BrowseListAppRequest.Page(offset, limit, type))
                    .rewriteFileUrl(needsUrls(arguments))
                    .build());
            items = page.getFiles();
            total = page.getTotal();
        }
        int nextOffset = offset + items.size();
        var result = pageResult(selectFields(arguments, items), total, nextOffset < total);
        if (nextOffset < total) {
            result.put("nextOffset", nextOffset);
        }
        return result;
    }

    static List<?> selectFields(ObjectNode arguments, List<?> items) {
        if (!arguments.has("fields")) {
            return items;
        }
        var fields = arguments.get("fields").valueStream().map(node -> node.stringValue()).toList();
        return items.stream().map(item -> {
            var row = (ObjectNode) JsonUtil.toJsonNode(item);
            row.retain(fields);
            return row;
        }).toList();
    }

    private McpToolResult batchInfo(ObjectNode args) throws InterruptedException {
        var rows = JsonUtil.createArray();
        if (!args.has("fields")) {
            args = args.deepCopy();
            args.putArray("fields").add("name").add("type").add("size").add("time");
        }
        int successes = 0;
        // 顺序执行，复用当前用户和访问根上下文，不向驱动并发放大请求。
        for (var item : args.get("paths")) {
            var row = rows.addObject().put("path", item.stringValue());
            try {
                if (item.stringValue().isBlank()) {
                    throw InvalidArguments.invalid("paths[" + (rows.size() - 1) + "]", "路径不能为空");
                }
                row.set("data", fileInfo(args, item.stringValue()));
                row.put("success", true);
                successes++;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw e;
            } catch (Exception e) {
                row.put("success", false).set("error", McpErrors.from(e, "password"));
            }
        }
        return batchResult(rows, successes);
    }

    private static boolean needsUrls(ObjectNode args) {
        return !args.has("fields") || args.get("fields").valueStream().anyMatch(field ->
                switch (field.stringValue()) {
                    case "url", "downloadUrl", "thumbnailUrl" -> true;
                    default -> false;
                });
    }

    private ObjectNode fileInfo(ObjectNode arguments, String path) throws Exception {
        FileUtils.checkPathSecurity(path);
        var item = fileQueryAppService.getItem(BrowseItemAppRequest.builder()
                .sceneType(BrowseSceneTypeEnum.NORMAL)
                .storageKey(requireString(arguments, "storageKey"))
                .path(path)
                .folderPassword(optionalString(arguments, "password", null))
                .verifyParentFolderPassword(true)
                .rewriteFileUrl(needsUrls(arguments))
                .build()).getFileItem();
        if (item == null) {
            throw new BizException(ErrorCode.BIZ_FILE_NOT_EXIST);
        }
        var row = (ObjectNode) JsonUtil.toJsonNode(item);
        row.properties().removeIf(entry -> entry.getValue().isNull());
        McpToolFactory.project(arguments, row);
        return row;
    }

    private Object readTextFile(ObjectNode arguments) throws Exception {
        if (!arguments.has("startLine") && !arguments.has("maxLines")) {
            return fileTextService.readChunk(requireString(arguments, "storageKey"), requireString(arguments, "path"),
                    optionalString(arguments, "password", null), arguments.path("offset").asLong(0),
                    optionalInt(arguments, "maxBytes", 16384));
        }
        if (arguments.has("offset")) {
            throw InvalidArguments.invalid("offset", "offset 与行号互斥");
        }
        return Map.of("text", fileTextService.read(
                requireString(arguments, "storageKey"),
                requireString(arguments, "path"),
                optionalString(arguments, "password", null),
                optionalInt(arguments, "maxBytes", 16384),
                optionalInt(arguments, "startLine", 1),
                optionalInt(arguments, "maxLines", Integer.MAX_VALUE)));
    }

    private Object writeTextFile(ObjectNode arguments) throws Exception {
        return fileTextService.write(uploadRequest(arguments, requestBinding), arguments.get("text").stringValue());
    }

    static UploadFileRequest uploadRequest(ObjectNode arguments, McpRequestBinding binding) {
        ObjectNode upload = arguments.deepCopy().without(List.of("text", "dataBase64"));
        if ("fail".equals(requireString(arguments, "conflictStrategy"))) {
            upload.put("conflictStrategy", UploadConflictStrategyEnum.FAIL_ON_EXIST.getValue());
        }
        return binding.validated(upload, UploadFileRequest.class);
    }

    private Object createDirectory(ObjectNode arguments) {
        fileOperatorService.mkdir(requestBinding.validated(arguments, NewFolderRequest.class));
        return ok();
    }

    private Object renameEntry(ObjectNode arguments) {
        ObjectNode fields = arguments.deepCopy().without(List.of("fileType", "conflictStrategy"));
        try (var ignored = targetConflictScope(arguments)) {
            if ("FOLDER".equals(requireString(arguments, "fileType"))) {
                fileOperatorService.renameFolder(requestBinding.validated(fields, RenameFolderRequest.class));
            } else {
                fileOperatorService.rename(requestBinding.validated(fields, RenameFileRequest.class));
            }
        }
        return ok();
    }

    private Object moveOrCopy(ObjectNode arguments, String action) {
        ObjectNode payload = arguments.deepCopy().without(List.of("fileType", "conflictStrategy"));
        BatchMoveOrCopyFileRequest request = requestBinding.validated(payload, BatchMoveOrCopyFileRequest.class);
        try (var ignored = targetConflictScope(arguments)) {
            return batchResult(fileOperatorService.moveFile(request, action, requireString(arguments, "fileType").toLowerCase(Locale.ROOT)));
        }
    }

    private static UploadConflictStrategyContext.Scope targetConflictScope(ObjectNode arguments) {
        return UploadConflictStrategyContext.use("overwrite".equals(requireString(arguments, "conflictStrategy"))
                ? UploadConflictStrategyEnum.OVERWRITE : UploadConflictStrategyEnum.FAIL_ON_EXIST);
    }

    private Object deleteEntries(ObjectNode arguments) {
        return batchResult(fileOperatorService.deleteFile(requestBinding.validated(arguments, BatchDeleteRequest.class)));
    }

    private static McpToolResult batchResult(List<BatchOperatorResult> items) {
        long successes = items.stream().filter(BatchOperatorResult::isSuccess).count();
        var rows = JsonUtil.toJsonNode(items);
        for (var item : rows) {
            if (!item.path("success").asBoolean()) {
                var row = (ObjectNode) item;
                row.set("error", McpErrors.detail(row.path("code").stringValue("ITEM_FAILED"),
                        row.path("message").stringValue("操作失败"), false));
                row.remove("message");
            }
        }
        return batchResult(rows, successes);
    }

    private static McpToolResult batchResult(JsonNode items, long successes) {
        long failures = items.size() - successes;
        var context = McpExecutionContext.current();
        if (context != null) {
            context.batch(new McpExecutionContext.BatchOutcome(successes, failures));
        }
        ObjectNode result = JsonUtil.createObject().put("successCount", successes).put("failCount", failures)
                .put("partialFailure", successes > 0 && failures > 0);
        result.set("items", items);
        return new McpToolResult(result, Set.of(), successes == 0);
    }

    private McpToolResult createShare(ObjectNode arguments) {
        CreateShareLinkRequest request = requestBinding.validated(arguments.deepCopy().without(List.of("expireDate", "permanent")), CreateShareLinkRequest.class);
        boolean permanent = arguments.path("permanent").asBoolean(false);
        if (arguments.has("expireDate")) {
            if (permanent) {
                throw new InvalidArguments("permanent=true 与 expireDate 互斥");
            }
            request.setExpireDate(parseExpiry(requireString(arguments, "expireDate")));
        } else if (!permanent) {
            var config = systemConfigService.getSystemConfig();
            var options = config.getShareExpireOptions();
            Integer minutes = config.getShareExpireDefault();
            if (options != null && !options.isEmpty() && (minutes == null || !options.contains(minutes))) {
                minutes = options.getFirst();
            }
            if (minutes != null && minutes > 0) {
                request.setExpireDate(new Date(System.currentTimeMillis() + minutes * 60_000L));
            } else if (minutes != null && minutes != -1) {
                throw new InvalidArguments("站点未指定有效的默认期限，请传入 expireDate 或 permanent=true");
            }
        }
        var created = shareCreationService.createShareLink(request);
        ObjectNode result = JsonUtil.createObject()
                .put("shareKey", created.getShareKey())
                .put("url", ShareLinkFormatUtils.buildShareUrl(systemConfigService.getRealFrontDomain(), created.getShareKey()))
                .put("password", request.getPassword())
                .put("ignoreFolderPassword", Boolean.TRUE.equals(created.getIgnoreFolderPassword()));
        result.set("expireDate", JsonUtil.toJsonNode(request.getExpireDate()));
        return new McpToolResult(result, Set.of("/password"));
    }

    private static Date parseExpiry(String value) {
        try {
            var parsed = DateTimeFormatter.ISO_DATE_TIME.parseBest(value.replace(' ', 'T'),
                    OffsetDateTime::from, LocalDateTime::from);
            return Date.from(parsed instanceof OffsetDateTime offset ? offset.toInstant()
                    : ((LocalDateTime) parsed).toInstant(ZoneOffset.ofHours(8)));
        } catch (DateTimeParseException e) {
            throw new InvalidArguments("expireDate 格式无效，请使用 ISO 8601 日期时间", e);
        }
    }

    private Object createLinks(ObjectNode arguments) {
        boolean direct = "direct".equals(requireString(arguments, "type"));
        ObjectNode payload = arguments.deepCopy().without("type");
        if (direct) {
            rejectUnexpectedFields(arguments, "type", "storageKey", "paths");
            // 共用的 REST 请求对象要求有效期非空，路径直链本身没有过期时间。
            payload.put("expireTime", -1L);
        } else if (!payload.has("expireTime") || payload.get("expireTime").longValue() == 0) {
            throw new InvalidArguments("短链必须指定有效的 expireTime（正整数秒数或 -1）");
        }
        BatchGenerateLinkRequest request = requestBinding.validated(payload, BatchGenerateLinkRequest.class);
        return direct ? fileLinkCreationService.generatorPathLink(request)
                : fileLinkCreationService.generatorShortLink(request);
    }

}