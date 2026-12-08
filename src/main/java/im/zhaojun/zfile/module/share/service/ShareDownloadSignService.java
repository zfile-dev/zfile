package im.zhaojun.zfile.module.share.service;

import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.crypto.SystemKeySigner;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

@Service
@RequiredArgsConstructor
public class ShareDownloadSignService {

    private static final int EFFECTIVE_SECONDS = 1800;

    private final SystemConfigService systemConfigService;

    public String generate(String shareKey, String path) {
        long expireAt = System.currentTimeMillis() + EFFECTIVE_SECONDS * 1000L;
        String payload = shareKey + "\n" + StringUtils.concat(path) + "\n" + expireAt;
        String encoded = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        return encoded + "." + SystemKeySigner.hmacSha256Hex(systemConfigService.getAesHexKeyOrGenerate(), encoded);
    }

    public boolean validate(String shareKey, String path, String token) {
        if (StringUtils.isBlank(token)) {
            return false;
        }
        String[] parts = token.split("\\.", 2);
        if (parts.length != 2
                || !SystemKeySigner.verifyHmac(systemConfigService.getAesHexKeyOrGenerate(), parts[0], parts[1])) {
            return false;
        }
        try {
            String[] payload = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8).split("\\n", 3);
            return payload.length == 3
                    && StringUtils.equals(payload[0], shareKey)
                    && StringUtils.equals(payload[1], StringUtils.concat(path))
                    && Long.parseLong(payload[2]) >= System.currentTimeMillis();
        } catch (Exception e) {
            return false;
        }
    }

}