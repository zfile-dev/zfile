package im.zhaojun.zfile.testutil;

import org.springframework.beans.factory.ObjectProvider;

/**
 * 为按 {@link ObjectProvider} 延迟取依赖的被测类提供固定对象的 provider。
 *
 * @author zhaojun
 */
public final class ObjectProviderTestSupport {

    private ObjectProviderTestSupport() {
    }

    /**
     * 返回每次 {@link ObjectProvider#getObject()} 都给出同一对象的 provider。
     *
     * @param   object
     *          provider 给出的对象
     * @param   <T>
     *          对象类型
     * @return  固定对象的 provider
     */
    public static <T> ObjectProvider<T> of(T object) {
        return new ObjectProvider<>() {
            @Override
            public T getObject() {
                return object;
            }
        };
    }

}