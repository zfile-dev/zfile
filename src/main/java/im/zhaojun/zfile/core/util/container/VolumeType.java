package im.zhaojun.zfile.core.util.container;

/**
 * 挂载卷类型。
 *
 * @author zhaojun
 */
public enum VolumeType {

    /**
     * 真实 bind 挂载：用户通过 {@code -v /host/path:/container/path} 显式映射宿主路径，
     * {@code root} 不匹配托管卷尾部模式.
     */
    BIND,

    /**
     * Docker / Podman 匿名卷：未显式 {@code -v} 时，由镜像 {@code VOLUME} 指令自动创建，
     * 卷名为 64 位十六进制；旧容器 {@code docker rm} 重建会丢数据，{@code -v} 删除时被清除，
     * 用户无宿主路径可控，数据安全风险最高.
     */
    ANON_VOLUME,

    /**
     * Docker / Podman 命名卷：用户通过 {@code docker volume create <name>} 主动创建并命名，
     * 数据持久、有意为之，风险远低于匿名卷.
     */
    NAMED_VOLUME

}