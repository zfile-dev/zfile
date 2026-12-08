package im.zhaojun.zfile.core.config.totp;

import dev.samstevens.totp.code.CodeVerifier;
import dev.samstevens.totp.code.DefaultCodeGenerator;
import dev.samstevens.totp.code.DefaultCodeVerifier;
import dev.samstevens.totp.code.HashingAlgorithm;
import dev.samstevens.totp.qr.QrDataFactory;
import dev.samstevens.totp.secret.DefaultSecretGenerator;
import dev.samstevens.totp.secret.SecretGenerator;
import dev.samstevens.totp.time.SystemTimeProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * TOTP 双因素认证组件配置。
 *
 * <p>算法、验证码位数与时间步长写入用户扫码绑定的二维码，修改后已绑定的验证器生成的验证码将无法通过校验。
 */
@Configuration
public class TotpAutoConfiguration {

    private static final HashingAlgorithm HASHING_ALGORITHM = HashingAlgorithm.SHA1;

    private static final int SECRET_LENGTH = 32;

    private static final int CODE_LENGTH = 6;

    private static final int TIME_PERIOD_SECONDS = 30;

    /**
     * 允许前后各偏差的时间步数，用于容忍客户端与服务器的时钟误差。
     */
    private static final int ALLOWED_TIME_PERIOD_DISCREPANCY = 1;

    @Bean
    public SecretGenerator secretGenerator() {
        return new DefaultSecretGenerator(SECRET_LENGTH);
    }

    @Bean
    public QrDataFactory qrDataFactory() {
        return new QrDataFactory(HASHING_ALGORITHM, CODE_LENGTH, TIME_PERIOD_SECONDS);
    }

    @Bean
    public CodeVerifier codeVerifier() {
        DefaultCodeVerifier verifier = new DefaultCodeVerifier(
                new DefaultCodeGenerator(HASHING_ALGORITHM, CODE_LENGTH), new SystemTimeProvider());
        verifier.setTimePeriod(TIME_PERIOD_SECONDS);
        verifier.setAllowedTimePeriodDiscrepancy(ALLOWED_TIME_PERIOD_DISCREPANCY);
        return verifier;
    }

}