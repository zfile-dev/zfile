package im.zhaojun.zfile.module.share.service;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import im.zhaojun.zfile.core.config.ZFileProperties;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.model.request.QueryDateRange;
import im.zhaojun.zfile.core.util.DateUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.model.enums.AuditLogSceneEnum;
import im.zhaojun.zfile.module.link.util.LinkKeyUtils;
import im.zhaojun.zfile.module.link.util.LinkListQuerySupport;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.share.convert.ShareLinkConvert;
import im.zhaojun.zfile.module.share.mapper.ShareLinkMapper;
import im.zhaojun.zfile.module.share.model.dto.ShareEntryDTO;
import im.zhaojun.zfile.module.share.model.dto.SharePermissionDTO;
import im.zhaojun.zfile.module.share.model.enums.ShareEntryTypeEnum;
import im.zhaojun.zfile.module.share.model.entity.ShareLink;
import im.zhaojun.zfile.module.share.model.request.CreateShareLinkRequest;
import im.zhaojun.zfile.module.share.model.request.ShareLinkListRequest;
import im.zhaojun.zfile.module.share.model.result.CreateShareLinkResult;
import im.zhaojun.zfile.module.share.model.result.ShareAccessResult;
import im.zhaojun.zfile.module.share.model.result.ShareLinkResult;
import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.service.StoragePermissionService;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.service.UserService;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
public class ShareLinkService {

    @Resource
    private ZFileProperties zFileProperties;

    @Resource
    private DemoShareService demoShareService;

    @Resource
    private ShareLinkMapper shareLinkMapper;

    @Resource
    private ShareLinkQueryService shareLinkQueryService;

    @Resource
    private ShareAccessLimiter shareAccessLimiter;

    @Resource
    private ShareLinkCommandService shareLinkCommandService;

    @Resource
    private StorageSourceService storageSourceService;

    @Resource
    private SystemConfigService systemConfigService;

    @Resource
    private UserStorageSourceService userStorageSourceService;

    @Resource
    private UserService userService;

    @Resource
    private ShareLinkConvert shareLinkConvert;

    @Resource
    private AuditLogService auditLogService;

    @Resource
    private StoragePermissionService storagePermissionService;

    @Resource
    private ShareLinkAccessCounterService shareLinkAccessCounterService;

    @Resource
    private SharePermissionService sharePermissionService;

    /**
     * 获取指定分享链接
     */
    public ShareLink getByShareKey(String shareKey) {
        return shareLinkQueryService.getByShareKey(shareKey);
    }

    /**
     * 删除分享链接
     */
    public void deleteShareLink(String shareKey) {
        shareLinkCommandService.deleteShareLink(shareKey);
    }

    /**
     * 管理员批量删除分享链接。
     *
     * @param   shareKeys
     *          分享 key 集合
     */
    public void deleteBatchByShareKeys(List<String> shareKeys) {
        shareLinkCommandService.deleteBatchByShareKeys(shareKeys);
    }

    /**
     * 删除过期的分享链接
     */
    public int deleteExpiredLinks() {
        return shareLinkCommandService.deleteExpiredLinks();
    }

    /**
     * 删除指定用户的过期分享链接
     */
    public int deleteExpiredLinksByUserId(Integer userId) {
        return shareLinkCommandService.deleteExpiredLinksByUserId(userId);
    }

    /**
     * 清空指定用户的全部分享链接（不限是否过期）
     */
    public int deleteAllLinksByUserId(Integer userId) {
        return shareLinkCommandService.deleteAllLinksByUserId(userId);
    }

    /**
     * 清空全站全部分享链接
     */
    public int deleteAllLinks() {
        return shareLinkCommandService.deleteAllLinks();
    }

    /**
     * 更新分享访问次数，缓冲规则见 {@link ShareLinkAccessCounterService}
     */
    public void incrementAccessCount(String shareKey) {
        shareLinkAccessCounterService.incrementAccessCount(shareKey);
    }

    /**
     * 更新分享下载次数，缓冲规则见 {@link ShareLinkAccessCounterService}
     */
    public void incrementDownloadCount(String shareKey) {
        shareLinkAccessCounterService.incrementDownloadCount(shareKey);
    }

    /**
     * 创建分享链接
     */
    public CreateShareLinkResult createShareLink(CreateShareLinkRequest request) {
        String shareKey = generateOrValidateShareKey(request.getShareKey(), request.getStorageKey());
        AbstractBaseFileService<?> fileService = validateAndGetFileService(request);

        if (zFileProperties.isDemoSite()) {
            demoShareService.validate(request);
        }
        String sharePath = StringUtils.concat(fileService.getCurrentUserBasePath(), request.getSharePath());
        for (ShareEntryDTO entry : request.getShareEntries()) {
            storagePermissionService.checkFilePath(fileService.getStorageId(),
                    StringUtils.concat(sharePath, entry.getName().trim()),
                    entry.getType() == ShareEntryTypeEnum.FOLDER ? FileTypeEnum.FOLDER : FileTypeEnum.FILE);
        }

        List<ShareEntryDTO> normalizedEntries = request.getShareEntries().stream()
                .map(entry -> {
                    ShareEntryDTO dto = new ShareEntryDTO();
                    String name = entry.getName().trim();
                    dto.setName(name);
                    dto.setType(entry.getType());
                    return dto;
                })
                .collect(Collectors.toList());
        // 只分享一个文件夹时以该文件夹为分享根目录、不保存条目，访问者打开分享直接看到文件夹内容
        if (normalizedEntries.size() == 1 && normalizedEntries.getFirst().getType() == ShareEntryTypeEnum.FOLDER) {
            sharePath = StringUtils.concat(sharePath, normalizedEntries.getFirst().getName());
            normalizedEntries = List.of();
        }

        ShareLink shareLink = new ShareLink();
        shareLink.setShareKey(shareKey);
        shareLink.setPassword(request.getPassword());
        shareLink.setExpireDate(request.getExpireDate());
        shareLink.setStorageKey(request.getStorageKey());
        // 存储含用户基础路径的绝对路径，避免用户基础路径变更后分享链接失效
        shareLink.setSharePath(sharePath);
        shareLink.setShareItem(JsonUtil.toJson(normalizedEntries));
        Integer currentUserId = ZFileAuthUtil.getCurrentUserId();
        shareLink.setShareType(request.getShareType());
        shareLink.setUserId(currentUserId);
        shareLink.setCreateDate(new Date());
        shareLink.setIgnoreFolderPassword(resolveIgnoreFolderPasswordFlag(request));
        SharePermissionService.apply(shareLink, sharePermissionService.resolveForCreate(
                currentUserId, fileService.getStorageId(), request.getPermission()));

        if (zFileProperties.isDemoSite()) {
            demoShareService.insert(shareLink, ClientIpUtils.getRequiredClientIp());
        } else {
            shareLinkMapper.insert(shareLink);
        }

        CreateShareLinkResult result = new CreateShareLinkResult();
        result.setShareKey(shareKey);
        result.setIgnoreFolderPassword(shareLink.getIgnoreFolderPassword());
        return result;
    }

    /**
     * 根据分享 key 获取分享信息
     */
    public ShareAccessResult getShareLinkInfo(String shareKey) {
        ShareLink shareLink = getVisitableShareLink(shareKey);
        if (StrUtil.isNotBlank(shareLink.getPassword())) {
            ShareAccessResult prompt = new ShareAccessResult();
            prompt.setShareKey(shareKey);
            prompt.setNeedPassword(true);
            return prompt;
        }
        return buildVisitorShareInfo(shareLink);
    }

    ShareLinkResult buildVisitorShareInfo(ShareLink shareLink) {
        return buildShareLinkResult(shareLink, false);
    }

    /**
     * 验证分享密码
     */
    public boolean verifyPassword(String shareKey, String password) {
        ShareLink shareLink = getVisitableShareLink(shareKey);
        return verifyPassword(shareLink, password, null, AuditLogSceneEnum.VERIFY);
    }

    public ShareLinkResult getVerifiedShareInfo(String shareKey, String password) {
        ShareLink shareLink = getVisitableShareLink(shareKey);
        return verifyPassword(shareLink, password, null, AuditLogSceneEnum.VERIFY) ? buildVisitorShareInfo(shareLink) : null;
    }

    public ShareLink getPasswordVerifiedShareLink(String shareKey, String password, String path, AuditLogSceneEnum scene) {
        ShareLink shareLink = getVisitableShareLink(shareKey);
        if (!verifyPassword(shareLink, password, path, scene)) {
            throw new BizException(ErrorCode.BIZ_SHARE_PASSWORD_ERROR);
        }
        return shareLink;
    }

    private boolean verifyPassword(ShareLink shareLink, String password, String path, AuditLogSceneEnum scene) {
        if (StrUtil.isBlank(shareLink.getPassword())) {
            return true;
        }
        boolean matches = Objects.equals(shareLink.getPassword(), password);
        shareAccessLimiter.checkPasswordAttempt(ClientIpUtils.getRequiredClientIp(), shareLink.getShareKey(),
                !matches && StrUtil.isNotEmpty(password));
        if (!matches) {
            recordSharePasswordVerifyFail(shareLink.getShareKey(), path, scene);
        }
        return matches;
    }

    private void recordSharePasswordVerifyFail(String shareKey, String path, AuditLogSceneEnum scene) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("shareKey", shareKey);
        if (StrUtil.isNotBlank(path)) {
            detail.put("path", path);
        }
        detail.put("scene", scene.getValue());
        detail.put("reason", ErrorCode.BIZ_SHARE_PASSWORD_ERROR.getMessage());
        auditLogService.fail(AuditLogActionEnum.SHARE_PASSWORD_VERIFY_FAIL, "SHARE", shareKey, shareKey,
                "分享密码校验失败", detail);
    }

    /**
     * 获取有效分享链接
     *
     * @param shareKey 分享链接 key
     * @return 分享链接
     */
    public ShareLink getValidShareLink(String shareKey) {
        return getValidShareLink(shareKey, null);
    }

    private ShareLink getValidShareLink(String shareKey, String visitorIp) {
        ShareLink shareLink = getByShareKey(shareKey);
        if (shareLink == null) {
            if (visitorIp != null) {
                shareAccessLimiter.recordMissing(visitorIp, shareKey);
            }
            throw new BizException(ErrorCode.BIZ_SHARE_LINK_NOT_EXIST);
        }

        if (DateUtils.isExpired(shareLink.getExpireDate())) {
            throw new BizException(ErrorCode.BIZ_SHARE_LINK_EXPIRED);
        }

        return shareLink;
    }

    /**
     * 获取访客可访问的有效分享链接。系统关闭分享匿名访问时，未登录访客先收到
     * {@link ErrorCode#BIZ_SHARE_LOGIN_REQUIRED}，不暴露分享是否存在或已过期；
     * 下载接口只校验签名，不经过此方法，以便 OnlyOffice 等服务端和媒体标签直接读取文件。
     *
     * @param   shareKey
     *          分享链接 key
     *
     * @return  分享链接
     */
    public ShareLink getVisitableShareLink(String shareKey) {
        if (Boolean.FALSE.equals(systemConfigService.getSystemConfig().getShareAllowAnonymous())
                && UserConstant.isAnonymousUserId(ZFileAuthUtil.getCurrentUserId())) {
            throw new BizException(ErrorCode.BIZ_SHARE_LOGIN_REQUIRED);
        }
        String visitorIp = ClientIpUtils.getRequiredClientIp();
        shareAccessLimiter.checkLookupAllowed(visitorIp);
        var link = getValidShareLink(shareKey, visitorIp);
        var allowed = im.zhaojun.zfile.module.mcp.McpExecutionContext.permittedStorageIds();
        if (allowed != null && !im.zhaojun.zfile.module.mcp.McpExecutionContext.permitsStorage(storageSourceService.findIdByKey(link.getStorageKey()))) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN);
        }
        return link;
    }

    /**
     * 获取用户创建的分享列表（分页）
     */
    public Page<ShareLinkResult> getUserShareList(ShareLinkListRequest request) {
        request.validatePagination();
        request.handleDefaultValue();

        Integer currentUserId = ZFileAuthUtil.getCurrentUserId();
        Page<ShareLinkResult> emptyPage = new Page<>(request.getPage(), request.getLimit());
        emptyPage.setRecords(Collections.emptyList());

        if (currentUserId == null) {
            emptyPage.setTotal(0);
            return emptyPage;
        }

        LambdaQueryWrapper<ShareLink> queryWrapper = buildShareListQueryWrapper(request);
        queryWrapper.eq(ShareLink::getUserId, currentUserId);
        var allowed = im.zhaojun.zfile.module.mcp.McpExecutionContext.permittedStorageIds();
        if (allowed != null) {
            var scope = storageSourceService.findAllEnableOrderByOrderNum(currentUserId).stream()
                    .filter(s -> allowed.contains(s.getId())).map(s -> s.getKey()).toList();
            if (scope.isEmpty()) {
                return emptyPage;
            }
            queryWrapper.in(ShareLink::getStorageKey, scope);
        }

        Page<ShareLink> page = shareLinkMapper.selectPage(
                new Page<>(request.getPage(), request.getLimit()), queryWrapper);
        return buildShareResultPage(page, false, true);
    }

    /**
     * 管理员查询全部分享列表（分页）
     */
    public Page<ShareLinkResult> getAdminShareList(ShareLinkListRequest request) {
        return getAdminShareList(request, ShareLinkListRequest.DEFAULT_MAX_LIMIT);
    }

    public Page<ShareLinkResult> getAdminShareList(ShareLinkListRequest request, int maxLimit) {
        request.validatePagination(maxLimit);
        request.handleDefaultValue();

        LambdaQueryWrapper<ShareLink> queryWrapper = buildAdminShareListQueryWrapper(request);
        Page<ShareLink> page = shareLinkMapper.selectPage(
                new Page<>(request.getPage(), request.getLimit()),
                queryWrapper);
        return buildShareResultPage(page, true, true);
    }

    /**
     * 管理员导出全部分享列表。
     *
     * @param   request
     *          分享列表查询条件
     * @return  分享导出结果列表
     */
    public List<ShareLinkResult> getAdminShareExportList(ShareLinkListRequest request) {
        request.handleDefaultValue();

        LambdaQueryWrapper<ShareLink> queryWrapper = buildAdminShareListQueryWrapper(request);
        return buildShareResults(shareLinkMapper.selectList(queryWrapper), true, true);
    }

    /**
     * 当前用户导出自己创建的分享列表。
     *
     * @param   request
     *          分享列表查询条件
     * @return  分享导出结果列表，未登录时返回空列表；不暴露分享密码
     */
    public List<ShareLinkResult> getUserShareExportList(ShareLinkListRequest request) {
        request.handleDefaultValue();

        Integer currentUserId = ZFileAuthUtil.getCurrentUserId();
        if (currentUserId == null) {
            return Collections.emptyList();
        }

        LambdaQueryWrapper<ShareLink> queryWrapper = buildShareListQueryWrapper(request);
        queryWrapper.eq(ShareLink::getUserId, currentUserId);
        return buildShareResults(shareLinkMapper.selectList(queryWrapper), false, false);
    }

    private LambdaQueryWrapper<ShareLink> buildAdminShareListQueryWrapper(ShareLinkListRequest request) {
        LambdaQueryWrapper<ShareLink> queryWrapper = buildShareListQueryWrapper(request);
        LinkListQuerySupport.applyUserFilter(queryWrapper, ShareLink::getUserId, request.getUserId(), request.getUserKeyword());
        return queryWrapper;
    }

    private LambdaQueryWrapper<ShareLink> buildShareListQueryWrapper(ShareLinkListRequest request) {
        LambdaQueryWrapper<ShareLink> queryWrapper = Wrappers.lambdaQuery();

        if (StrUtil.isNotBlank(request.getStorageKey())) {
            queryWrapper.eq(ShareLink::getStorageKey, request.getStorageKey().trim());
        }

        if (StrUtil.isNotBlank(request.getKeyword())) {
            String keyword = request.getKeyword().trim();
            queryWrapper.and(wrapper -> wrapper.like(ShareLink::getShareKey, keyword)
                    .or().like(ShareLink::getShareItem, keyword)
                    .or().like(ShareLink::getSharePath, keyword));
        }

        LinkListQuerySupport.applyStatus(queryWrapper, request.getStatus(), ShareLink::getExpireDate, new Date());
        QueryDateRange.creation(request.getCreateDateStart(), request.getCreateDateEnd())
                .applyTo(queryWrapper, ShareLink::getCreateDate);

        switch (request.getIgnoreFolderPassword()) {
            case "all" -> {
            }
            case "yes" -> queryWrapper.eq(ShareLink::getIgnoreFolderPassword, true);
            case "no" -> queryWrapper.and(wrapper -> wrapper.eq(ShareLink::getIgnoreFolderPassword, false)
                    .or().isNull(ShareLink::getIgnoreFolderPassword));
            default -> throw new BizException(ErrorCode.BIZ_BAD_REQUEST,
                    "不支持的忽略文件夹密码筛选值: " + request.getIgnoreFolderPassword());
        }

        return queryWrapper.orderByDesc(ShareLink::getCreateDate, ShareLink::getId);
    }

    private Page<ShareLinkResult> buildShareResultPage(Page<ShareLink> page,
                                                        boolean includeUserInfo,
                                                        boolean includeSensitive) {
        Page<ShareLinkResult> resultPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        resultPage.setRecords(buildShareResults(page.getRecords(), includeUserInfo, includeSensitive));
        return resultPage;
    }

    private List<ShareLinkResult> buildShareResults(List<ShareLink> shareLinks,
                                                    boolean includeUserInfo,
                                                    boolean includeSensitive) {
        Map<Integer, User> userMap = includeUserInfo
                ? userService.mapByIds(shareLinks.stream().map(ShareLink::getUserId).toList())
                : Collections.emptyMap();

        List<ShareLinkResult> records = shareLinks.stream()
                .map(item -> {
                    ShareLinkResult result = buildShareLinkResult(item, includeSensitive);
                    if (includeUserInfo) {
                        result.setUserId(item.getUserId());
                        User user = userMap.get(item.getUserId());
                        if (user != null) {
                            result.setUsername(user.getUsername());
                            result.setNickname(user.getNickname());
                        }
                    }
                    return result;
                })
                .collect(Collectors.toList());

        return records;
    }


    /**
     * 构建分享链接结果
     *
     * @param shareLink 分享链接实体
     * @return 分享链接结果
     */
    private ShareLinkResult buildShareLinkResult(ShareLink shareLink, boolean includeSensitive) {
        ShareLinkResult result = shareLinkConvert.toShareLinkResult(shareLink);

        if (!includeSensitive || zFileProperties.isDemoSite()) {
            result.setPassword(null);
        }

        if (StrUtil.isNotBlank(shareLink.getShareItem())) {
            try {
                List<ShareEntryDTO> shareEntries = JsonUtil.parseArray(shareLink.getShareItem(), ShareEntryDTO.class);
                result.setShareEntries(shareEntries == null ? List.of() : shareEntries);
            } catch (Exception e) {
                result.setShareEntries(List.of());
            }
        } else {
            result.setShareEntries(List.of());
        }

        result.setNeedPassword(StrUtil.isNotBlank(shareLink.getPassword()));
        result.setExpired(DateUtils.isExpired(shareLink.getExpireDate()));
        result.setPermission(SharePermissionService.of(shareLink));

        if (StrUtil.isNotBlank(shareLink.getStorageKey())) {
            StorageSource storageSource = storageSourceService.findByStorageKey(shareLink.getStorageKey());
            if (storageSource != null) {
                result.setStorageId(storageSource.getId());
                result.setStorageName(storageSource.getName());
            }
        }

        return result;
    }

    /**
     * 校验创建分享链接请求参数并获取文件服务
     *
     * @param request 创建分享链接请求
     * @return 文件服务实例
     */
    private AbstractBaseFileService<?> validateAndGetFileService(CreateShareLinkRequest request) {
        String storageKey = request.getStorageKey();

        if (!storageSourceService.existByStorageKey(storageKey)) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_FOUND);
        }

        AbstractBaseFileService<?> fileService = StorageSourceContext.getByStorageKey(storageKey);
        if (fileService == null) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_FOUND);
        }

        if (request.getExpireDate() != null && request.getExpireDate().before(new Date())) {
            throw new BizException(ErrorCode.BIZ_SHARE_LINK_EXPIRY_MUST_BE_FUTURE);
        }

        return fileService;
    }

    /**
     * 生成或验证分享 key
     *
     * @param customShareKey 自定义分享 key，可以为空
     * @return 有效的分享 key
     */
    private String generateOrValidateShareKey(String customShareKey, String storageKey) {
        if (StrUtil.isNotBlank(customShareKey)) {
            return validateCustomShareKey(customShareKey, storageKey);
        }

        return generateShareKey();
    }

    /**
     * 验证自定义分享 key
     *
     * @param customShareKey 自定义分享 key
     * @param storageKey     存储源 key
     * @return 验证通过的分享 key
     */
    private String validateCustomShareKey(String customShareKey, String storageKey) {
        // 检查用户是否有使用自定义分享 key 的权限
        Integer storageId = storageSourceService.findIdByKey(storageKey);
        if (!userStorageSourceService.hasCurrentUserEnabledStorageOperatorPermission(
                storageId, FileOperatorTypeEnum.CUSTOM_SHARE_KEY)) {
            throw new BizException(ErrorCode.NO_CUSTOM_SHARE_LINK_KEY_PERMISSION);
        }

        if (!LinkKeyUtils.isValidCustomKey(customShareKey)) {
            throw new BizException(ErrorCode.BIZ_CUSTOM_SHARE_LINK_KEY_FORMAT_ILLEGAL);
        }

        if (getByShareKey(customShareKey) != null) {
            throw new BizException(ErrorCode.BIZ_SHARE_LINK_KEY_ALREADY_EXIST);
        }

        return customShareKey;
    }

    /**
     * 生成分享 key
     */
    private String generateShareKey() {
        String shareKey;
        do {
            shareKey = IdUtil.simpleUUID().substring(0, 8);
        } while (getByShareKey(shareKey) != null);
        return shareKey;
    }

    /**
     * 解析新建分享的「忽略文件夹密码」标记：请求未勾选、缺少用户或存储源、或当前用户没有
     * IGNORE_SHARE_FOLDER_PASSWORD 权限时按 false 处理并记录警告，不中断分享创建。
     */
    private boolean resolveIgnoreFolderPasswordFlag(CreateShareLinkRequest request) {
        if (!Boolean.TRUE.equals(request.getIgnoreFolderPassword())) {
            return false;
        }

        Integer userId = ZFileAuthUtil.getCurrentUserId();
        Integer storageId = storageSourceService.findIdByKey(request.getStorageKey());
        if (userId == null || storageId == null) {
            log.warn("创建分享请求忽略文件夹密码但缺少用户或存储源, userId: {}, storageKey: {}",
                    userId, request.getStorageKey());
            return false;
        }

        boolean hasPermission = userStorageSourceService.hasUserStorageOperatorPermission(
                userId, storageId, FileOperatorTypeEnum.IGNORE_SHARE_FOLDER_PASSWORD);
        if (!hasPermission) {
            log.warn("用户无权限创建忽略文件夹密码的分享, userId: {}, storageId: {}, storageKey: {}",
                    userId, storageId, request.getStorageKey());
            return false;
        }

        return true;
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
    public void updateIgnoreFolderPassword(String shareKey, Boolean ignoreFolderPassword) {
        shareLinkCommandService.updateIgnoreFolderPassword(shareKey, ignoreFolderPassword);
    }

    /**
     * 管理员更新分享权限，规则见 {@link ShareLinkCommandService#updatePermission}。
     *
     * @param   shareKey
     *          分享 key
     *
     * @param   permission
     *          目标分享权限
     */
    public void updatePermission(String shareKey, SharePermissionDTO permission) {
        shareLinkCommandService.updatePermission(shareKey, permission);
    }

    /**
     * 管理员批量更新分享权限，规则见 {@link ShareLinkCommandService#batchUpdatePermission}。
     *
     * @param   shareKeys
     *          分享 key 集合
     *
     * @param   permission
     *          目标分享权限
     *
     * @return  更新数量
     */
    public int batchUpdatePermission(List<String> shareKeys, SharePermissionDTO permission) {
        return shareLinkCommandService.batchUpdatePermission(shareKeys, permission);
    }

}