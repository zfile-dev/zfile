package im.zhaojun.zfile.core.net.rest.throttle;

import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.function.Supplier;

/**
 * 不限速的默认实现，没有其他 {@link TransferRateLimiter} 时生效。
 *
 * @author zhaojun
 */
@Component
public class UnlimitedTransferRateLimiter implements TransferRateLimiter {

    @Override
    public Integer resolveLimit(Supplier<Integer> configuredLimit) {
        return null;
    }

    @Override
    public InputStream limit(InputStream inputStream, int limitKb) {
        return inputStream;
    }

    @Override
    public OutputStream limit(OutputStream outputStream, int limitKb) {
        return outputStream;
    }

}