package im.zhaojun.zfile.module.onlyoffice.model;

/**
 * OnlyOffice Document Server 回调 {@code status} 的取值，
 * 见 <a href="https://api.onlyoffice.com/zh-CN/docs/docs-api/usage-api/callback-handler/">OnlyOffice Callback Handler</a>。
 *
 * @author zhaojun
 */
public final class OnlyOfficeCallbackStatus {

    /**
     * 找不到 key 对应的文档。
     */
    public static final int NOT_FOUND = 0;

    /**
     * 文档正在编辑。
     */
    public static final int EDITING = 1;

    /**
     * 全员退出编辑，文档已准备好保存。
     */
    public static final int READY_FOR_SAVING = 2;

    /**
     * 保存文档时发生错误。
     */
    public static final int SAVE_ERROR = 3;

    /**
     * 文档已关闭且没有变更。
     */
    public static final int CLOSED_WITHOUT_CHANGES = 4;

    /**
     * 文档仍在编辑，但当前状态已强制保存。
     */
    public static final int FORCE_SAVE = 6;

    /**
     * 强制保存文档时发生错误。
     */
    public static final int FORCE_SAVE_ERROR = 7;

    private OnlyOfficeCallbackStatus() {
    }

}