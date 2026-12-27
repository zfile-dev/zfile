package im.zhaojun.zfile.module.mcp.tool;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import tools.jackson.databind.node.ObjectNode;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

final class McpMediaHeader {

    private McpMediaHeader() {
    }

    static ObjectNode parse(byte[] bytes) {
        var b = ByteBuffer.wrap(bytes);
        if (bytes.length < 12) {
            throw unsupported();
        }
        var info = JsonUtil.createObject();
        if (tag(b, 0).equals("RIFF") && tag(b, 8).equals("WAVE")) {
            b.order(ByteOrder.LITTLE_ENDIAN);
            long rate = 0;
            for (int i = 12; i <= bytes.length - 8;) {
                long size = Integer.toUnsignedLong(b.getInt(i + 4));
                if (tag(b, i).equals("fmt ") && size >= 16 && i <= bytes.length - 24) {
                    info.put("format", "wav").put("channels", Short.toUnsignedInt(b.getShort(i + 10)))
                            .put("sampleRate", b.getInt(i + 12)).put("bitsPerSample", Short.toUnsignedInt(b.getShort(i + 22)));
                    rate = Integer.toUnsignedLong(b.getInt(i + 16));
                }
                if (tag(b, i).equals("data") && rate > 0) {
                    return info.put("durationSeconds", (double) size / rate);
                }
                if (size > bytes.length - i - 8) {
                    break;
                }
                i += 8 + (int) size + (int) (size % 2);
            }
        } else if (tag(b, 0).equals("fLaC") && bytes.length >= 42 && (bytes[4] & 127) == 0) {
            long stream = b.getLong(18);
            long rate = stream >>> 44;
            if (rate > 0) {
                info.put("format", "flac").put("sampleRate", rate).put("channels", 1 + ((stream >>> 41) & 7))
                        .put("bitsPerSample", 1 + ((stream >>> 36) & 31));
                long samples = stream & 0xfffffffffL;
                if (samples > 0) {
                    info.put("durationSeconds", (double) samples / rate);
                }
                return info;
            }
        } else if (tag(b, 4).equals("ftyp")) {
            info.put("format", "mp4").put("majorBrand", tag(b, 8).strip());
            movie(b, info, 0);
            return info.put("partial", !info.has("durationSeconds"));
        } else {
            int i = 0;
            if (tag(b, 0).startsWith("ID3")) {
                i = 10 + ((bytes[6] & 127) << 21) + ((bytes[7] & 127) << 14)
                        + ((bytes[8] & 127) << 7) + (bytes[9] & 127);
            }
            if (i <= bytes.length - 4 && (b.getInt(i) & 0xfffe0000) == 0xfffa0000) {
                int index = (bytes[i + 2] >> 2) & 3;
                int bitrate = (bytes[i + 2] & 255) >>> 4;
                if (index < 3 && bitrate > 0 && bitrate < 15) {
                    int[] rates = {44100, 48000, 32000};
                    int[] kbps = {0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320};
                    return info.put("format", "mp3").put("sampleRate", rates[index])
                            .put("channels", (bytes[i + 3] & 192) == 192 ? 1 : 2).put("firstFrameKbps", kbps[bitrate]);
                }
            }
        }
        throw unsupported();
    }

    // 只遍历 moov/trak 容器。mdat 可能大于整个读取窗口，不能按声明长度分配内存。
    private static void movie(ByteBuffer b, ObjectNode info, int level) {
        for (int i = 0; i <= b.limit() - 8;) {
            long size = Integer.toUnsignedLong(b.getInt(i));
            int header = size == 1 ? 16 : 8;
            if (header == 16 && i <= b.limit() - 16) {
                size = b.getLong(i + 8);
            }
            if (size < header || i > b.limit() - header) {
                return;
            }
            int length = (int) Math.min(size, b.limit() - i) - header;
            var data = b.slice(i + header, length);
            String type = tag(b, i + 4);
            if (level == 0 && type.equals("moov") || level == 1 && type.equals("trak")) {
                movie(data, info, level + 1);
            } else if (level == 1 && type.equals("mvhd") && length >= 20) {
                boolean extended = data.get(0) == 1;
                if (!extended || length >= 32) {
                    long scale = Integer.toUnsignedLong(data.getInt(extended ? 20 : 12));
                    long duration = extended ? data.getLong(24) : Integer.toUnsignedLong(data.getInt(16));
                    if (scale > 0 && duration >= 0 && (extended || duration != 0xffffffffL)) {
                        info.put("durationSeconds", (double) duration / scale);
                    }
                }
            } else if (level == 2 && type.equals("tkhd") && length >= 84) {
                int pos = data.get(0) == 1 ? 88 : 76;
                if (length >= pos + 8 && data.getInt(pos) > 0) {
                    info.put("width", data.getInt(pos) >>> 16).put("height", data.getInt(pos + 4) >>> 16);
                }
            }
            i += length + header;
        }
    }

    private static String tag(ByteBuffer b, int offset) {
        return new String(b.array(), b.arrayOffset() + offset, 4, StandardCharsets.US_ASCII);
    }

    private static BizException unsupported() {
        return new BizException(ErrorCode.BIZ_BAD_REQUEST, "不支持的媒体格式或文件头不完整");
    }

}