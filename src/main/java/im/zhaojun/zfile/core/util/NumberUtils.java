package im.zhaojun.zfile.core.util;

/**
 * 数字工具类
 *
 * @author zhaojun
 */
public class NumberUtils {

    public static boolean isNotNullOrZero(Integer number) {
        return number != null && number != 0;
    }

    /**
     * 正数原样返回，null、0 和负数返回 0。
     *
     * @param   number
     *          待处理的数字
     * @return  正数本身或 0
     */
    public static int positiveOrZero(Integer number) {
        return number == null || number <= 0 ? 0 : number;
    }

}