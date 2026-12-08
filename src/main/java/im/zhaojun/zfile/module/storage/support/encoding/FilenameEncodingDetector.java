package im.zhaojun.zfile.module.storage.support.encoding;

import im.zhaojun.zfile.core.util.ExceptionMessageUtils;
import im.zhaojun.zfile.module.storage.model.result.FilenameEncodingDetectResult;
import lombok.extern.slf4j.Slf4j;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 根据服务器返回的文件名原始字节推断文件名编码。
 *
 * <p>调用方以 ISO-8859-1 连接服务器：该编码把每个字节一一映射为一个字符，得到的字符串与原始字节可无损互转，
 * 子目录路径也能原样发回服务器。
 *
 * @author zhaojun
 */
@Slf4j
public final class FilenameEncodingDetector {

    /**
     * 候选编码，排列顺序即可能性相同时的优先顺序。UTF-8 排第一：旧式编码的中日韩文件名几乎不会恰好是合法的 UTF-8，
     * 能严格按 UTF-8 解码即可确定；其后按用户群体排列。
     */
    private static final List<Charset> CANDIDATE_CHARSETS = List.of(
            StandardCharsets.UTF_8,
            Charset.forName("GBK"),
            Charset.forName("GB18030"),
            Charset.forName("Big5"),
            Charset.forName("Shift_JIS"),
            Charset.forName("EUC-KR"),
            Charset.forName("windows-1252"));

    private static final int MAX_LISTED_DIRECTORIES = 10;

    private static final int MAX_SAMPLE_NAMES = 50;

    private static final int MAX_DISPLAY_NAMES = 5;

    private FilenameEncodingDetector() {
    }

    /**
     * 列出目录内容，名称和路径都是按 ISO-8859-1 解码的原始字节.
     */
    @FunctionalInterface
    public interface DirectoryLister {

        List<RawEntry> list(String rawPath) throws Exception;

    }

    /**
     * 目录项.
     *
     * @param   rawName
     *          按 ISO-8859-1 解码的原始文件名
     *
     * @param   directory
     *          是否为目录
     */
    public record RawEntry(String rawName, boolean directory) {

    }

    /**
     * 从基路径开始逐层列出目录，收集含非 ASCII 字符的文件名并推断编码。基路径中含非 ASCII 字符的部分无法在不知道编码时发送，
     * 从其最近的纯 ASCII 上级目录开始。最多列出 {@value #MAX_LISTED_DIRECTORIES} 个目录，
     * 收集到 {@value #MAX_SAMPLE_NAMES} 个文件名后停止；子目录列出失败（如无权限）时跳过该目录。
     *
     * @param   basePath
     *          存储源基路径
     *
     * @param   lister
     *          目录列出方式
     *
     * @return  检测结果
     *
     * @throws  Exception
     *          起始目录列出失败
     */
    public static FilenameEncodingDetectResult detect(String basePath, DirectoryLister lister) throws Exception {
        Set<String> rawNames = new LinkedHashSet<>();
        Deque<String> pendingPaths = new ArrayDeque<>();
        pendingPaths.add(asciiAncestor(basePath));
        int listedDirectories = 0;
        while (!pendingPaths.isEmpty() && listedDirectories < MAX_LISTED_DIRECTORIES
                && rawNames.size() < MAX_SAMPLE_NAMES) {
            String path = pendingPaths.poll();
            boolean startDirectory = listedDirectories == 0;
            listedDirectories++;
            List<RawEntry> entries;
            try {
                entries = lister.list(path);
            } catch (Exception e) {
                if (startDirectory) {
                    throw e;
                }
                log.debug("检测文件名编码时跳过无法列出的子目录, reason: {}", ExceptionMessageUtils.rootCauseSummary(e));
                continue;
            }
            for (RawEntry entry : entries) {
                String name = entry.rawName();
                if (name.isEmpty() || ".".equals(name) || "..".equals(name)) {
                    continue;
                }
                if (!isAscii(name) && rawNames.size() < MAX_SAMPLE_NAMES) {
                    rawNames.add(name);
                }
                if (entry.directory() && name.indexOf('/') < 0) {
                    pendingPaths.add(path.endsWith("/") ? path + name : path + "/" + name);
                }
            }
        }

        List<byte[]> names = rawNames.stream().map(name -> name.getBytes(StandardCharsets.ISO_8859_1)).toList();
        return analyze(names, listedDirectories);
    }

    private static FilenameEncodingDetectResult analyze(List<byte[]> names, int listedDirectories) {
        FilenameEncodingDetectResult result = new FilenameEncodingDetectResult();
        result.setSuccess(true);
        result.setSampleCount(names.size());
        if (names.isEmpty()) {
            result.setMessage("已检查 " + listedDirectories + " 个目录，文件名都只含英文字符，无法判断编码。"
                    + "请将基路径指向含中文等文件名的目录后重试");
            return result;
        }

        List<Boolean> utf8Names = names.stream().map(name -> decodeStrictly(StandardCharsets.UTF_8, name) != null).toList();
        List<Evaluation> evaluations = new ArrayList<>();
        for (Charset charset : CANDIDATE_CHARSETS) {
            Evaluation evaluation = evaluate(charset, names, utf8Names);
            boolean duplicate = evaluations.stream().anyMatch(e -> e.displayNames.equals(evaluation.displayNames));
            if (evaluation.decodedCount > 0 && !duplicate) {
                evaluations.add(evaluation);
            }
        }

        Evaluation utf8 = evaluations.isEmpty() ? null : evaluations.getFirst();
        if (utf8 != null && utf8.charset.equals(StandardCharsets.UTF_8) && utf8.decodedCount == names.size()) {
            result.setRecommendedEncoding(utf8.charset.name());
            result.getCandidates().add(utf8.toCandidate());
            result.setMessage("文件名均为有效的 UTF-8 编码，推荐使用 UTF-8");
            return result;
        }

        evaluations.sort(Comparator.comparingInt((Evaluation e) -> -e.decodedCount)
                .thenComparingInt(e -> e.suspiciousChars));
        evaluations.forEach(e -> result.getCandidates().add(e.toCandidate()));
        if (evaluations.isEmpty()) {
            result.setMessage("候选编码都无法解码这些文件名，请手动选择编码");
        } else if (evaluations.getFirst().decodedCount == names.size()) {
            String encoding = evaluations.getFirst().charset.name();
            result.setRecommendedEncoding(encoding);
            result.setMessage("文件名不是 UTF-8 编码，推荐使用 " + encoding
                    + "。仅凭文件名难以完全区分各种旧式编码，请对照示例文件名确认显示正确");
        } else {
            result.setMessage("文件名混用了多种编码，任何一种编码都无法正确显示全部 " + names.size()
                    + " 个文件名。下列编码按能正确解码的文件名数量排列");
        }
        return result;
    }

    /**
     * 按指定编码解码全部文件名。能严格按 UTF-8 解码的文件名视为 UTF-8 编码，不计入其他编码的可解码数量：
     * 旧式编码的文件名几乎不会恰好是合法的 UTF-8，而 UTF-8 字节常能被 GBK 等双字节编码完整解码成乱码，
     * 计入后会把 UTF-8 与旧式编码混用的目录误判为单一旧式编码。
     */
    private static Evaluation evaluate(Charset charset, List<byte[]> names, List<Boolean> utf8Names) {
        List<String> displayNames = new ArrayList<>(names.size());
        int decodedCount = 0;
        int suspiciousChars = 0;
        boolean utf8 = charset.equals(StandardCharsets.UTF_8);
        for (int i = 0; i < names.size(); i++) {
            byte[] name = names.get(i);
            String decoded = utf8 || !utf8Names.get(i) ? decodeStrictly(charset, name) : null;
            if (decoded == null) {
                displayNames.add(new String(name, charset));
                continue;
            }
            decodedCount++;
            suspiciousChars += (int) decoded.codePoints().filter(FilenameEncodingDetector::isSuspicious).count();
            displayNames.add(decoded);
        }
        return new Evaluation(charset, displayNames, decodedCount, suspiciousChars);
    }

    private static String decodeStrictly(Charset charset, byte[] name) {
        try {
            return charset.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(name))
                    .toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    /**
     * 用错编码解码时常见、正常文件名中少见的字符：私用区、控制字符、半角片假名、拉丁文补充区的符号，
     * 以及中日韩文字和拉丁字母以外的文字（如 Big5 字节按 GBK 解码出的西里尔字母）。可能性按此类字符的数量排序。
     */
    private static boolean isSuspicious(int codePoint) {
        int type = Character.getType(codePoint);
        if (type == Character.PRIVATE_USE || type == Character.CONTROL || type == Character.UNASSIGNED
                || type == Character.SURROGATE) {
            return true;
        }
        if (codePoint >= 0xFF61 && codePoint <= 0xFF9F) {
            return true;
        }
        if (codePoint >= 0x80 && codePoint <= 0xFF && !Character.isLetter(codePoint)) {
            return true;
        }
        return switch (Character.UnicodeScript.of(codePoint)) {
            case COMMON, INHERITED, LATIN, HAN, HIRAGANA, KATAKANA, HANGUL -> false;
            default -> true;
        };
    }

    private static String asciiAncestor(String path) {
        if (path == null || path.isBlank()) {
            return "/";
        }
        for (int i = 0; i < path.length(); i++) {
            if (path.charAt(i) > 0x7F) {
                int cut = path.lastIndexOf('/', i);
                return cut <= 0 ? "/" : path.substring(0, cut);
            }
        }
        return path;
    }

    private static boolean isAscii(String rawName) {
        return rawName.chars().allMatch(c -> c <= 0x7F);
    }

    private record Evaluation(Charset charset, List<String> displayNames, int decodedCount, int suspiciousChars) {

        FilenameEncodingDetectResult.Candidate toCandidate() {
            FilenameEncodingDetectResult.Candidate candidate = new FilenameEncodingDetectResult.Candidate();
            candidate.setEncoding(charset.name());
            candidate.setDecodedCount(decodedCount);
            candidate.setSampleNames(List.copyOf(displayNames.subList(0, Math.min(MAX_DISPLAY_NAMES, displayNames.size()))));
            return candidate;
        }

    }

}