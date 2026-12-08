package im.zhaojun.zfile.module.storage.util;

import cn.hutool.crypto.symmetric.SymmetricCrypto;
import cn.hutool.extra.spring.SpringUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.crypto.SystemKeySigner;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.storage.constant.S3MultipartConstants;
import im.zhaojun.zfile.module.storage.model.bo.S3MultipartTokenPayload;
import lombok.extern.slf4j.Slf4j;


/**
 * S3 分片上传 Token 工具。
 */
@Slf4j
public class S3MultipartTokenUtils {

    private static SystemConfigService systemConfigService;

    private S3MultipartTokenUtils() {
    }

    /**
     * 生成上传会话 token.
     *
     * @param   storageId
     *          存储源 ID
     * @param   bucket
     *          桶名
     * @param   key
     *          对象 key
     * @param   uploadId
     *          上传 ID
     * @param   partSize
     *          分片大小
     * @param   expireSec
     *          过期时间(秒)
     * @param   failIfExists
     *          完成分片时是否要求目标对象仍不存在
     * @return  token hex 字符串
     */
    public static String generateToken(Integer storageId, String bucket, String key, String uploadId,
                                       Long partSize, Integer expireSec, boolean failIfExists) {
        if (systemConfigService == null) {
            systemConfigService = SpringUtil.getBean(SystemConfigService.class);
        }

        if (expireSec == null || expireSec < 1) {
            expireSec = S3MultipartConstants.DEFAULT_TOKEN_EXPIRE_SECONDS;
        }

        long expireAt = System.currentTimeMillis() + expireSec * 1000L;

        S3MultipartTokenPayload payload = new S3MultipartTokenPayload();
        payload.setStorageId(storageId);
        payload.setBucket(bucket);
        payload.setKey(key);
        payload.setUploadId(uploadId);
        payload.setPartSize(partSize);
        payload.setFailIfExists(failIfExists);
        payload.setExpireAt(expireAt);

        SymmetricCrypto aes = SystemKeySigner.aes(systemConfigService.getAesHexKeyOrGenerate());

        return aes.encryptHex(JsonUtil.toJson(payload));
    }

    /**
     * 解析并校验 token。
     *
     * @param token token hex 字符串
     * @return 解析出的载荷
     */
    public static S3MultipartTokenPayload parseAndValidate(String token) {
        if (systemConfigService == null) {
            systemConfigService = SpringUtil.getBean(SystemConfigService.class);
        }

        SymmetricCrypto aes = SystemKeySigner.aes(systemConfigService.getAesHexKeyOrGenerate());

        try {
            String json = aes.decryptStr(token);
            S3MultipartTokenPayload payload = JsonUtil.parseObject(json, S3MultipartTokenPayload.class);
            if (payload == null || payload.getExpireAt() == null) {
                throw new BizException(ErrorCode.BIZ_UPLOAD_SESSION_EXPIRED);
            }

            long now = System.currentTimeMillis();
            if (payload.getExpireAt() < now) {
                throw new BizException(ErrorCode.BIZ_UPLOAD_SESSION_EXPIRED);
            }

            if (payload.getStorageId() == null || StringUtils.isBlank(payload.getBucket())
                    || StringUtils.isBlank(payload.getKey()) || StringUtils.isBlank(payload.getUploadId())) {
                throw new BizException(ErrorCode.BIZ_UPLOAD_SESSION_EXPIRED);
            }
            return payload;
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.warn("解析 S3 分片 token 失败", e);
            throw new BizException(ErrorCode.BIZ_UPLOAD_SESSION_EXPIRED, e);
        }
    }

}