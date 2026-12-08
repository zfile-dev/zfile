package im.zhaojun.zfile.module.storage.util;

import cn.hutool.core.convert.Convert;
import cn.hutool.crypto.symmetric.SymmetricCrypto;
import cn.hutool.extra.spring.SpringUtil;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.NumberUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.crypto.SystemKeySigner;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.storage.model.bo.ProxyDownloadSignaturePayload;
import lombok.extern.slf4j.Slf4j;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;


/**
 * 代理下载链接工具类
 *
 * @author zhaojun
 */
@Slf4j
public class ProxyDownloadUrlUtils {

    private static SystemConfigService systemConfigService;

    private static final Integer CURRENT_SIGNATURE_VERSION = 4;

    private static final String PROXY_DOWNLOAD_LINK_DELIMITER = ":";

    /**
     * 可注入的时钟，用于测试时间相关逻辑
     */
    private static Clock clock = Clock.systemUTC();

    /**
     * 设置时钟，仅用于测试
     *
     * @param   clock
     *          时钟实例
     */
    static void setClock(Clock clock) {
        ProxyDownloadUrlUtils.clock = clock;
    }

    /**
     * 下载签名有效期未配置时的默认值 (秒).
     */
    private static final int DEFAULT_SIGNATURE_SECONDS = 1800;

    /**
     * 返回下载签名的有效期。存储源配置的签名有效期 (私有空间的 tokenTime、代理下载的 proxyTokenTime)
     * 为 null 或小于 1 时取 1800 秒。
     *
     * @param   configuredSeconds
     *          存储源配置的有效期, 单位: 秒
     *
     * @return  有效期, 单位: 秒
     */
    public static int resolveSignatureSeconds(Integer configuredSeconds) {
        return configuredSeconds == null || configuredSeconds < 1 ? DEFAULT_SIGNATURE_SECONDS : configuredSeconds;
    }

    /**
     * 生成代理下载签名。
     *
     * @param   storageId
     *          存储源 ID
     * @param   pathAndName
     *          文件路径及文件名称
     * @param   effectiveSecond
     *          有效时间，单位秒，按 {@link #resolveSignatureSeconds} 取值
     * @param   effectiveProxyLimitSpeed
     *          最终限速快照，单位 KB/s，0 表示不限速
     * @param   expireRequired
     *          是否校验过期时间
     * @param   ruleUserId
     *          规则用户 ID
     * @return  签名
     */
    public static String generatorSignature(Integer storageId, String pathAndName, Integer effectiveSecond,
                                             Integer effectiveProxyLimitSpeed, boolean expireRequired,
                                             Integer ruleUserId) {
        if (systemConfigService == null) {
            systemConfigService = SpringUtil.getBean(SystemConfigService.class);
        }
        return generatorSignature(getAes(), storageId, pathAndName, effectiveSecond, effectiveProxyLimitSpeed,
                expireRequired, ruleUserId);
    }

    private static String generatorSignature(SymmetricCrypto aes, Integer storageId, String pathAndName,
                                            Integer effectiveSecond, Integer effectiveProxyLimitSpeed,
                                            boolean expireRequired, Integer ruleUserId) {
        ProxyDownloadSignaturePayload payload = new ProxyDownloadSignaturePayload();
        payload.setVersion(CURRENT_SIGNATURE_VERSION);
        payload.setStorageId(storageId);
        payload.setFilePath(StringUtils.concat(pathAndName));
        payload.setUserId(ruleUserId);
        payload.setExpireRequired(expireRequired);
        if (expireRequired) {
            payload.setExpireAt(clock.millis() + resolveSignatureSeconds(effectiveSecond) * 1000L);
        }
        payload.setEffectiveProxyLimitSpeed(NumberUtils.positiveOrZero(effectiveProxyLimitSpeed));
        return aes.encryptHex(JsonUtil.toJson(payload));
    }

    /**
     * 生成永久有效的代理下载签名。
     *
     * @param   storageId
     *          存储源 ID
     * @param   pathAndName
     *          文件路径及文件名称
     * @param   effectiveProxyLimitSpeed
     *          最终限速快照，单位 KB/s，0 表示不限速
     * @param   ruleUserId
     *          规则用户 ID
     * @return  永久签名
     */
    public static String generatorPermanentSignature(Integer storageId, String pathAndName,
                                                 Integer effectiveProxyLimitSpeed, Integer ruleUserId) {
        return generatorSignature(storageId, pathAndName, null,
                effectiveProxyLimitSpeed, false, ruleUserId);
    }


    /** 列表签发时复用同一请求的密钥和限速快照。 */
    public static String generatorPermanentSignature(SymmetricCrypto aes, Integer storageId, String pathAndName,
                                                    Integer effectiveProxyLimitSpeed, Integer ruleUserId) {
        return generatorSignature(aes, storageId, pathAndName, null, effectiveProxyLimitSpeed, false, ruleUserId);
    }

    /**
     * 解析并校验代理下载签名。
     *
     * @param   expectedStorageId
     *          期望的存储源 ID
     *
     * @param   expectedPathAndName
     *          期望的文件路径
     *
     * @param   signature
     *          签名串
     *
     * @return  校验通过后的载荷；失败返回 null
     */
    public static ProxyDownloadSignaturePayload parseAndValidate(Integer expectedStorageId,
                                                                 String expectedPathAndName,
                                                                 String signature) {
        if (StringUtils.isBlank(signature)) {
            return null;
        }

        if (systemConfigService == null) {
            systemConfigService = SpringUtil.getBean(SystemConfigService.class);
        }

        long currentTimeMillis = clock.millis();

        try {
            String decryptStr = getAes().decryptStr(signature);
            ProxyDownloadSignaturePayload payload = parsePayload(decryptStr);
            if (!isPayloadValid(payload, expectedStorageId, expectedPathAndName, currentTimeMillis)) {
                log.warn("代理下载签名校验失败, signature: {}, storageId: {}, filePath: {}",
                        LogSanitizer.maskToken(signature),
                        expectedStorageId,
                        expectedPathAndName);
                return null;
            }
            payload.setEffectiveProxyLimitSpeed(NumberUtils.positiveOrZero(payload.getEffectiveProxyLimitSpeed()));
            return payload;
        } catch (Exception e) {
            log.warn("解析代理下载签名失败, signature: {}", LogSanitizer.maskToken(signature));
            return null;
        }
    }

    private static ProxyDownloadSignaturePayload parsePayload(String decryptStr) {
        if (StringUtils.isBlank(decryptStr)) {
            return null;
        }

        if (decryptStr.startsWith("{")) {
            ProxyDownloadSignaturePayload payload = JsonUtil.parseObject(decryptStr, ProxyDownloadSignaturePayload.class);
            if (payload == null || payload.getVersion() == null) {
                return null;
            }
            return payload;
        }

        return parseLegacyPayload(decryptStr);
    }

    private static ProxyDownloadSignaturePayload parseLegacyPayload(String decryptStr) {
        int firstColonIndex = decryptStr.indexOf(PROXY_DOWNLOAD_LINK_DELIMITER);
        int lastColonIndex = decryptStr.lastIndexOf(PROXY_DOWNLOAD_LINK_DELIMITER);
        if (firstColonIndex == -1 || lastColonIndex == -1 || firstColonIndex >= lastColonIndex) {
            return null;
        }

        ProxyDownloadSignaturePayload payload = new ProxyDownloadSignaturePayload();
        payload.setVersion(1);
        payload.setStorageId(Convert.toInt(decryptStr.substring(0, firstColonIndex)));
        payload.setFilePath(decryptStr.substring(firstColonIndex + 1, lastColonIndex));
        payload.setExpireAt(Convert.toLong(decryptStr.substring(lastColonIndex + 1)));
        payload.setExpireRequired(true);
        payload.setEffectiveProxyLimitSpeed(0);
        return payload;
    }

    private static boolean isPayloadValid(ProxyDownloadSignaturePayload payload,
                                         Integer expectedStorageId,
                                         String expectedPathAndName,
                                         long currentTimeMillis) {
        if (payload == null || payload.getStorageId() == null || StringUtils.isBlank(payload.getFilePath())) {
            return false;
        }

        if (!StringUtils.equals(Convert.toStr(payload.getStorageId()), Convert.toStr(expectedStorageId))
                || !StringUtils.equals(StringUtils.concat(payload.getFilePath()), StringUtils.concat(expectedPathAndName))) {
            return false;
        }

        if (isExpireRequired(payload)) {
            return payload.getExpireAt() != null && currentTimeMillis < payload.getExpireAt();
        }

        return true;
    }

    private static boolean isExpireRequired(ProxyDownloadSignaturePayload payload) {
        return payload.getExpireRequired() == null || payload.getExpireRequired();
    }

    /** 点号开头的文件名通过查询参数传递，与代理下载入口的路径解析保持一致。 */
    public static String buildSignedUrl(String prefix, String pathAndName, String signature) {
        Map<String, Object> query = new LinkedHashMap<>();
        String filename = FileUtils.getName(pathAndName);
        String path = pathAndName;
        if (filename.startsWith(".")) {
            query.put("filename", filename);
            path = FileUtils.getParentPath(pathAndName);
        }
        query.put("signature", signature);
        return RestClientSupport.appendQueryParams(StringUtils.concat(prefix,
                StringUtils.encodeAllIgnoreSlashes(path)), query);
    }

    private static SymmetricCrypto getAes() {
        return SystemKeySigner.aes(systemConfigService.getAesHexKeyOrGenerate());
    }

}