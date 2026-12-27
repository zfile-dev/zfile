package im.zhaojun.zfile.module.favorite.service;

import im.zhaojun.zfile.module.user.service.UserStorageRootPathResolver;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.OrderItem;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.mcp.McpExecutionContext;
import im.zhaojun.zfile.module.favorite.mapper.FileFavoriteMapper;
import im.zhaojun.zfile.module.favorite.model.dto.FavoriteStorageCount;
import im.zhaojun.zfile.module.favorite.model.entity.FileFavorite;
import im.zhaojun.zfile.module.favorite.model.request.FavoriteAddRequest;
import im.zhaojun.zfile.module.favorite.model.request.FavoriteListRequest;
import im.zhaojun.zfile.module.favorite.model.request.FavoriteRemoveRequest;
import im.zhaojun.zfile.module.favorite.model.result.FavoriteResult;
import im.zhaojun.zfile.module.favorite.model.result.FavoriteStorageResult;
import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 按当前用户管理文件收藏；数据库路径相对存储源根目录，接口路径相对用户授权根目录。
 *
 * @author zhaojun
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FavoriteService {

    private final UserStorageRootPathResolver userStorageRootPathResolver;

    private final FileFavoriteMapper fileFavoriteMapper;

    private final SystemConfigService systemConfigService;

    private final FavoriteQueryService favoriteQueryService;

    private final FavoriteCommandService favoriteCommandService;

    private final StorageSourceService storageSourceService;

    private final UserStorageSourceService userStorageSourceService;

    /**
     * 添加文件收藏并返回收藏记录 ID。
     *
     * @param   request
     *          收藏请求（存储源 key、fullPath、文件名、文件类型）
     * @return  收藏记录 ID
     */
    public Integer addFavorite(FavoriteAddRequest request) {
        assertFavoriteEnabled();
        Integer userId = currentValidUserId();

        Integer storageId = storageSourceService.findIdByKey(request.getStorageKey());
        if (storageId == null) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_FOUND);
        }

        FileUtils.checkPathSecurity(request.getFullPath());
        String rootPath = requireAccessibleRootPath(userId, storageId);
        String absolutePath = StringUtils.concat(rootPath, request.getFullPath());

        FileFavorite favorite = new FileFavorite();
        favorite.setUserId(userId);
        favorite.setStorageId(storageId);
        favorite.setFilePath(absolutePath);
        favorite.setPathHash(FavoriteQueryService.hashPath(absolutePath));
        favorite.setFileName(request.getFileName());
        favorite.setFileType(request.getFileType());

        boolean added = favoriteCommandService.add(favorite);
        if (added) {
            log.info("添加文件收藏, userId: {}, storageId: {}, fileType: {}", userId, storageId, request.getFileType());
        }
        return added ? favorite.getId() : favoriteQueryService.findIdsByPaths(userId, storageId, List.of(absolutePath)).get(absolutePath);
    }

    /**
     * 按收藏 ID 取消文件收藏。
     *
     * @param   request
     *          取消收藏请求
     */
    public void removeFavorite(FavoriteRemoveRequest request) {
        assertFavoriteEnabled();
        Integer userId = currentValidUserId();
        var allowed = McpExecutionContext.permittedStorageIds();
        if (allowed != null) {
            FileFavorite item = fileFavoriteMapper.selectById(request.getFavoriteId());
            if (item == null || !userId.equals(item.getUserId()) || !allowed.contains(item.getStorageId())) {
                throw new BizException(ErrorCode.BIZ_FORBIDDEN);
            }
        }
        int removed = favoriteCommandService.removeById(userId, request.getFavoriteId());
        if (removed > 0) {
            log.info("按 ID 取消文件收藏, userId: {}, favoriteId: {}", userId, request.getFavoriteId());
        }
    }

    /**
     * 分页查询当前用户的收藏列表，可选按存储源筛选。
     *
     * <p>对当前分页页的条目做失效校验并回填 {@code valid}，回填当前存储源 key/name。
     *
     * @param   request
     *          收藏列表分页请求；storageKey 为空表示查询全部存储源
     *
     * @return  收藏结果分页
     */
    public Page<FavoriteResult> getFavoritePage(FavoriteListRequest request) {
        request.handleDefaultValue();

        Integer userId = ZFileAuthUtil.getCurrentUserId();
        Page<FavoriteResult> emptyPage = new Page<>(request.getPage(), request.getLimit());
        emptyPage.setRecords(Collections.emptyList());
        if (UserConstant.isAnonymousUserId(userId)) {
            emptyPage.setTotal(0);
            return emptyPage;
        }

        LambdaQueryWrapper<FileFavorite> queryWrapper = Wrappers.<FileFavorite>lambdaQuery()
                .eq(FileFavorite::getUserId, userId);
        var allowed = McpExecutionContext.permittedStorageIds();
        if (allowed != null) {
            queryWrapper.in(FileFavorite::getStorageId, allowed);
        }
        if (StringUtils.isNotBlank(request.getStorageKey())) {
            Integer storageId = storageSourceService.findIdByKey(request.getStorageKey().trim());
            if (storageId == null) {
                emptyPage.setTotal(0);
                return emptyPage;
            }
            queryWrapper.eq(FileFavorite::getStorageId, storageId);
        }
        // 关键字对文件名与完整路径做模糊匹配，用 or 分组包裹，避免破坏外层 userId/storageId 的 and 约束
        if (StringUtils.isNotBlank(request.getKeyword())) {
            String keyword = request.getKeyword().trim();
            queryWrapper.and(wrapper -> wrapper
                    .like(FileFavorite::getFileName, keyword)
                    .or()
                    .like(FileFavorite::getFilePath, keyword));
        }
        if (request.getFileType() != null) {
            queryWrapper.eq(FileFavorite::getFileType, request.getFileType());
        }

        Page<FileFavorite> page = fileFavoriteMapper.selectPage(
                new Page<FileFavorite>(request.getPage(), request.getLimit())
                        .addOrder(request.getOrderItem(), OrderItem.desc("id")),
                queryWrapper);

        return buildResultPage(page, userId);
    }

    public List<FavoriteStorageResult> getFavoriteStorages() {
        Integer userId = ZFileAuthUtil.getCurrentUserId();
        if (UserConstant.isAnonymousUserId(userId)) {
            return Collections.emptyList();
        }

        Map<Integer, Long> counts = fileFavoriteMapper.selectStorageCountsByUserId(userId).stream()
                .collect(Collectors.toMap(FavoriteStorageCount::getStorageId, FavoriteStorageCount::getCount));
        if (counts.isEmpty()) {
            return Collections.emptyList();
        }

        var allowed = McpExecutionContext.permittedStorageIds();
        return storageSourceService.findAllEnableOrderByOrderNum(userId).stream()
                .filter(storage -> allowed == null || allowed.contains(storage.getId()))
                .filter(storage -> counts.containsKey(storage.getId()))
                .map(storage -> {
                    FavoriteStorageResult result = new FavoriteStorageResult();
                    result.setKey(storage.getKey());
                    result.setName(storage.getName());
                    result.setCount(counts.get(storage.getId()));
                    return result;
                })
                .toList();
    }

    /**
     * 清除当前用户的全部失效收藏（源文件已删除/移动，或存储源已删除/停用）。
     *
     * @return  清除条数
     */
    public int clearInvalidFavorites() {
        Integer userId = currentValidUserId();

        var allowed = McpExecutionContext.permittedStorageIds();
        List<FileFavorite> all = fileFavoriteMapper.selectList(Wrappers.<FileFavorite>lambdaQuery()
                .eq(FileFavorite::getUserId, userId)
                .in(allowed != null, FileFavorite::getStorageId, allowed));
        if (all.isEmpty()) {
            return 0;
        }

        // 只删确认失效的收藏：存储源已删/停用，或列目录成功但文件不存在
        FavoriteValidation validation = resolveValidation(userId, all);
        List<Integer> invalidIds = all.stream()
                .map(FileFavorite::getId)
                .filter(id -> !validation.validIds().contains(id) && !validation.unverifiableIds().contains(id))
                .toList();
        if (invalidIds.isEmpty()) {
            return 0;
        }

        int removed = favoriteCommandService.removeByIds(userId, invalidIds);
        log.info("清除失效文件收藏, userId: {}, 清除 {} 条", userId, removed);
        return removed;
    }

    /**
     * 校验收藏功能全局开关。
     */
    private void assertFavoriteEnabled() {
        if (Boolean.FALSE.equals(systemConfigService.getSystemConfig().getFavoriteEnabled())) {
            throw new BizException(ErrorCode.BIZ_FAVORITE_DISABLED);
        }
    }

    /**
     * 构建分页结果：回填存储源 key/name，并对当前页条目做失效校验。
     *
     * @param   page
     *          收藏实体分页
     * @param   userId
     *          当前用户 ID
     * @return  收藏结果分页
     */
    private Page<FavoriteResult> buildResultPage(Page<FileFavorite> page, Integer userId) {
        Page<FavoriteResult> resultPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        List<FileFavorite> records = page.getRecords();
        if (records.isEmpty()) {
            resultPage.setRecords(Collections.emptyList());
            return resultPage;
        }

        Map<Integer, StorageSource> storageMap = new HashMap<>();
        records.stream()
                .map(FileFavorite::getStorageId)
                .filter(Objects::nonNull)
                .distinct()
                .forEach(storageId -> {
                    StorageSource storageSource = storageSourceService.findById(storageId);
                    if (storageSource != null) {
                        storageMap.put(storageId, storageSource);
                    }
                });

        // 展示端 fail-safe：仅确认有效的标记为 valid，无法判定的随确认失效一并灰显
        FavoriteValidation validation = resolveValidation(userId, records);
        Set<Integer> validIds = validation.validIds();

        List<FavoriteResult> resultRecords = records.stream()
                .map(item -> {
                    FavoriteResult result = toResult(item);
                    StorageSource storageSource = storageMap.get(item.getStorageId());
                    if (storageSource != null) {
                        result.setStorageKey(storageSource.getKey());
                        result.setStorageName(storageSource.getName());
                    }
                    result.setFullPath(validation.visiblePaths().get(item.getId()));
                    result.setValid(validIds.contains(item.getId()));
                    return result;
                })
                .collect(Collectors.toList());

        resultPage.setRecords(resultRecords);
        return resultPage;
    }

    /**
     * 收藏校验结果。validIds 为确认有效的记录；unverifiableIds 为无法判定的记录，清理时必须保留；
     * 两者都不含的记录为确认失效，可清理。
     *
     * @param   validIds
     *          确认仍有效的收藏 ID
     * @param   unverifiableIds
     *          本次无法判定的收藏 ID
     * @param   visiblePaths
     *          当前用户根目录下的可见路径；越权或无法判定的路径不返回，避免泄露存储源绝对路径
     */
    private record FavoriteValidation(Set<Integer> validIds, Set<Integer> unverifiableIds,
                                      Map<Integer, String> visiblePaths) {
    }

    /**
     * 在事务外检查收藏源文件，每个存储源的同一父目录只列举一次。
     * 连接或列目录异常时标记为无法确认，展示端灰显、清理端保留，并继续校验其他条目。
     *
     * @param   userId
     *          当前用户 ID
     * @param   favorites
     *          待校验的收藏列表
     *
     * @return  失效校验结果
     */
    private FavoriteValidation resolveValidation(Integer userId, List<FileFavorite> favorites) {
        Set<Integer> validIds = new HashSet<>();
        Set<Integer> unverifiableIds = new HashSet<>();
        Map<Integer, String> visiblePaths = new HashMap<>();
        if (favorites.isEmpty()) {
            return new FavoriteValidation(validIds, unverifiableIds, visiblePaths);
        }

        Map<Integer, List<FileFavorite>> byStorage = favorites.stream()
                .collect(Collectors.groupingBy(FileFavorite::getStorageId));

        for (Map.Entry<Integer, List<FileFavorite>> storageEntry : byStorage.entrySet()) {
            Integer storageId = storageEntry.getKey();
            List<FileFavorite> storageItems = storageEntry.getValue();

            String rootPath = accessibleRootPath(userId, storageId);
            if (rootPath == null) {
                // 用户已失去该存储源访问权限，条目确认失效且绝对路径不得返回前端。
                continue;
            }

            List<FileFavorite> accessibleItems = storageItems.stream()
                    .filter(item -> {
                        String visiblePath = toUserVisiblePath(item.getFilePath(), rootPath);
                        if (visiblePath == null) {
                            return false;
                        }
                        visiblePaths.put(item.getId(), visiblePath);
                        return true;
                    })
                    .toList();
            if (accessibleItems.isEmpty()) {
                continue;
            }

            StorageSource storageSource = storageSourceService.findById(storageId);
            if (storageSource == null || !Boolean.TRUE.equals(storageSource.getEnable())) {
                // 存储源已删除 / 停用：确认失效，可删，但仍可安全返回用户根目录下的可见路径。
                continue;
            }

            AbstractBaseFileService<?> fileService;
            try {
                fileService = StorageSourceContext.getByStorageId(storageId);
            } catch (Exception e) {
                // 存储源启用但运行时上下文未就绪：授权范围内的条目无法判定。
                log.warn("收藏失效校验跳过未就绪存储源, storageId: {}", storageId);
                accessibleItems.forEach(item -> unverifiableIds.add(item.getId()));
                continue;
            }

            Map<String, List<FileFavorite>> byParent = accessibleItems.stream()
                    .collect(Collectors.groupingBy(item -> parentPath(item.getFilePath())));

            for (Map.Entry<String, List<FileFavorite>> parentEntry : byParent.entrySet()) {
                String parent = parentEntry.getKey();
                List<FileFavorite> dirItems = parentEntry.getValue();
                try {
                    List<FileItemResult> fileItems = fileService.fileListInStorageRoot(parent);
                    Set<String> existing = fileItems.stream()
                            .map(FavoriteService::itemMarker)
                            .collect(Collectors.toSet());
                    for (FileFavorite item : dirItems) {
                        if (existing.contains(itemMarker(item.getFileName(), item.getFileType()))) {
                            validIds.add(item.getId());
                        }
                        // 列目录成功但文件不在：确认失效，不计入 unverifiable
                    }
                } catch (Exception e) {
                    // 列目录瞬时异常：无法判定
                    log.warn("收藏失效校验列举目录失败, storageId: {}", storageId, e);
                    dirItems.forEach(item -> unverifiableIds.add(item.getId()));
                }
            }
        }

        return new FavoriteValidation(validIds, unverifiableIds, visiblePaths);
    }

    /**
     * 取 fullPath 的父目录（含末尾分隔符），根目录返回 {@code /}。
     *
     * @param   fullPath
     *          文件完整路径
     *
     * @return  父目录路径
     */
    private String parentPath(String fullPath) {
        if (StringUtils.isBlank(fullPath)) {
            return StringUtils.SLASH;
        }
        int index = fullPath.lastIndexOf('/');
        if (index <= 0) {
            return StringUtils.SLASH;
        }
        return fullPath.substring(0, index + 1);
    }

    private static String itemMarker(FileItemResult item) {
        return itemMarker(item.getName(), item.getType());
    }

    private static String itemMarker(String name, FileTypeEnum type) {
        return name + '\0' + (type == null ? "" : type.getValue());
    }

    private FavoriteResult toResult(FileFavorite favorite) {
        FavoriteResult result = new FavoriteResult();
        result.setId(favorite.getId());
        result.setStorageId(favorite.getStorageId());
        result.setFileName(favorite.getFileName());
        result.setFileType(favorite.getFileType());
        result.setCreateTime(favorite.getCreateTime());
        return result;
    }

    /**
     * 获取当前用户 ID；即使未经过 {@code @SaCheckLogin}，也拒绝匿名用户。
     *
     * @return  当前登录用户 ID
     */
    private Integer currentValidUserId() {
        Integer userId = ZFileAuthUtil.getCurrentUserId();
        if (UserConstant.isAnonymousUserId(userId)) {
            throw new BizException(ErrorCode.BIZ_UNAUTHORIZED);
        }
        return userId;
    }

    private String requireAccessibleRootPath(Integer userId, Integer storageId) {
        String rootPath = accessibleRootPath(userId, storageId);
        if (rootPath == null) {
            throw new BizException(ErrorCode.BIZ_STORAGE_SOURCE_FILE_FORBIDDEN);
        }
        return rootPath;
    }

    private String accessibleRootPath(Integer userId, Integer storageId) {
        UserStorageSource permission = userStorageSourceService.getByUserIdAndStorageId(userId, storageId);
        if (permission == null || !Boolean.TRUE.equals(permission.getEnable())) {
            return null;
        }
        return normalizeRootPath(userStorageRootPathResolver.resolve(permission.getRootPath(), userId));
    }

    private String normalizeRootPath(String rootPath) {
        if (StringUtils.isBlank(rootPath) || StringUtils.SLASH.equals(rootPath)) {
            return StringUtils.SLASH;
        }
        return StringUtils.removeDuplicateSlashesAndTrimEnd(rootPath);
    }

    private String toUserVisiblePath(String absolutePath, String rootPath) {
        String normalizedPath = normalizeRootPath(absolutePath);
        if (StringUtils.SLASH.equals(rootPath)) {
            return normalizedPath;
        }
        if (normalizedPath.equals(rootPath)) {
            return StringUtils.SLASH;
        }
        if (normalizedPath.startsWith(rootPath + StringUtils.SLASH)) {
            return normalizedPath.substring(rootPath.length());
        }
        return null;
    }

}