package im.zhaojun.zfile.module.mcp.tool;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.module.mcp.McpToolDefinition;
import im.zhaojun.zfile.module.mcp.extension.McpToolContributor;
import im.zhaojun.zfile.module.storage.service.FileContentService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.ObjectNode;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Locale;

import static im.zhaojun.zfile.module.mcp.McpInput.*;
import static im.zhaojun.zfile.module.mcp.McpScope.FILE_READ;
import static im.zhaojun.zfile.module.mcp.tool.McpFileTools.storagePathInput;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.readTool;

@Component
@RequiredArgsConstructor
class McpFileContentTools implements McpToolContributor {

    private final FileContentService files;

    @Override
    public List<McpToolDefinition> tools() {
        return List.of(
                readTool("file_document", "提取 DOCX、PPTX、ODT 正文，源文件最多 1 MiB",
                        FILE_READ, storagePathInput().integer("maxChars", "默认 8000", 1, 64000)
                                .required("storageKey", "path"), this::document),
                readTool("file_media_info", "读取 WAV、FLAC、MP3、MP4/M4A 文件头中的媒体参数",
                        FILE_READ, storagePathInput().required("storageKey", "path"), this::media));
    }

    private Object document(ObjectNode args) throws Exception {
        String format = FileUtils.getExtension(requireString(args, "path")).toLowerCase(Locale.ROOT);
        if (!List.of("docx", "pptx", "odt").contains(format)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "不支持的文档类型");
        }
        var output = new ByteArrayOutputStream();
        var block = files.readBlock(requireString(args, "storageKey"), requireString(args, "path"),
                optionalString(args, "password", null), 0, FileContentService.MAX_CHUNK_BYTES, output);
        if (!block.eof()) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "文档超过 1 MiB");
        }
        return McpDocumentText.extract(output.toByteArray(), format, optionalInt(args, "maxChars", 8000));
    }

    private Object media(ObjectNode args) throws Exception {
        var output = new ByteArrayOutputStream();
        files.readBlock(requireString(args, "storageKey"), requireString(args, "path"),
                optionalString(args, "password", null), 0, 256 * 1024, output);
        return McpMediaHeader.parse(output.toByteArray());
    }

}