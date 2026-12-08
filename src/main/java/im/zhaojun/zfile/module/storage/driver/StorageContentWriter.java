package im.zhaojun.zfile.module.storage.driver;

import java.io.IOException;
import java.io.InputStream;

/** 服务端流式写入。输入流由调用方关闭；createOnly 要求目标已存在时拒绝写入。 */
public interface StorageContentWriter {

    void write(StoragePath target, InputStream content, Long size, boolean createOnly) throws IOException;

}