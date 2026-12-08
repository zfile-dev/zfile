package im.zhaojun.zfile.module.storage.service.impl;

import cn.hutool.core.net.url.UrlBuilder;
import cn.hutool.core.net.url.UrlPath;
import cn.hutool.core.util.URLUtil;
import cn.hutool.extra.spring.SpringUtil;
import im.zhaojun.zfile.core.net.rest.throttle.TransferRateLimiter;
import im.zhaojun.zfile.core.util.NumberUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.driver.StoragePath;
import im.zhaojun.zfile.core.util.UrlUtils;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.AliyunParam;
import im.zhaojun.zfile.module.storage.service.base.AbstractS3BaseFileService;
import im.zhaojun.zfile.module.storage.util.ProxyDownloadUrlUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.net.util.Base64;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.regions.Region;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * @author zhaojun
 */
@Service
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class AliyunServiceImpl extends AbstractS3BaseFileService<AliyunParam> {

    private Signer signer;

    @Override
    protected Map<String, List<String>> conditionalCreateHeaders() {
        // OSS 的 PutObject 不支持 If-None-Match，使用原生禁止覆盖头保证条件写入。
        return Map.of("x-oss-forbid-overwrite", List.of("true"));
    }

    @Override
    public void init() {
        signer = new Signer(param.getAccessKey(), param.getSecretKey(), resolveEndpointWithScheme());
        initS3Clients(Region.of("oss"), false);
        setUploadCors();
    }

    @Override
    public StorageTypeEnum getStorageTypeEnum() {
        return StorageTypeEnum.ALIYUN;
    }

    @Override
    public String getDownloadUrl(String pathAndName) {
        if (isProxyDownloadEnabled()) {
            return getProxyDownloadUrl(pathAndName, false);
        }
        String bucketName = param.getBucketName();
        String domain = param.getDomain();
        Integer limitSpeed = param.getLimitSpeed();

        String fullPath = driver().objectKey(new StoragePath(pathAndName));

        if (BooleanUtils.isNotTrue(param.isPrivate()) && StringUtils.isNotEmpty(domain)) {
            return StringUtils.concat(domain, StringUtils.encodeAllIgnoreSlashes(fullPath));
        }

        int tokenTime = ProxyDownloadUrlUtils.resolveSignatureSeconds(param.getTokenTime());

        Date expiration = new Date(System.currentTimeMillis() + tokenTime * 1000L);
        Integer effectiveLimitSpeed = SpringUtil.getBean(TransferRateLimiter.class).resolveLimit(() -> limitSpeed);
        int trafficLimit = effectiveLimitSpeed == null ? 0 : effectiveLimitSpeed * 1024 * 8;
        String defaultUrl = signer.generatePresignedUrl(bucketName, fullPath, HttpMethod.GET, expiration, trafficLimit);

        if (StringUtils.isNotEmpty(domain)) {
            defaultUrl = StringUtils.replaceHost(defaultUrl, domain);
        }
        return defaultUrl;
    }

    static class Signer {

        private final String endPoint;

        private final String accessKey;

        private final String secretKey;

        public Signer(String accessKey, String secretKey, String endPoint) {
            this.accessKey = accessKey;
            this.secretKey = secretKey;
            this.endPoint = endPoint;
        }

        private String sign(String data) {
            try {
                SecretKeySpec signingKey = new SecretKeySpec(secretKey.getBytes(), "HmacSHA1");
                Mac mac = Mac.getInstance("HmacSHA1");
                mac.init(signingKey);
                return Base64.encodeBase64StringUnChunked(mac.doFinal(data.getBytes()));
            } catch (NoSuchAlgorithmException | InvalidKeyException e) {
                throw new RuntimeException("签名失败", e);
            }
        }


        /**
         * 生成预签名 URL
         * @param   bucketName
         *          Bucket 名称
         *
         * @param   key
         *          文件路径
         *
         * @param   method
         *          请求方法
         *
         * @param   expiration
         *          过期时间
         *
         * @param   trafficLimit
         *          限速, 单位 bit/s
         *
         * @return  预签名 URL
         */
        private String generatePresignedUrl(String bucketName, String key, HttpMethod method, Date expiration, Integer trafficLimit) {
            long expirationLong = expiration.getTime() / 1000;
            UrlBuilder urlBuilder = UrlBuilder.of()
                    .setScheme(UrlUtils.getSchema(endPoint))
                    .setHost(bucketName + "." + UrlUtils.removeScheme(endPoint))
                    .setPath(UrlPath.of(key, StandardCharsets.UTF_8))
                    .addQuery("Expires", expirationLong)
                    .addQuery("OSSAccessKeyId", accessKey);

            String url = StringUtils.concat(bucketName, key);
            if (NumberUtils.isNotNullOrZero(trafficLimit)) {
                url += "?x-oss-traffic-limit=" + trafficLimit;
                urlBuilder.addQuery("x-oss-traffic-limit", trafficLimit);
            }

            String data = method.toString() + "\n\n\n" + expirationLong + "\n" + url;
            String signature = sign(data);
            urlBuilder.addQuery("Signature", URLUtil.encodeAll(signature));

            // 手动编码路径, 防止签名中的特殊字符被 URL 编码
            StringBuilder encodePath = new StringBuilder();
            List<String> split = StringUtils.split(urlBuilder.getPath().toString(), "/", false, true);
            for (String s : split) {
                encodePath.append("/").append(URLUtil.encodeAll(s));
            }

            return urlBuilder.getScheme() + "://" + urlBuilder.getHost() + encodePath + "?" + urlBuilder.getQuery();
        }

    }

}