package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.model.dto.FolderRulePreviewDTO;
import im.zhaojun.zfile.module.storage.model.dto.FolderRulePreviewItemDTO;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.request.BrowseStorageContentRequest;
import im.zhaojun.zfile.module.storage.model.request.FolderRulePreviewRequest;
import im.zhaojun.zfile.module.storage.model.result.StorageContentBrowseResult;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

import java.util.Date;

/**
 * 按预览用户的根路径浏览子目录, 并交给调用方的规则判断逻辑, 供按目录匹配的规则页面预览效果.
 *
 * @author zhaojun
 */
@Component
public class FolderRulePreviewSupport {

    @Resource
    private StorageContentBrowseService storageContentBrowseService;

    @Resource
    private UserStorageSourceService userStorageSourceService;

    /**
     * 判断目录命中的第一条规则.
     */
    @FunctionalInterface
    public interface FolderRuleMatcher {

        /**
         * @param   visiblePath
         *          相对预览用户根路径的目录路径
         *
         * @param   storagePath
         *          存储源内的目录完整路径
         *
         * @param   at
         *          判断规则是否生效的时间点
         *
         * @return  命中的第一条规则下标, 没有命中时返回 null
         */
        Integer firstMatch(String visiblePath, String storagePath, Date at);

    }

    /**
     * 预览指定身份在当前目录及其子目录上的规则命中情况.
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   request
     *          预览请求
     *
     * @param   exemptPermission
     *          拥有该权限的用户不受规则限制, 为空表示规则对所有用户生效
     *
     * @param   matcher
     *          规则判断逻辑
     *
     * @return  当前目录及子目录的规则命中结果
     */
    public FolderRulePreviewDTO preview(Integer storageId, FolderRulePreviewRequest request,
                                        FileOperatorTypeEnum exemptPermission, FolderRuleMatcher matcher) {
        String rootPath = userStorageSourceService.getRootPathOrRoot(request.getUserId(), storageId);
        BrowseStorageContentRequest browseRequest = new BrowseStorageContentRequest();
        browseRequest.setPath(request.getPath());
        browseRequest.setRootPath(rootPath);
        browseRequest.setIncludeFiles(false);
        StorageContentBrowseResult browseResult = storageContentBrowseService.browse(storageId, browseRequest);

        boolean exempt = exemptPermission != null
                && userStorageSourceService.hasUserStorageOperatorPermission(request.getUserId(), storageId, exemptPermission);
        Date at = request.getAt() == null ? new Date() : request.getAt();

        FolderRulePreviewDTO result = new FolderRulePreviewDTO();
        result.setPath(browseResult.getVisiblePath());
        result.setRootPath(rootPath);
        result.setTruncated(browseResult.isTruncated());
        result.setExempt(exempt);
        boolean root = StringUtils.equals(browseResult.getVisiblePath(), StringUtils.SLASH);
        result.setCurrent(evaluate(root ? StringUtils.SLASH : FileUtils.getName(browseResult.getVisiblePath()),
                browseResult.getVisiblePath(), browseResult.getStoragePath(), at, exempt, matcher));
        result.setItems(browseResult.getItems().stream()
                .map(item -> evaluate(item.getName(), item.getVisibleFullPath(), item.getStorageFullPath(), at, exempt, matcher))
                .toList());
        return result;
    }

    private FolderRulePreviewItemDTO evaluate(String name, String visiblePath, String storagePath, Date at,
                                              boolean exempt, FolderRuleMatcher matcher) {
        FolderRulePreviewItemDTO item = new FolderRulePreviewItemDTO();
        item.setName(name);
        item.setVisibleFullPath(visiblePath);
        if (!exempt) {
            item.setMatchedRuleIndex(matcher.firstMatch(visiblePath, storagePath, at));
        }
        return item;
    }

}