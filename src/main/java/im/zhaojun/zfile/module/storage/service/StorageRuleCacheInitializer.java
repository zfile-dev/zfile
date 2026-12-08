package im.zhaojun.zfile.module.storage.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 启动时清理规则缓存，使数据库迁移结果不被 Redis 中的旧规则覆盖。
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class StorageRuleCacheInitializer implements ApplicationRunner {

    /**
     * 在读取存储源规则前清理持久化缓存。
     *
     * @param   args
     *          启动参数
     */
    @Override
    @CacheEvict(cacheNames = {"filterConfig", "readmeConfig", "passwordConfig"}, allEntries = true, beforeInvocation = true)
    public void run(ApplicationArguments args) {
        log.info("存储源规则缓存已清理，将从数据库加载文件过滤、目录文档和密码规则");
    }

}