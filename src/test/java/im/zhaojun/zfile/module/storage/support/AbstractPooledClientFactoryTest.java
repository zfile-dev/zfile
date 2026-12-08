package im.zhaojun.zfile.module.storage.support;

import cn.hutool.extra.ftp.Ftp;
import org.apache.commons.pool2.PooledObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link AbstractPooledClientFactory} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AbstractPooledClientFactory 单元测试")
class AbstractPooledClientFactoryTest {

    @Mock
    private Ftp client;

    private final AbstractPooledClientFactory<Ftp> factory = new AbstractPooledClientFactory<>() {

        @Override
        public Ftp create() {
            return client;
        }

    };

    @Test
    @DisplayName("pwd 抛出异常的连接应判定为不可用")
    void validateObject_pwdThrows_shouldBeInvalid() {
        when(client.pwd()).thenThrow(new IllegalStateException("connection reset"));

        assertFalse(factory.validateObject(factory.wrap(client)));
    }

    @Test
    @DisplayName("pwd 返回当前目录的连接应判定为可用")
    void validateObject_pwdSucceeds_shouldBeValid() {
        when(client.pwd()).thenReturn("/");

        assertTrue(factory.validateObject(factory.wrap(client)));
    }

    @Test
    @DisplayName("销毁池对象应关闭连接")
    void destroyObject_shouldCloseClient() throws Exception {
        PooledObject<Ftp> pooled = factory.wrap(client);
        assertSame(client, pooled.getObject());

        factory.destroyObject(pooled);

        verify(client).close();
    }

}