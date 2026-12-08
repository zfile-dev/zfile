package im.zhaojun.zfile.testutil;

import cn.hutool.extra.spring.SpringUtil;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * 存储源、限速等非 Spring 管理的代码通过 {@link SpringUtil} 静态查找 Bean；测试经此类替换其 beanFactory，
 * 并在 {@code @AfterEach} 中用 {@link #restore(Object)} 还原。
 */
public final class SpringUtilTestSupport {

    private SpringUtilTestSupport() {
    }

    /**
     * 让 {@link SpringUtil#getBean(Class)} 只能取到给定的单例。
     *
     * @param   beans
     *          注册的单例，按类名生成 Bean 名称
     * @return  替换前的 beanFactory，传给 {@link #restore(Object)}
     */
    public static Object install(Object... beans) {
        Object previous = ReflectionTestUtils.getField(SpringUtil.class, "beanFactory");
        DefaultListableBeanFactory beanFactory = new DefaultListableBeanFactory();
        for (Object bean : beans) {
            beanFactory.registerSingleton(bean.getClass().getName(), bean);
        }
        ReflectionTestUtils.setField(SpringUtil.class, "beanFactory", beanFactory);
        return previous;
    }

    public static void restore(Object previousBeanFactory) {
        ReflectionTestUtils.setField(SpringUtil.class, "beanFactory", previousBeanFactory);
    }

}