package im.zhaojun.zfile.module.update.service;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 面向 ZFile 发布版本的语义版本比较器.
 *
 * @author zhaojun
 */
public final class SemanticVersionComparator {

    private SemanticVersionComparator() {
    }

    /**
     * 比较两个语义版本.
     *
     * @param   left
     *          左侧版本
     * @param   right
     *          右侧版本
     * @return  左侧更大返回正数，相等返回 0，左侧更小返回负数
     */
    public static int compare(String left, String right) {
        Version leftVersion = parse(left);
        Version rightVersion = parse(right);

        int coreLength = Math.max(leftVersion.core().size(), rightVersion.core().size());
        for (int i = 0; i < coreLength; i++) {
            BigInteger leftPart = i < leftVersion.core().size() ? leftVersion.core().get(i) : BigInteger.ZERO;
            BigInteger rightPart = i < rightVersion.core().size() ? rightVersion.core().get(i) : BigInteger.ZERO;
            int compared = leftPart.compareTo(rightPart);
            if (compared != 0) {
                return compared;
            }
        }

        if (leftVersion.preRelease().isEmpty() && rightVersion.preRelease().isEmpty()) {
            return 0;
        }
        if (leftVersion.preRelease().isEmpty()) {
            return 1;
        }
        if (rightVersion.preRelease().isEmpty()) {
            return -1;
        }

        int preReleaseLength = Math.max(leftVersion.preRelease().size(), rightVersion.preRelease().size());
        for (int i = 0; i < preReleaseLength; i++) {
            if (i >= leftVersion.preRelease().size()) {
                return -1;
            }
            if (i >= rightVersion.preRelease().size()) {
                return 1;
            }
            int compared = compareIdentifier(leftVersion.preRelease().get(i), rightVersion.preRelease().get(i));
            if (compared != 0) {
                return compared;
            }
        }
        return 0;
    }

    /**
     * 校验版本号格式.
     *
     * @param   version
     *          待校验版本
     * @throws  IllegalArgumentException
     *          版本号为空或格式无效时抛出
     */
    public static void validate(String version) {
        parse(version);
    }

    private static Version parse(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("版本号不能为空");
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        if (normalized.startsWith("v")) {
            normalized = normalized.substring(1);
        }
        int whitespaceIndex = normalized.indexOf(' ');
        if (whitespaceIndex >= 0) {
            normalized = normalized.substring(0, whitespaceIndex);
        }
        int buildIndex = normalized.indexOf('+');
        if (buildIndex >= 0) {
            normalized = normalized.substring(0, buildIndex);
        }

        String[] versionParts = normalized.split("-", 2);
        String[] coreParts = versionParts[0].split("\\.", -1);
        List<BigInteger> core = new ArrayList<>(coreParts.length);
        for (String part : coreParts) {
            if (part.isEmpty() || !part.chars().allMatch(Character::isDigit)) {
                throw new IllegalArgumentException("无效版本号: " + value);
            }
            core.add(new BigInteger(part));
        }

        List<String> preRelease = new ArrayList<>();
        if (versionParts.length == 2) {
            for (String part : versionParts[1].split("\\.", -1)) {
                if (part.isEmpty() || !part.chars().allMatch(ch -> Character.isLetterOrDigit(ch) || ch == '-')) {
                    throw new IllegalArgumentException("无效版本号: " + value);
                }
                preRelease.add(part);
            }
        }
        return new Version(core, preRelease);
    }

    private static int compareIdentifier(String left, String right) {
        boolean leftNumeric = left.chars().allMatch(Character::isDigit);
        boolean rightNumeric = right.chars().allMatch(Character::isDigit);
        if (leftNumeric && rightNumeric) {
            return new BigInteger(left).compareTo(new BigInteger(right));
        }
        if (leftNumeric) {
            return -1;
        }
        if (rightNumeric) {
            return 1;
        }
        return left.compareTo(right);
    }

    private record Version(List<BigInteger> core, List<String> preRelease) {
    }

}