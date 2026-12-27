package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.storage.model.request.operator.UploadFileRequest;
import im.zhaojun.zfile.module.storage.model.result.UploadConflictDecision;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.util.Map;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class FileTextService {

    public static final int MAX_BYTES = FileContentService.MAX_CHUNK_BYTES;

    private final FileContentService files;

    public Map<String, Object> readChunk(String key, String path, String password, long offset, int maxBytes) throws Exception {
        if (maxBytes < 4) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "maxBytes 至少为 4");
        }
        var output = new ByteArrayOutputStream();
        var block = files.readBlock(key, path, password, offset, maxBytes, output);
        var bytes = ByteBuffer.wrap(output.toByteArray());
        var chars = CharBuffer.allocate(bytes.remaining());
        // 非末块的半个码点留在输入中，下次从它的首字节重读。
        var status = StandardCharsets.UTF_8.newDecoder().decode(bytes, chars, block.eof());
        if (status.isError()) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "UTF-8 文本或字节偏移无效");
        }
        String text = chars.flip().toString();
        if (text.indexOf(0) >= 0) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "文件含 NUL 字节");
        }
        return Map.of("text", text, "offset", offset, "bytesRead", bytes.position(),
                "nextOffset", offset + bytes.position(), "eof", block.eof());
    }

    public String read(String key, String path, String folderPassword, int maxBytes, int startLine, int maxLines) throws Exception {
        if (maxBytes < 1 || maxBytes > MAX_BYTES || startLine < 1 || maxLines < 1) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "读取字节数或行数无效");
        }
        var file = files.resolveDownload(key, path, folderPassword);
        var text = new StringBuilder();
        file.storage().consumeDownloadStream(file.fullPath(), stream -> {
            byte[] bytes = stream.readNBytes(maxBytes + 1);
            if (bytes.length > maxBytes) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "文件超过 maxBytes");
            }
            for (byte value : bytes) {
                if (value == 0) {
                    throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "文件含 NUL 字节");
                }
            }
            try {
                text.append(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)));
            } catch (CharacterCodingException e) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "文件不是有效的 UTF-8 文本", e);
            }
        });
        if (startLine == 1 && maxLines == Integer.MAX_VALUE) {
            return text.toString();
        }
        return text.toString().lines().skip(startLine - 1L).limit(maxLines).collect(Collectors.joining("\n"));
    }

    public UploadConflictDecision write(UploadFileRequest request, String text) throws Exception {
        return files.writeText(request, text.getBytes(StandardCharsets.UTF_8));
    }

}