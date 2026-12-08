package im.zhaojun.zfile.core.util;

import cn.hutool.core.exceptions.ExceptionUtil;
import cn.hutool.core.util.StrUtil;

import java.nio.file.AccessDeniedException;
import java.nio.file.NoSuchFileException;

/**
 * 从异常生成展示给用户或写入检测结果的简短原因，不输出堆栈。
 * 本类不做脱敏，消息可能含凭据时由调用方按展示场景脱敏。
 *
 * @author zhaojun
 */
public final class ExceptionMessageUtils {

    private static final int ROOT_CAUSE_SUMMARY_MAX_LENGTH = 200;

    private ExceptionMessageUtils() {
    }

    /**
     * 获取异常自身的消息，消息为空白时返回异常的简单类名，便于区分 NullPointerException 等无消息异常。
     *
     * @param   throwable
     *          异常
     * @return  异常消息或简单类名
     */
    public static String messageOrTypeName(Throwable throwable) {
        // 这两类文件异常的默认消息只有路径，省略类型会丢失“无权限”与“不存在”的区别。
        if (throwable instanceof AccessDeniedException) {
            return "权限不足，无法访问路径: " + throwable.getMessage();
        }
        if (throwable instanceof NoSuchFileException) {
            return "文件路径不存在: " + throwable.getMessage();
        }
        String message = throwable.getMessage();
        return StringUtils.isBlank(message) ? throwable.getClass().getSimpleName() : message;
    }

    /**
     * 获取异常根因摘要：沿 cause 链取最内层异常，按 {@link #messageOrTypeName(Throwable)} 取原因，
     * 超过 200 个字符时截断为前 200 个字符。外层异常常是框架包装，根因消息更能说明连接拒绝、认证失败等具体原因。
     *
     * @param   throwable
     *          异常
     * @return  根因摘要
     */
    public static String rootCauseSummary(Throwable throwable) {
        return StrUtil.subPre(messageOrTypeName(ExceptionUtil.getRootCause(throwable)), ROOT_CAUSE_SUMMARY_MAX_LENGTH);
    }

}