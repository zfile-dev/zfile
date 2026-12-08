package im.zhaojun.zfile.module.storage.service;

import cn.hutool.core.convert.Convert;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.UrlUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.storage.constant.StorageConfigConstant;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceConfigMapper;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceMapper;
import im.zhaojun.zfile.module.storage.model.entity.NetworkProxy;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.request.admin.NetworkProxyCheckRequest;
import im.zhaojun.zfile.module.storage.model.request.admin.SaveNetworkProxyRequest;
import im.zhaojun.zfile.module.storage.model.request.admin.UpdateNetworkProxyTestConfigRequest;
import im.zhaojun.zfile.module.storage.model.result.NetworkProxyResult;
import im.zhaojun.zfile.module.storage.model.result.NetworkProxyTestConfigResult;
import im.zhaojun.zfile.module.storage.model.result.ProxyTestResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 管理网络出站代理，组装结果并检查连通性。
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class NetworkProxyService {

    /**
     * 监控检查默认探测地址. 选用 Google 的 generate_204 轻量地址, 返回 204 空响应, 流量小、响应快;
     * 该地址能否连通同时也反映了出站代理本身是否可用。前端可按需覆盖 targetUrl。
     */
    static final String DEFAULT_PROBE_URL = "https://www.google.com/generate_204";

    @Resource
    private NetworkProxyQueryService networkProxyQueryService;

    @Resource
    private NetworkProxyCommandService networkProxyCommandService;

    @Resource
    private StorageProxyTestService storageProxyTestService;

    @Resource
    private SystemConfigService systemConfigService;

    @Resource
    private StorageSourceConfigMapper storageSourceConfigMapper;

    @Resource
    private StorageSourceMapper storageSourceMapper;

    /**
     * 查询所有代理(不含健康 / 延迟), 并聚合各代理引用的存储源信息。
     *
     * @return  代理回显结果列表
     */
    public List<NetworkProxyResult> list() {
        List<NetworkProxy> proxyList = networkProxyQueryService.listAll();
        if (proxyList.isEmpty()) {
            return Collections.emptyList();
        }

        Map<Integer, List<NetworkProxyResult.ReferencedStorage>> proxyStorageListMap = resolveProxyStorageListMap();

        return proxyList.stream()
                .map(proxy -> toResult(proxy, proxyStorageListMap.getOrDefault(proxy.getId(), Collections.emptyList())))
                .collect(Collectors.toList());
    }

    public Integer save(SaveNetworkProxyRequest request) {
        return networkProxyCommandService.save(request);
    }

    /**
     * 删除代理(被存储源引用时拒绝)。
     *
     * @param   id
     *          代理 ID
     */
    public void delete(Integer id) {
        networkProxyCommandService.delete(id);
    }

    /**
     * 获取持久化的代理测试配置，取值已在 {@link #updateTestConfig} 写入时校验。
     *
     * @return  代理测试配置
     */
    public NetworkProxyTestConfigResult getTestConfig() {
        SystemConfigDTO systemConfigDTO = systemConfigService.getSystemConfig();
        return buildTestConfig(systemConfigDTO.getProxyTestTargetUrl(),
                systemConfigDTO.getProxyTestConnectTimeoutSecond(), systemConfigDTO.getProxyTestReadTimeoutSecond());
    }

    /**
     * 更新持久化的代理测试配置。
     *
     * @param   request
     *          代理测试配置，空值字段使用默认值
     *
     * @return  保存后的有效代理测试配置
     */
    public NetworkProxyTestConfigResult updateTestConfig(UpdateNetworkProxyTestConfigRequest request) {
        String targetUrl = request.getTargetUrl();
        String normalizedUrl = StringUtils.isBlank(targetUrl) ? DEFAULT_PROBE_URL : targetUrl.trim();
        if (UrlUtils.parseHttpUri(normalizedUrl) == null) {
            throw new BizException(ErrorCode.BIZ_NETWORK_PROXY_PARAM_INVALID,
                    "测试目标地址需为完整的 HTTP 或 HTTPS URL");
        }

        Integer connectTimeoutValue = request.getConnectTimeoutSecond();
        Integer readTimeoutValue = request.getReadTimeoutSecond();
        int connectTimeout = validateTimeout(connectTimeoutValue,
                StorageProxyTestService.DEFAULT_CONNECT_TIMEOUT_SECONDS, "连接超时");
        int readTimeout = validateTimeout(readTimeoutValue,
                StorageProxyTestService.DEFAULT_READ_TIMEOUT_SECONDS, "响应超时");

        SystemConfigDTO systemConfigDTO = new SystemConfigDTO();
        systemConfigDTO.setProxyTestTargetUrl(normalizedUrl);
        systemConfigDTO.setProxyTestConnectTimeoutSecond(connectTimeout);
        systemConfigDTO.setProxyTestReadTimeoutSecond(readTimeout);
        systemConfigService.updateSystemConfig(systemConfigDTO);
        return buildTestConfig(normalizedUrl, connectTimeout, readTimeout);
    }

    /**
     * 测试代理连通性：填写 host 时使用表单参数，否则按 proxyId 读取已保存代理。
     * targetUrl 未填时使用已保存的测试配置。
     *
     * @param   request
     *          检查请求
     *
     * @return  检查结果(健康 + 状态码 + 延迟)
     */
    public ProxyTestResult check(NetworkProxyCheckRequest request) {
        ProxyConfig proxyConfig;
        if (StringUtils.isNotBlank(request.getHost())) {
            // 表单测试: 以所填参数为准, 使 host / port / 协议 / 账号的改动即时生效
            proxyConfig = ProxyConfig.of(request.getType(), request.getHost(), request.getPort(),
                    request.getUsername(), request.getPassword());
            if (!proxyConfig.isEnabled()) {
                throw new BizException(ErrorCode.BIZ_NETWORK_PROXY_PARAM_INVALID, "代理协议仅支持 HTTP / SOCKS，端口需在 1-65535 之间");
            }
        } else if (request.getProxyId() != null) {
            NetworkProxy proxy = networkProxyQueryService.findById(request.getProxyId());
            if (proxy == null) {
                throw new BizException(ErrorCode.BIZ_NETWORK_PROXY_NOT_FOUND);
            }
            proxyConfig = ProxyConfig.of(proxy.getType(), proxy.getHost(), proxy.getPort(),
                    proxy.getUsername(), proxy.getPassword());
        } else {
            throw new BizException(ErrorCode.BIZ_NETWORK_PROXY_PARAM_INVALID, "缺少代理参数: 需指定 proxyId 或填写代理主机");
        }
        NetworkProxyTestConfigResult testConfig = getTestConfig();
        String targetUrl = StringUtils.isBlank(request.getTargetUrl())
                ? testConfig.getTargetUrl() : request.getTargetUrl().trim();
        int connectTimeout = request.getConnectTimeoutSecond() == null
                ? testConfig.getConnectTimeoutSecond()
                : validateTimeout(request.getConnectTimeoutSecond(),
                        StorageProxyTestService.DEFAULT_CONNECT_TIMEOUT_SECONDS, "连接超时");
        int readTimeout = request.getReadTimeoutSecond() == null
                ? testConfig.getReadTimeoutSecond()
                : validateTimeout(request.getReadTimeoutSecond(),
                        StorageProxyTestService.DEFAULT_READ_TIMEOUT_SECONDS, "响应超时");

        return storageProxyTestService.testProxy(proxyConfig, targetUrl, connectTimeout, readTimeout);
    }

    /**
     * 组装代理测试配置。
     *
     * @param   targetUrl
     *          测试目标地址
     *
     * @param   connectTimeout
     *          连接超时秒数
     *
     * @param   readTimeout
     *          响应超时秒数
     *
     * @return  代理测试配置
     */
    private NetworkProxyTestConfigResult buildTestConfig(String targetUrl, Integer connectTimeout,
                                                         Integer readTimeout) {
        NetworkProxyTestConfigResult result = new NetworkProxyTestConfigResult();
        result.setTargetUrl(targetUrl);
        result.setConnectTimeoutSecond(connectTimeout);
        result.setReadTimeoutSecond(readTimeout);
        return result;
    }

    /**
     * 校验管理端提交的超时秒数。
     *
     * @param   value
     *          提交值，可空
     *
     * @param   defaultValue
     *          默认值
     *
     * @param   fieldName
     *          字段名称
     *
     * @return  有效超时秒数
     */
    private int validateTimeout(Integer value, int defaultValue, String fieldName) {
        if (value == null) {
            return defaultValue;
        }
        if (value <= 0 || value > StorageProxyTestService.MAX_TIMEOUT_SECONDS) {
            throw new BizException(ErrorCode.BIZ_NETWORK_PROXY_PARAM_INVALID,
                    fieldName + "需在 1-" + StorageProxyTestService.MAX_TIMEOUT_SECONDS + " 秒之间");
        }
        return value;
    }

    /**
     * 根据代理 ID 获取 ProxyConfig
     *
     * @param   proxyId
     *          代理 ID, 可空
     *
     * @return  代理配置；未指定代理时返回禁用配置，代理不存在时报 {@link ErrorCode#BIZ_NETWORK_PROXY_NOT_FOUND}，
     *          协议无法识别时按 {@link ProxyConfig#of} 报错
     */
    public ProxyConfig resolveProxyConfig(Integer proxyId) {
        if (proxyId == null) {
            return ProxyConfig.disabled();
        }
        NetworkProxy proxy = networkProxyQueryService.findById(proxyId);
        if (proxy == null) {
            throw new BizException(ErrorCode.BIZ_NETWORK_PROXY_NOT_FOUND, "引用的代理不存在，proxyId=" + proxyId);
        }
        return ProxyConfig.of(proxy.getType(), proxy.getHost(), proxy.getPort(),
                proxy.getUsername(), proxy.getPassword());
    }

    /**
     * 返回所有网络代理被哪些存储源使用
     */
    private Map<Integer, List<NetworkProxyResult.ReferencedStorage>> resolveProxyStorageListMap() {
        List<StorageSourceConfig> configList = storageSourceConfigMapper.selectList(
                Wrappers.<StorageSourceConfig>lambdaQuery()
                        .eq(StorageSourceConfig::getName, StorageConfigConstant.PROXY_ID_KEY)
                        .isNotNull(StorageSourceConfig::getValue)
                        .ne(StorageSourceConfig::getValue, ""));
        if (configList.isEmpty()) {
            return Collections.emptyMap();
        }

        Set<Integer> storageIds = configList.stream()
                .map(StorageSourceConfig::getStorageId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (storageIds.isEmpty()) {
            return Collections.emptyMap();
        }

        List<StorageSource> storageSources = storageSourceMapper.selectBatchIds(storageIds);
        if (storageSources.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<Integer, StorageSource> storageIdMap = storageSources.stream()
                .collect(Collectors.toMap(StorageSource::getId, s -> s, (k1, k2) -> k1));

        Map<Integer, Map<Integer, NetworkProxyResult.ReferencedStorage>> resultMap = new HashMap<>();
        for (StorageSourceConfig config : configList) {
            String val = config.getValue();
            if (StringUtils.isBlank(val)) {
                continue;
            }
            Integer proxyId = Convert.toInt(val, null);
            if (proxyId == null) {
                continue;
            }
            StorageSource source = storageIdMap.get(config.getStorageId());
            if (source != null) {
                NetworkProxyResult.ReferencedStorage ref = new NetworkProxyResult.ReferencedStorage();
                ref.setId(source.getId());
                ref.setName(StringUtils.isNotBlank(source.getName()) ? source.getName() : "id=" + source.getId());
                ref.setKey(source.getKey());
                ref.setEnable(source.getEnable());
                if (source.getType() != null) {
                    ref.setType(source.getType().getKey());
                    ref.setTypeDescription(source.getType().getDescription());
                }
                resultMap.computeIfAbsent(proxyId, k -> new LinkedHashMap<>()).put(source.getId(), ref);
            }
        }

        return resultMap.entrySet().stream()
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        e -> new ArrayList<>(e.getValue().values())));
    }

    /**
     * 将代理实体转换为管理端回显结果。
     *
     * @param   proxy
     *          代理实体
     *
     * @param   storageList
     *          引用该代理的存储源详情列表
     *
     * @return  回显结果
     */
    private NetworkProxyResult toResult(NetworkProxy proxy, List<NetworkProxyResult.ReferencedStorage> storageList) {
        NetworkProxyResult result = new NetworkProxyResult();
        result.setId(proxy.getId());
        result.setName(proxy.getName());
        result.setType(proxy.getType());
        result.setHost(proxy.getHost());
        result.setPort(proxy.getPort());
        result.setUsername(proxy.getUsername());
        result.setPassword(proxy.getPassword());
        result.setRemark(proxy.getRemark());
        result.setCreateTime(proxy.getCreateTime());
        result.setUpdateTime(proxy.getUpdateTime());

        result.setStorageList(storageList);
        return result;
    }

}