package im.zhaojun.zfile.module.log.model.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 审计日志动作.
 *
 * @author zhaojun
 */
@Getter
@AllArgsConstructor
public enum AuditLogActionEnum {

    LOGIN_SUCCESS("loginSuccess", AuditLogTypeEnum.LOGIN, "登录成功"),
    LOGIN_FAIL("loginFail", AuditLogTypeEnum.LOGIN, "登录失败"),
    LOGOUT("logout", AuditLogTypeEnum.LOGIN, "注销"),
    USER_CREATE("userCreate", AuditLogTypeEnum.USER, "创建用户"),
    USER_UPDATE("userUpdate", AuditLogTypeEnum.USER, "更新用户"),
    USER_DELETE("userDelete", AuditLogTypeEnum.USER, "删除用户"),
    USER_COPY("userCopy", AuditLogTypeEnum.USER, "复制用户"),
    USER_2FA_BIND("user2faBind", AuditLogTypeEnum.SECURITY, "绑定 2FA"),
    USER_2FA_UPDATE("user2faUpdate", AuditLogTypeEnum.SECURITY, "更新 2FA"),
    USER_2FA_DELETE("user2faDelete", AuditLogTypeEnum.SECURITY, "删除 2FA"),
    PASSKEY_BIND("passkeyBind", AuditLogTypeEnum.SECURITY, "绑定 Passkey"),
    PASSKEY_DELETE("passkeyDelete", AuditLogTypeEnum.SECURITY, "删除 Passkey"),
    SSO_CONFIG_SAVE("ssoConfigSave", AuditLogTypeEnum.SECURITY, "保存 SSO 配置"),
    SSO_CONFIG_DELETE("ssoConfigDelete", AuditLogTypeEnum.SECURITY, "删除 SSO 配置"),
    SSO_CONFIG_SORT("ssoConfigSort", AuditLogTypeEnum.SECURITY, "调整 SSO 配置排序"),
    SSO_BIND("ssoBind", AuditLogTypeEnum.SECURITY, "绑定 SSO 账号"),
    SSO_UNBIND("ssoUnbind", AuditLogTypeEnum.SECURITY, "解绑 SSO 账号"),
    SSO_ADMIN_UNBIND("ssoAdminUnbind", AuditLogTypeEnum.SECURITY, "管理员解绑 SSO 账号"),
    SSO_JIT_CREATE("ssoJitCreate", AuditLogTypeEnum.SECURITY, "SSO 自动创建用户"),
    SESSION_KICKOUT("sessionKickout", AuditLogTypeEnum.SECURITY, "下线在线会话"),
    PERMISSION_TEMPLATE_CREATE("permissionTemplateCreate", AuditLogTypeEnum.SECURITY, "创建权限模板"),
    PERMISSION_TEMPLATE_UPDATE("permissionTemplateUpdate", AuditLogTypeEnum.SECURITY, "更新权限模板"),
    PERMISSION_TEMPLATE_DELETE("permissionTemplateDelete", AuditLogTypeEnum.SECURITY, "删除权限模板"),
    INVITE_BATCH_CREATE("inviteBatchCreate", AuditLogTypeEnum.SECURITY, "生成邀请码批次"),
    INVITE_BATCH_UPDATE("inviteBatchUpdate", AuditLogTypeEnum.SECURITY, "更新邀请码批次"),
    INVITE_BATCH_DELETE("inviteBatchDelete", AuditLogTypeEnum.SECURITY, "删除邀请码批次"),
    INVITE_CODE_UPDATE("inviteCodeUpdate", AuditLogTypeEnum.SECURITY, "更新邀请码"),
    INVITE_CODE_DELETE("inviteCodeDelete", AuditLogTypeEnum.SECURITY, "删除邀请码"),
    MCP_CONFIG_UPDATE("mcpConfigUpdate", AuditLogTypeEnum.CONFIG, "更新 MCP 配置"),
    MCP_TOOL_CALL("mcpToolCall", AuditLogTypeEnum.SECURITY, "MCP 工具调用"),
    MCP_KEY_UPDATE("mcpKeyUpdate", AuditLogTypeEnum.SECURITY, "更新 MCP 密钥"),
    MCP_KEY_CREATE("mcpKeyCreate", AuditLogTypeEnum.SECURITY, "创建 MCP Key"),
    MCP_KEY_DELETE("mcpKeyDelete", AuditLogTypeEnum.SECURITY, "删除 MCP Key"),
    CONFIG_UPDATE("configUpdate", AuditLogTypeEnum.CONFIG, "更新配置"),
    CONFIG_FILE_DOWNLOAD("configFileDownload", AuditLogTypeEnum.CONFIG, "下载外置配置文件"),
    MAIL_CONFIG_UPDATE("mailConfigUpdate", AuditLogTypeEnum.CONFIG, "更新邮件配置"),
    MAIL_TEMPLATE_UPDATE("mailTemplateUpdate", AuditLogTypeEnum.CONFIG, "更新邮件模板"),
    THUMBNAIL_CACHE_CLEAR("thumbnailCacheClear", AuditLogTypeEnum.CONFIG, "清空缩略图缓存"),
    STORAGE_CREATE("storageCreate", AuditLogTypeEnum.STORAGE, "创建存储源"),
    STORAGE_UPDATE("storageUpdate", AuditLogTypeEnum.STORAGE, "更新存储源"),
    STORAGE_DELETE("storageDelete", AuditLogTypeEnum.STORAGE, "删除存储源"),
    STORAGE_COPY("storageCopy", AuditLogTypeEnum.STORAGE, "复制存储源"),
    STORAGE_PASSWORD_UPDATE("storagePasswordUpdate", AuditLogTypeEnum.STORAGE, "更新存储源密码规则"),
    STORAGE_ENABLE("storageEnable", AuditLogTypeEnum.STORAGE, "启用存储源"),
    STORAGE_DISABLE("storageDisable", AuditLogTypeEnum.STORAGE, "停用存储源"),
    STORAGE_FILTER_UPDATE("storageFilterUpdate", AuditLogTypeEnum.STORAGE, "更新存储源过滤规则"),
    STORAGE_README_UPDATE("storageReadmeUpdate", AuditLogTypeEnum.STORAGE, "更新存储源README"),
    STORAGE_SORT("storageSort", AuditLogTypeEnum.STORAGE, "调整存储源排序"),
    STORAGE_USER_PERMISSION_UPDATE("storageUserPermissionUpdate", AuditLogTypeEnum.STORAGE, "更新存储源用户权限"),
    STORAGE_THUMBNAIL_UPDATE("storageThumbnailUpdate", AuditLogTypeEnum.STORAGE, "更新存储源缩略图开关"),
    NETWORK_PROXY_CREATE("networkProxyCreate", AuditLogTypeEnum.STORAGE, "创建网络代理"),
    NETWORK_PROXY_UPDATE("networkProxyUpdate", AuditLogTypeEnum.STORAGE, "更新网络代理"),
    NETWORK_PROXY_DELETE("networkProxyDelete", AuditLogTypeEnum.STORAGE, "删除网络代理"),
    FILE_MKDIR("fileMkdir", AuditLogTypeEnum.FILE, "新建文件夹"),
    FILE_NEW_FILE("fileNewFile", AuditLogTypeEnum.FILE, "新建文件"),
    FILE_UPLOAD("fileUpload", AuditLogTypeEnum.FILE, "上传文件"),
    FILE_UPLOAD_ABORT("fileUploadAbort", AuditLogTypeEnum.FILE, "终止文件上传"),
    FILE_PASSWORD_VERIFY_FAIL("filePasswordVerifyFail", AuditLogTypeEnum.FILE, "文件夹密码校验失败"),
    FILE_DELETE("fileDelete", AuditLogTypeEnum.FILE, "删除文件"),
    FILE_RENAME("fileRename", AuditLogTypeEnum.FILE, "重命名文件"),
    FILE_MOVE("fileMove", AuditLogTypeEnum.FILE, "移动文件"),
    FILE_COPY("fileCopy", AuditLogTypeEnum.FILE, "复制文件"),
    ONLYOFFICE_HISTORY_RESTORE("onlyofficeHistoryRestore", AuditLogTypeEnum.FILE, "恢复文档历史版本"),
    LINK_GENERATE("linkGenerate", AuditLogTypeEnum.LINK, "生成路径直链"),
    SHORT_LINK_CREATE("shortLinkCreate", AuditLogTypeEnum.LINK, "创建短链"),
    SHARE_CREATE("shareCreate", AuditLogTypeEnum.SHARE, "创建分享"),
    SHARE_UPDATE("shareUpdate", AuditLogTypeEnum.SHARE, "更新分享"),
    SHARE_DELETE("shareDelete", AuditLogTypeEnum.SHARE, "删除分享"),
    SHARE_BATCH_DELETE("shareBatchDelete", AuditLogTypeEnum.SHARE, "批量删除分享"),
    SHARE_PASSWORD_VERIFY_FAIL("sharePasswordVerifyFail", AuditLogTypeEnum.SHARE, "分享密码校验失败"),
    LINK_DELETE("linkDelete", AuditLogTypeEnum.LINK, "删除直/短链"),
    LINK_BATCH_DELETE("linkBatchDelete", AuditLogTypeEnum.LINK, "批量删除直/短链"),
    RULE_UPLOAD_SAVE("ruleUploadSave", AuditLogTypeEnum.RULE, "保存上传规则"),
    RULE_UPLOAD_DELETE("ruleUploadDelete", AuditLogTypeEnum.RULE, "删除上传规则"),
    ACCESS_RULE_HIDE_LEGACY("accessRuleHideLegacy", AuditLogTypeEnum.RULE, "隐藏旧版规则入口"),
    ACCESS_RULE_SAVE("accessRuleSave", AuditLogTypeEnum.RULE, "保存访问规则"),
    ACCESS_RULE_ACTIVATE("accessRuleActivate", AuditLogTypeEnum.RULE, "启用新版访问规则"),
    RULE_VIEW_SAVE("ruleViewSave", AuditLogTypeEnum.RULE, "保存显示规则"),
    RULE_VIEW_DELETE("ruleViewDelete", AuditLogTypeEnum.RULE, "删除显示规则"),
    USER_RULE_SAVE("userRuleSave", AuditLogTypeEnum.RULE, "保存用户规则配置"),
    USER_RULE_DELETE("userRuleDelete", AuditLogTypeEnum.RULE, "删除用户规则配置"),
    USER_RULE_COPY("userRuleCopy", AuditLogTypeEnum.RULE, "复制用户规则配置"),
    LOG_LEVEL_UPDATE("logLevelUpdate", AuditLogTypeEnum.LOG_MANAGEMENT, "更新日志级别"),
    LOG_MASKED_HEADERS_UPDATE("logMaskedHeadersUpdate", AuditLogTypeEnum.LOG_MANAGEMENT, "更新日志脱敏请求头"),
    DIAGNOSTIC_LOG_DOWNLOAD("diagnosticLogDownload", AuditLogTypeEnum.LOG_MANAGEMENT, "下载诊断日志"),
    DIAGNOSTIC_RUN("diagnosticRun", AuditLogTypeEnum.LOG_MANAGEMENT, "执行系统诊断"),
    DIAGNOSTIC_START("diagnosticStart", AuditLogTypeEnum.LOG_MANAGEMENT, "启动系统诊断"),
    DIAGNOSTIC_RETRY("diagnosticRetry", AuditLogTypeEnum.LOG_MANAGEMENT, "重试系统诊断"),
    DIAGNOSTIC_CANCEL("diagnosticCancel", AuditLogTypeEnum.LOG_MANAGEMENT, "停止系统诊断"),
    DATABASE_VACUUM("databaseVacuum", AuditLogTypeEnum.LOG_MANAGEMENT, "压缩数据库"),
    AUDIT_LOG_DELETE("auditLogDelete", AuditLogTypeEnum.LOG_MANAGEMENT, "删除审计日志"),
    AUDIT_LOG_BATCH_DELETE("auditLogBatchDelete", AuditLogTypeEnum.LOG_MANAGEMENT, "批量删除审计日志"),
    LOGIN_LOG_DELETE("loginLogDelete", AuditLogTypeEnum.LOG_MANAGEMENT, "删除登录日志"),
    LOGIN_LOG_BATCH_DELETE("loginLogBatchDelete", AuditLogTypeEnum.LOG_MANAGEMENT, "批量删除登录日志"),
    DOWNLOAD_LOG_DELETE("downloadLogDelete", AuditLogTypeEnum.LOG_MANAGEMENT, "删除下载日志"),
    DOWNLOAD_LOG_BATCH_DELETE("downloadLogBatchDelete", AuditLogTypeEnum.LOG_MANAGEMENT, "批量删除下载日志");

    @EnumValue
    @JsonValue
    private final String value;

    private final AuditLogTypeEnum type;

    private final String description;

}