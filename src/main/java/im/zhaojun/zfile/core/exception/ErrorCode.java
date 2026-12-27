package im.zhaojun.zfile.core.exception;

import lombok.Getter;

/**
 * 异常信息枚举类
 *
 * <p>编码首位表示类别：5xxxx 系统异常，4xxxx 业务异常，3xxxx 无权限，2xxxx 授权校验。
 * 业务异常的第二位按初始化、文件管理、登录和管理员端分组，见下方分组说明。
 *
 * <p>HTTP 状态码按错误原因选择，与编码类别无关：请求参数或内容不合法 400，未登录或登录凭证无效 401，
 * 已登录但无权限、需要密码或功能未开启 403，目标不存在 404，请求方法不受支持 405，与当前状态冲突（已存在、
 * 正在执行、并发修改）409，链接或会话已失效 410，请求体过大 413，请求过于频繁 429，服务端配置、存储源或第三方服务
 * 失败 500，服务端资源暂时耗尽 503。前端上传在非覆盖策略下把 409 和 412 当作目标已存在，上传链路中的其他错误不能使用这两个状态码。
 *
 * @author zhaojun
 */
@Getter
public enum ErrorCode {

    SYSTEM_ERROR("50000", "系统异常", 500),
    INVALID_STORAGE_SOURCE("50001", "无效或初始化失败的存储源", 404),
    DEMO_SITE_DISABLE_OPERATOR("50002", "演示站点不允许此操作", 403),
    SYSTEM_FOLDER_READ_FAILED("50003", "无法读取目录，请检查存储源连接或目录权限", 500),
    SYSTEM_TUS_STORAGE_UNAVAILABLE("50004", "上传缓存目录不可用，请联系管理员", 500),
    SYSTEM_TURNSTILE_UNAVAILABLE("50005", "人机验证服务暂时不可用，请稍后重试", 500),

    // 业务异常
    BIZ_ERROR("40000", "操作失败", 500),
    BIZ_NOT_FOUND("40400", "请求的资源不存在", 404),
    BIZ_FORBIDDEN("40300", "没有权限执行此操作", 403),
    BIZ_CONFLICT("40900", "操作与当前状态冲突，请刷新后重试", 409),

    // 第二位为 0 时，是系统初始化相关错误
    BIZ_SYSTEM_ALREADY_INIT("40001", "系统已初始化，请勿重复初始化", 409),
    BIZ_SYSTEM_INIT_ERROR("40002", "系统初始化错误", 500),
    BIZ_SYSTEM_NOT_INIT("40003", "系统尚未初始化，请先在网页完成系统初始化", 409),

    // 第二位为 1 时，是前台(文件管理)错误
    BIZ_BAD_REQUEST("41000", "请求参数异常", 400),
    BIZ_UNSUPPORTED_PROXY_DOWNLOAD("41001", "该存储源不支持代理下载", 400),
    BIZ_INVALID_SIGNATURE("41002", "签名无效或下载地址已过期", 403),
    BIZ_PREVIEW_FILE_SIZE_EXCEED("41003", "预览文本文件大小超出系统限制", 400),
    BIZ_FILE_NOT_EXIST("41004", "文件不存在", 404),
    BIZ_ACCESS_TOO_FREQUENT("41005", "请求太频繁了，请稍后再试", 429),
    BIZ_UPLOAD_FILE_ERROR("41010", "上传文件失败", 500),
    BIZ_UPLOAD_FILE_TIMEOUT_ERROR("41074", "上传文件超时", 500),
    BIZ_EXPIRE_TIME_ILLEGAL("41007", "过期时间不合法", 400),
    BIZ_DELETE_FILE_NOT_EMPTY("41008", "非空文件夹不允许删除", 409),
    BIZ_MOUNT_PROTECTED("41087", "此路径涉及挂载目录，请先在后台调整挂载路径", 403),
    BIZ_FILE_PATH_ILLEGAL("41009", "文件名/路径存在安全隐患", 400),
    BIZ_DIRECT_LINK_NOT_ALLOWED("41011", "当前系统不允许使用直链", 403),
    BIZ_SHORT_LINK_NOT_ALLOWED("41012", "当前系统不允许使用短链", 403),
    BIZ_SHORT_LINK_EXPIRED("41013", "短链已失效", 410),
    BIZ_SHORT_LINK_NOT_FOUND("41014", "短链不存在", 404),
    BIZ_STORAGE_NOT_SUPPORT_OPERATION("41016", "该存储类型不支持此操作", 400),
    BIZ_STORAGE_NOT_FOUND("41017", "存储源不存在", 404),
    BIZ_STORAGE_SOURCE_ILLEGAL_OPERATION("41018", "非法或未授权的操作", 403),
    BIZ_STORAGE_SOURCE_FILE_FORBIDDEN("41019", "文件目录无访问权限", 403),
    BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_REQUIRED("41020", "此文件夹需要密码", 403),
    BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_ERROR("41021", "密码错误", 403),
    BIZ_INVALID_FILE_NAME("41022", "文件名不合法", 400),
    BIZ_UNSUPPORTED_OPERATION("41023", "不支持的操作", 400),
    BIZ_METHOD_NOT_ALLOWED("41081", "不支持的请求方法", 405),
    BIZ_SMB_ACCESS_DENIED("41082", "SMB 服务器拒绝访问该文件或目录，请检查共享账号的权限", 403),
    BIZ_SMB_SERVER_COPY_UNSUPPORTED("41083", "SMB 服务器不支持服务端复制", 400),
    BIZ_SMB_DISK_FULL("41084", "SMB 共享空间不足", 500),
    BIZ_FTP_CLIENT_POOL_FULL("41024", "FTP 客户端连接池已满", 503),
    BIZ_SFTP_CLIENT_POOL_FULL("41025", "SFTP 客户端连接池已满", 503),
    BIZ_FOLDER_NOT_EXIST("41026", "文件夹不存在", 404),
    BIZ_UPLOAD_FILE_TYPE_NOT_ALLOWED("41027", "不允许上传的文件", 403),
    BIZ_RENAME_FILE_TYPE_NOT_ALLOWED("41028", "不允许重命名到该名称", 403),
    BIZ_UNSUPPORTED_OPERATION_TYPE("41029", "不支持的操作类型", 400),
    BIZ_CUSTOM_SHARE_LINK_KEY_FORMAT_ILLEGAL("41030", "自定义分享 key 格式不正确，只能包含字母、数字、下划线和短横线，长度为 3-8 位", 400),
    BIZ_SHARE_LINK_KEY_ALREADY_EXIST("41031", "分享 key 已存在", 409),
    BIZ_SHARE_LINK_EXPIRY_MUST_BE_FUTURE("41032", "过期时间必须是未来的时间", 400),
    BIZ_SHARE_LINK_NOT_EXIST("41033", "分享链接不存在", 404),
    BIZ_SHARE_LINK_EXPIRED("41034", "分享链接已过期", 410),
    BIZ_SHARE_PASSWORD_ERROR("41036", "分享密码错误", 403),
    BIZ_SHARE_FILE_LIST_ERROR("41037", "获取分享文件列表失败", 500),
    BIZ_SHARE_FILE_DOWNLOAD_ERROR("41038", "获取文件下载地址失败", 500),
    BIZ_SHARE_FILE_INFO_ERROR("41039", "获取文件信息失败", 500),
    BIZ_CUSTOM_SHORT_LINK_KEY_FORMAT_ILLEGAL("41040", "自定义短链 key 格式不正确，只能包含字母、数字、下划线和短横线，长度为 3-8 位", 400),
    BIZ_CUSTOM_SHORT_LINK_KEY_ONLY_SUPPORT_SINGLE("41041", "自定义短链 key 仅支持单个文件生成", 400),
    BIZ_SHORT_LINK_KEY_ALREADY_EXIST("41042", "短链 key 已存在", 409),
    BIZ_UPLOAD_SESSION_EXPIRED("41043", "上传会话已失效，请重新上传", 410),
    BIZ_S3_MULTIPART_NOT_SUPPORTED("41044", "当前存储源不支持 S3 分片上传", 400),
    BIZ_FOLDER_NAME_TOO_LONG("41045", "文件夹名称过长，不能超过 255 个字符", 400),
    BIZ_ILLEGAL_PATH_ACCESS("41046", "非法路径访问", 400),
    BIZ_LOG_FILE_NOT_EXIST("41047", "日志文件不存在", 404),
    BIZ_LOG_FILE_INVALID("41048", "无效的日志文件", 400),
    BIZ_S3_DOMAIN_STYLE_ERROR("41049", "当使用域名访问时，域名风格只能使用路径模式，请修改存储配置中的域名风格选项", 400),
    BIZ_FILE_ALREADY_EXIST("41050", "目标文件已存在", 409),
    BIZ_CONFIG_FILE_NOT_EXIST("41051", "配置文件不存在或不可读", 404),

    // OAuth2 存储源令牌交换相关错误
    BIZ_OAUTH2_CALLBACK_URL_INVALID("41052", "无法从回调地址中解析出授权 code，请确认复制的是授权完成后浏览器地址栏的完整网址", 400),
    BIZ_OAUTH2_PROVIDER_UNSUPPORTED("41053", "不支持的 OAuth2 授权类型", 400),

    // OnlyOffice 文档历史相关错误
    BIZ_ONLYOFFICE_HISTORY_DISABLED("41060", "文档历史功能未启用", 403),
    BIZ_ONLYOFFICE_HISTORY_DOCUMENT_NOT_FOUND("41061", "文档历史记录不存在", 404),
    BIZ_ONLYOFFICE_HISTORY_VERSION_NOT_FOUND("41062", "历史版本不存在", 404),
    BIZ_ONLYOFFICE_HISTORY_TOKEN_INVALID("41063", "历史下载凭证无效或已过期", 401),
    BIZ_ONLYOFFICE_HISTORY_STORAGE_NOT_CONFIGURED("41064", "历史存储源未配置或不可用", 500),
    BIZ_ONLYOFFICE_HISTORY_RESTORE_FAILED("41065", "恢复历史版本失败", 500),
    BIZ_ONLYOFFICE_HISTORY_SNAPSHOT_FAILED("41066", "生成历史快照失败", 500),

    // 文件收藏相关错误
    BIZ_FAVORITE_DISABLED("41067", "收藏功能未启用", 403),
    BIZ_FILE_SEARCH_FAILED("41068", "搜索文件失败，请稍后重试", 500),
    BIZ_FILE_SEARCH_TASK_NOT_FOUND("41069", "搜索任务不存在或已过期", 404),

    // 系统诊断相关错误
    BIZ_DIAGNOSTIC_TASK_NOT_FOUND("41070", "诊断任务不存在或已过期", 404),

    // OnlyOffice 预览相关错误
    BIZ_ONLYOFFICE_HISTORY_PATH_PROTECTED("41071", "OnlyOffice 历史目录由系统管理，禁止修改", 403),
    BIZ_ONLYOFFICE_PREVIEW_UNAVAILABLE("41072", "由于系统在线预览服务配置异常，当前文件暂时无法预览，请联系管理员处理", 500),
    BIZ_ONLYOFFICE_DOCUMENT_SAVING("41080", "文档正在保存，请稍后重新打开", 409),
    BIZ_UPLOAD_FILE_SIZE_EXCEED("41073", "文件超过系统限制的单文件上传大小", 413),

    // 分享权限与访问相关错误
    BIZ_SHARE_LOGIN_REQUIRED("41075", "该分享需要登录后访问", 403),
    BIZ_SHARE_CONTENT_FORBIDDEN("41076", "该分享不允许预览或下载文件", 403),
    BIZ_SHARE_PREVIEW_FORBIDDEN("41077", "该分享不允许预览文件", 403),
    BIZ_SHARE_PERMISSION_EXCEED("41078", "分享权限不能超出创建者在该存储源拥有的权限", 403),
    BIZ_SHARE_PERMISSION_DEPENDENCY("41079", "允许批量下载或打包下载时须同时允许下载", 400),

    // 第二位为 2 时，是登录错误
    BIZ_UNAUTHORIZED("42000", "未登录或未授权", 401),
    BIZ_LOGIN_ERROR("42001", "登录失败, 账号或密码错误", 401),
    BIZ_VERIFY_CODE_ERROR("42002", "验证码错误或已失效", 401),
    BIZ_LOGIN_IP_LOCKED("42003", "登录尝试过于频繁，请稍后再试", 429),
    BIZ_TURNSTILE_VERIFY_FAILED("42004", "人机验证失败，请重试", 401),
    BIZ_TURNSTILE_CONFIG_INVALID("42005", "人机验证配置错误，请联系管理员", 500),
    BIZ_ANONYMOUS_USER_LOGIN_FORBIDDEN("42006", "匿名用户是未登录访问的虚拟用户，不能登录", 401),
    BIZ_PASSWORD_DECRYPT_FAILED("42007", "密码传输密文无效，请重试", 400),
    BIZ_SSO_CONFIG_UNCONFIRMED("42008", "单点登录身份配置尚未确认，请联系管理员", 403),
    BIZ_SSO_AUTH_TRANSACTION_INVALID("42009", "单点登录授权请求无效或已过期，请重新发起", 400),
    BIZ_SSO_IDENTITY_INVALID("42010", "第三方身份验证失败，请重新登录", 401),
    BIZ_SSO_UNBOUND_REJECTED("42012", "该外部账号尚未绑定，请联系管理员", 403),
    BIZ_SSO_BINDING_TOKEN_INVALID("42013", "账号绑定凭证无效或已过期，请重新登录", 400),
    BIZ_SSO_SECOND_FACTOR_TOKEN_INVALID("42015", "双因素认证凭证无效或已过期，请重新登录", 400),
    BIZ_REGISTRATION_DISABLED("42016", "当前系统未开放用户注册", 403),
    BIZ_REGISTRATION_EMAIL_REQUIRED("42017", "请完成邮箱验证后注册", 400),
    BIZ_REGISTRATION_INVITE_REQUIRED("42018", "请输入有效的邀请码", 400),
    BIZ_REGISTRATION_EMAIL_EXIST("42020", "该邮箱已被使用", 409),
    BIZ_REGISTRATION_USERNAME_EXIST("42021", "该用户名已被使用", 409),

    BIZ_LOGIN_METHOD_FORBIDDEN("42023", "当前账号不允许使用此登录方式，请尝试其他方式或联系管理员。", 403),

    // Passkey 相关错误
    BIZ_PASSKEY_DISABLED("42100", "Passkey 功能未启用", 403),
    BIZ_PASSKEY_BINDLIMIT_EXCEEDED("42101", "已达到 Passkey 绑定数量上限", 409),
    BIZ_PASSKEY_CHALLENGE_EXPIRED("42102", "Challenge 已过期或无效，请重新发起注册", 400),
    BIZ_PASSKEY_CREDENTIAL_EXIST("42103", "此 Passkey 凭证已被注册", 409),
    BIZ_PASSKEY_VERIFY_FAILED("42104", "Passkey 注册验证失败", 400),
    BIZ_PASSKEY_REGISTER_FAILED("42105", "Passkey 注册失败，请重试", 500),
    BIZ_PASSKEY_NOT_FOUND("42106", "Passkey 不存在或无权删除", 404),
    BIZ_PASSKEY_CREDENTIAL_INVALID("42110", "此 Passkey 未绑定当前系统或已被删除，请使用其他 Passkey 或密码登录", 401),
    BIZ_PASSKEY_LOGIN_CHALLENGE_EXPIRED("42112", "Challenge 已过期或无效，请重新发起登录", 400),
    BIZ_PASSKEY_AUTH_FAILED("42113", "Passkey 认证失败", 401),
    BIZ_USER_DISABLED("42114", "用户不存在或已被禁用", 401),
    BIZ_PASSKEY_SIGNATURE_ERROR("42115", "Passkey 认证失败：签名验证错误", 401),
    BIZ_PASSKEY_LOGIN_FAILED("42116", "Passkey 登录失败，请重试", 500),
    BIZ_PASSKEY_CONFIG_INVALID("42117", "Passkey 配置错误，请检查前端域名配置", 500),

    // 第二位为 3 时，是管理员端错误
    BIZ_ADMIN_ERROR("43000", "操作失败", 500),
    BIZ_USER_NOT_EXIST("43001", "用户不存在", 404),
    BIZ_USER_EXIST("43002", "用户已存在", 409),
    BIZ_PASSWORD_NOT_SAME("43003", "两次密码不一致", 400),
    BIZ_OLD_PASSWORD_ERROR("43004", "旧密码不匹配", 400),
    BIZ_PASSWORD_TOO_WEAK("43018", "密码强度不足，请使用更复杂的密码", 400),
    BIZ_PASSWORD_RECENTLY_USED("43019", "新密码不能与最近使用过的密码相同", 400),
    BIZ_PASSWORD_CHANGED_CONCURRENTLY("43064", "密码已被修改，请重新操作", 409),
    BIZ_PASSWORD_EXPIRED("43020", "密码已过期，请先修改密码后再操作", 403),
    BIZ_DELETE_BUILT_IN_USER("43005", "不能删除内置用户", 403),
    BIZ_UNSUPPORTED_STORAGE_TYPE("43006", "不支持的存储类型", 400),
    BIZ_STORAGE_MOUNT_INVALID("43079", "挂载路径须以 / 开头，最长 512 个字符，不能包含空目录、相对路径或反斜杠", 400),
    BIZ_FILE_ICON_INVALID("43081", "文件图标或映射规则无效", 400),
    BIZ_FILE_ICON_TOO_LARGE("43082", "图标数据超出限制", 413),
    BIZ_STORAGE_MOUNT_EXISTS("43080", "挂载路径已被其他存储源使用", 409),
    BIZ_STORAGE_KEY_EXIST("43007", "存储源别名已存在", 409),
    BIZ_STORAGE_KEY_RESERVED("43016", "存储源别名为系统保留路径，请换一个", 400),
    BIZ_DIRECT_LINK_PREFIX_INVALID("43017", "直链前缀非法或与系统路径 / 已有存储源别名冲突", 400),
    BIZ_STORAGE_KEY_INVALID("43043", "存储源别名只能包含字母、数字、下划线和短横线，长度不能超过 64 个字符", 400),
    BIZ_STORAGE_LOCAL_FILE_PATH_INVALID("43060", "本地存储源文件路径不合法", 400),
    BIZ_SMB_PARAM_INVALID("43067", "SMB 存储源参数不合法", 400),
    BIZ_SMB_AUTH_FAILED("43068", "SMB 认证失败，请检查认证方式、用户名、密码和域", 500),
    BIZ_SMB_SHARE_NOT_FOUND("43069", "SMB 共享不存在或不是文件共享，请检查共享名", 500),
    BIZ_SMB_ENCRYPTION_UNAVAILABLE("43070", "SMB 服务器未对会话启用加密，不满足「要求加密」设置", 500),
    BIZ_SFTP_HOST_KEY_CHANGED("43071", "SFTP 服务器主机密钥与已记录的不一致，可能连接到了冒充的服务器", 500),
    BIZ_SFTP_HOST_KEY_INVALID("43072", "SFTP 主机密钥格式应为「[主机]:端口 密钥类型 SHA256:指纹」，清空后下次连接会自动记录", 400),
    BIZ_AUTO_GET_SHARE_POINT_SITES_ERROR("43008", "自动获取 SharePoint 网站列表失败", 500),
    BIZ_2FA_CODE_ERROR("43010", "双因素认证验证失败", 401),
    BIZ_STORAGE_INIT_ERROR("43011", "存储源初始化失败", 500),
    BIZ_RULE_EXIST("43012", "规则已存在", 409),
    BIZ_SSO_PROVIDER_EXIST("43013", "单点登录配置已存在", 409),
    BIZ_SSO_PROVIDER_DISABLED("43014", "此单点登录未启用", 403),
    BIZ_2FA_NOT_CONFIGURED("43015", "2FA 尚未配置", 409),
    BIZ_TUS_STORAGE_PATH_UNAVAILABLE("43063", "上传缓存目录不可用", 400),

    // 网络出站代理池
    BIZ_NETWORK_PROXY_NOT_FOUND("43021", "代理不存在", 404),
    BIZ_NETWORK_PROXY_PARAM_INVALID("43022", "代理参数不合法", 400),
    BIZ_NETWORK_PROXY_IN_USE("43023", "代理正在被存储源使用，无法删除", 409),

    // 出站地址安全校验
    BIZ_OUTBOUND_URL_FORBIDDEN("43062", "目标地址不允许访问", 400),

    // 权限模板
    BIZ_PERMISSION_TEMPLATE_NOT_FOUND("43024", "权限模板不存在", 404),
    BIZ_PERMISSION_TEMPLATE_PARAM_INVALID("43025", "权限模板参数不合法", 400),

    // 存储源视角权限分配
    BIZ_STORAGE_USER_PERMISSION_PARAM_INVALID("43026", "存储源用户权限参数不合法", 400),
    BIZ_ANONYMOUS_USER_PASSWORD_FORBIDDEN("43027", "匿名用户是未登录访问的虚拟用户，不能修改密码", 403),
    BIZ_SSO_SUBJECT_FIELD_INVALID("43028", "外部账号唯一 ID 字段必须使用服务商保证不可变的账号 ID", 400),
    BIZ_SSO_BINDING_CONFLICT("43029", "该外部账号或服务商已绑定其他账号", 409),
    BIZ_SSO_BINDING_NOT_FOUND("43030", "外部账号绑定不存在或无权操作", 404),
    BIZ_SSO_BINDING_LAST_CREDENTIAL("43031", "解绑后将没有可用登录方式，请先设置密码或绑定其他凭证", 409),
    BIZ_SSO_CONFIG_HAS_BINDINGS("43032", "此单点登录配置仍存在账号绑定，请先撤销绑定", 409),
    BIZ_SSO_IDENTITY_CONFIG_LOCKED("43033", "此配置已有账号绑定，不能修改身份关键字段", 409),
    BIZ_SSO_JIT_DISABLED("43034", "当前系统未启用可信身份源自动建号", 403),
    BIZ_MAIL_CONFIG_INVALID("43035", "邮件服务配置不完整", 400),
    BIZ_MAIL_TEST_FAILED("43036", "邮件服务测试失败", 400),
    BIZ_MAIL_TEMPLATE_INVALID("43037", "邮件模板内容不合法", 400),
    BIZ_ACCOUNT_IDENTIFIER_CONFLICT("43044", "用户名与已有邮箱或邮箱与已有用户名冲突", 409),
    BIZ_EMAIL_CODE_INVALID("43045", "邮箱验证码错误或已失效", 400),
    BIZ_EMAIL_LOGIN_DISABLED("43078", "邮箱验证码登录未开启", 403),
    BIZ_PASSWORD_RESET_DISABLED("43046", "当前系统未开启找回密码功能", 403),
    BIZ_LDAP_TEMPLATE_PASSWORD_FORBIDDEN("43055", "LDAP 新用户默认权限不支持设置本地密码", 403),
    BIZ_LOGIN_TURNSTILE_CONFIG_VERIFY_FAILED("43053", "Turnstile 配置验证失败，请检查 Site Key、Secret Key 和域名配置", 400),
    BIZ_LICENSE_USER_LIMIT_EXCEEDED("43076", "免费版最多支持 5 个用户，升级 Pro 或 Max 版可解除用户数限制", 403),
    BIZ_LICENSE_STORAGE_LIMIT_EXCEEDED("43077", "免费版最多支持 8 个存储源，升级 Pro 或 Max 版可解除存储源数限制", 403),
    BIZ_INVITE_BATCH_NOT_FOUND("43038", "邀请码批次不存在", 404),
    BIZ_INVITE_CODE_NOT_FOUND("43040", "邀请码不存在", 404),


    /**
     * 通用的无权限异常
     */
    NO_PERMISSION("30000", "没有权限", 403),
    NO_CUSTOM_SHARE_LINK_KEY_PERMISSION("30001", "没有自定义分享链接 key 的权限", 403),
    NO_CUSTOM_SHORT_LINK_KEY_PERMISSION("30002", "没有自定义短链 key 的权限", 403),



    ;

    private final String code;

    private final String message;

    private final int httpStatus;

    ErrorCode(String code, String message, int httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }

}