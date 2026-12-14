package im.zhaojun.zfile.module.config.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.UrlUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.model.request.UpdateAccessSettingRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateLinkSettingRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateSessionConfigRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateShareConfigRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateSecuritySettingRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateUploadSettingRequest;
import im.zhaojun.zfile.module.link.model.entity.ShortLink;
import im.zhaojun.zfile.module.storage.constant.ReservedStorageKeywords;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.result.TusStorageStatusResult;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.tus.TusStorageInspector;
import im.zhaojun.zfile.module.user.service.login.TurnstileVerifyService;
import im.zhaojun.zfile.module.user.service.login.TurnstileVerifyService.TurnstileConfig;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 后台配置接口校验与敏感字段处理服务。
 *
 * @author zhaojun
 */
@Service
@RequiredArgsConstructor
public class AdminConfigValidationService {

    private static final String TURNSTILE_CONFIG_ACTION = "login_config";

    private static final int ACCESS_RULE_LIMIT = 200;

    private static final int ACCESS_UA_RULE_MAX_LENGTH = 512;

    private static final int CLIENT_IP_HEADER_LIMIT = 50;

    private static final int CLIENT_IP_HEADER_MAX_LENGTH = 128;

    private static final Pattern HTTP_HEADER_NAME_PATTERN =
            Pattern.compile("^[!#$%&'*+.^_`|~0-9A-Za-z-]+$");

    private final StorageSourceService storageSourceService;

    private final TurnstileVerifyService turnstileVerifyService;

    public String normalizeOnlyOfficeCallbackBaseUrl(String value) {
        String baseUrl = value.strip();
        if (baseUrl.isEmpty()) {
            return "";
        }
        URI uri = UrlUtils.parseHttpUri(baseUrl);
        if (uri == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                || uri.getRawAuthority().endsWith(":") || uri.getPort() == 0 || uri.getPort() > 65535) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST,
                    "OnlyOffice 安全回调地址须为有效的 HTTP 或 HTTPS 地址，不能包含凭据、查询参数或锚点");
        }
        return StringUtils.trimEndSlashes(baseUrl);
    }

    /**
     * 登录 Turnstile 最终配置发生变化且保持启用时，使用待保存配置校验一次 Token。
     *
     * @param   request
     *          安全设置请求
     * @param   currentConfig
     *          当前系统配置
     * @param   clientIp
     *          当前管理员客户端 IP
     */
    public void verifyLoginTurnstileConfigIfRequired(UpdateSecuritySettingRequest request,
                                                      SystemConfigDTO currentConfig,
                                                      String clientIp) {
        TurnstileConfig current = currentConfig == null
                ? new TurnstileConfig(false, null, null)
                : new TurnstileConfig(BooleanUtils.isTrue(currentConfig.getLoginTurnstileEnable()),
                        currentConfig.getLoginTurnstileSiteKey(), currentConfig.getLoginTurnstileSecretKey());
        TurnstileConfig updated = new TurnstileConfig(
                request.getLoginTurnstileEnable() == null
                        ? current.enabled()
                        : BooleanUtils.isTrue(request.getLoginTurnstileEnable()),
                request.getLoginTurnstileSiteKey() == null ? current.siteKey() : request.getLoginTurnstileSiteKey(),
                resolveSensitiveValue(request.getLoginTurnstileSecretKey(), request.getClearLoginTurnstileSecretKey(),
                        current.secretKey()));
        turnstileVerifyService.verifyConfigIfChanged(current, updated, request.getLoginTurnstileToken(), clientIp,
                TURNSTILE_CONFIG_ACTION);
    }

    /**
     * 将安全设置请求中的敏感字段语义应用到目标 DTO。
     *
     * @param   request
     *          安全设置请求
     *
     * @param   target
     *          目标系统配置 DTO
     */
    public void applySecuritySensitiveFields(UpdateSecuritySettingRequest request, SystemConfigDTO target) {
        target.setLoginTurnstileSecretKey(resolveSensitiveUpdateValue(
                request.getLoginTurnstileSecretKey(),
                request.getClearLoginTurnstileSecretKey()
        ));
    }

    /**
     * 校验默认会话有效期在可选项中，否则登录页没有可预选的默认项。
     *
     * @param   request
     *          会话设置请求
     */
    public void validateSessionSetting(UpdateSessionConfigRequest request) {
        if (!request.getSessionExpireOptions().contains(request.getSessionExpireDefault())) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "默认会话有效期必须在可选项中");
        }
    }

    /**
     * 缓存路径改为非空的新值时，确认当前运行账户能在该目录写入上传数据和锁文件。
     *
     * <p>未改动的路径不再检查，已保存的不可用路径不阻止保存其他上传设置，其状态由上传设置页的缓存目录检查展示。
     *
     * @param   request
     *          上传设置请求
     *
     * @param   currentConfig
     *          当前系统配置
     */
    public void validateUploadSetting(UpdateUploadSettingRequest request, SystemConfigDTO currentConfig) {
        String storagePath = request.getTusStoragePath();
        if (StringUtils.isBlank(storagePath) || Objects.equals(storagePath, currentConfig.getTusStoragePath())) {
            return;
        }
        TusStorageStatusResult storageStatus = TusStorageInspector.inspect(storagePath);
        if (!storageStatus.available()) {
            throw new BizException(ErrorCode.BIZ_TUS_STORAGE_PATH_UNAVAILABLE,
                    "上传缓存目录不可用（运行账户 " + storageStatus.runAsUser() + "）：" + storageStatus.reason());
        }
    }

    /**
     * 校验默认分享有效期：创建分享时以它作为初始时长，因此必须在可选项中，且不能是没有确定时长的 {@code -2}（自定义日期）。
     *
     * @param   request
     *          分享设置请求
     */
    public void validateShareSetting(UpdateShareConfigRequest request) {
        Integer shareExpireDefault = request.getShareExpireDefault();
        if (shareExpireDefault == -2) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "默认分享有效期不能为自定义");
        }
        if (!request.getShareExpireOptions().contains(shareExpireDefault)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "默认分享有效期必须在可选项中");
        }
    }

    /**
     * 校验访问控制设置请求。
     *
     * @param   settingRequest
     *          访问控制设置请求
     * @param   httpRequest
     *          当前 HTTP 请求，用于验证候选客户端 IP 配置
     */
    public void validateAccessSetting(UpdateAccessSettingRequest settingRequest, HttpServletRequest httpRequest) {
        validateAccessBlocklists(settingRequest);
        validateClientIpSetting(settingRequest, httpRequest);
    }

    public void validateAccessBlocklists(UpdateAccessSettingRequest settingRequest) {
        List<String> ipRules = StringUtils.splitLines(settingRequest.getAccessIpBlocklist());
        if (ipRules.size() > ACCESS_RULE_LIMIT) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "访问 IP 黑名单数量不能超过 " + ACCESS_RULE_LIMIT + " 条");
        }
        for (String ipRule : ipRules) {
            if (!ClientIpUtils.isValidIpRule(ipRule)) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "访问 IP 黑名单格式不合法: " + ipRule);
            }
        }

        List<String> uaRules = StringUtils.splitLines(settingRequest.getAccessUaBlocklist());
        if (uaRules.size() > ACCESS_RULE_LIMIT) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "访问 UA 黑名单数量不能超过 " + ACCESS_RULE_LIMIT + " 条");
        }
        for (String uaRule : uaRules) {
            if (uaRule.length() > ACCESS_UA_RULE_MAX_LENGTH) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "访问 UA 黑名单单条长度不能超过 " + ACCESS_UA_RULE_MAX_LENGTH + " 个字符");
            }
        }
    }

    public void validateClientIpSetting(UpdateAccessSettingRequest settingRequest, HttpServletRequest httpRequest) {
        List<String> clientIpHeaders = validateClientIpHeaders(
                ClientIpUtils.normalizeConfiguredHeaders(settingRequest.getCustomClientIpHeaders()));
        List<String> trustedProxyRules = validateTrustedProxyRules(settingRequest.getTrustedProxyCidrs());
        if (!trustedProxyRules.isEmpty() && clientIpHeaders.isEmpty()) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "配置可信代理时，客户端 IP 请求头列表不能为空");
        }
        settingRequest.setCustomClientIpHeaders(String.join("\n", clientIpHeaders));
        settingRequest.setTrustedProxyCidrs(String.join("\n", trustedProxyRules));

        ClientIpUtils.ClientIpInspection inspection = ClientIpUtils.inspect(
                httpRequest,
                settingRequest.getCustomClientIpHeaders(),
                settingRequest.getTrustedProxyCidrs());
        if (inspection.remoteAddress() == null) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "当前请求无法获取 TCP 对端 IP，不能保存客户端 IP 识别配置");
        }
    }

    /**
     * 校验本次提交的短链有效期选项和直链前缀。
     *
     * @param   request
     *          直链设置请求
     */
    public void validateLinkSetting(UpdateLinkSettingRequest request) {
        if (request.getLinkExpireTimes() != null) {
            for (var option : request.getLinkExpireTimes()) {
                Long seconds = option == null ? null : option.getSeconds();
                if (seconds == null || (seconds <= 0 && !ShortLink.PERMANENT_EXPIRE_TIME.equals(seconds))) {
                    throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "短链有效期 seconds 必须为正数或 -1（永久）");
                }
            }
        }
        if (request.getDirectLinkPrefix() != null) {
            validateDirectLinkPrefix(request.getDirectLinkPrefix());
        }
    }

    void validateDirectLinkPrefix(String prefix) {
        if (!ReservedStorageKeywords.isValidPathSegment(prefix)) {
            throw new BizException(ErrorCode.BIZ_DIRECT_LINK_PREFIX_INVALID);
        }
        // 校验是否占用了系统关键字(默认直链前缀除外)
        String normalized = ReservedStorageKeywords.normalize(prefix);
        if (!ReservedStorageKeywords.DEFAULT_DIRECT_LINK_PREFIX.equals(normalized)
                && ReservedStorageKeywords.isReserved(prefix)) {
            throw new BizException(ErrorCode.BIZ_DIRECT_LINK_PREFIX_INVALID);
        }
        // 校验是否与存储源别名冲突
        List<StorageSource> storageSources = storageSourceService.findAllOrderByOrderNum();
        for (StorageSource storageSource : storageSources) {
            String existingKey = ReservedStorageKeywords.normalize(storageSource.getKey());
            if (!existingKey.isEmpty() && existingKey.equals(normalized)) {
                throw new BizException(ErrorCode.BIZ_DIRECT_LINK_PREFIX_INVALID);
            }
        }
    }

    /**
     * 解析敏感字段提交后的最终值，未提交新值时沿用当前值.
     *
     * @param   requestValue
     *          请求中的新值
     * @param   clearFlag
     *          是否清空
     * @param   currentValue
     *          当前保存的值
     * @return  最终值
     */
    private String resolveSensitiveValue(String requestValue, Boolean clearFlag, String currentValue) {
        String updateValue = resolveSensitiveUpdateValue(requestValue, clearFlag);
        return updateValue == null ? currentValue : updateValue;
    }

    /**
     * 解析敏感字段的更新值：清空标记优先返回空串；新值为空白时返回 null，表示不更新该字段.
     *
     * @param   requestValue
     *          请求中的新值
     * @param   clearFlag
     *          是否清空
     * @return  待写入的值，null 表示保持不变
     */
    public String resolveSensitiveUpdateValue(String requestValue, Boolean clearFlag) {
        if (BooleanUtils.isTrue(clearFlag)) {
            return "";
        }
        if (requestValue == null || requestValue.isBlank()) {
            return null;
        }
        return requestValue;
    }

    private List<String> validateClientIpHeaders(String configuredHeaders) {
        List<String> headers = StringUtils.splitLines(configuredHeaders);
        if (headers.size() > CLIENT_IP_HEADER_LIMIT) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "客户端 IP 请求头数量不能超过 " + CLIENT_IP_HEADER_LIMIT + " 个");
        }
        List<String> normalizedHeaders = new ArrayList<>(headers.size());
        Set<String> uniqueHeaders = new LinkedHashSet<>();
        for (String header : headers) {
            if (header.length() > CLIENT_IP_HEADER_MAX_LENGTH || !HTTP_HEADER_NAME_PATTERN.matcher(header).matches()) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "客户端 IP 请求头名称不合法: " + header);
            }
            String normalizedHeader = header.toLowerCase(Locale.ROOT);
            if (uniqueHeaders.add(normalizedHeader)) {
                normalizedHeaders.add(header);
            }
        }
        return normalizedHeaders;
    }

    private List<String> validateTrustedProxyRules(String configuredRules) {
        List<String> rules = StringUtils.splitLines(configuredRules);
        if (rules.size() > ACCESS_RULE_LIMIT) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "可信代理 IP/CIDR 数量不能超过 " + ACCESS_RULE_LIMIT + " 条");
        }
        for (String rule : rules) {
            if (!ClientIpUtils.isValidIpRule(rule)) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "可信代理 IP/CIDR 格式不合法: " + rule);
            }
        }
        return new ArrayList<>(new LinkedHashSet<>(rules));
    }

}