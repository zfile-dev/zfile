package im.zhaojun.zfile.module.storage.annotation;

import im.zhaojun.zfile.module.storage.enums.StorageParamItemAnnoEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageParamTypeEnum;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.Map;

/**
 * 标记存储类型参数名称
 *
 * @author zhaojun
 */
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
public @interface StorageParamItem {

    String GROUP_CONNECTION = "connection";

    String GROUP_PATH = "path";

    String GROUP_PROXY = "proxy";

    String GROUP_ADVANCED = "advanced";

    String GROUP_NETWORK = "network";

    String SUB_GROUP_NETWORK_PROXY = "networkProxy";

    String SUB_GROUP_PROXY_UPLOAD = "proxyUpload";

    String SUB_GROUP_PROXY_DOWNLOAD = "proxyDownload";

    String SUB_GROUP_OAUTH_APP = "oauthApp";

    String SUB_GROUP_OAUTH_TOKEN = "oauthToken";

    String SUB_GROUP_NETWORK_TIMEOUT = "networkTimeout";

    String SUB_GROUP_S3_SIGNATURE = "s3Signature";

    String SUB_GROUP_LOGIN_AUTH = "loginAuth";

    String SUB_GROUP_DOWNLOAD_ACCEL = "downloadAccel";

    String SUB_GROUP_SITE = "site";

    String SUB_GROUP_ACCESS_CONTROL = "accessControl";

    String SUB_GROUP_SERVER_ADDR = "serverAddr";

    String SUB_GROUP_CORS = "cors";

    String SUB_GROUP_TRANSFER_LIMIT = "transferLimit";

    String SUB_GROUP_ANTI_LEECH = "antiLeech";

    String SUB_GROUP_DOWNLOAD_SETTINGS = "downloadSettings";

    String SUB_GROUP_UPLOAD_SETTINGS = "uploadSettings";

    String SUB_GROUP_COPY_SETTINGS = "copySettings";

    String SUB_GROUP_TRANSPORT_SECURITY = "transportSecurity";

    /**
     * 二级分组 key 与显示名称的对应关系；{@link #subGroup()} 只能取其中的 key。
     */
    Map<String, String> SUB_GROUP_NAMES = Map.ofEntries(
            Map.entry(SUB_GROUP_NETWORK_PROXY, "网络代理"),
            Map.entry(SUB_GROUP_PROXY_UPLOAD, "代理上传"),
            Map.entry(SUB_GROUP_PROXY_DOWNLOAD, "代理下载"),
            Map.entry(SUB_GROUP_OAUTH_APP, "应用凭据"),
            Map.entry(SUB_GROUP_OAUTH_TOKEN, "授权令牌"),
            Map.entry(SUB_GROUP_NETWORK_TIMEOUT, "网络超时"),
            Map.entry(SUB_GROUP_S3_SIGNATURE, "私有空间签名"),
            Map.entry(SUB_GROUP_LOGIN_AUTH, "登录认证"),
            Map.entry(SUB_GROUP_DOWNLOAD_ACCEL, "下载加速"),
            Map.entry(SUB_GROUP_SITE, "站点定位"),
            Map.entry(SUB_GROUP_ACCESS_CONTROL, "访问控制"),
            Map.entry(SUB_GROUP_SERVER_ADDR, "服务器地址"),
            Map.entry(SUB_GROUP_CORS, "跨域配置"),
            Map.entry(SUB_GROUP_TRANSFER_LIMIT, "传输限速"),
            Map.entry(SUB_GROUP_ANTI_LEECH, "防盗链"),
            Map.entry(SUB_GROUP_DOWNLOAD_SETTINGS, "下载设置"),
            Map.entry(SUB_GROUP_UPLOAD_SETTINGS, "上传设置"),
            Map.entry(SUB_GROUP_COPY_SETTINGS, "复制设置"),
            Map.entry(SUB_GROUP_TRANSPORT_SECURITY, "传输安全")
    );

    /**
     * 字段显示排序值, 值越小, 越靠前. 默认为 99
     */
    int order() default 99;

    /**
     * 参数分组 key, 用于前端按组展示表单.
     */
    String group();

    /**
     * 参数二级分组 key, 用于前端在同一主分组内收束相关字段；取值见 {@link #SUB_GROUP_NAMES}，显示名称由其给出.
     */
    String subGroup() default "";

    /**
     * 参数键, 如果为空, 则使用字段名称.
     */
    String key() default "";

    /**
     * 参数名称, 用于网页上显示名称.
     */
    String name() default "";

    /**
     * 字段类型, 默认为 input, 可选值为: input, textarea, select, switch.
     */
    StorageParamTypeEnum type() default StorageParamTypeEnum.INPUT;

    /**
     * 当 {@link #type} 为 select 时, 选项的值.
     */
    StorageParamSelectOption[] options() default {};

    /**
     * 当 {@link #type} 为 select 时, 通过该类的 {@link StorageParamSelect#getOptions} 动态获取选项, 指定后优先于 {@link #options}.
     */
    Class<? extends StorageParamSelect> optionsClass() default StorageParamSelect.class;

    /**
     * 当 {@link #type} 为 select 时, 是否允许用户创建选项.
     */
    boolean optionAllowCreate() default false;

    /**
     * 参数值是否必填. 为 true 且未配置 defaultValue 时, 保存存储源时该值为空会抛出异常.
     */
    boolean required() default true;

    /**
     * 如果填写值为空，则给予默认值.
     * 支持 ${xxx} 变量, 会读取配置文件中的值, 如获取失败, 会默认为空.
     */
    String defaultValue() default "";

    /**
     * 参数描述信息, 用户在用户填写时, 进行提示.
     */
    String description() default "";

    /**
     * 参数下方的提示链接, 如果为空, 则不显示.
     */
    String link() default "";

    /**
     * 参数下方的提示链接文件信息, 如果为空, 则默认为链接地址.
     */
    String linkName() default "";

    /**
     * 是否忽略参数不传递给前端，也不保存到数据库，一般是临时参数
     */
    boolean ignoreInput() default false;

    /**
     * 是否前端不显示该字段.
     */
    boolean hidden() default false;

    /**
     * 判断条件表达式，表达式结果为 true 时才显示该字段
     */
    String condition() default "";

    /**
     * 为了简略子类的注解只修改父类注解某些字段的情况, 直接全部复制的话，后期维护困难，容易不同步, 可以使用该字段描述哪些字段以子类的值为准，其他的从父类继承.
     */
    StorageParamItemAnnoEnum[] onlyOverwrite() default {};

}