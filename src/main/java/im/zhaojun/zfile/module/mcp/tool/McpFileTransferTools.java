package im.zhaojun.zfile.module.mcp.tool;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.mcp.McpInput;
import im.zhaojun.zfile.module.mcp.McpProtocolHandler.InvalidArguments;
import im.zhaojun.zfile.module.mcp.McpToolDefinition;
import im.zhaojun.zfile.module.mcp.McpUploadService;
import im.zhaojun.zfile.module.mcp.extension.McpToolContributor;
import im.zhaojun.zfile.module.storage.driver.StoragePath;
import im.zhaojun.zfile.module.storage.model.request.operator.UploadConflictCheckRequest;
import im.zhaojun.zfile.module.storage.service.FileContentService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.ObjectNode;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;

import static im.zhaojun.zfile.module.mcp.McpInput.*;
import static im.zhaojun.zfile.module.mcp.McpScope.FILE_READ;
import static im.zhaojun.zfile.module.mcp.McpScope.FILE_WRITE;
import static im.zhaojun.zfile.module.mcp.tool.McpFileTools.*;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.*;
import static im.zhaojun.zfile.module.storage.service.FileContentService.MAX_CHUNK_BYTES;

@Component
@RequiredArgsConstructor
class McpFileTransferTools implements McpToolContributor {

    private static final int DEFAULT_DOWNLOAD_BYTES = 64 * 1024;

    private static final McpInput CHECK_ITEM = input()
            .nonBlankString("id", "条目标识，省略时使用从 0 开始的原始序号字符串")
            .nonBlankString("path", "上传目录，默认 /")
            .nonBlankString("name", "待上传文件名")
            .required("name");

    private final FileContentService files;

    private final McpUploadService uploads;

    private final McpRequestBinding binding;

    @Override
    public List<McpToolDefinition> tools() {
        return List.of(
                readTool("file_download", "按字节下载文件，返回 dataBase64、bytesRead、nextOffset、eof。逐块解码后拼接，直到 eof=true",
                        FILE_READ, storagePathInput()
                                .longInt("offset", "起始字节偏移，默认 0", 0, Long.MAX_VALUE)
                                .integer("maxBytes", "原始字节数上限，默认 65536，最多 1048576", 1, MAX_CHUNK_BYTES)
                                .required("storageKey", "path"),
                        this::download),
                writeTool("file_upload_check", "批量预检远端和同批重名，按目录返回冲突、建议名和可写状态。不占用文件名，不代表拥有覆盖权限",
                        FILE_WRITE, input()
                                .nonBlankString("storageKey", null)
                                .string("password", "默认目录密码")
                                .mapOfStrings("pathPasswordMap", "按目录提供密码，优先于默认密码")
                                .objectArray("items", "待上传的文件，至少一项", CHECK_ITEM)
                                .required("storageKey", "items"),
                        this::checkUploads),
                destructiveWriteTool("file_upload", "上传不超过 1 MiB 的二进制文件，空字符串创建空文件。更大的文件请用 zfile_file_upload_start",
                        FILE_WRITE, uploadInput()
                                .string("dataBase64", "文件内容，标准 Base64，不含 data URL 前缀")
                                .required("dataBase64"),
                        args -> uploads.upload(uploadRequest(args, binding), decode(args))),
                writeTool("file_upload_start", "发起分块上传，返回 uploadId、nextOffset、maxChunkBytes、expiresAt（Unix 毫秒）。仅当前密钥可续传，服务器重启后失效",
                        FILE_WRITE, uploadInput()
                                .longInt("size", "文件总字节数，受站点单文件上传大小限制", 0, Long.MAX_VALUE)
                                .required("size"),
                        args -> uploads.start(uploadRequest(args, binding))),
                writeTool("file_upload_chunk", "追加一个分块，须按 nextOffset 顺序发送。响应丢失时先查询 zfile_file_upload_status",
                        FILE_WRITE, sessionInput()
                                .longInt("offset", "本块起始字节偏移，第一块传 0", 0, Long.MAX_VALUE)
                                .nonBlankString("dataBase64", "每块独立编码的标准 Base64，原始内容最多 1 MiB")
                                .required("offset", "dataBase64"),
                        args -> uploads.append(requireString(args, "uploadId"), args.get("offset").longValue(), decode(args))),
                writeTool("file_upload_status", "查询当前密钥的上传进度和过期时间，用 nextOffset 续传",
                        FILE_WRITE, sessionInput(), args -> uploads.status(requireString(args, "uploadId"))),
                destructiveWriteTool("file_upload_complete", "全部字节到齐后按创建会话时的目标和同名策略写入文件，返回最终文件名",
                        FILE_WRITE, sessionInput().string("password", "目录访问密码，受保护的目录须再次提供"),
                        args -> uploads.complete(requireString(args, "uploadId"), optionalString(args, "password", null))),
                destructiveWriteTool("file_upload_abort", "取消未完成的分块上传并清除暂存数据，保留目标目录下的原文件",
                        FILE_WRITE, sessionInput(), args -> {
                            uploads.abort(requireString(args, "uploadId"));
                            return ok();
                        }));
    }

    private Object checkUploads(ObjectNode args) {
        var request = binding.validated(args, UploadConflictCheckRequest.class);
        if (request.getPathPasswordMap() != null) {
            var passwords = new LinkedHashMap<String, String>();
            request.getPathPasswordMap().forEach((path, password) -> {
                if (path.isBlank() || passwords.put(directory(path), password) != null) {
                    throw new InvalidArguments("pathPasswordMap 中目录不能为空或重复");
                }
            });
            request.setPathPasswordMap(passwords);
        }
        var ids = new HashSet<String>();
        for (int i = 0; i < request.getItems().size(); i++) {
            var item = request.getItems().get(i);
            item.setPath(directory(item.getPath()));
            if (item.getId() == null) {
                item.setId(Integer.toString(i));
            }
            if (!ids.add(item.getId())) {
                throw new InvalidArguments("items 中的 id 不能重复，请勿与默认序号冲突");
            }
        }
        var results = files.checkUploadConflicts(request);
        for (var result : results) {
            if (result.getMessage() != null) {
                result.setMessage(ErrorCode.SYSTEM_ERROR.getCode().equals(result.getErrorCode())
                        ? ErrorCode.SYSTEM_ERROR.getMessage() : LogSanitizer.sanitizeAuditMessage(result.getMessage()));
            }
        }
        return results;
    }

    private static String directory(String path) {
        String normalized = StringUtils.trimEndSlashes(new StoragePath(path).value());
        return normalized.isEmpty() ? "/" : normalized;
    }

    private static McpInput sessionInput() {
        return input().nonBlankString("uploadId", "zfile_file_upload_start 返回的上传 ID").required("uploadId");
    }

    private Object download(ObjectNode args) throws Exception {
        long offset = args.has("offset") ? args.get("offset").longValue() : 0;
        int maxBytes = optionalInt(args, "maxBytes", DEFAULT_DOWNLOAD_BYTES);
        var data = new ByteArrayOutputStream();
        FileContentService.Block block;
        try (var encoded = Base64.getEncoder().wrap(data)) {
            block = files.readBlock(requireString(args, "storageKey"), requireString(args, "path"),
                    optionalString(args, "password", null), offset, maxBytes, encoded);
        }
        return JsonUtil.createObject().put("dataBase64", data.toString(StandardCharsets.US_ASCII))
                .put("offset", offset).put("bytesRead", block.bytesRead())
                .put("nextOffset", offset + block.bytesRead()).put("eof", block.eof());
    }

    private static byte[] decode(ObjectNode args) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(args.get("dataBase64").stringValue());
        } catch (IllegalArgumentException e) {
            throw new InvalidArguments("dataBase64 不是有效的标准 Base64", e);
        }
        if (bytes.length > MAX_CHUNK_BYTES) {
            throw new InvalidArguments("单次上传内容超过 1 MiB，请分块上传");
        }
        return bytes;
    }

}