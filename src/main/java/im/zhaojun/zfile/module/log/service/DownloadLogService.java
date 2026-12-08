package im.zhaojun.zfile.module.log.service;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.link.event.DeleteExpireLinkEvent;
import im.zhaojun.zfile.module.link.util.LinkKeyUtils;
import im.zhaojun.zfile.module.log.mapper.DownloadLogMapper;
import im.zhaojun.zfile.module.log.model.DownloadLinkHolder;
import im.zhaojun.zfile.module.log.model.dto.DownloadStorageOptionDTO;
import im.zhaojun.zfile.module.log.model.entity.DownloadLog;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;

/**
 * 下载日志 Service
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class DownloadLogService {

    @Resource
    private DownloadLogMapper downloadLogMapper;

    @Resource
    private AuditLogService auditLogService;

    @Resource
    private StorageSourceService storageSourceService;

    @Resource
    private SystemConfigService systemConfigService;

    /**
     * 异步逐条写入下载日志。单条写入失败只记录错误日志，其余记录继续写入。
     *
     * @param   downloadLogs
     *          下载日志列表
     */
    @Async
    public void batchSaveAsync(List<DownloadLog> downloadLogs) {
        if (downloadLogs == null || downloadLogs.isEmpty()) {
            return;
        }
        int failedCount = 0;
        for (DownloadLog downloadLog : downloadLogs) {
            try {
                fillStorageNameSnapshot(downloadLog);
                downloadLogMapper.insert(downloadLog);
            } catch (Exception e) {
                failedCount++;
                log.error("记录下载日志失败: storageKey={}, path={}, downloadType={}",
                        downloadLog.getStorageKey(), downloadLog.getPath(), downloadLog.getDownloadType(), e);
            }
        }
        if (failedCount > 0) {
            log.error("下载日志写入完成，失败 {} 条，共 {} 条", failedCount, downloadLogs.size());
        }
    }

    /**
     * 写入前补全存储源名称快照：记录下载时点的存储源名称，使存储源改名/删除后历史日志仍可读。
     *
     * @param   downloadLog
     *          待写入的下载日志（storageName 为空时按 storageKey 解析当前存储源名填入）
     */
    private void fillStorageNameSnapshot(DownloadLog downloadLog) {
        if (downloadLog == null || StringUtils.isNotEmpty(downloadLog.getStorageName())) {
            return;
        }
        String storageKey = downloadLog.getStorageKey();
        if (StringUtils.isEmpty(storageKey)) {
            return;
        }
        StorageSource storageSource = storageSourceService.findByStorageKey(storageKey);
        if (storageSource != null) {
            downloadLog.setStorageName(storageSource.getName());
        }
    }


    public Page<DownloadLog> selectPage(Page<DownloadLog> pages, Wrapper<DownloadLog> queryWrapper) {
        return downloadLogMapper.selectPage(pages, queryWrapper);
    }

    /**
     * 根据主键删除下载日志，审计日志记录实际删除数量。
     *
     * @param   id
     *          下载日志 ID
     */
    public void removeById(Integer id) {
        int deletedCount = downloadLogMapper.deleteById(id);
        auditLogService.success(AuditLogActionEnum.DOWNLOAD_LOG_DELETE, "DOWNLOAD_LOG", id,
                null, "删除下载日志，共 " + deletedCount + " 条");
    }

    /**
     * 根据主键集合批量删除下载日志，审计日志记录实际删除数量。
     *
     * @param   ids
     *          下载日志 ID 集合
     */
    public void removeBatchByIds(List<Integer> ids) {
        int deletedCount = downloadLogMapper.deleteByIds(ids);
        auditLogService.success(AuditLogActionEnum.DOWNLOAD_LOG_BATCH_DELETE, "DOWNLOAD_LOG", null,
                null, "批量删除下载日志，共 " + deletedCount + " 条");
    }

    /**
     * 根据查询条件批量删除下载日志，审计日志记录实际删除数量。
     *
     * @param   queryWrapper
     *          下载日志查询条件
     */
    public void deleteByQueryWrapper(Wrapper<DownloadLog> queryWrapper) {
        int deletedCount = downloadLogMapper.delete(queryWrapper);
        auditLogService.success(AuditLogActionEnum.DOWNLOAD_LOG_BATCH_DELETE, "DOWNLOAD_LOG", null,
                null, "按查询条件删除下载日志，共 " + deletedCount + " 条");
    }

    /**
     * 获取下载日志中出现过的存储源筛选选项（含已删除存储源），名称按 {@link #storageDisplayName} 的规则填充。
     *
     * @return  存储源选项列表
     */
    public List<DownloadStorageOptionDTO> getStorageOptions() {
        List<DownloadStorageOptionDTO> options = downloadLogMapper.getStorageOptions();
        for (DownloadStorageOptionDTO option : options) {
            option.setStorageName(resolveStorageName(option.getStorageName(), option.getStorageKey()));
        }
        return options;
    }

    /**
     * 按 {@link #storageDisplayName} 的规则解析存储源展示名称，有名称快照时不查询存储源。
     *
     * @param   snapshotName
     *          下载时记录的存储源名称快照，可为空
     * @param   storageKey
     *          存储源 key
     * @return  存储源展示名称
     */
    public String resolveStorageName(String snapshotName, String storageKey) {
        if (StringUtils.isNotBlank(snapshotName)) {
            return snapshotName;
        }
        return storageDisplayName(null, storageKey, storageSourceService.findByStorageKey(storageKey));
    }

    /**
     * 下载记录的存储源展示名称依次取下载时记录的名称快照、当前存储源名称，存储源已删除时为“已删除存储源(key)”。
     *
     * @param   snapshotName
     *          下载时记录的存储源名称快照，可为空
     * @param   storageKey
     *          存储源 key
     * @param   currentStorageSource
     *          按 storageKey 查到的当前存储源，已删除时为 null
     * @return  存储源展示名称
     */
    public static String storageDisplayName(String snapshotName, String storageKey, StorageSource currentStorageSource) {
        if (StringUtils.isNotBlank(snapshotName)) {
            return snapshotName;
        }
        return currentStorageSource != null ? currentStorageSource.getName() : "已删除存储源(" + storageKey + ")";
    }

    /**
     * 为下载记录填充访问地址：有短链 key 时填短链地址，否则按存储源和路径填直链地址。
     *
     * @param   holders
     *          待填充的下载记录
     */
    public void fillLinks(Collection<? extends DownloadLinkHolder> holders) {
        String serverAddress = systemConfigService.getAxiosFromDomainOrSetting();
        String directLinkPrefix = systemConfigService.getSystemConfig().getDirectLinkPrefix();
        for (DownloadLinkHolder holder : holders) {
            if (StringUtils.isNotBlank(holder.getShortKey())) {
                holder.setShortLink(LinkKeyUtils.buildShortLinkUrl(serverAddress, holder.getShortKey()));
            } else {
                holder.setPathLink(LinkKeyUtils.buildPathLinkUrl(serverAddress, directLinkPrefix,
                        holder.getStorageKey(), holder.getPath()));
            }
        }
    }

    @EventListener(classes = DeleteExpireLinkEvent.class)
    public void deleteExpireShortLinkLog(DeleteExpireLinkEvent event) {
        int updateRows = downloadLogMapper.deleteExpireShortLinkLog();
        log.info("删除过期短链的下载日志 {} 条", updateRows);
    }

}