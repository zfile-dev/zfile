package im.zhaojun.zfile.module.filter.service;

import im.zhaojun.zfile.module.storage.context.AccessRuleTrace;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.CollectionUtils;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.filter.model.entity.FilterConfig;
import im.zhaojun.zfile.module.filter.model.enums.FilterConfigHiddenModeEnum;
import im.zhaojun.zfile.module.storage.event.StorageSourceCopyEvent;
import im.zhaojun.zfile.module.storage.event.StorageSourceDeleteEvent;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.StorageRuleMatcher;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;
import java.util.function.Predicate;

/**
 * 存储源过滤规则 Service
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class FilterConfigService {

    @Resource
    private FilterConfigQueryService filterConfigQueryService;

    @Resource
    private FilterConfigCommandService filterConfigCommandService;

    @Resource
    private UserStorageSourceService userStorageSourceService;

    /**
     * 根据存储源 ID 获取存储源配置列表
     *
     * @param   storageId
     *          存储源 ID
     *
     * @return  存储源过滤规则配置列表
     */
    public List<FilterConfig> findByStorageId(Integer storageId) {
        return filterConfigQueryService.findByStorageId(storageId);
    }

    private List<FilterConfig> findByStorageIdAndMode(Integer storageId, FilterConfigHiddenModeEnum mode) {
        return findByStorageId(storageId).stream()
                .filter(filterConfig -> filterConfig.getMode() == mode)
                .toList();
    }


    /**
     * 批量保存存储源过滤规则配置
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   filterConfigList
     *          存储源过滤规则配置列表
     */
    public void batchSave(Integer storageId, List<FilterConfig> filterConfigList) {
        filterConfigCommandService.batchSave(storageId, filterConfigList);
    }


    /**
     * 根据存储源 ID 删除所有过滤规则配置
     *
     * @param   storageId
     *          存储源 ID
     */
    public int deleteByStorageId(Integer storageId) {
        return filterConfigCommandService.deleteByStorageId(storageId);
    }

    /**
     * 监听存储源删除事件，根据存储源 id 删除相关的过滤条件设置
     *
     * @param   storageSourceDeleteEvent
     *          存储源删除事件
     */
    @EventListener
    public void onStorageSourceDelete(StorageSourceDeleteEvent storageSourceDeleteEvent) {
        Integer storageId = storageSourceDeleteEvent.getId();
        int updateRows = deleteByStorageId(storageId);
        if (log.isDebugEnabled()) {
            log.debug("删除存储源 [id {}, name: {}, type: {}] 时，关联删除存储源过滤条件设置 {} 条",
                    storageId,
                    storageSourceDeleteEvent.getName(),
                    storageSourceDeleteEvent.getType().getDescription(),
                    updateRows);
        }

    }

    /**
     * 判断请求的路径本身是否命中禁止访问规则；下级路径是否受限由规则的匹配范围决定.
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   path
     *          请求路径
     *
     * @return  是否禁止访问
     */
    public boolean checkFileIsInaccessible(Integer storageId, String path) {
        List<FilterConfig> filterConfigList = findByStorageIdAndMode(storageId, FilterConfigHiddenModeEnum.INACCESSIBLE);
        return testPattern(storageId, filterConfigList, path);
    }


    /**
     * 文件名命中任一生效的隐藏规则时返回 true.
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   fileName
     *          文件名
     *
     * @return  是否隐藏
     */
    public boolean checkFileIsHidden(Integer storageId, String fileName) {
        return prepareHiddenCheck(storageId).test(fileName);
    }

    /** 搜索单个目录时，过滤条件和读者权限只需读取一次。 */
    public Predicate<String> prepareHiddenCheck(Integer storageId) {
        List<FilterConfig> rules = findByStorageId(storageId);
        return skipFilters(storageId, rules) ? path -> false : path -> matches(storageId, rules, path);
    }


    public List<FileItemResult> filterHiddenItems(Integer storageId, List<FileItemResult> items) {
        if (CollectionUtils.isEmpty(items)) {
            return items;
        }
        List<FilterConfig> rules = findByStorageId(storageId);
        if (skipFilters(storageId, rules)) {
            return items;
        }
        return items.stream().filter(item -> !matches(storageId, rules, item.getFullPath())).toList();
    }

    /**
     * 判断文件是否禁止下载.
     * 文件完整路径或其直接上级目录命中禁止下载规则，或文件完整路径命中禁止访问规则时返回 true；
     * 上级目录只检查禁止下载规则，用于兼容按目录本身配置禁止下载的既有规则.
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   fileName
     *          文件完整路径
     *
     * @return  是否禁止下载
     */
    public boolean checkFileIsDisableDownload(Integer storageId, String fileName) {
        return prepareDownloadBlockCheck(storageId).test(fileName);
    }

    /** 仅在当前读者的一次列表中复用规则，匹配时仍按当前时间检查有效期。 */
    public Predicate<String> prepareDownloadBlockCheck(Integer storageId) {
        List<FilterConfig> rules = findByStorageId(storageId);
        List<FilterConfig> blocked = rules.stream()
                .filter(rule -> rule.getMode() == FilterConfigHiddenModeEnum.DISABLE_DOWNLOAD).toList();
        List<FilterConfig> inaccessible = rules.stream()
                .filter(rule -> rule.getMode() == FilterConfigHiddenModeEnum.INACCESSIBLE).toList();
        if ((blocked.isEmpty() && inaccessible.isEmpty())
                || userStorageSourceService.hasCurrentUserStorageOperatorPermission(storageId, FileOperatorTypeEnum.IGNORE_HIDDEN)) {
            return path -> false;
        }
        return path -> {
            if (!blocked.isEmpty()) {
                String parent = FileUtils.getParentPath(path);
                if (matches(storageId, blocked, path)
                        || (StringUtils.isNotEmpty(parent) && matches(storageId, blocked, parent))) {
                    return true;
                }
            }
            return !inaccessible.isEmpty() && matches(storageId, inaccessible, path);
        };
    }


    /**
     * 根据规则表达式和测试字符串进行匹配，仅在有效期内的规则参与匹配，命中任一规则返回 true。
     * 规则列表为空，或当前用户拥有 IGNORE_HIDDEN 权限时，直接返回 false。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   patternList
     *          规则列表
     *
     * @param   test
     *          测试字符串
     *
     * @return  是否匹配任一生效规则
     *
     * @throws  BizException
     *          规则表达式无法匹配，见 {@link StorageRuleMatcher}
     */
    private boolean testPattern(Integer storageId, List<FilterConfig> patternList, String test) {
        return !skipFilters(storageId, patternList) && matches(storageId, patternList, test);
    }

    private boolean skipFilters(Integer storageId, List<FilterConfig> patternList) {
        return CollectionUtils.isEmpty(patternList)
                || userStorageSourceService.hasCurrentUserStorageOperatorPermission(storageId, FileOperatorTypeEnum.IGNORE_HIDDEN);
    }

    private boolean matches(Integer storageId, List<FilterConfig> patternList, String test) {
        int matched = StorageRuleMatcher.firstMatchIndex(patternList, filterConfig -> test, new Date(),
                "存储源 " + storageId + " 的过滤规则");
        if (matched < 0) {
            return false;
        }
        if (AccessRuleTrace.active()) {
            var rule = patternList.get(matched);
            AccessRuleTrace.hit("filter", rule.getId(), rule.getMode().getValue());
        }
        if (log.isDebugEnabled()) {
            log.debug("存储源 {} 过滤文件测试表达式: {}, 测试字符串: {}, 命中规则", storageId,
                    patternList.get(matched).getExpression(), test);
        }
        return true;
    }

    /**
     * 监听存储源复制事件, 复制存储源的过滤条件设置到新的存储源
     *
     * @param   storageSourceCopyEvent
     *          存储源复制事件
     */
    @EventListener
    public void onStorageSourceCopy(StorageSourceCopyEvent storageSourceCopyEvent) {
        Integer fromId = storageSourceCopyEvent.getFromId();
        Integer newId = storageSourceCopyEvent.getNewId();

        List<FilterConfig> filterConfigList = findByStorageId(fromId);
        filterConfigCommandService.copyToStorageId(newId, filterConfigList);

        log.info("复制存储源 ID 为 {} 的存储源过滤条件设置到存储源 ID 为 {} 成功, 共 {} 条", fromId, newId, filterConfigList.size());
    }

}