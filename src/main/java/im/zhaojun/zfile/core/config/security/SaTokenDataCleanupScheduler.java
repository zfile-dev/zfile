package im.zhaojun.zfile.core.config.security;

import cn.dev33.satoken.dao.SaTokenDao;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Sa-Token 数据库数据清理任务。
 *
 * @author zhaojun
 */
@Component
@RequiredArgsConstructor
public class SaTokenDataCleanupScheduler {

    private final SaTokenDao saTokenDao;

    /**
     * 定期清理数据库 DAO 中的过期数据。
     */
    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT5M")
    public void cleanExpiredData() {
        if (saTokenDao instanceof SaTokenDaoDatabaseJackson databaseDao) {
            databaseDao.cleanExpiredData();
        }
    }

}