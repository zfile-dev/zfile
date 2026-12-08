package im.zhaojun.zfile.core.util;

import java.util.Date;

/**
 * 判断存储源规则是否处于生效闭区间；起止时间为空表示对应方向不设限制。
 * 规则匹配时，不在生效区间内的规则视为不存在。
 *
 * @author zhaojun
 */
public class RuleEffectiveTimeUtils {

    private RuleEffectiveTimeUtils() {
    }

    /**
     * 判断给定时间点是否落在规则生效区间内.
     *
     * @param   start
     *          生效起始时间, 为空表示无起始限制
     *
     * @param   end
     *          生效结束时间, 为空表示永不过期
     *
     * @param   now
     *          待判定的时间点
     *
     * @return  now 落在闭区间 [start, end] 内返回 true, 否则返回 false
     */
    public static boolean isWithinEffectiveRange(Date start, Date end, Date now) {
        if (start != null && now.before(start)) {
            return false;
        }
        if (end != null && now.after(end)) {
            return false;
        }
        return true;
    }

}