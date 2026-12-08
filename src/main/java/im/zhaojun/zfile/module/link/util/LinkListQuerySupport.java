package im.zhaojun.zfile.module.link.util;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import org.springframework.lang.Nullable;

import java.util.Date;
import java.util.Locale;

/**
 * 分享链接和短链共用的列表查询条件。
 *
 * @author zhaojun
 */
public final class LinkListQuerySupport {

    private LinkListQuerySupport() {
    }

    public static <T> void applyUserFilter(LambdaQueryWrapper<T> queryWrapper, SFunction<T, Integer> userIdColumn,
                                           Integer userId, String keyword) {
        if (StrUtil.isNotBlank(keyword)) {
            if (userId != null) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "用户 ID 与用户关键词不能同时指定");
            }
            queryWrapper.apply("user_id in (select id from `user` where username like {0}"
                    + " or nickname like {0} or email like {0})", "%" + keyword.trim() + "%");
        } else {
            queryWrapper.eq(userId != null, userIdColumn, userId);
        }
    }

    /**
     * 按链接状态追加过滤条件。
     *
     * @param   queryWrapper
     *          查询条件
     *
     * @param   status
     *          all、active 或 expired，忽略大小写；省略时由请求对象填充为 all
     *
     * @param   expireDateColumn
     *          过期时间列
     *
     * @param   now
     *          判断是否过期的当前时间
     *
     * @throws  BizException
     *          status 为其他值时抛出 {@link ErrorCode#BIZ_BAD_REQUEST}
     */
    public static <T> void applyStatus(LambdaQueryWrapper<T> queryWrapper, String status,
                                       SFunction<T, Date> expireDateColumn, Date now) {
        switch (status.toLowerCase(Locale.ROOT)) {
            case "all" -> {
            }
            case "active" -> applyActive(queryWrapper, expireDateColumn, now);
            case "expired" -> queryWrapper.isNotNull(expireDateColumn).le(expireDateColumn, now);
            default -> throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "不支持的链接状态: " + status);
        }
    }

    /**
     * 只保留有效链接：过期时间为空（永久有效）或晚于当前时间。
     *
     * @param   queryWrapper
     *          查询条件
     *
     * @param   expireDateColumn
     *          过期时间列
     *
     * @param   now
     *          判断是否过期的当前时间
     */
    public static <T> void applyActive(LambdaQueryWrapper<T> queryWrapper, SFunction<T, Date> expireDateColumn, Date now) {
        queryWrapper.and(wrapper -> wrapper.isNull(expireDateColumn).or().gt(expireDateColumn, now));
    }

    /**
     * 按创建时间范围追加过滤条件，两端均包含，为 null 的一端不限制。
     *
     * @param   queryWrapper
     *          查询条件
     *
     * @param   createDateColumn
     *          创建时间列
     *
     * @param   start
     *          起始时间
     *
     * @param   end
     *          结束时间
     */
    public static <T> void applyCreateDateRange(LambdaQueryWrapper<T> queryWrapper, SFunction<T, Date> createDateColumn,
                                                @Nullable Date start, @Nullable Date end) {
        queryWrapper.ge(start != null, createDateColumn, start)
                .le(end != null, createDateColumn, end);
    }

}