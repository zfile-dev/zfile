package im.zhaojun.zfile.module.monitor.config;

import im.zhaojun.zfile.core.util.DaemonFixedExecutor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import java.util.concurrent.Executor;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("ProbeExecutorConfig")
class ProbeExecutorConfigTest {

    @Nested
    @DisplayName("probeExecutor 生命周期")
    class ProbeExecutorLifecycle {

        @Test
        @DisplayName("容器关闭时通过 DisposableBean 关闭线程池")
        void probeExecutor_contextClosed() {
            AnnotationConfigApplicationContext context =
                    new AnnotationConfigApplicationContext(ProbeExecutorConfig.class);
            Executor executor = context.getBean("probeExecutor", Executor.class);
            DaemonFixedExecutor probeExecutor = (DaemonFixedExecutor) executor;

            assertThat(context.getBeanFactory().getBeanDefinition("probeExecutor").getDestroyMethodName())
                    .isEmpty();
            assertThat(probeExecutor.isShutdown()).isFalse();

            context.close();

            assertThat(probeExecutor.isShutdown()).isTrue();
        }

    }

}