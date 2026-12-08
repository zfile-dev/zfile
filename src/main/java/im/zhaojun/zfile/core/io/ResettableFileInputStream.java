package im.zhaojun.zfile.core.io;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * 通过文件通道位置支持 mark/reset，供存储 SDK 校验内容、签名或重试时重复读取；不按 readlimit 缓存文件内容。
 */
public final class ResettableFileInputStream extends FilterInputStream {

    private final FileChannel channel;

    private long markedPosition = -1;

    public ResettableFileInputStream(Path path) throws IOException {
        this(FileChannel.open(path, StandardOpenOption.READ));
    }

    private ResettableFileInputStream(FileChannel channel) {
        super(Channels.newInputStream(channel));
        this.channel = channel;
    }

    @Override
    public boolean markSupported() {
        return true;
    }

    @Override
    public synchronized void mark(int readlimit) {
        try {
            markedPosition = channel.position();
        } catch (IOException e) {
            throw new UncheckedIOException("记录文件读取位置失败", e);
        }
    }

    @Override
    public synchronized void reset() throws IOException {
        if (markedPosition < 0) {
            throw new IOException("尚未标记文件读取位置");
        }
        channel.position(markedPosition);
    }

    @Override
    public long transferTo(OutputStream out) throws IOException {
        // 保留 JDK 文件通道流到本地文件的优化复制路径。
        return in.transferTo(out);
    }

}