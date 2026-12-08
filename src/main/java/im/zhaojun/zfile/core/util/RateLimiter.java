package im.zhaojun.zfile.core.util;

import java.util.concurrent.locks.ReentrantLock;

/**
 * 令牌桶限流器，允许累积最多 1 秒的令牌；获取令牌时可能阻塞。
 *
 * @author zhaojun
 */
public class RateLimiter {

    private double permitsPerSecond;

    private double storedPermits;

    /**
     * 最大存储令牌数（默认为 1 秒的令牌量）
     */
    private double maxStoredPermits;

    /**
     * 下一个令牌可用的时间（纳秒）
     */
    private long nextFreeTicketNanos;

    private final ReentrantLock lock = new ReentrantLock();

    /**
     * 创建指定速率的限流器。
     *
     * @param   permitsPerSecond
     *          每秒允许的令牌数（QPS）
     *
     * @return  限流器实例
     */
    public static RateLimiter create(double permitsPerSecond) {
        return new RateLimiter(permitsPerSecond);
    }

    private RateLimiter(double permitsPerSecond) {
        setRate(permitsPerSecond);
        this.nextFreeTicketNanos = System.nanoTime();
    }

    /**
     * 设置限流速率。
     *
     * @param   permitsPerSecond
     *          每秒允许的令牌数（QPS）
     */
    public void setRate(double permitsPerSecond) {
        if (permitsPerSecond <= 0) {
            throw new IllegalArgumentException("permitsPerSecond 必须大于 0");
        }
        lock.lock();
        try {
            resync(System.nanoTime());
            this.permitsPerSecond = permitsPerSecond;
            this.maxStoredPermits = permitsPerSecond;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 获取当前速率。
     *
     * @return  每秒允许的令牌数
     */
    public double getRate() {
        lock.lock();
        try {
            return permitsPerSecond;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 获取 1 个令牌，可能会阻塞等待。
     *
     * @return  等待的秒数
     */
    public double acquire() {
        return acquire(1);
    }

    /**
     * 获取指定数量的令牌，可能会阻塞等待。
     *
     * @param   permits
     *          需要获取的令牌数
     *
     * @return  等待的秒数
     */
    public double acquire(int permits) {
        if (permits <= 0) {
            throw new IllegalArgumentException("permits 必须大于 0");
        }

        long waitNanos;
        lock.lock();
        try {
            waitNanos = reserveAndGetWaitLength(permits, System.nanoTime());
        } finally {
            lock.unlock();
        }

        if (waitNanos > 0) {
            sleepUninterruptibly(waitNanos);
        }
        return waitNanos / 1_000_000_000.0;
    }

    /**
     * 尝试获取令牌（非阻塞）。
     *
     * @return  是否成功获取令牌
     */
    public boolean tryAcquire() {
        return tryAcquire(1);
    }

    /**
     * 非阻塞地获取指定数量的令牌，前次预留产生的等待尚未结束时返回 false。
     *
     * @param   permits
     *          需要获取的令牌数
     *
     * @return  是否成功获取令牌
     */
    public boolean tryAcquire(int permits) {
        if (permits <= 0) {
            throw new IllegalArgumentException("permits 必须大于 0");
        }

        lock.lock();
        try {
            long nowNanos = System.nanoTime();
            // 前次预留的令牌尚未到可用时间（欠债期内）
            if (nextFreeTicketNanos > nowNanos) {
                return false;
            }
            // 预留当前令牌，不足的部分计入 nextFreeTicketNanos 形成欠债
            reserveAndGetWaitLength(permits, nowNanos);
            return true;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 预留令牌并返回需要等待的时间。
     */
    private long reserveAndGetWaitLength(int permits, long nowNanos) {
        resync(nowNanos);

        long waitNanos = Math.max(nextFreeTicketNanos - nowNanos, 0);

        double storedPermitsToSpend = Math.min(permits, storedPermits);
        double freshPermits = permits - storedPermitsToSpend;

        storedPermits -= storedPermitsToSpend;

        long freshPermitsNanos = (long) (freshPermits * 1_000_000_000.0 / permitsPerSecond);
        nextFreeTicketNanos = nextFreeTicketNanos + freshPermitsNanos;

        return waitNanos;
    }

    /**
     * 同步令牌：根据时间流逝生成新令牌。
     */
    private void resync(long nowNanos) {
        if (nowNanos > nextFreeTicketNanos) {
            double newPermits = (nowNanos - nextFreeTicketNanos) * permitsPerSecond / 1_000_000_000.0;
            storedPermits = Math.min(maxStoredPermits, storedPermits + newPermits);
            nextFreeTicketNanos = nowNanos;
        }
    }

    /**
     * 不可中断的睡眠。
     */
    private static void sleepUninterruptibly(long nanos) {
        long remainingNanos = nanos;
        long end = System.nanoTime() + nanos;

        boolean interrupted = false;
        try {
            while (remainingNanos > 0) {
                try {
                    Thread.sleep(remainingNanos / 1_000_000, (int) (remainingNanos % 1_000_000));
                    return;
                } catch (InterruptedException e) {
                    interrupted = true;
                    remainingNanos = end - System.nanoTime();
                }
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

}