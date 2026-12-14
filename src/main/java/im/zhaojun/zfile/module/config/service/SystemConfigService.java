package im.zhaojun.zfile.module.config.service;

import cn.hutool.core.util.HexUtil;
import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.symmetric.SymmetricAlgorithm;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.*;
import im.zhaojun.zfile.module.config.constant.SystemConfigConstant;
import im.zhaojun.zfile.module.config.mapper.SystemConfigMapper;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.model.entity.SystemConfig;
import im.zhaojun.zfile.module.user.constant.SessionConstant;
import im.zhaojun.zfile.module.user.model.enums.LoginCaptchaModeEnum;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;
import java.util.*;
import java.util.function.Supplier;

/**
 * 系统设置 Service
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class SystemConfigService {

    public static final String CACHE_NAME = "systemConfig";

    private static final ScopedValue<String> DOWNLOAD_BASE_URL = ScopedValue.newInstance();

    @Resource
    private SystemConfigMapper systemConfigMapper;

    @Resource
    private CacheManager cacheManager;

    @Resource
    private SystemConfigQueryService systemConfigQueryService;

    @Resource
    private SystemConfigCommandService systemConfigCommandService;

    /**
     * 获取系统设置, 优先从缓存读取.
     *
     * @return  系统设置
     */
    public SystemConfigDTO getSystemConfig() {
        return systemConfigQueryService.getSystemConfig();
    }

    /**
     * 获取会话有效期配置完整的系统设置.
     *
     * @return  系统设置
     *
     * @throws  BizException 会话有效期选项为空、缺少默认值或默认值不在选项内时抛出
     */
    public SystemConfigDTO requireSessionConfig() {
        SystemConfigDTO config = getSystemConfig();
        List<Integer> options = config.getSessionExpireOptions();
        Integer defaultMinutes = config.getSessionExpireDefault();
        if (options == null || options.isEmpty() || defaultMinutes == null || !options.contains(defaultMinutes)) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "会话有效期配置缺失或无效");
        }
        return config;
    }


    /**
     * 更新系统设置, 缓存失效与运行时配置刷新见 {@link SystemConfigCommandService#updateSystemConfig}.
     *
     * @param   systemConfigDTO
     *          系统设置 dto
     */
    public void updateSystemConfig(SystemConfigDTO systemConfigDTO) {
        systemConfigCommandService.updateSystemConfig(systemConfigDTO);
    }


    /**
     * 获取 AES Hex 格式密钥
     *
     * @return  AES Hex 格式密钥
     */
    public synchronized String getAesHexKeyOrGenerate() {
        SystemConfigDTO systemConfigDTO = getSystemConfig();
        String aesHexKey = systemConfigDTO.getRsaHexKey();
        if (StringUtils.isEmpty(aesHexKey)) {
            byte[] key = SecureUtil.generateKey(SymmetricAlgorithm.AES.getValue()).getEncoded();
            aesHexKey = HexUtil.encodeHexStr(key);

            SystemConfig aesKeyConfig = systemConfigMapper.findByName(SystemConfigConstant.AES_HEX_KEY);
            aesKeyConfig.setValue(aesHexKey);
            systemConfigMapper.updateById(aesKeyConfig);
            systemConfigDTO.setRsaHexKey(aesHexKey);

            Cache cache = cacheManager.getCache(CACHE_NAME);
            Optional.ofNullable(cache).ifPresent(cache1 -> cache1.put(SystemConfigQueryService.CACHE_KEY, systemConfigDTO));
        }
        return aesHexKey;
    }


    /**
     * 获取前端站点域名
     *
     * @return  前端站点域名
     */
    public String getFrontDomain() {
        SystemConfigDTO systemConfigDTO = getSystemConfig();
        return systemConfigDTO.getFrontDomain();
    }


    /**
     * 获取实际的前端站点域名
     *
     * @return  实际的前端站点域名
     */
    public String getRealFrontDomain() {
        SystemConfigDTO systemConfigDTO = getSystemConfig();
        return StringUtils.firstNonNull(systemConfigDTO.getFrontDomain(), getAxiosFromDomainOrSetting(), RequestHolder.getOriginAddress());
    }


    /**
     * 依次使用强制后端地址、axios-from、请求服务器地址作为后端站点地址。
     * 经过代理时，请求服务器地址可能与外部可访问地址不同。
     *
     * @return  后端站点地址
     */
    public String getAxiosFromDomainOrSetting() {
        if (DOWNLOAD_BASE_URL.isBound()) {
            return DOWNLOAD_BASE_URL.get();
        }
        SystemConfigDTO systemConfigDTO = getSystemConfig();
        if (StringUtils.isNotBlank(systemConfigDTO.getForceBackendAddress())) {
            return systemConfigDTO.getForceBackendAddress();
        } else if (StringUtils.isNotEmpty(RequestHolder.getAxiosFrom())) {
            return RequestHolder.getAxiosFrom();
        } else {
            return RequestHolder.getRequestServerAddress();
        }
    }

    public String getOnlyOfficeBackendAddress() {
        String baseUrl = getSystemConfig().getOnlyOfficeCallbackBaseUrl();
        return StringUtils.isNotBlank(baseUrl) ? baseUrl : getAxiosFromDomainOrSetting();
    }

    // 限定在驱动生成 ZFile 下载链接期间，避免替换存储厂商签发的直链或影响普通浏览。
    public <T> T withOnlyOfficeDownloadAddress(Supplier<T> lookup) {
        String baseUrl = getSystemConfig().getOnlyOfficeCallbackBaseUrl();
        return StringUtils.isBlank(baseUrl) ? lookup.get() : ScopedValue.where(DOWNLOAD_BASE_URL, baseUrl).call(lookup::get);
    }

    static String frontPageUrl(SystemConfigDTO config, String path) {
        String domain = config.getFrontDomain();
        return StringUtils.isBlank(domain) ? path : StringUtils.concat(domain.trim(), path);
    }

    /**
     * 前端 /403 页面地址.
     *
     * @return 前端 /403 页面地址
     */
    public String getForbiddenUrl() {
        return getForbiddenUrl(null, null);
    }

    /**
     * 前端 /403 页面地址.
     *
     * @param   code
     *          错误码
     *
     * @param   message
     *          错误信息
     *
     * @return 前端 /403 页面地址
     */
    public String getForbiddenUrl(String code, String message) {
        return buildErrorPageUrl("/403", code, message);
    }

    /**
     * 前端 /404 页面地址.
     *
     * @param   code
     *          错误码
     *
     * @param   message
     *          错误信息
     *
     * @return 前端 /404 页面地址
     */
    public String getNotFoundUrl(String code, String message) {
        return buildErrorPageUrl("/404", code, message);
    }

    /**
     * 前端 /500 页面地址.
     *
     * @param   code
     *          错误码
     *
     * @param   message
     *          错误信息
     *
     * @return 前端 /500 页面地址
     */
    public String getErrorPageUrl(String code, String message) {
        return buildErrorPageUrl("/500", code, message);
    }

    /**
     * 拼接前端错误页地址，code、message 为可选查询参数，为空白时不附加.
     */
    private String buildErrorPageUrl(String path, String code, String message) {
        Map<String, Object> query = new LinkedHashMap<>();
        if (StringUtils.isNotBlank(code)) {
            query.put("code", code);
        }
        if (StringUtils.isNotBlank(message)) {
            query.put("message", message);
        }
        return RestClientSupport.appendQueryParams(frontPageUrl(getSystemConfig(), path), query);
    }

    /**
     * 重置全局登录验证码与人机验证配置。
     */
    public void resetLoginVerifyMode() {
        SystemConfigDTO systemConfigDTO = new SystemConfigDTO();
        systemConfigDTO.setPasswordLoginEnable(true);
        systemConfigDTO.setLoginCaptchaMode(LoginCaptchaModeEnum.OFF);
        systemConfigDTO.setLoginTurnstileEnable(false);
        systemConfigDTO.setLoginTurnstileSiteKey("");
        systemConfigDTO.setLoginTurnstileSecretKey("");
        updateSystemConfig(systemConfigDTO);
    }

    /**
     * 计算会话超时秒数；未传值时使用系统默认值，显式传入无效值时拒绝。
     * 特殊取值见 {@link SessionConstant}。
     *
     * @param   sessionExpireMinutes
     *          客户端传入的会话有效期（分钟），可为 null
     *
     * @return  会话超时时间（秒）
     */
    public long calculateSessionTimeoutSeconds(Integer sessionExpireMinutes) {
        SystemConfigDTO systemConfig = requireSessionConfig();
        Integer defaultMinutes = systemConfig.getSessionExpireDefault();

        if (sessionExpireMinutes == null) {
            sessionExpireMinutes = defaultMinutes;
        }

        List<Integer> allowedOptions = systemConfig.getSessionExpireOptions();
        if (!allowedOptions.contains(sessionExpireMinutes)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "不支持的会话有效期: " + sessionExpireMinutes);
        }

        if (sessionExpireMinutes == SessionConstant.SESSION_NEVER_EXPIRE) {
            return SessionConstant.SESSION_NEVER_EXPIRE;
        } else if (sessionExpireMinutes == SessionConstant.SESSION_CURRENT_ONLY) {
            return SessionConstant.SESSION_CURRENT_ONLY_TIMEOUT_SECONDS;
        } else {
            return sessionExpireMinutes * SessionConstant.SECONDS_PER_MINUTE;
        }
    }

}