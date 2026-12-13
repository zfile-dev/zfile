package im.zhaojun.zfile.module.mail.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.mail.mapper.MailConfigMapper;
import im.zhaojun.zfile.module.mail.model.entity.MailConfig;
import im.zhaojun.zfile.module.mail.model.enums.MailSecurityMode;
import im.zhaojun.zfile.module.mail.model.request.UpdateMailConfigRequest;
import im.zhaojun.zfile.module.mail.model.result.MailConfigResult;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 邮件服务配置管理。
 */
@Service
public class MailConfigService {

    private static final int CONFIG_ID = 1;

    private static final MailSecurityMode DEFAULT_SECURITY_MODE = MailSecurityMode.STARTTLS;

    private static final int DEFAULT_CONNECTION_TIMEOUT_MS = 5000;

    private static final int DEFAULT_READ_TIMEOUT_MS = 10000;

    private static final int DEFAULT_WRITE_TIMEOUT_MS = 10000;

    @Resource
    private MailConfigMapper mailConfigMapper;

    @Resource
    private SystemConfigService systemConfigService;

    @Resource
    private AuditLogService auditLogService;

    /**
     * 获取邮件配置。
     *
     * @return  脱敏后的邮件配置
     */
    public MailConfigResult getConfigResult() {
        MailConfig config = getConfig();
        MailConfigResult result = new MailConfigResult();
        result.setHost(config.getHost());
        result.setPort(config.getPort());
        result.setUsername(config.getUsername());
        result.setPasswordConfigured(StringUtils.isNotBlank(config.getPassword()));
        result.setFromAddress(config.getFromAddress());
        result.setFromName(config.getFromName());
        result.setSecurityMode(config.getSecurityMode());
        result.setConnectionTimeoutMs(config.getConnectionTimeoutMs());
        result.setReadTimeoutMs(config.getReadTimeoutMs());
        result.setWriteTimeoutMs(config.getWriteTimeoutMs());
        result.setConfigured(isConfigured(config));
        SystemConfigDTO systemConfig = systemConfigService.getSystemConfig();
        result.setPasswordResetEnabled(Boolean.TRUE.equals(systemConfig.getPasswordResetEnabled()));
        result.setEmailLoginEnabled(Boolean.TRUE.equals(systemConfig.getEmailLoginEnabled()));
        result.setRegistrationEnabled(Boolean.TRUE.equals(systemConfig.getRegistrationEnabled()));
        result.setRegistrationEmailVerificationEnabled(Boolean.TRUE.equals(systemConfig.getRegistrationEmailVerificationEnabled()));
        return result;
    }

    /**
     * 保存邮件配置。
     *
     * @param   request
     *          邮件配置请求
     */
    @Transactional(rollbackFor = Exception.class)
    public void updateConfig(UpdateMailConfigRequest request) {
        boolean enableRegistrationEmail = Boolean.TRUE.equals(request.getRegistrationEmailVerificationEnabled());
        if (enableRegistrationEmail && !Boolean.TRUE.equals(systemConfigService.getSystemConfig().getRegistrationEnabled())) {
            throw new BizException(ErrorCode.BIZ_REGISTRATION_DISABLED);
        }
        MailConfig existing = getConfig();
        if (request.hasSmtpChanges()) {
            MailConfig config = merge(request, existing);
            validate(config);
            config.setUpdateTime(new Date());
            if (mailConfigMapper.updateById(config) != 1) {
                throw new BizException(ErrorCode.BIZ_MAIL_CONFIG_INVALID);
            }
            auditLogService.success(AuditLogActionEnum.MAIL_CONFIG_UPDATE, "MAIL_CONFIG", CONFIG_ID,
                    "SMTP 邮件配置", "更新 SMTP 邮件配置", buildAuditDetail(existing, config));
        } else if (enableRegistrationEmail || Boolean.TRUE.equals(request.getEmailLoginEnabled())
                || Boolean.TRUE.equals(request.getPasswordResetEnabled())) {
            validate(existing);
        }
        if (request.getPasswordResetEnabled() != null || request.getEmailLoginEnabled() != null
                || request.getRegistrationEmailVerificationEnabled() != null) {
            SystemConfigDTO update = new SystemConfigDTO();
            update.setPasswordResetEnabled(request.getPasswordResetEnabled());
            update.setEmailLoginEnabled(request.getEmailLoginEnabled());
            update.setRegistrationEmailVerificationEnabled(request.getRegistrationEmailVerificationEnabled());
            systemConfigService.updateSystemConfig(update);
        }
    }

    /**
     * 合并草稿配置与已保存的敏感字段。
     *
     * @param   request
     *          配置草稿
     * @return  可用于测试或保存的完整配置
     */
    public MailConfig merge(UpdateMailConfigRequest request) {
        return merge(request, getConfig());
    }

    /**
     * 基于显式提交的草稿构造独立测试配置，不借用数据库已保存的凭据或其他字段。
     *
     * @param   request
     *          测试草稿请求
     * @return  独立的邮件连接配置
     */
    public MailConfig buildStandaloneDraft(UpdateMailConfigRequest request) {
        MailConfig config = new MailConfig();
        config.setHost(request.getHost());
        config.setPort(request.getPort());
        config.setUsername(request.getUsername());
        config.setPassword(request.getPassword());
        config.setFromAddress(request.getFromAddress());
        config.setFromName(request.getFromName());
        config.setSecurityMode(request.getSecurityMode() == null ? DEFAULT_SECURITY_MODE : request.getSecurityMode());
        config.setConnectionTimeoutMs(request.getConnectionTimeoutMs() == null
                ? DEFAULT_CONNECTION_TIMEOUT_MS : request.getConnectionTimeoutMs());
        config.setReadTimeoutMs(request.getReadTimeoutMs() == null
                ? DEFAULT_READ_TIMEOUT_MS : request.getReadTimeoutMs());
        config.setWriteTimeoutMs(request.getWriteTimeoutMs() == null
                ? DEFAULT_WRITE_TIMEOUT_MS : request.getWriteTimeoutMs());
        return config;
    }

    private MailConfig merge(UpdateMailConfigRequest request, MailConfig existing) {
        MailConfig config = new MailConfig();
        config.setId(CONFIG_ID);
        config.setHost(valueOrExisting(request.getHost(), existing.getHost()));
        config.setPort(request.getPort() == null ? existing.getPort() : request.getPort());
        config.setUsername(valueOrExisting(request.getUsername(), existing.getUsername()));
        if (StringUtils.isBlank(config.getUsername()) || Boolean.TRUE.equals(request.getClearPassword())) {
            config.setPassword(null);
        } else {
            config.setPassword(StringUtils.isBlank(request.getPassword()) ? existing.getPassword() : request.getPassword());
        }
        config.setFromAddress(valueOrExisting(request.getFromAddress(), existing.getFromAddress()));
        config.setFromName(valueOrExisting(request.getFromName(), existing.getFromName()));
        config.setSecurityMode(request.getSecurityMode() == null ? existing.getSecurityMode() : request.getSecurityMode());
        config.setConnectionTimeoutMs(request.getConnectionTimeoutMs() == null ? existing.getConnectionTimeoutMs() : request.getConnectionTimeoutMs());
        config.setReadTimeoutMs(request.getReadTimeoutMs() == null ? existing.getReadTimeoutMs() : request.getReadTimeoutMs());
        config.setWriteTimeoutMs(request.getWriteTimeoutMs() == null ? existing.getWriteTimeoutMs() : request.getWriteTimeoutMs());
        return config;
    }

    private Map<String, Object> buildAuditDetail(MailConfig oldConfig, MailConfig newConfig) {
        List<Map<String, Object>> changes = new ArrayList<>();
        AuditValueFormatter.addChange(changes, "host", oldConfig.getHost(), newConfig.getHost());
        AuditValueFormatter.addChange(changes, "port", oldConfig.getPort(), newConfig.getPort());
        AuditValueFormatter.addChange(changes, "username", oldConfig.getUsername(), newConfig.getUsername());
        AuditValueFormatter.addChange(changes, "password", oldConfig.getPassword(), newConfig.getPassword());
        AuditValueFormatter.addChange(changes, "fromAddress", oldConfig.getFromAddress(), newConfig.getFromAddress());
        AuditValueFormatter.addChange(changes, "fromName", oldConfig.getFromName(), newConfig.getFromName());
        AuditValueFormatter.addChange(changes, "securityMode", oldConfig.getSecurityMode(), newConfig.getSecurityMode());
        AuditValueFormatter.addChange(changes, "connectionTimeoutMs",
                oldConfig.getConnectionTimeoutMs(), newConfig.getConnectionTimeoutMs());
        AuditValueFormatter.addChange(changes, "readTimeoutMs",
                oldConfig.getReadTimeoutMs(), newConfig.getReadTimeoutMs());
        AuditValueFormatter.addChange(changes, "writeTimeoutMs",
                oldConfig.getWriteTimeoutMs(), newConfig.getWriteTimeoutMs());
        return AuditValueFormatter.buildChangeDetail(changes);
    }

    /**
     * 获取原始邮件配置。配置行及安全模式、超时默认值由数据库迁移写入。
     *
     * @return  邮件配置
     */
    public MailConfig getConfig() {
        return mailConfigMapper.selectById(CONFIG_ID);
    }

    /**
     * 校验邮件配置是否可以建立 SMTP 连接。
     *
     * @param   config
     *          邮件配置
     */
    public void validate(MailConfig config) {
        if (!isConfigured(config)) {
            throw new BizException(ErrorCode.BIZ_MAIL_CONFIG_INVALID);
        }
        if (containsHeaderBreak(config.getFromName()) || containsHeaderBreak(config.getFromAddress())) {
            throw new BizException(ErrorCode.BIZ_MAIL_CONFIG_INVALID);
        }
    }

    private boolean isConfigured(MailConfig config) {
        return config != null && StringUtils.isNotBlank(config.getHost())
                && config.getPort() != null
                && StringUtils.isNotBlank(config.getFromAddress())
                && (StringUtils.isBlank(config.getUsername())
                || StringUtils.isNotBlank(config.getPassword()));
    }

    private String valueOrExisting(String value, String existing) {
        return value == null ? existing : value;
    }

    private boolean containsHeaderBreak(String value) {
        return value != null && (value.contains("\r") || value.contains("\n"));
    }

}