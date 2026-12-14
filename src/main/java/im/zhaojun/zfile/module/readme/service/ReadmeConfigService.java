package im.zhaojun.zfile.module.readme.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.HttpUtil;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.readme.model.ResolvedReadme;
import im.zhaojun.zfile.module.readme.model.entity.ReadmeConfig;
import im.zhaojun.zfile.module.readme.model.enums.ReadmeDisplayModeEnum;
import im.zhaojun.zfile.module.readme.model.enums.ReadmePathModeEnum;
import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.event.StorageSourceCopyEvent;
import im.zhaojun.zfile.module.storage.event.StorageSourceDeleteEvent;
import im.zhaojun.zfile.module.storage.extension.DirectoryListCache;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseDirectory;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.StorageRuleMatcher;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;

/**
 * 存储源 readme 配置 Service
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class ReadmeConfigService {

    @Resource
    private ReadmeConfigQueryService readmeConfigQueryService;

    @Resource
    private ReadmeConfigCommandService readmeConfigCommandService;

    @Lazy
    @Resource
    private DirectoryListCache directoryListCache;

    /**
     * @see ReadmeConfigQueryService#findByStorageId(Integer)
     */
    public List<ReadmeConfig> findByStorageId(Integer storageId){
        return readmeConfigQueryService.findByStorageId(storageId);
    }


    /**
     * @see ReadmeConfigCommandService#batchSave(Integer, List)
     */
    public void batchSave(Integer storageId, List<ReadmeConfig> readmeConfigList) {
        readmeConfigCommandService.batchSave(storageId, readmeConfigList);
    }


    /**
     * @see ReadmeConfigCommandService#deleteByStorageId(Integer)
     */
    public int deleteByStorageId(Integer storageId) {
        return readmeConfigCommandService.deleteByStorageId(storageId);
    }

    /**
     * 监听存储源删除事件，根据存储源 id 删除相关的目录文档设置
     *
     * @param   storageSourceDeleteEvent
     *          存储源删除事件
     */
    @EventListener
    public void onStorageSourceDelete(StorageSourceDeleteEvent storageSourceDeleteEvent) {
        Integer storageId = storageSourceDeleteEvent.getId();
        int updateRows = deleteByStorageId(storageId);
        if (log.isDebugEnabled()) {
            log.debug("删除存储源 [id {}, name: {}, type: {}] 时，关联删除存储源目录文档设置 {} 条",
                    storageId,
                    storageSourceDeleteEvent.getName(),
                    storageSourceDeleteEvent.getType().getDescription(),
                    updateRows);
        }
    }

    /**
     * 查询存储源指定路径匹配的 readme 配置
     *
     * @param   storageId
     *          存储源ID
     *
     * @param   path
     *          文件夹路径
     *
     * @return  第一条匹配的 readme 配置，无匹配时返回 null
     */
    public ReadmeConfig findReadmeByPath(Integer storageId, String path) {
        List<ReadmeConfig> readmeConfigList = findByStorageId(storageId);
        return getReadmeByTestPattern(storageId, readmeConfigList, path);
    }


    /** 命中规则时使用规则内容和展示位置，否则按存储源设置读取当前目录的 readme.md。 */
    public ResolvedReadme getByStorageAndPath(Integer storageId, String path, Boolean compatibilityReadme) {
        ReadmeConfig rule = findReadmeByPath(storageId, path);
        if (rule != null) {
            return new ResolvedReadme(rule.getId(), rule.getReadmeText(), rule.getDisplayMode(), null);
        }
        if (Boolean.TRUE.equals(compatibilityReadme)) {
            try {
                AbstractBaseFileService<?> fileService = StorageSourceContext.getByStorageId(storageId);
                BrowseDirectory directory = new BrowseDirectory(fileService.getCurrentUserBasePath(), path);
                DirectoryListCache.Result listing = directoryListCache.list(fileService, directory, () -> fileService.fileList(path));
                for (FileItemResult item : listing.items()) {
                    if (item.getType() == FileTypeEnum.FILE && "readme.md".equalsIgnoreCase(item.getName())) {
                        String url = listing.metadataOnly() ? fileService.getDownloadUrl(directory.filePath(item)) : item.getUrl();
                        String text = HttpUtil.getTextContent(url);
                        return new ResolvedReadme(null, text, ReadmeDisplayModeEnum.BOTTOM,
                                StringUtils.concat(path, item.getName()));
                    }
                }
            } catch (Exception e) {
                log.error("存储源 {} 读取目录 {} 下的 readme.md 文件失败", storageId, path, e);
            }
        }
        return ResolvedReadme.EMPTY;
    }


    /**
     * 返回第一条命中路径的 readme 配置。绝对路径规则按存储源内完整路径匹配，其余规则按用户可见路径匹配。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   patternList
     *          规则列表
     *
     * @param   test
     *          用户可见路径
     *
     * @return  第一条匹配的 readme 配置，无匹配时返回 null。保存时已校验表达式；早于该校验入库的规则表达式无法匹配时，
     *          {@link StorageRuleMatcher} 记录错误日志，这里跳过该规则继续匹配，目录浏览不受影响
     */
    private ReadmeConfig getReadmeByTestPattern(Integer storageId, List<ReadmeConfig> patternList, String test) {
        Date now = new Date();
        String ruleName = "存储源 " + storageId + " 的目录文档规则";
        for (ReadmeConfig readmeConfig : patternList) {
            if (readmeConfig == null) {
                continue;
            }
            String path = readmeConfig.getPathMode() == ReadmePathModeEnum.ABSOLUTE
                    ? StringUtils.concat(StorageSourceContext.getByStorageId(storageId).getCurrentUserBasePath(), test)
                    : test;
            try {
                if (StorageRuleMatcher.firstMatchIndex(List.of(readmeConfig), rule -> path, now, ruleName) == 0) {
                    return readmeConfig;
                }
            } catch (BizException e) {
                if (!ErrorCode.SYSTEM_ERROR.getCode().equals(e.getCode())) {
                    throw e;
                }
            }
        }
        return null;
    }


    /**
     * 监听存储源复制事件, 复制存储源时, 复制存储源目录文档设置
     *
     * @param   storageSourceCopyEvent
     *          存储源复制事件
     */
    @EventListener
    public void onStorageSourceCopy(StorageSourceCopyEvent storageSourceCopyEvent) {
        Integer fromId = storageSourceCopyEvent.getFromId();
        Integer newId = storageSourceCopyEvent.getNewId();

        List<ReadmeConfig> readmeConfigList = findByStorageId(fromId);
        readmeConfigCommandService.copyToStorageId(newId, readmeConfigList);

        log.info("复制存储源 ID 为 {} 的存储源目录文档设置到存储源 ID 为 {} 成功, 共 {} 条", fromId, newId, readmeConfigList.size());
    }

}