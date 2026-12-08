package im.zhaojun.zfile.module.user.service.login;

import cn.hutool.cache.CacheUtil;
import cn.hutool.cache.impl.FIFOCache;
import cn.hutool.core.lang.UUID;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.captcha.SvgCaptcha;
import im.zhaojun.zfile.module.user.model.result.LoginVerifyImgResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 图片验证码 Service
 *
 * @author zhaojun
 */
@Service
@Slf4j
public class ImgVerifyCodeService {

    /**
     * 最大容量为 100 的验证码缓存，防止恶意请求占满内存. 验证码有效期为 60 秒.
     */
    private final FIFOCache<String, String> verifyCodeCache = CacheUtil.newFIFOCache(100,60 * 1000L);


    /**
     * 生成验证码，并写入缓存中.
     *
     * @return  验证码生成结果
     */
    public LoginVerifyImgResult generatorCaptcha() {
        SvgCaptcha captcha = SvgCaptcha.create(200, 45, 4, 7);
        String code = captcha.getCode();
        String imageBase64 = captcha.getImageBase64Data();

        String uuid = UUID.fastUUID().toString();
        verifyCodeCache.put(uuid, code);

        LoginVerifyImgResult loginVerifyImgResult = new LoginVerifyImgResult();
        loginVerifyImgResult.setImgBase64(imageBase64);
        loginVerifyImgResult.setUuid(uuid);
        return loginVerifyImgResult;
    }


    /**
     * 原子校验并消费验证码，无论校验是否成功都不允许再次使用。缺少 uuid、uuid 不存在或已过期时一律校验失败。
     *
     * @param   uuid
     *          验证码 uuid
     * @param   code
     *          验证码
     */
    public synchronized void checkAndRemoveCaptcha(String uuid, String code) {
        String expectedCode = null;
        if (StringUtils.isNotEmpty(uuid)) {
            expectedCode = verifyCodeCache.get(uuid);
            verifyCodeCache.remove(uuid);
        }
        if (expectedCode == null || !expectedCode.equalsIgnoreCase(code)) {
            throw new BizException(ErrorCode.BIZ_VERIFY_CODE_ERROR);
        }
    }


}