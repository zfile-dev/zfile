package im.zhaojun.zfile.module.storage.service.impl;

import cn.hutool.crypto.SecureUtil;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.module.storage.model.dto.RefreshTokenInfoDTO;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.DogeCloudParam;
import im.zhaojun.zfile.module.storage.service.base.AbstractS3BaseFileService;
import im.zhaojun.zfile.module.storage.service.base.RefreshTokenService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.auth.credentials.AwsCredentials;
import software.amazon.awssdk.auth.credentials.AwsSessionCredentials;
import software.amazon.awssdk.regions.Region;

import java.net.URI;

/**
 * @author zhaojun
 */
@Service
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@Slf4j
public class DogeCloudServiceImpl extends AbstractS3BaseFileService<DogeCloudParam> implements RefreshTokenService {

    private AwsCredentials awsCredentials;

    @Override
    public void init() {
        refreshAccessToken();
        Region region = Region.of("automatic");
        URI endpointOverride = URI.create(param.getEndPoint());

        super.s3ClientNew = buildS3Client(endpointOverride, region, this::checkExpiredAndGetAwsCredentials);
        super.s3Presigner = buildS3Presigner(endpointOverride, region, this::checkExpiredAndGetAwsCredentials);
    }

    /**
     * 多吉云需先用 token 换取 S3 临时凭证，init 时总会刷新并创建 S3 client，因此无法在存储源保存前做连接探测。
     *
     * @return  不支持连接探测
     */
    @Override
    public boolean supportsConnectionProbe() {
        return false;
    }

    @Override
    public StorageTypeEnum getStorageTypeEnum() {
        return StorageTypeEnum.DOGE_CLOUD;
    }

    @Override
    public void refreshAccessToken() {
        refreshTokenCache(storageId, this::requestTemporaryCredentials);
    }

    /**
     * 用 AccessKey/SecretKey 换取 S3 临时凭证，同时更新 S3 存储空间名称与 Endpoint。
     *
     * @return  S3 临时凭证，accessToken 为 accessKeyId，refreshToken 为 secretAccessKey
     */
    private RefreshTokenInfoDTO requestTemporaryCredentials() {
        ObjectNode jsonObject = JsonUtil.createObject();
        jsonObject.put("channel", "OSS_FULL");
        jsonObject.put("scopes", param.getOriginBucketName());

        String apiDomain = "https://api.dogecloud.com";
        String apiPath = "/auth/tmp_token.json";

        String jsonString = JsonUtil.toJson(jsonObject);
        String token = getToken(apiPath, jsonString);

        if (log.isDebugEnabled()) {
            log.debug("{} 尝试获取 S3 临时密钥, 请求参数: {}", getStorageSimpleInfo(), LogSanitizer.sanitize(param.toString()));
        }

        RestClientHandle restClientHandle = RestClientSupport.createHandle();
        ResponseEntity<String> responseEntity = restClientHandle.getRestClient()
                .post()
                .uri(apiDomain + apiPath)
                .contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.AUTHORIZATION, "TOKEN " + param.getAccessKey() + ":" + token)
                .body(jsonString)
                .retrieve()
                .toEntity(String.class);

        String body = responseEntity.getBody();
        int responseStatus = responseEntity.getStatusCode().value();

        ObjectNode resultJsonObject = JsonUtil.parseObjectNodeRequired(body);
        if (resultJsonObject.get("code").asInt() != 200){
            log.error("{} 获取 S3 临时密钥失败, 响应摘要: {}", getStorageSimpleInfo(), LogSanitizer.summarize(body));
            throw new BizException(ErrorCode.SYSTEM_ERROR, resultJsonObject.get("msg").asText());
        }

        if (log.isDebugEnabled()) {
            log.debug("{} 获取 S3 临时密钥完成. 响应状态码: {}, 响应摘要: {}",
                    getStorageSimpleInfo(), responseStatus, LogSanitizer.summarize(body));
        }

        JsonNode data = resultJsonObject.get("data");
        JsonNode credentials = data.get("Credentials");
        String s3AccessKey = credentials.get("accessKeyId").asText();
        String s3SecretKey = credentials.get("secretAccessKey").asText();
        String s3SessionToken = credentials.get("sessionToken").asText();
        Integer expiredAt = data.get("ExpiredAt").asInt();

        ArrayNode bucketsArray = (ArrayNode) data.get("Buckets");
        if (bucketsArray == null || bucketsArray.isEmpty()) {
            throw new SystemException("存储空间名称不存在");
        }
        JsonNode buckets = bucketsArray.get(0);
        param.setBucketName(buckets.get("s3Bucket").asText());
        param.setEndPoint(buckets.get("s3Endpoint").asText());

        awsCredentials = AwsSessionCredentials.create(s3AccessKey, s3SecretKey, s3SessionToken);
        return RefreshTokenInfoDTO.success(s3AccessKey, s3SecretKey, s3SessionToken, expiredAt);
    }

    private String getToken(String apiPath, String paramsText) {
        String signStr = apiPath + "\n" + paramsText;
        return SecureUtil.hmacSha1(param.getSecretKey()).digestHex(signStr);
    }

    /**
     * 检查 AccessToken 是否过期，并获取最新的 AwsCredentials。
     */
    private AwsCredentials checkExpiredAndGetAwsCredentials() {
        // 确保令牌未过期（必要时触发刷新，刷新过程中会更新 awsCredentials 字段）
        ensureFreshTokenInfo(storageId, getStorageSimpleInfo());
        return awsCredentials;
    }

}