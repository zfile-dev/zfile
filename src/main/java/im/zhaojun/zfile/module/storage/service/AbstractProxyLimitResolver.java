package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.util.NumberUtils;
import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import jakarta.annotation.Resource;

/**
 * 代理传输限速解析器，用户配置优先，未配置时继承存储源默认限速。
 *
 * @author zhaojun
 */
public abstract class AbstractProxyLimitResolver {

    @Resource
    protected UserStorageSourceService userStorageSourceService;

    /**
     * 解析当前用户在指定存储源下的最终限速。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   storageLimitSpeed
     *          存储源默认限速，单位 KB/s
     *
     * @return  最终限速，单位 KB/s，0 表示不限速
     */
    public Integer resolve(Integer storageId, Integer storageLimitSpeed) {
        return resolveByUserId(ZFileAuthUtil.getCurrentUserId(), storageId, storageLimitSpeed);
    }

    /**
     * 按指定用户 ID 解析最终限速。用户配置为 null 时继承存储源默认值，0 表示不限速，
     * 正数直接使用且允许高于存储源默认值；最终值为 null 或小于等于 0 时都按 0 (不限速) 返回。
     *
     * @param   userId
     *          用户 ID
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   storageLimitSpeed
     *          存储源默认限速，单位 KB/s
     *
     * @return  最终限速，单位 KB/s，0 表示不限速
     */
    Integer resolveByUserId(Integer userId, Integer storageId, Integer storageLimitSpeed) {
        Integer userLimitSpeed = null;
        if (userId != null && storageId != null) {
            UserStorageSource userStorageSource = userStorageSourceService.getByUserIdAndStorageId(userId, storageId);
            if (userStorageSource != null) {
                userLimitSpeed = getUserLimitSpeed(userStorageSource);
            }
        }
        return NumberUtils.positiveOrZero(userLimitSpeed == null ? storageLimitSpeed : userLimitSpeed);
    }

    /**
     * 读取用户在存储源上单独配置的限速。
     *
     * @param   userStorageSource
     *          用户与存储源的关联记录
     *
     * @return  用户配置的限速，单位 KB/s，null 表示继承存储源默认限速
     */
    protected abstract Integer getUserLimitSpeed(UserStorageSource userStorageSource);

}