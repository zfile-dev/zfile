package im.zhaojun.zfile.module.onlyoffice.model;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * OnlyOffice 回调参数，可参考：<a href="https://api.onlyoffice.com/zh-CN/docs/docs-api/usage-api/callback-handler/">OnlyOffice Callback Handler</a>
 */
@Data
public class OnlyOfficeCallback {

    /**
     * 定义编辑的文档标识符。
     */
    private String key;

    /**
     * 定义文档的状态，取值见 {@link OnlyOfficeCallbackStatus}。
     */
    private int status;

    /**
     * 定义已编辑的要由文档存储服务保存的文档的链接。 仅当 status 值等于 2, 3, 6 或 7 时，链接才存在。
     */
    private String url;

    /**
     * 定义有文档更改历史的对象。 仅当 status 值等于 2 或 3 时，对象才存在。
     * 它包含对象 changes 和 serverVersion，它们必须作为对象的属性 changes 和 serverVersion 以参数形式发送给 refreshHistory 方法。
     */
    private Map<String, Object> history;

    /**
     * 定义打开文档进行编辑的用户的标识符列表；
     * 当文档被更改时，用户将返回最后编辑文档的用户的标识符（对于 status 2 和 status 6 的应答）。
     */
    private List<String> users;

    /**
     * 协同编辑中的用户操作列表，操作类型见 {@link Action#type}，userid 为用户标识。
     */
    private List<Action> actions;

    /**
     * 定义文档的最后保存日期和时间。
     */
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ss.SSSX")
    private Date lastsave;

    /**
     * 文档是否未被修改。
     */
    private boolean notmodified;

    /**
     * JWT 令牌，用于验证用户。
     */
    private String token;

    /**
     * 定义从 url 参数指定的链接下载文档的扩展名。 文件类型默认为 OOXML，但如果启用了 assemblyFormatAsOrigin 服务器设置，则文件将以原始格式保存。
     */
    private String filetype;

    /**
     * 协同编辑轨迹包 changes.zip 的下载地址，仅在 status 为 2 或 6 时提供。
     */
    private String changesurl;

    /**
     * 定义强制保存的发起类型。
     * <p>
     * 仅当 status 值等于 6 时存在：0 - 命令服务发起，1 - 每次保存到缓存时发起，2 - 用户点击强制保存按钮发起。
     */
    private Integer forcesavetype;

    @Data
    public static class Action {

        /**
         * 用户操作类型：0 为断开连接，1 为加入协同编辑，2 为点击强制保存。
         */
        private int type;

        private String userid;

    }

}