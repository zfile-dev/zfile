package im.zhaojun.zfile.module.storage.service.upload;

import cn.hutool.core.thread.lock.LockUtil;
import cn.hutool.core.thread.lock.SegmentLock;
import org.springframework.stereotype.Service;
import im.zhaojun.zfile.module.storage.driver.StoragePath;

import java.util.concurrent.locks.Lock;

/**
 * 上传写入互斥锁服务.
 *
 * @author zhaojun
 */
@Service
public class UploadWriteLockService {

    /**
     * 锁条带数量.
     */
    private static final int LOCK_STRIPES = 64;

    private final SegmentLock<Lock> locks = LockUtil.createSegmentLock(LOCK_STRIPES);

    /**
     * 获取指定上传目标对应的写入锁, 同一目标始终映射到同一把锁.
     * 代理上传、空文件上传与 TUS 上传共用, 调用方持锁完成"冲突决策 + 写入",
     * 避免并发覆盖和候选名碰撞.
     *
     * @param   storageId
     *          存储源 ID
     * @param   pathAndName
     *          目标路径(含文件名)
     * @return  目标对应的写入锁
     */
    public Lock getLock(Integer storageId, StoragePath pathAndName) {
        return locks.get(storageId + ":" + pathAndName.value());
    }

}