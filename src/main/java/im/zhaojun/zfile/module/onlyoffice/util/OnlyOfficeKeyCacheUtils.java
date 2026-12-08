package im.zhaojun.zfile.module.onlyoffice.util;

import cn.hutool.cache.Cache;
import cn.hutool.cache.CacheUtil;
import cn.hutool.cache.impl.CacheObj;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.onlyoffice.model.OnlyOfficeFile;
import org.apache.commons.lang3.RandomStringUtils;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.IntStream;

/**
 * OnlyOffice 文件信息与 Key 缓存工具类
 *
 * @author zhaojun
 */
public class OnlyOfficeKeyCacheUtils {

    /**
     * 存储 OnlyOffice 文件信息与 Key 的映射关系. 最多存储 10000 个 Key, 防止内存溢出.
     */
    private static final Cache<OnlyOfficeFile, String> ONLY_OFFICE_FILE_KEY_MAP = CacheUtil.newLRUCache(10000);

    /**
     * 存储 OnlyOffice Key 与文件信息的映射关系. 最多存储 10000 个 Key, 防止内存溢出.
     */
    private static final Cache<String, OnlyOfficeFile> ONLY_OFFICE_KEY_FILE_MAP = CacheUtil.newLRUCache(10000);

    /**
     * 文件锁按文件哈希分段，锁对象固定、不会被淘汰。保存回调持锁期间写回文档，锁对象一旦被替换，
     * 同一文件的打开与保存就不再互斥；不同文件落在同一段时只会多等待，不影响正确性。
     */
    private static final ReentrantLock[] LOCKS = IntStream.range(0, 256)
            .mapToObj(index -> new ReentrantLock())
            .toArray(ReentrantLock[]::new);

    /**
     * 获取该文件缓存的 key, 如果不存在则生成一个新的 key 并缓存.
     *
     * <p>保存回调持有文件锁写回文档，并在释放锁前移除旧 key。这里等待文件锁，使新打开的编辑器拿到写回后的新 key，
     * 而不是继续编辑正在被覆盖的旧内容；超时仍未拿到锁时报错，不在无锁状态下继续。
     *
     * <p>已有 key 时用本次打开的文件信息更新映射，但只读打开不覆盖可编辑的映射：保存回调按映射中的 allowEdit 和用户
     * 校验，被只读访客覆盖后，正在编辑的用户关闭文档时的保存会被拒绝。
     *
     * @param   onlyOfficeFile
     *          OnlyOffice 文件信息
     *
     * @param   timeout
     *          等待文件锁的毫秒数
     *
     * @return  该文件唯一标识
     *
     * @throws  BizException
     *          等待超时，该文件正在保存
     */
    public static String getKeyOrPutNew(OnlyOfficeFile onlyOfficeFile, long timeout) {
        ReentrantLock lock = getLock(onlyOfficeFile);
        try {
            if (!lock.tryLock(timeout, TimeUnit.MILLISECONDS)) {
                throw new BizException(ErrorCode.BIZ_ONLYOFFICE_DOCUMENT_SAVING);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Thread was interrupted", e);
        }
        try {
            String existingKey = ONLY_OFFICE_FILE_KEY_MAP.get(onlyOfficeFile);
            if (existingKey != null) {
                OnlyOfficeFile existing = ONLY_OFFICE_KEY_FILE_MAP.get(existingKey);
                if (existing == null || onlyOfficeFile.isAllowEdit() || !existing.isAllowEdit()) {
                    ONLY_OFFICE_KEY_FILE_MAP.put(existingKey, onlyOfficeFile);
                }
                return existingKey;
            }
            String key = RandomStringUtils.randomAlphabetic(10);
            ONLY_OFFICE_FILE_KEY_MAP.put(onlyOfficeFile, key);
            ONLY_OFFICE_KEY_FILE_MAP.put(key, onlyOfficeFile);
            return key;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 按 key 移除映射并返回对应的文件信息，保存回调用它消费编辑会话的 key。
     *
     * @param   key
     *          文件唯一标识
     *
     * @return  对应的文件信息, 不存在返回 null
     */
    public static OnlyOfficeFile removeByKey(String key) {
        OnlyOfficeFile onlyOfficeFile = ONLY_OFFICE_KEY_FILE_MAP.get(key);
        if (onlyOfficeFile == null) {
            return null;
        }
        ONLY_OFFICE_FILE_KEY_MAP.remove(onlyOfficeFile);
        ONLY_OFFICE_KEY_FILE_MAP.remove(key);
        return onlyOfficeFile;
    }

    /**
     * 读取文件信息但保留 key，供失败回调使用，避免后续成功保存无法找到同一编辑会话。
     *
     * @param   key
     *          文件唯一标识
     *
     * @return  对应的文件信息, 不存在返回 null
     */
    public static OnlyOfficeFile peekByKey(String key) {
        return ONLY_OFFICE_KEY_FILE_MAP.get(key);
    }

    /**
     * 移除文件的 key 映射。文件在编辑器外被覆盖、删除、移动或重命名后调用，下次打开时生成新 key，
     * 避免 Document Server 沿用旧 key 对应的内容缓存。
     *
     * @param   onlyOfficeFile
     *          OnlyOffice 文件信息
     *
     * @return  被移除的文件信息, 没有映射时返回 null
     */
    public static OnlyOfficeFile removeByFile(OnlyOfficeFile onlyOfficeFile) {
        String key = ONLY_OFFICE_FILE_KEY_MAP.get(onlyOfficeFile);
        if (key == null) {
            return null;
        }
        ONLY_OFFICE_FILE_KEY_MAP.remove(onlyOfficeFile);
        ONLY_OFFICE_KEY_FILE_MAP.remove(key);
        return onlyOfficeFile;
    }


    /**
     * 移除文件夹本身及其下所有文件的 key 映射，规则同 {@link #removeByFile}。
     *
     * @param   onlyOfficeFile
     *          文件夹信息
     *
     * @return  被移除的文件信息列表
     */
    public static List<OnlyOfficeFile> removeByFolder(OnlyOfficeFile onlyOfficeFile) {
        List<OnlyOfficeFile> caches = new ArrayList<>();
        Iterator<CacheObj<OnlyOfficeFile, String>> cacheObjIterator = ONLY_OFFICE_FILE_KEY_MAP.cacheObjIterator();
        while (cacheObjIterator.hasNext()) {
            CacheObj<OnlyOfficeFile, String> cacheObj = cacheObjIterator.next();
            OnlyOfficeFile cacheOnlyOfficeFile = cacheObj.getKey();
            if (cacheOnlyOfficeFile.getStorageKey().equals(onlyOfficeFile.getStorageKey())
                    && isSameOrDescendant(cacheOnlyOfficeFile.getPathAndName(), onlyOfficeFile.getPathAndName())) {
                ONLY_OFFICE_FILE_KEY_MAP.remove(cacheObj.getKey());
                ONLY_OFFICE_KEY_FILE_MAP.remove(cacheObj.getValue());
                caches.add(cacheOnlyOfficeFile);
            }
        }
        return caches;
    }

    /**
     * 判断路径是否为文件夹本身或其下级路径。按路径分隔符边界匹配，{@code /a/foo} 不匹配 {@code /a/foobar}。
     *
     * @param   path
     *          待判断路径
     *
     * @param   folder
     *          文件夹路径, 可以以 {@code /} 结尾
     *
     * @return  是文件夹本身或其下级路径返回 true
     */
    private static boolean isSameOrDescendant(String path, String folder) {
        if (path == null || folder == null) {
            return false;
        }
        if (path.equals(folder)) {
            return true;
        }
        String prefix = folder.endsWith("/") ? folder : folder + "/";
        return path.startsWith(prefix);
    }

    /**
     * 获取文件锁，同一文件始终得到同一把锁.
     *
     * @param   key
     *          文件唯一标识
     *
     * @return  锁对象
     */
    public static ReentrantLock getLock(OnlyOfficeFile key) {
        return LOCKS[Math.floorMod(key.hashCode(), LOCKS.length)];
    }

}