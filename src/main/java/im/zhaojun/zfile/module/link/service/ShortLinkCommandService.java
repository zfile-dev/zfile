package im.zhaojun.zfile.module.link.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.link.event.DeleteExpireLinkEvent;
import im.zhaojun.zfile.module.link.mapper.ShortLinkMapper;
import im.zhaojun.zfile.module.link.model.entity.ShortLink;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;
import java.util.Objects;

/**
 * 短链命令服务，负责写入与缓存失效。
 *
 * @author zhaojun
 */
@Slf4j
@Service
@CacheConfig(cacheNames = "shortLink")
public class ShortLinkCommandService {

    @Resource
    private ShortLinkMapper shortLinkMapper;

    @Resource
    private ApplicationEventPublisher applicationEventPublisher;

    @Resource
    private AuditLogService auditLogService;

    /**
     * 删除过期短链。
     *
     * @return  删除数量
     */
    @CacheEvict(allEntries = true)
    public int deleteExpireLink() {
        applicationEventPublisher.publishEvent(new DeleteExpireLinkEvent());
        int deleteSize = shortLinkMapper.deleteExpireLink();
        log.info("删除过期直/短链 {} 条", deleteSize);
        auditLogService.success(AuditLogActionEnum.LINK_BATCH_DELETE, "LINK", null, null,
                "管理员清理全站过期直/短链 " + deleteSize + " 条");
        return deleteSize;
    }

    /**
     * 删除当前用户自己的短链。
     *
     * @param   id
     *          短链 ID
     *
     * @param   userId
     *          当前用户 ID
     */
    @CacheEvict(allEntries = true)
    public void removeByUserId(Integer id, Integer userId) {
        if (id == null || UserConstant.isAnonymousUserId(userId)) {
            throw new BizException(ErrorCode.BIZ_STORAGE_SOURCE_ILLEGAL_OPERATION);
        }

        ShortLink shortLink = shortLinkMapper.selectById(id);
        if (shortLink == null) {
            throw new BizException(ErrorCode.BIZ_SHORT_LINK_NOT_FOUND);
        }
        if (!Objects.equals(shortLink.getUserId(), userId)) {
            throw new BizException(ErrorCode.BIZ_STORAGE_SOURCE_ILLEGAL_OPERATION);
        }

        shortLinkMapper.deleteById(id);
        log.info("删除用户短链, id: {}, shortKey: {}, 用户ID: {}", id, shortLink.getShortKey(), userId);
        auditLogService.success(AuditLogActionEnum.LINK_DELETE, "LINK", id, shortLink.getShortKey(),
                "删除用户短链");
    }

    /**
     * 删除指定用户的过期短链。
     *
     * @param   userId
     *          用户 ID
     *
     * @return  删除数量
     */
    @CacheEvict(allEntries = true)
    public int deleteExpiredLinksByUserId(Integer userId) {
        if (UserConstant.isAnonymousUserId(userId)) {
            return 0;
        }

        int deleteSize = shortLinkMapper.delete(Wrappers.<ShortLink>lambdaQuery()
                .eq(ShortLink::getUserId, userId)
                .isNotNull(ShortLink::getExpireDate)
                .le(ShortLink::getExpireDate, new Date()));
        if (deleteSize > 0) {
            log.info("清理用户 {} 的过期短链 {} 条", userId, deleteSize);
        }
        auditLogService.success(AuditLogActionEnum.LINK_BATCH_DELETE, "LINK", null, null,
                "清理用户 " + userId + " 的过期直/短链 " + deleteSize + " 条");
        return deleteSize;
    }

    /**
     * 删除指定 ID 的短链。
     *
     * @param   id
     *          短链 ID
     */
    @CacheEvict(allEntries = true)
    public void removeById(Integer id) {
        ShortLink shortLink = shortLinkMapper.selectById(id);
        log.info("删除 id 为 {} 的直/短链", id);
        shortLinkMapper.deleteById(id);
        auditLogService.success(AuditLogActionEnum.LINK_DELETE, "LINK", id,
                shortLink == null ? null : shortLink.getShortKey(), "删除直/短链");
    }

    /**
     * 批量删除短链。
     *
     * @param   ids
     *          短链 ID 集合
     */
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(allEntries = true)
    public void removeBatchByIds(List<Integer> ids) {
        log.info("批量删除直/短链，id 集合为 {}", ids);
        shortLinkMapper.deleteByIds(ids);
        auditLogService.success(AuditLogActionEnum.LINK_BATCH_DELETE, "LINK", null, null,
                "批量删除直/短链 " + (ids == null ? 0 : ids.size()) + " 条");
    }

    /**
     * 删除指定存储源下的短链。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @return  删除数量
     */
    @CacheEvict(allEntries = true)
    public int deleteByStorageId(Integer storageId) {
        int deleteSize = shortLinkMapper.deleteByStorageId(storageId);
        log.info("删除存储源 ID 为 {} 的短链 {} 条", storageId, deleteSize);
        return deleteSize;
    }

}