package im.zhaojun.zfile.module.storage.model.result;

import lombok.Data;
import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;

@Data
@RegisterReflectionForBinding
public class Open115AuthDeviceCodeResult {

    private String uid;

    private Integer time;

    private String sign;

    private String codeVerifier;

    private String qrcode;

    /**
     * 网络出站代理 ID, 由前端在轮询状态时回传, 使扫码授权全程经选定代理出站; 留空则不使用代理.
     */
    private Integer proxyId;

}