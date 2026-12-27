package im.zhaojun.zfile.module.storage.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceConfigMapper;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import jakarta.annotation.Resource;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.CachePut;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 存储源参数查询服务，负责缓存查询。
 *
 * @author zhaojun
 */
@Service
@CacheConfig(cacheNames = "storageSourceConfig")
public class StorageSourceConfigQueryService {

    @Resource
    private StorageSourceConfigMapper storageSourceConfigMapper;

    /**
     * 根据存储源 ID 查询存储源拓展配置，并按照存储源 id 排序。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @return  存储源拓展配置列表
     */
    @Cacheable(key = "#storageId", unless = "#result == null or #result.size() == 0", condition = "#storageId != null ")
    public List<StorageSourceConfig> selectStorageConfigByStorageId(Integer storageId) {
        return storageSourceConfigMapper.findByStorageIdOrderById(storageId);
    }

    public record TransferLimits(Integer download, Integer upload) {

    }

    public Map<Integer, TransferLimits> listTransferLimits() {
        var rows = storageSourceConfigMapper.selectList(Wrappers.<StorageSourceConfig>lambdaQuery()
                .select(StorageSourceConfig::getStorageId, StorageSourceConfig::getName, StorageSourceConfig::getValue)
                .in(StorageSourceConfig::getName, "proxyLimitSpeed", "proxyUploadLimitSpeed"));
        Map<Integer, TransferLimits> limits = new HashMap<>();
        var empty = new TransferLimits(null, null);
        for (StorageSourceConfig row : rows) {
            if (StringUtils.isBlank(row.getValue())) {
                continue;
            }
            Integer value = Integer.valueOf(row.getValue().trim());
            var previous = limits.getOrDefault(row.getStorageId(), empty);
            limits.put(row.getStorageId(), "proxyLimitSpeed".equals(row.getName())
                    ? new TransferLimits(value, previous.upload())
                    : new TransferLimits(previous.download(), value));
        }
        return limits;
    }

    @CachePut(key = "#storageId")
    public List<StorageSourceConfig> reloadStorageConfig(Integer storageId) {
        return storageSourceConfigMapper.findByStorageIdOrderById(storageId);
    }

}