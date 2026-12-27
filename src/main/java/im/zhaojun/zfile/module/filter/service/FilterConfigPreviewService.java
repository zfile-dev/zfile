package im.zhaojun.zfile.module.filter.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.filter.model.dto.FilterConfigPreviewDTO;
import im.zhaojun.zfile.module.filter.model.dto.FilterConfigPreviewItemDTO;
import im.zhaojun.zfile.module.filter.model.entity.FilterConfig;
import im.zhaojun.zfile.module.filter.model.enums.FilterConfigHiddenModeEnum;
import im.zhaojun.zfile.module.filter.model.request.FilterConfigPreviewRequest;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.request.BrowseStorageContentRequest;
import im.zhaojun.zfile.module.storage.model.result.StorageContentBrowseItemResult;
import im.zhaojun.zfile.module.storage.model.result.StorageContentBrowseResult;
import im.zhaojun.zfile.module.storage.service.StorageContentBrowseService;
import im.zhaojun.zfile.module.storage.service.StorageRuleMatcher;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;

/**
 * 过滤规则效果预览服务.
 * 判断方式与实际访问一致：隐藏看路径本身；禁止访问只拦截路径本身命中的目录；
 * 禁止下载看文件本身和直接上级目录命中的禁止下载规则，以及文件本身命中的禁止访问规则.
 *
 * @author zhaojun
 */
@Service
public class FilterConfigPreviewService {

    private static final String RULE_NAME = "过滤规则";

    @Resource
    private StorageContentBrowseService storageContentBrowseService;

    @Resource
    private UserStorageSourceService userStorageSourceService;

    /**
     * 按指定身份、时间点和草稿规则预览存储源当前目录的过滤效果.
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   request
     *          预览请求
     *
     * @return  当前目录及其内容的过滤结果
     */
    public FilterConfigPreviewDTO preview(Integer storageId, FilterConfigPreviewRequest request) {
        List<FilterConfig> rules = request.getRules();
        for (int i = 0; i < rules.size(); i++) {
            if (rules.get(i) == null || rules.get(i).getMode() == null) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "第 " + (i + 1) + " 条规则缺少过滤模式");
            }
        }

        String rootPath = userStorageSourceService.getRootPathOrRoot(request.getUserId(), storageId);
        BrowseStorageContentRequest browseRequest = new BrowseStorageContentRequest();
        browseRequest.setPath(request.getPath());
        browseRequest.setRootPath(rootPath);
        browseRequest.setIncludeFiles(true);
        StorageContentBrowseResult browseResult = storageContentBrowseService.browse(storageId, browseRequest);

        boolean exempt = userStorageSourceService.hasUserStorageOperatorPermission(
                request.getUserId(), storageId, FileOperatorTypeEnum.IGNORE_HIDDEN);
        Date at = request.getAt() == null ? new Date() : request.getAt();

        FilterConfigPreviewDTO result = new FilterConfigPreviewDTO();
        result.setPath(browseResult.getVisiblePath());
        result.setRootPath(rootPath);
        result.setTruncated(browseResult.isTruncated());
        result.setExempt(exempt);
        if (!StringUtils.equals(browseResult.getVisiblePath(), StringUtils.SLASH)) {
            result.setCurrent(evaluate(rules, FileUtils.getName(browseResult.getVisiblePath()),
                    FileTypeEnum.FOLDER, browseResult.getVisiblePath(), null, at, exempt));
        }
        result.setItems(browseResult.getItems().stream()
                .map(item -> toPreviewItem(rules, item, at, exempt))
                .toList());
        return result;
    }

    private FilterConfigPreviewItemDTO toPreviewItem(List<FilterConfig> rules, StorageContentBrowseItemResult item,
                                                     Date at, boolean exempt) {
        return evaluate(rules, item.getName(), item.getType(), item.getVisibleFullPath(), item.getStorageFullPath(), at, exempt);
    }

    private FilterConfigPreviewItemDTO evaluate(List<FilterConfig> rules, String name, FileTypeEnum type,
                                                String path, String storagePath, Date at, boolean exempt) {
        FilterConfigPreviewItemDTO result = new FilterConfigPreviewItemDTO();
        result.setName(name);
        result.setType(type);
        result.setVisibleFullPath(path);
        if (exempt) {
            return result;
        }

        boolean folder = type == FileTypeEnum.FOLDER;
        List<Integer> matched = StorageRuleMatcher.matchedIndexes(rules, path, at, RULE_NAME);
        result.setMatchedRuleIndexes(matched);
        result.setHidden(!matched.isEmpty());
        if (folder) {
            result.setAccessDenied(hasMode(rules, matched, FilterConfigHiddenModeEnum.INACCESSIBLE));
            return result;
        }

        // 隐藏按用户可见路径判断，下载与重定向按存储源内路径判断。
        List<Integer> download = StorageRuleMatcher.matchedIndexes(rules, storagePath, at, RULE_NAME);
        List<Integer> parentDownload = StorageRuleMatcher.matchedIndexes(rules, FileUtils.getParentPath(storagePath), at, RULE_NAME)
                .stream()
                .filter(index -> rules.get(index).getMode() == FilterConfigHiddenModeEnum.DISABLE_DOWNLOAD)
                .toList();
        result.setParentDownloadRuleIndexes(parentDownload);
        result.setDownloadDenied(!parentDownload.isEmpty()
                || hasMode(rules, download, FilterConfigHiddenModeEnum.DISABLE_DOWNLOAD)
                || hasMode(rules, download, FilterConfigHiddenModeEnum.INACCESSIBLE));
        return result;
    }

    private boolean hasMode(List<FilterConfig> rules, List<Integer> indexes, FilterConfigHiddenModeEnum mode) {
        return indexes.stream().anyMatch(index -> rules.get(index).getMode() == mode);
    }

}