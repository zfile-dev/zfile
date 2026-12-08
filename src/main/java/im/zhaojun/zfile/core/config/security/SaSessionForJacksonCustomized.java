package im.zhaojun.zfile.core.config.security;

import cn.dev33.satoken.session.SaSession;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;

import java.io.Serial;

/**
 * Jackson 定制版 SaSession，忽略 timeout 等属性的序列化
 *
 * @author click33
 * @since 1.34.0
 */
@JsonIgnoreProperties({"timeout"})
@RegisterReflectionForBinding
public class SaSessionForJacksonCustomized extends SaSession {

    @Serial
    private static final long serialVersionUID = -7600983549653130681L;

    public SaSessionForJacksonCustomized() {
        super();
    }

    /**
     * 构建一个Session对象
     * @param id Session的id
     */
    public SaSessionForJacksonCustomized(String id) {
        super(id);
    }

}