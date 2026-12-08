package im.zhaojun.zfile.core.edition;

import org.springframework.stereotype.Component;

/**
 * 开源版，没有其他 {@link ProductEdition} 时生效。
 *
 * @author zhaojun
 */
@Component
public class OpenSourceEdition implements ProductEdition {

    @Override
    public String telemetryName() {
        return "opensource";
    }

}