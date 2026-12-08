package im.zhaojun.zfile.testutil;

import im.zhaojun.zfile.module.user.service.UserQueryService;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * {@link ZFileAuthUtil} 首次查询用户时经 SpringUtil 取得并缓存 {@link UserQueryService}；测试经此类替换该缓存，
 * 并在 {@code @AfterEach} 中用 {@link #restore(Object)} 还原，避免后续测试拿到前一个测试的替身。
 */
public final class ZFileAuthUtilTestSupport {

    private ZFileAuthUtilTestSupport() {
    }

    /**
     * 让 {@link ZFileAuthUtil} 使用给定的用户查询服务。
     *
     * @param   userQueryService
     *          用户查询服务
     * @return  替换前缓存的服务，传给 {@link #restore(Object)}
     */
    public static Object install(UserQueryService userQueryService) {
        Object previous = ReflectionTestUtils.getField(ZFileAuthUtil.class, "userQueryService");
        ReflectionTestUtils.setField(ZFileAuthUtil.class, "userQueryService", userQueryService);
        return previous;
    }

    public static void restore(Object previousUserQueryService) {
        ReflectionTestUtils.setField(ZFileAuthUtil.class, "userQueryService", previousUserQueryService);
    }

}