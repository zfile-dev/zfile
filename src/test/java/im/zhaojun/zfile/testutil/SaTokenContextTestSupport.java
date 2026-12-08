package im.zhaojun.zfile.testutil;

import cn.dev33.satoken.fun.strategy.SaCreateSaRequestFunction;
import cn.dev33.satoken.fun.strategy.SaCreateSaResponseFunction;
import cn.dev33.satoken.fun.strategy.SaCreateSaStorageFunction;
import cn.dev33.satoken.fun.strategy.SaRouteMatchFunction;
import cn.dev33.satoken.spring.SaTokenContextRegister;
import cn.dev33.satoken.strategy.SaStrategy;

/**
 * 为独立 Servlet 测试初始化 Sa-Token 上下文工厂，并在测试结束后还原全局策略。
 */
public final class SaTokenContextTestSupport implements AutoCloseable {

    private final SaRouteMatchFunction routeMatcher = SaStrategy.instance.routeMatcher;

    private final SaCreateSaRequestFunction createRequest = SaStrategy.instance.createSaRequest;

    private final SaCreateSaResponseFunction createResponse = SaStrategy.instance.createSaResponse;

    private final SaCreateSaStorageFunction createStorage = SaStrategy.instance.createSaStorage;

    public SaTokenContextTestSupport() {
        new SaTokenContextRegister();
    }

    @Override
    public void close() {
        SaStrategy.instance.routeMatcher = routeMatcher;
        SaStrategy.instance.createSaRequest = createRequest;
        SaStrategy.instance.createSaResponse = createResponse;
        SaStrategy.instance.createSaStorage = createStorage;
    }

}