package im.zhaojun.zfile.module.link.service;

import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.OrderItem;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.model.request.PaginationRequest;
import im.zhaojun.zfile.core.model.request.QueryDateRange;
import im.zhaojun.zfile.core.util.DateUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import im.zhaojun.zfile.module.config.model.dto.LinkExpireDTO;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.link.convert.ShortLinkConvert;
import im.zhaojun.zfile.module.link.mapper.ShortLinkMapper;
import im.zhaojun.zfile.module.link.model.entity.ShortLink;
import im.zhaojun.zfile.module.link.model.request.QueryShortLinkLogRequest;
import im.zhaojun.zfile.module.link.model.request.ShortLinkListRequest;
import im.zhaojun.zfile.module.link.model.request.ShortLinkResult;
import im.zhaojun.zfile.module.link.util.LinkKeyUtils;
import im.zhaojun.zfile.module.link.util.LinkListQuerySupport;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.event.StorageSourceDeleteEvent;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.service.UserService;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.HashMap;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 短链 Service
 *
 * @author zhaojun
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ShortLinkService {

    private final ShortLinkMapper shortLinkMapper;

    private final ShortLinkQueryService shortLinkQueryService;

    private final ShortLinkCommandService shortLinkCommandService;

    private final SystemConfigService systemConfigService;

    private final UserStorageSourceService userStorageSourceService;

    private final StorageSourceService storageSourceService;

    private final UserService userService;

    private final ShortLinkConvert shortLinkConvert;

    /**
     * 根据短链接 key 查询短链接
     *
     * @param   key
     *          短链接 key
     *
     * @return  短链接信息
     */
    public ShortLink findByKey(String key) {
        return shortLinkQueryService.findByKey(key);
    }

    /**
     * 根据存储源 ID 和 URL 查询短链接
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   url
     *          文件路径
     *
     * @param   expireDate
     *          过期时间；为 null 时不按过期时间过滤，否则只匹配过期时间相同的短链
     *
     * @return  短链接信息
     */
    public @Nullable ShortLink findByStorageIdAndUrl(Integer storageId, String url, @Nullable Date expireDate) {
        return shortLinkMapper.findByStorageIdAndUrl(storageId, url, expireDate);
    }


    /**
     * 为存储源指定路径生成短链接, 保证生成的短链接 key 不重复. 未指定自定义 key 的永久链接已存在时直接复用
     *
     * @param   storageId
     *          存储源 id
     *
     * @param   fullPath
     *          存储源路径
     *
     * @param   expireTime
     *          失效时间, {@link ShortLink#PERMANENT_EXPIRE_TIME} 表示永久
     *
     * @param   customKey
     *          自定义短链 key, 为空时自动生成
     *
     * @return  生成后的短链接信息
     */
    public ShortLink generatorShortLink(Integer storageId, String fullPath, Long expireTime, @Nullable String customKey) {
        FileUtils.checkPathSecurity(fullPath);
        boolean validate = checkExpireDateIsValidate(expireTime);
        if (!validate) {
            throw new BizException(ErrorCode.BIZ_EXPIRE_TIME_ILLEGAL);
        }

        // 永久链接不再重复生成
        if (Objects.equals(expireTime, ShortLink.PERMANENT_EXPIRE_TIME) && StrUtil.isBlank(customKey)) {
            ShortLink shortLink = findByStorageIdAndUrl(storageId, fullPath, ShortLink.PERMANENT_EXPIRE_DATE);
            if (shortLink != null) {
                return shortLink;
            }
        }

        String shortLinkKey = generateOrValidateShortKey(customKey, storageId);

        ShortLink shortLink = new ShortLink();
        shortLink.setStorageId(storageId);
        shortLink.setUrl(fullPath);
        shortLink.setCreateDate(new Date());
        shortLink.setShortKey(shortLinkKey);
        shortLink.setUserId(resolveCurrentCreatorUserId());

        if (expireTime == -1) {
            shortLink.setExpireDate(ShortLink.PERMANENT_EXPIRE_DATE);
        } else {
            shortLink.setExpireDate(new Date(System.currentTimeMillis() + expireTime * 1000L));
        }


        if (log.isDebugEnabled()) {
            log.debug("生成直/短链: 存储源 ID: {}, 文件路径: {}, 短链 key {}, 用户ID: {}",
                    shortLink.getStorageId(), shortLink.getUrl(), shortLink.getShortKey(), shortLink.getUserId());
        }
        shortLinkMapper.insert(shortLink);
        return shortLink;
    }

    /**
     * 获取当前用户创建的短链列表（分页）.
     *
     * @param   request
     *          查询请求
     *
     * @return  当前用户短链分页结果
     */
    public Page<ShortLinkResult> getUserShortLinkList(ShortLinkListRequest request) {
        request.handleDefaultValue();

        Integer currentUserId = ZFileAuthUtil.getCurrentUserId();
        Page<ShortLinkResult> emptyPage = new Page<>(request.getPage(), request.getLimit());
        emptyPage.setRecords(Collections.emptyList());

        if (UserConstant.isAnonymousUserId(currentUserId)) {
            emptyPage.setTotal(0);
            return emptyPage;
        }

        Integer storageId = null;
        if (StrUtil.isNotBlank(request.getStorageKey())) {
            storageId = storageSourceService.findIdByKey(request.getStorageKey().trim());
            if (storageId == null) {
                emptyPage.setTotal(0);
                return emptyPage;
            }
        }

        LambdaQueryWrapper<ShortLink> queryWrapper = buildUserShortLinkQueryWrapper(request, storageId);
        queryWrapper.eq(ShortLink::getUserId, currentUserId);
        var scope = im.zhaojun.zfile.module.mcp.McpExecutionContext.permittedStorageIds();
        if (scope != null) {
            queryWrapper.in(ShortLink::getStorageId, scope);
        }

        Page<ShortLink> page = shortLinkMapper.selectPage(
                new Page<ShortLink>(request.getPage(), request.getLimit())
                        .addOrder(OrderItem.desc("create_date"), OrderItem.desc("id")),
                queryWrapper
        );
        return buildShortLinkResultPage(page, false);
    }

    /**
     * 获取管理员短链列表（分页）.
     *
     * @param   request
     *          查询请求
     *
     * @return  管理员短链分页结果
     */
    public Page<ShortLinkResult> getAdminShortLinkList(QueryShortLinkLogRequest request) {
        request.validatePagination(PaginationRequest.ADMIN_MAX_LIMIT);
        Page<ShortLink> pages = new Page<>(request.getPage(), request.getLimit());

        Page<ShortLink> selectResult = shortLinkMapper.selectPage(pages, buildAdminShortLinkQueryWrapper(request));
        return buildShortLinkResultPage(selectResult, true);
    }

    /**
     * 管理员按列表查询条件导出全部短链，忽略分页参数.
     *
     * @param   request
     *          查询请求
     *
     * @return  按创建时间倒序的短链导出结果列表
     */
    public List<ShortLinkResult> getAdminShortLinkExportList(QueryShortLinkLogRequest request) {
        LambdaQueryWrapper<ShortLink> queryWrapper = buildAdminShortLinkQueryWrapper(request);
        return buildShortLinkResults(shortLinkMapper.selectList(queryWrapper), true);
    }

    public int deleteExpireLink() {
        return shortLinkCommandService.deleteExpireLink();
    }

    public void removeByUserId(Integer id, Integer userId) {
        shortLinkCommandService.removeByUserId(id, userId);
    }

    public int deleteExpiredLinksByUserId(Integer userId) {
        return shortLinkCommandService.deleteExpiredLinksByUserId(userId);
    }

    public void removeById(Integer id) {
        shortLinkCommandService.removeById(id);
    }

    public void removeBatchByIds(List<Integer> ids) {
        shortLinkCommandService.removeBatchByIds(ids);
    }

    public int deleteByStorageId(Integer storageId) {
        return shortLinkCommandService.deleteByStorageId(storageId);
    }

    /**
     * 监听存储源删除事件，根据存储源 id 删除相关的短链
     *
     * @param   storageSourceDeleteEvent
     *          存储源删除事件
     */
    @EventListener
    public void onStorageSourceDelete(StorageSourceDeleteEvent storageSourceDeleteEvent) {
        Integer storageId = storageSourceDeleteEvent.getId();
        int updateRows = deleteByStorageId(storageId);
        if (log.isDebugEnabled()) {
            log.debug("删除存储源 [id {}, name: {}, type: {}] 时，关联删除存储源短链 {} 条",
                    storageId,
                    storageSourceDeleteEvent.getName(),
                    storageSourceDeleteEvent.getType().getDescription(),
                    updateRows);
        }
    }

    private LambdaQueryWrapper<ShortLink> buildAdminShortLinkQueryWrapper(QueryShortLinkLogRequest request) {
        LambdaQueryWrapper<ShortLink> queryWrapper = new LambdaQueryWrapper<ShortLink>()
                .eq(StringUtils.isNotEmpty(request.getStorageId()), ShortLink::getStorageId, request.getStorageId());
        QueryDateRange.days(request.getSearchDate()).applyTo(queryWrapper, ShortLink::getCreateDate);
        LinkListQuerySupport.applyUserFilter(queryWrapper, ShortLink::getUserId, request.getUserId(), request.getUserKeyword());
        applyKeyword(queryWrapper, request.getKeyword());
        return queryWrapper.orderByDesc(ShortLink::getCreateDate, ShortLink::getId);
    }

    private static void applyKeyword(LambdaQueryWrapper<ShortLink> queryWrapper, @Nullable String keyword) {
        if (StrUtil.isBlank(keyword)) {
            return;
        }
        String trimmed = keyword.trim();
        queryWrapper.and(wrapper -> wrapper.like(ShortLink::getShortKey, trimmed)
                .or().like(ShortLink::getUrl, trimmed));
    }

    private LambdaQueryWrapper<ShortLink> buildUserShortLinkQueryWrapper(ShortLinkListRequest request,
                                                                         @Nullable Integer storageId) {
        LambdaQueryWrapper<ShortLink> queryWrapper = Wrappers.lambdaQuery();
        if (storageId != null) {
            queryWrapper.eq(ShortLink::getStorageId, storageId);
        }

        applyKeyword(queryWrapper, request.getKeyword());

        LinkListQuerySupport.applyStatus(queryWrapper, request.getStatus(), ShortLink::getExpireDate, new Date());
        QueryDateRange.creation(request.getCreateDateStart(), request.getCreateDateEnd())
                .applyTo(queryWrapper, ShortLink::getCreateDate);
        return queryWrapper;
    }

    private Page<ShortLinkResult> buildShortLinkResultPage(Page<ShortLink> page, boolean includeUserInfo) {
        Page<ShortLinkResult> resultPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        resultPage.setRecords(buildShortLinkResults(page.getRecords(), includeUserInfo));
        return resultPage;
    }

    private List<ShortLinkResult> buildShortLinkResults(List<ShortLink> records, boolean includeUserInfo) {
        if (records.isEmpty()) {
            return Collections.emptyList();
        }

        Map<Integer, StorageSource> storageMap = new HashMap<>();
        Map<Integer, User> userMap = includeUserInfo
                ? userService.mapByIds(records.stream().map(ShortLink::getUserId).toList())
                : Collections.emptyMap();

        String serverAddress = systemConfigService.getAxiosFromDomainOrSetting();
        return records.stream()
                .map(shortLink -> {
                    StorageSource storageSource = storageMap.computeIfAbsent(shortLink.getStorageId(), storageSourceService::findById);
                    ShortLinkResult result = shortLinkConvert.entityToResultList(shortLink, storageSource);
                    result.setExpired(DateUtils.isExpired(shortLink.getExpireDate()));
                    result.setShortLink(LinkKeyUtils.buildShortLinkUrl(serverAddress, shortLink.getShortKey()));
                    if (includeUserInfo) {
                        User user = userMap.get(shortLink.getUserId());
                        if (user != null) {
                            result.setUsername(user.getUsername());
                            result.setNickname(user.getNickname());
                        }
                    }
                    return result;
                })
                .collect(Collectors.toList());
    }

    private boolean checkExpireDateIsValidate(Long expires) {
        SystemConfigDTO systemConfig = systemConfigService.getSystemConfig();

        List<LinkExpireDTO> linkExpireTimeList = systemConfig.getLinkExpireTimes();

        for (LinkExpireDTO linkExpireDTO : linkExpireTimeList) {
            if (linkExpireDTO.getSeconds().equals(expires)) {
                return true;
            }
        }
        return false;
    }

    private String generateOrValidateShortKey(String customKey, Integer storageId) {
        if (StrUtil.isNotBlank(customKey)) {
            return validateCustomShortKey(customKey, storageId);
        }
        return generateShortKey();
    }

    /**
     * 校验自定义短链 key 是否可用（权限、格式、唯一性）
     *
     * @param   customShortKey
     *          自定义短链 key
     *
     * @param   storageId
     *          存储源 ID
     */
    public String validateCustomShortKey(String customShortKey, Integer storageId) {
        if (storageId != null && !userStorageSourceService.hasCurrentUserEnabledStorageOperatorPermission(
                storageId, FileOperatorTypeEnum.CUSTOM_SHORT_LINK_KEY)) {
            throw new BizException(ErrorCode.NO_CUSTOM_SHORT_LINK_KEY_PERMISSION);
        }

        if (!LinkKeyUtils.isValidCustomKey(customShortKey)) {
            throw new BizException(ErrorCode.BIZ_CUSTOM_SHORT_LINK_KEY_FORMAT_ILLEGAL);
        }

        if (findByKey(customShortKey) != null) {
            throw new BizException(ErrorCode.BIZ_SHORT_LINK_KEY_ALREADY_EXIST);
        }

        return customShortKey;
    }

    private String generateShortKey() {
        ShortLink shortLink;
        String randomKey;
        int generateCount = 0;
        do {
            randomKey = RandomUtil.randomString(6);
            shortLink = findByKey(randomKey);
            generateCount++;
        } while (shortLink != null);

        if (generateCount > 1 && log.isDebugEnabled()) {
            log.debug("生成短链发生冲突，尝试次数: {}", generateCount);
        }
        return randomKey;
    }

    private Integer resolveCurrentCreatorUserId() {
        Integer currentUserId = ZFileAuthUtil.getCurrentUserId();
        return UserConstant.isAnonymousUserId(currentUserId) ? null : currentUserId;
    }

}