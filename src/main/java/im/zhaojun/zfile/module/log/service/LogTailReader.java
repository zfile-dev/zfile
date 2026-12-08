package im.zhaojun.zfile.module.log.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.model.LogContentResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 日志文件读取器，支持从末尾读取最近若干行和从偏移位置续读。
 *
 * <p>两种读取都只返回以换行结束的完整行，返回的下一次偏移紧跟在最后一个返回行之后：正在写入的半行留到下次读取，
 * 超过行数上限的行也留在偏移之后，续读时不会丢失。
 *
 * @author zhaojun
 */
@Slf4j
@Component
public class LogTailReader {

    private static final int CHUNK_SIZE = 64 * 1024;

    private static final int MAX_BYTES = 1024 * 1024; // 单次读取字节上限, 达到后即使行数不足也停止读取

    /**
     * 单次请求的行数上限。
     */
    private static final int MAX_LINES = 2000;

    /**
     * 从文件末尾读取指定行数
     *
     * @param   path
     *          文件路径
     *
     * @param   lines
     *          需要读取的行数，取值 1 到 {@value #MAX_LINES}，超出范围时报请求参数错误
     *
     * @return  日志内容结果
     */
    public LogContentResult tailLines(Path path, int lines) throws IOException {
        requireLineCount(lines);

        LogContentResult result = new LogContentResult();
        result.setFileKey(path.getFileName().toString());

        try (RandomAccessFile raf = new RandomAccessFile(path.toFile(), "r");
             FileChannel channel = raf.getChannel()) {

            long fileSize = channel.size();
            if (fileSize == 0) {
                result.setFromOffset(0L);
                result.setNextOffset(0L);
                result.setLines(Collections.emptyList());
                result.setHasMore(false);
                return result;
            }

            long pos = fileSize;
            List<byte[]> chunks = new ArrayList<>();
            int totalBytes = 0;
            int linesFound = 0;

            while (pos > 0 && linesFound <= lines && totalBytes < MAX_BYTES) {
                int readSize = (int) Math.min(CHUNK_SIZE, pos);
                pos -= readSize;

                ByteBuffer buffer = ByteBuffer.allocate(readSize);
                channel.position(pos);
                channel.read(buffer);
                buffer.flip();

                byte[] chunk = new byte[buffer.remaining()];
                buffer.get(chunk);
                chunks.add(0, chunk);
                totalBytes += chunk.length;

                for (byte b : chunk) {
                    if (b == '\n') {
                        linesFound++;
                    }
                }
            }

            byte[] combined = new byte[totalBytes];
            int offset = 0;
            for (byte[] chunk : chunks) {
                System.arraycopy(chunk, 0, combined, offset, chunk.length);
                offset += chunk.length;
            }

            int completeEnd = lastIndexOf(combined, combined.length, (byte) '\n') + 1;
            List<String> allLines = splitCompleteLines(combined, completeEnd);

            int startIndex = Math.max(0, allLines.size() - lines);
            List<String> resultLines = new ArrayList<>(allLines.subList(startIndex, allLines.size()));

            result.setFromOffset(pos);
            result.setNextOffset(pos + completeEnd);
            result.setLines(resultLines);
            result.setHasMore(pos > 0);

            return result;
        }
    }

    /**
     * 从指定偏移位置读取内容
     *
     * @param   path
     *          文件路径
     *
     * @param   offset
     *          起始偏移量，不能为负数
     *
     * @param   limitLines
     *          最大行数限制，取值 1 到 {@value #MAX_LINES}
     *
     * @return  日志内容结果，hasMore 表示偏移之后还有可读的完整行
     */
    public LogContentResult readFromOffset(Path path, long offset, int limitLines) throws IOException {
        if (offset < 0) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "日志偏移量不能为负数: " + offset);
        }
        requireLineCount(limitLines);

        LogContentResult result = new LogContentResult();
        result.setFileKey(path.getFileName().toString());

        try (RandomAccessFile raf = new RandomAccessFile(path.toFile(), "r");
             FileChannel channel = raf.getChannel()) {

            long fileSize = channel.size();

            // offset 超过文件长度说明文件被截断或轮转, 从头开始读取
            if (offset > fileSize) {
                offset = 0;
            }

            if (offset >= fileSize) {
                result.setFromOffset(offset);
                result.setNextOffset(fileSize);
                result.setLines(Collections.emptyList());
                result.setHasMore(false);
                return result;
            }

            byte[] bytes = readForward(channel, offset, fileSize, limitLines);

            List<String> lines = new ArrayList<>();
            int consumed = 0;
            for (int i = 0; i < bytes.length && lines.size() < limitLines; i++) {
                if (bytes[i] == '\n') {
                    lines.add(decodeLine(bytes, consumed, i));
                    consumed = i + 1;
                }
            }
            // 单行超过读取上限时没有完整的行可返回，整段按一行输出，否则偏移会停在原地
            if (lines.isEmpty() && bytes.length >= MAX_BYTES) {
                lines.add(decodeLine(bytes, 0, bytes.length));
                consumed = bytes.length;
            }

            boolean moreLinesRead = lastIndexOf(bytes, bytes.length, (byte) '\n') >= consumed;
            boolean fileNotFullyRead = offset + bytes.length < fileSize;

            result.setFromOffset(offset);
            result.setNextOffset(offset + consumed);
            result.setLines(lines);
            result.setHasMore(moreLinesRead || fileNotFullyRead);

            return result;
        }
    }

    /**
     * 获取文件大小
     *
     * @param   path
     *          文件路径
     *
     * @return  文件大小（字节）
     */
    public long getFileSize(Path path) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(path.toFile(), "r")) {
            return raf.length();
        }
    }

    private void requireLineCount(int lines) {
        if (lines < 1 || lines > MAX_LINES) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "日志行数须在 1 到 " + MAX_LINES + " 之间: " + lines);
        }
    }

    /**
     * 从 offset 起按块向后读取，读到 limitLines 个换行、文件末尾或字节上限时停止。
     */
    private byte[] readForward(FileChannel channel, long offset, long fileSize, int limitLines) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        long pos = offset;
        int newlines = 0;
        while (pos < fileSize && newlines < limitLines && output.size() < MAX_BYTES) {
            ByteBuffer buffer = ByteBuffer.allocate((int) Math.min(CHUNK_SIZE, fileSize - pos));
            int bytesRead = channel.read(buffer, pos);
            if (bytesRead <= 0) {
                break;
            }
            byte[] chunk = buffer.array();
            output.write(chunk, 0, bytesRead);
            pos += bytesRead;
            for (int i = 0; i < bytesRead; i++) {
                if (chunk[i] == '\n') {
                    newlines++;
                }
            }
        }
        return output.toByteArray();
    }

    /**
     * 按换行切分 bytes[0, end) 中的完整行，调用方保证 end 处于行尾之后。
     */
    private List<String> splitCompleteLines(byte[] bytes, int end) {
        List<String> lines = new ArrayList<>();
        int start = 0;
        for (int i = 0; i < end; i++) {
            if (bytes[i] == '\n') {
                lines.add(decodeLine(bytes, start, i));
                start = i + 1;
            }
        }
        return lines;
    }

    private String decodeLine(byte[] bytes, int start, int end) {
        if (end > start && bytes[end - 1] == '\r') {
            end--;
        }
        return new String(bytes, start, end - start, StandardCharsets.UTF_8);
    }

    private int lastIndexOf(byte[] bytes, int end, byte target) {
        for (int i = end - 1; i >= 0; i--) {
            if (bytes[i] == target) {
                return i;
            }
        }
        return -1;
    }

}