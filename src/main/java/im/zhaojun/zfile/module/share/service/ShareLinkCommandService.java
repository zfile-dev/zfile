package im.zhaojun.zfile.module.share.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import im.zhaojun.zfile.module.share.mapper.ShareLinkMapper;
import im.zhaojun.zfile.module.share.model.dto.SharePermissionDTO;
import im.zhaojun.zfile.module.share.model.entity.ShareLink;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 分享链接命令服务，负责写入与缓存失效。
 *
 * @author zhaojun
 */
@Slf4j
@Service
@CacheConfig(cacheNames = "shareLink")
public class ShareLinkCommandService {

    @Resource
    private ShareLinkMapper shareLinkMapper;

    @Resource
    private ShareLinkQueryService shareLinkQueryService;

    @Resource
    private AuditLogService auditLogService;

    @Resource
    private SharePermissionService sharePermissionService;

    /**
     * 删除分享链接。
     *
     * @param   shareKey
     *          分享 key
     */
    @CacheEvict(key = "'shareKey:v2:' + #shareKey")
    public void deleteShareLink(String shareKey) {
        ShareLink shareLink = shareLinkQueryService.getByShareKey(shareKey);
        if (shareLink == null) {
            throw new BizException(ErrorCode.BIZ_SHARE_LINK_NOT_EXIST);
        }
        Integer currentUserId = ZFileAuthUtil.getCurrentUserId();
        boolean currentIsAdmin = Objects.equals(UserConstant.ADMIN_ID, currentUserId);
        boolean deleteIsCurrentUser = Objects.equals(shareLink.getUserId(), currentUserId);
        if (!deleteIsCurrentUser && !currentIsAdmin) {
            throw new BizException(ErrorCode.BIZ_STORAGE_SOURCE_ILLEGAL_OPERATION);
        }
        shareLinkMapper.deleteById(shareLink.getId());
        log.info("删除分享链接, shareKey: {}, 用户ID: {}", shareKey, currentUserId);
        auditLogService.success(AuditLogActionEnum.SHARE_DELETE, "SHARE", shareKey, shareKey,
                "删除分享链接");
    }

    /**
     * 管理员批量删除分享链接.
     *
     * @param   shareKeys
     *          分享 key 集合
     */
    @CacheEvict(allEntries = true)
    public void deleteBatchByShareKeys(List<String> shareKeys) {
        List<String> cleanShareKeys = shareKeys.stream().distinct().toList();
        int count = shareLinkMapper.deleteByShareKeys(cleanShareKeys);
        log.info("管理员批量删除分享链接, 请求 {} 条, 实际删除 {} 条", cleanShareKeys.size(), count);
        auditLogService.success(AuditLogActionEnum.SHARE_BATCH_DELETE, "SHARE", null, null,
                "批量删除分享链接 " + count + " 条");
    }

    @CacheEvict(allEntries = true, condition = "#result > 0")
    public int deleteExpiredDemoLinks() {
        return shareLinkMapper.delete(Wrappers.<ShareLink>lambdaQuery().isNotNull(ShareLink::getDemoSlot)
                .le(ShareLink::getExpireDate, new Date()));
    }

    /**
     * 删除过期的分享链接。
     *
     * @return  删除数量
     */
    @CacheEvict(allEntries = true)
    public int deleteExpiredLinks() {
        int count = shareLinkMapper.deleteExpiredLinks(new Date());
        log.info("清理过期分享链接 {} 条", count);
        auditLogService.success(AuditLogActionEnum.SHARE_BATCH_DELETE, "SHARE", null, null,
                "管理员清理全站过期分享 " + count + " 条");
        return count;
    }

    /**
     * 管理员更新分享是否忽略文件夹密码.
     *
     * @param   shareKey
     *          分享 key
     *
     * @param   ignoreFolderPassword
     *          目标值；null 等价于 false
     */
    @CacheEvict(key = "'shareKey:v2:' + #shareKey")
    public void updateIgnoreFolderPassword(String shareKey, Boolean ignoreFolderPassword) {
        ShareLink shareLink = shareLinkQueryService.getByShareKey(shareKey);
        if (shareLink == null) {
            throw new BizException(ErrorCode.BIZ_SHARE_LINK_NOT_EXIST);
        }
        boolean newValue = Boolean.TRUE.equals(ignoreFolderPassword);

        ShareLink update = new ShareLink();
        update.setId(shareLink.getId());
        update.setIgnoreFolderPassword(newValue);
        shareLinkMapper.updateById(update);

        log.info("管理员更新分享忽略文件夹密码, shareKey: {}, oldValue: {}, newValue: {}",
                shareKey, shareLink.getIgnoreFolderPassword(), newValue);
        auditLogService.success(AuditLogActionEnum.SHARE_UPDATE, "SHARE", shareKey, shareKey,
                "更新分享忽略文件夹密码",
                AuditValueFormatter.buildChangeDetail(
                        "ignoreFolderPassword", shareLink.getIgnoreFolderPassword(), newValue));
    }

    /**
     * 管理员更新分享权限。目标权限不能超出创建者在该存储源的当前权限，规则见
     * {@link SharePermissionService#validateWithinCreator(ShareLink, SharePermissionDTO)}。
     *
     * @param   shareKey
     *          分享 key
     *
     * @param   permission
     *          目标分享权限
     */
    @CacheEvict(key = "'shareKey:v2:' + #shareKey")
    public void updatePermission(String shareKey, SharePermissionDTO permission) {
        ShareLink shareLink = shareLinkQueryService.getByShareKey(shareKey);
        if (shareLink == null) {
            throw new BizException(ErrorCode.BIZ_SHARE_LINK_NOT_EXIST);
        }
        sharePermissionService.validateWithinCreator(shareLink, permission);

        SharePermissionDTO oldPermission = SharePermissionService.of(shareLink);
        ShareLink update = new ShareLink();
        update.setId(shareLink.getId());
        SharePermissionService.apply(update, permission);
        shareLinkMapper.updateById(update);

        log.info("管理员更新分享权限, shareKey: {}, oldValue: {}, newValue: {}", shareKey, oldPermission, permission);
        auditLogService.success(AuditLogActionEnum.SHARE_UPDATE, "SHARE", shareKey, shareKey,
                "更新分享权限",
                AuditValueFormatter.buildChangeDetail("permission", oldPermission, permission));
    }

    /**
     * 管理员将多个分享更新为同一组权限。任一分享不存在或目标权限超出其创建者的当前权限时整批不更新。
     *
     * @param   shareKeys
     *          分享 key 集合
     *
     * @param   permission
     *          目标分享权限
     *
     * @return  更新数量
     */
    @CacheEvict(allEntries = true)
    public int batchUpdatePermission(List<String> shareKeys, SharePermissionDTO permission) {
        List<String> cleanShareKeys = shareKeys.stream()
                .map(String::trim)
                .distinct()
                .collect(Collectors.toList());
        List<ShareLink> shareLinks = shareLinkMapper.selectList(
                Wrappers.<ShareLink>lambdaQuery().in(ShareLink::getShareKey, cleanShareKeys));

        Set<String> foundShareKeys = shareLinks.stream().map(ShareLink::getShareKey).collect(Collectors.toSet());
        List<String> missingShareKeys = cleanShareKeys.stream()
                .filter(shareKey -> !foundShareKeys.contains(shareKey))
                .toList();
        if (!missingShareKeys.isEmpty()) {
            throw new BizException(ErrorCode.BIZ_SHARE_LINK_NOT_EXIST,
                    ErrorCode.BIZ_SHARE_LINK_NOT_EXIST.getMessage() + ": " + String.join(", ", missingShareKeys));
        }

        for (ShareLink shareLink : shareLinks) {
            try {
                sharePermissionService.validateWithinCreator(shareLink, permission);
            } catch (BizException e) {
                throw new BizException(e, "分享 " + shareLink.getShareKey() + ": " + e.getMessage());
            }
        }

        ShareLink update = new ShareLink();
        SharePermissionService.apply(update, permission);
        int count = shareLinkMapper.update(update,
                Wrappers.<ShareLink>lambdaQuery().in(ShareLink::getShareKey, cleanShareKeys));

        log.info("管理员批量更新分享权限, 请求 {} 条, 实际更新 {} 条, newValue: {}", cleanShareKeys.size(), count, permission);
        auditLogService.success(AuditLogActionEnum.SHARE_UPDATE, "SHARE", null, null,
                "批量更新分享权限 " + count + " 条",
                AuditValueFormatter.detail("shareKeys", cleanShareKeys, "permission", permission));
        return count;
    }

    /**
     * 删除指定用户的过期分享链接。
     *
     * @param   userId
     *          用户 ID
     *
     * @return  删除数量
     */
    @CacheEvict(allEntries = true)
    public int deleteExpiredLinksByUserId(Integer userId) {
        if (userId == null) {
            return 0;
        }
        int count = shareLinkMapper.deleteExpiredLinksByUserId(userId, new Date());
        if (count > 0) {
            log.info("清理用户 {} 的过期分享链接 {} 条", userId, count);
        }
        auditLogService.success(AuditLogActionEnum.SHARE_BATCH_DELETE, "SHARE", null, null,
                "清理用户 " + userId + " 的过期分享 " + count + " 条");
        return count;
    }

    /**
     * 清空指定用户的全部分享链接（不限是否过期）。
     *
     * <p>服务层自行拒绝匿名或空用户 ID（抛出 BIZ_UNAUTHORIZED），因为调用方未必经过登录拦截。
     *
     * @param   userId
     *          用户 ID
     *
     * @return  删除数量
     */
    @CacheEvict(allEntries = true)
    public int deleteAllLinksByUserId(Integer userId) {
        if (UserConstant.isAnonymousUserId(userId)) {
            throw new BizException(ErrorCode.BIZ_UNAUTHORIZED);
        }
        int count = shareLinkMapper.deleteAllByUserId(userId);
        log.info("清空用户 {} 的全部分享链接 {} 条", userId, count);
        auditLogService.success(AuditLogActionEnum.SHARE_BATCH_DELETE, "SHARE", null, null,
                "清空用户 " + userId + " 的全部分享 " + count + " 条");
        return count;
    }

    /**
     * 清空全站全部分享链接。
     *
     * @return  删除数量
     */
    @CacheEvict(allEntries = true)
    public int deleteAllLinks() {
        int count = shareLinkMapper.deleteAllLinks();
        log.info("管理员清空全站全部分享链接 {} 条", count);
        auditLogService.success(AuditLogActionEnum.SHARE_BATCH_DELETE, "SHARE", null, null,
                "管理员清空全站全部分享 " + count + " 条");
        return count;
    }

}