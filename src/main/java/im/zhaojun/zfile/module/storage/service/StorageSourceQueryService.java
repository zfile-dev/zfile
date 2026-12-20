package im.zhaojun.zfile.module.storage.service;

import cn.hutool.core.util.ReflectUtil;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.constant.StorageConfigConstant;
import im.zhaojun.zfile.module.storage.convert.StorageSourceConvert;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceMapper;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceAllParamDTO;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceDTO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

/**
 * 存储源查询服务，负责缓存查询。
 *
 * @author zhaojun
 */
@Slf4j
@Service
@CacheConfig(cacheNames = "storageSource")
public class StorageSourceQueryService {

    @Resource
    private StorageSourceMapper storageSourceMapper;

    @Resource
    private StorageSourceConvert storageSourceConvert;

    @Resource
    private StorageSourceConfigService storageSourceConfigService;

    /**
     * 获取指定存储源设置。
     *
     * @param   id
     *          存储源 ID
     *
     * @return  存储源设置
     */
    @Cacheable(key = "#id", unless = "#result == null", condition = "#id != null")
    public StorageSource findById(Integer id) {
        return storageSourceMapper.selectById(id);
    }

    /**
     * 根据存储源 key 获取存储源。
     *
     * @param   storageKey
     *          存储源 key
     *
     * @return  存储源信息
     */
    @Cacheable(key = "#storageKey", unless = "#result == null", condition = "#storageKey != null")
    public StorageSource findByStorageKey(String storageKey) {
        return storageSourceMapper.findByStorageKey(storageKey);
    }

    /**
     * 获取指定存储源 DTO 对象，此对象包含详细的参数设置。
     *
     * @param   id
     *          存储源 ID
     *
     * @return  存储源 DTO
     */
    @Cacheable(key = "'dto-' + #id", unless = "#result == null", condition = "#id != null")
    public StorageSourceDTO findDTOById(Integer id) {
        var dto = loadStoredDTO(id);
        if (dto != null && dto.getStorageSourceAllParam() != null) {
            maskOAuthToken(dto.getStorageSourceAllParam());
        }
        return dto;
    }

    /** 服务端合并或测试配置需要原始凭据，返回的 DTO 不进入管理端回显缓存。 */
    public StorageSourceDTO loadStoredDTO(Integer id) {
        StorageSource storageSource = storageSourceMapper.selectById(id);
        StorageSourceAllParamDTO storageSourceAllParam = new StorageSourceAllParamDTO();
        for (StorageSourceConfig storageSourceConfig : storageSourceConfigService.selectStorageConfigByStorageId(id)) {
            if (ReflectUtil.hasField(StorageSourceAllParamDTO.class, storageSourceConfig.getName())) {
                ReflectUtil.setFieldValue(storageSourceAllParam, storageSourceConfig.getName(), storageSourceConfig.getValue());
            } else {
                log.warn("数据库中存储源 {} 参数 {} 不存在于存储源参数 DTO 中, 请检查参数名是否正确.", id, storageSourceConfig.getName());
            }
        }

        normalizeMandatoryProxyConfig(storageSource == null ? null : storageSource.getType(), storageSourceAllParam);

        return storageSourceConvert.entityToDTO(storageSource, storageSourceAllParam);
    }

    void normalizeMandatoryProxyConfig(StorageTypeEnum storageType,
                                       StorageSourceAllParamDTO storageSourceAllParam) {
        if (storageType == null || storageSourceAllParam == null) {
            return;
        }
        if (storageType.isProxyUploadMandatory()) {
            storageSourceAllParam.setEnableProxyUpload(true);
        }
        if (storageType == StorageTypeEnum.CLOUD_DRIVE2) {
            storageSourceAllParam.setEnableProxyDownload(!storageSourceAllParam.isRedirectMode());
        } else if (storageType.isProxyDownloadMandatory()) {
            storageSourceAllParam.setEnableProxyDownload(true);
        }
    }

    /**
     * 隐藏管理端返回的 OAuth 令牌。
     *
     * @param   allParam
     *          存储源参数 DTO, 其非空的 accessToken / refreshToken 将被替换为占位符
     */
    private void maskOAuthToken(StorageSourceAllParamDTO allParam) {
        if (StringUtils.isNotEmpty(allParam.getAccessToken())) {
            allParam.setAccessToken(StorageConfigConstant.MASKED_TOKEN_PLACEHOLDER);
        }
        if (StringUtils.isNotEmpty(allParam.getRefreshToken())) {
            allParam.setRefreshToken(StorageConfigConstant.MASKED_TOKEN_PLACEHOLDER);
        }
    }

}