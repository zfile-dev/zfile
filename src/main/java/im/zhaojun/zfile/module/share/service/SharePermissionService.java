package im.zhaojun.zfile.module.share.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.share.model.dto.SharePermissionDTO;
import im.zhaojun.zfile.module.share.model.entity.ShareLink;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 分享权限服务。分享保存创建时的权限快照，访问分享时只读取快照，不随创建者之后的权限变化；
 * 创建和管理员修改时，快照不能超出创建者在该存储源当时拥有的权限。
 *
 * @author zhaojun
 */
@Service
public class SharePermissionService {

    @Resource
    private UserStorageSourceService userStorageSourceService;

    @Resource
    private StorageSourceService storageSourceService;

    /**
     * 解析新建分享的权限。未传入时取创建者拥有的权限，创建者没有下载权限时不授予批量下载和打包下载；
     * 传入时按 {@link #validateWithinCreator(Integer, Integer, SharePermissionDTO)} 校验。
     *
     * @param   userId
     *          创建者用户 ID
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   requested
     *          请求中的分享权限，可为 null
     *
     * @return  新建分享的权限
     */
    public SharePermissionDTO resolveForCreate(Integer userId, Integer storageId, SharePermissionDTO requested) {
        if (requested != null) {
            validateWithinCreator(userId, storageId, requested);
            return requested;
        }

        Map<String, Boolean> creatorPermission = userStorageSourceService.getPermissionMapByUserIdAndStorageId(userId, storageId);
        boolean download = hasPermission(creatorPermission, FileOperatorTypeEnum.DOWNLOAD);
        return new SharePermissionDTO(
                hasPermission(creatorPermission, FileOperatorTypeEnum.PREVIEW),
                download,
                download && hasPermission(creatorPermission, FileOperatorTypeEnum.BATCH_DOWNLOAD),
                download && hasPermission(creatorPermission, FileOperatorTypeEnum.PACKAGE_DOWNLOAD));
    }

    /**
     * 校验分享权限不超出分享创建者在分享所属存储源的当前权限。存储源已删除时创建者视为没有任何权限。
     *
     * @param   shareLink
     *          分享链接
     *
     * @param   permission
     *          目标分享权限
     */
    public void validateWithinCreator(ShareLink shareLink, SharePermissionDTO permission) {
        Integer storageId = storageSourceService.findIdByKey(shareLink.getStorageKey());
        validateWithinCreator(shareLink.getUserId(), storageId, permission);
    }

    /**
     * 校验批量下载和打包下载依赖下载，且每项允许的权限都是创建者在该存储源拥有的权限。
     *
     * @param   userId
     *          创建者用户 ID
     *
     * @param   storageId
     *          存储源 ID，为 null 时创建者视为没有任何权限
     *
     * @param   permission
     *          目标分享权限
     */
    public void validateWithinCreator(Integer userId, Integer storageId, SharePermissionDTO permission) {
        boolean download = Boolean.TRUE.equals(permission.getDownload());
        if (!download && (Boolean.TRUE.equals(permission.getBatchDownload())
                || Boolean.TRUE.equals(permission.getPackageDownload()))) {
            throw new BizException(ErrorCode.BIZ_SHARE_PERMISSION_DEPENDENCY);
        }

        Map<String, Boolean> creatorPermission = userStorageSourceService.getPermissionMapByUserIdAndStorageId(userId, storageId);
        requireCreatorPermission(permission.getPreview(), creatorPermission, FileOperatorTypeEnum.PREVIEW);
        requireCreatorPermission(permission.getDownload(), creatorPermission, FileOperatorTypeEnum.DOWNLOAD);
        requireCreatorPermission(permission.getBatchDownload(), creatorPermission, FileOperatorTypeEnum.BATCH_DOWNLOAD);
        requireCreatorPermission(permission.getPackageDownload(), creatorPermission, FileOperatorTypeEnum.PACKAGE_DOWNLOAD);
    }

    /**
     * 读取分享保存的权限。
     *
     * @param   shareLink
     *          分享链接
     *
     * @return  分享权限
     */
    public static SharePermissionDTO of(ShareLink shareLink) {
        return new SharePermissionDTO(
                Boolean.TRUE.equals(shareLink.getAllowPreview()),
                Boolean.TRUE.equals(shareLink.getAllowDownload()),
                Boolean.TRUE.equals(shareLink.getAllowBatchDownload()),
                Boolean.TRUE.equals(shareLink.getAllowPackageDownload()));
    }

    /**
     * 将分享权限写入分享实体。
     *
     * @param   shareLink
     *          分享链接
     *
     * @param   permission
     *          分享权限
     */
    public static void apply(ShareLink shareLink, SharePermissionDTO permission) {
        shareLink.setAllowPreview(Boolean.TRUE.equals(permission.getPreview()));
        shareLink.setAllowDownload(Boolean.TRUE.equals(permission.getDownload()));
        shareLink.setAllowBatchDownload(Boolean.TRUE.equals(permission.getBatchDownload()));
        shareLink.setAllowPackageDownload(Boolean.TRUE.equals(permission.getPackageDownload()));
    }

    /**
     * 判断分享是否可以签发文件内容地址。预览和下载都不允许时，分享页只能浏览文件列表。
     *
     * @param   shareLink
     *          分享链接
     *
     * @return  允许预览或下载时返回 true
     */
    public static boolean allowsFileContent(ShareLink shareLink) {
        return Boolean.TRUE.equals(shareLink.getAllowPreview()) || Boolean.TRUE.equals(shareLink.getAllowDownload());
    }

    /**
     * 构建分享页使用的权限映射，只包含分享自身的预览和下载类权限，分享页不使用创建者的其他权限。
     *
     * @param   shareLink
     *          分享链接
     *
     * @return  权限映射，key 为 {@link FileOperatorTypeEnum#getValue()}
     */
    public static Map<String, Boolean> toPermissionMap(ShareLink shareLink) {
        Map<String, Boolean> map = new LinkedHashMap<>();
        map.put(FileOperatorTypeEnum.PREVIEW.getValue(), Boolean.TRUE.equals(shareLink.getAllowPreview()));
        map.put(FileOperatorTypeEnum.DOWNLOAD.getValue(), Boolean.TRUE.equals(shareLink.getAllowDownload()));
        map.put(FileOperatorTypeEnum.BATCH_DOWNLOAD.getValue(), Boolean.TRUE.equals(shareLink.getAllowBatchDownload()));
        map.put(FileOperatorTypeEnum.PACKAGE_DOWNLOAD.getValue(), Boolean.TRUE.equals(shareLink.getAllowPackageDownload()));
        return map;
    }

    private static boolean hasPermission(Map<String, Boolean> permissionMap, FileOperatorTypeEnum operatorTypeEnum) {
        return Boolean.TRUE.equals(permissionMap.get(operatorTypeEnum.getValue()));
    }

    private static void requireCreatorPermission(Boolean requested, Map<String, Boolean> creatorPermission,
                                                 FileOperatorTypeEnum operatorTypeEnum) {
        if (Boolean.TRUE.equals(requested) && !hasPermission(creatorPermission, operatorTypeEnum)) {
            throw new BizException(ErrorCode.BIZ_SHARE_PERMISSION_EXCEED,
                    ErrorCode.BIZ_SHARE_PERMISSION_EXCEED.getMessage() + ": " + operatorTypeEnum.getName());
        }
    }

}