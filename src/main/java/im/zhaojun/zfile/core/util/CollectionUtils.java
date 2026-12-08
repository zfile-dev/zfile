package im.zhaojun.zfile.core.util;

import org.springframework.lang.Nullable;
import java.util.Collection;
import java.util.List;

public class CollectionUtils {


    /**
     * 判断集合是否为空
     *
     * @param   collection
     *          集合
     *
     * @return  是否为空
     */
    public static boolean isEmpty(@Nullable Collection<?> collection) {
        return (collection == null || collection.isEmpty());
    }


    /**
     * 判断集合是否不为空
     *
     * @param   collection
     *          集合
     *
     * @return  是否不为空
     */
    public static boolean isNotEmpty(@Nullable Collection<?> collection) {
        return !isEmpty(collection);
    }


    /**
     * 从集合中获取第一个元素, 如果集合为空则返回 {@code null}
     *
     * @param   list
     *          集合，可能为 {@code null}
     *
     * @return  第一个元素，如果集合为空则返回 {@code null}
     */
    @Nullable
    public static <T> T getFirst(@Nullable List<T> list) {
        if (isEmpty(list)) {
            return null;
        }
        return list.get(0);
    }

}