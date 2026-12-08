package im.zhaojun.zfile.core.util.container;

import lombok.Getter;

import java.util.Objects;

/**
 * 容器挂载点信息。
 *
 * @author zhaojun
 */
@Getter
public final class MountPoint {

    /**
     * 挂载点路径（容器视角）.
     */
    private final String path;

    /**
     * 文件系统类型，如 ext4 / xfs / fuse 等.
     */
    private final String fsType;

    private final boolean readOnly;

    /**
     * mountinfo {@code root} 字段：bind 源相对所属文件系统根的子树路径.
     *
     * <p>单盘部署时即宿主完整路径；多盘 / 独立分区 / NAS 卷时为相对该存储的子树路径。
     */
    private final String mountRoot;

    /**
     * 卷类型：真实 bind / 匿名卷 / 命名卷.
     */
    private final VolumeType volumeType;

    /**
     * 完整构造器.
     *
     * @param   path
     *          挂载点路径（容器视角）
     * @param   fsType
     *          文件系统类型
     * @param   readOnly
     *          是否只读
     * @param   mountRoot
     *          mountinfo root 字段（bind 源子树路径）
     * @param   volumeType
     *          卷类型
     */
    public MountPoint(String path, String fsType, boolean readOnly, String mountRoot, VolumeType volumeType) {
        this.path = path;
        this.fsType = fsType;
        this.readOnly = readOnly;
        this.mountRoot = mountRoot;
        this.volumeType = volumeType;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof MountPoint that)) return false;
        return readOnly == that.readOnly
                && Objects.equals(path, that.path)
                && Objects.equals(fsType, that.fsType)
                && Objects.equals(mountRoot, that.mountRoot)
                && volumeType == that.volumeType;
    }

    @Override
    public int hashCode() {
        return Objects.hash(path, fsType, readOnly, mountRoot, volumeType);
    }

    @Override
    public String toString() {
        return "MountPoint{path='" + path + "', fsType='" + fsType + "', readOnly=" + readOnly
                + ", mountRoot='" + mountRoot + "', volumeType=" + volumeType + '}';
    }

}