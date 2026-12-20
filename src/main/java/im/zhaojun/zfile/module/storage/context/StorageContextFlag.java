package im.zhaojun.zfile.module.storage.context;

/**
 * 当前线程所处的存储源调用场景标记，由 {@link #enter()} 返回的作用域配合 try-with-resources 开启和恢复。
 *
 * @author zhaojun
 */
public enum StorageContextFlag {

    /**
     * 未保存存储源的临时连接测试、路径浏览或能力探测。生效期间跳过存储源权限校验，不刷新 RefreshToken。
     */
    CONNECTION_PROBE,

    /**
     * 管理员按存储源基础目录浏览授权根路径。生效期间跳过存储源权限校验，不生成下载地址。
     */
    ROOT_BROWSE,

    /**
     * 强制访问存储源基础目录。生效期间以存储源基础目录为根，忽略当前用户的授权根路径。
     */
    ROOT_IO,

    /** 目录树只需子目录元数据，保留访问者的授权根目录和权限检查。 */
    FOLDERS_ONLY,

    /** 仍按当前用户权限读取完整元数据，列表过滤后才签发下载地址。 */
    METADATA_ONLY;

    private final ThreadLocal<Boolean> active = new ThreadLocal<>();

    /**
     * 在当前线程开启标记。返回的作用域关闭时恢复开启前的状态，嵌套开启时内层关闭后外层仍然生效。
     *
     * @return  作用域句柄
     */
    public Scope enter() {
        Scope scope = new Scope(this, isActive());
        active.set(Boolean.TRUE);
        return scope;
    }

    public boolean isActive() {
        return Boolean.TRUE.equals(active.get());
    }

    /**
     * 标记作用域，关闭时恢复开启前的状态，重复关闭不再改动标记。
     */
    public static final class Scope implements AutoCloseable {

        private final StorageContextFlag flag;

        private final boolean previouslyActive;

        private boolean closed;

        private Scope(StorageContextFlag flag, boolean previouslyActive) {
            this.flag = flag;
            this.previouslyActive = previouslyActive;
        }

        @Override
        public void close() {
            if (closed) {
                return;
            }
            closed = true;
            if (previouslyActive) {
                flag.active.set(Boolean.TRUE);
            } else {
                flag.active.remove();
            }
        }

    }

}