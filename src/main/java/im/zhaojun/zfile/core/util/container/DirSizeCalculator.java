package im.zhaojun.zfile.core.util.container;

import cn.hutool.cache.CacheUtil;
import cn.hutool.cache.impl.TimedCache;
import cn.hutool.core.io.FileUtil;
import cn.hutool.core.io.unit.DataSizeUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.File;

/**
 * 统计 db、log 等小目录占用，结果缓存 30 秒；不用于存储源等大目录。
 *
 * @author zhaojun
 */
@Slf4j
@Component
public class DirSizeCalculator {

    /**
     * 目录大小缓存过期时间（毫秒），runtime-env 为一次性加载 + 手动刷新，
     * 30s TTL 足以挡住并发视图与短时间重复请求.
     */
    private static final long DIR_SIZE_TTL_MS = 30_000L;

    /**
     * 目录大小缓存（key 为目录绝对路径，value 为递归字节数），命中即返回避免重复遍历.
     */
    private final TimedCache<String, Long> dirSizeCache = CacheUtil.newTimedCache(DIR_SIZE_TTL_MS);

    /**
     * 计算目录字节数，优先返回缓存；缓存未命中时，路径缺失或读取失败返回 null。
     * 失败日志仅记录路径 key，避免泄露部署路径。
     *
     * @param   pathKey
     *          关键路径标识（如 db / log），仅用于日志定位
     * @param   path
     *          目录路径（容器内绝对路径）
     * @return  目录递归字节数；路径缺失 / 不可读时返回 null
     */
    public Long sizeBytes(String pathKey, String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        Long cached = dirSizeCache.get(path, false);
        if (cached != null) {
            return cached;
        }
        try {
            File dir = new File(path);
            if (!dir.exists() || !dir.canRead()) {
                // 目录不存在或无读权限：留空而非报错，避免单个路径异常阻断整个 runtime-env 接口
                log.warn("关键路径目录大小计算跳过, key={}, 原因=路径不存在或不可读", pathKey);
                return null;
            }
            long size = FileUtil.size(dir);
            dirSizeCache.put(path, size);
            return size;
        } catch (Exception e) {
            // 遍历过程中的 IO / 权限异常同样降级为留空，仅记录路径 key，不输出底层异常细节避免泄露部署信息
            log.warn("关键路径目录大小计算失败, key={}", pathKey);
            return null;
        }
    }

    /**
     * 将字节数格式化为可读大小（如 {@code 10 MB}）.
     *
     * @param   bytes
     *          字节数，为 null 时返回 null
     * @return  可读大小字符串；入参为 null 时返回 null
     */
    public String readable(Long bytes) {
        if (bytes == null) {
            return null;
        }
        return DataSizeUtil.format(bytes);
    }

}