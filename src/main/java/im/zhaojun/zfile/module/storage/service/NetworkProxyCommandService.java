package im.zhaojun.zfile.module.storage.service;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.net.rest.enums.ProxyType;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.constant.StorageConfigConstant;
import im.zhaojun.zfile.module.storage.mapper.NetworkProxyMapper;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceConfigMapper;
import im.zhaojun.zfile.module.storage.model.entity.NetworkProxy;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.request.admin.SaveNetworkProxyRequest;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceMapper;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 网络出站代理命令服务, 负责写入、删除与缓存失效。
 *
 * @author zhaojun
 */
@Slf4j
@Service
@CacheConfig(cacheNames = "networkProxy")
public class NetworkProxyCommandService {

    @Resource
    private NetworkProxyMapper networkProxyMapper;

    @Resource
    private StorageSourceConfigMapper storageSourceConfigMapper;

    @Resource
    private StorageSourceMapper storageSourceMapper;

    @Resource
    private AuditLogService auditLogService;

    @CacheEvict(key = "#request.id", condition = "#request.id != null")
    public Integer save(SaveNetworkProxyRequest request) {
        validate(request);

        NetworkProxy proxy = new NetworkProxy();
        proxy.setName(StrUtil.trimToNull(request.getName()));
        proxy.setType(request.getType().trim().toUpperCase());
        proxy.setHost(request.getHost());
        proxy.setPort(request.getPort());
        proxy.setUsername(request.getUsername());
        proxy.setRemark(request.getRemark());

        if (request.getId() == null) {
            proxy.setPassword(StrUtil.trimToNull(request.getPassword()));
            networkProxyMapper.insert(proxy);
            auditLogService.success(AuditLogActionEnum.NETWORK_PROXY_CREATE, "NETWORK_PROXY", proxy.getId(),
                    proxy.getName(), "创建网络出站代理", buildAuditDetail(null, proxy));
            log.info("新增网络出站代理, id={}, name={}, type={}, address={}:{}",
                    proxy.getId(), proxy.getName(), proxy.getType(), proxy.getHost(), proxy.getPort());
            return proxy.getId();
        }

        NetworkProxy old = networkProxyMapper.selectById(request.getId());
        if (old == null) {
            throw new BizException(ErrorCode.BIZ_NETWORK_PROXY_NOT_FOUND);
        }
        proxy.setId(request.getId());
        proxy.setPassword(StrUtil.trimToNull(request.getPassword()));
        networkProxyMapper.updateById(proxy);
        auditLogService.success(AuditLogActionEnum.NETWORK_PROXY_UPDATE, "NETWORK_PROXY", proxy.getId(),
                proxy.getName(), "更新网络出站代理", buildAuditDetail(old, proxy));
        log.info("编辑网络出站代理, id={}, name={}, type={}, address={}:{}",
                proxy.getId(), proxy.getName(), proxy.getType(), proxy.getHost(), proxy.getPort());
        return proxy.getId();
    }

    /**
     * 删除代理, 删除前反查是否被存储源引用, 被引用则拒绝。
     *
     * @param   id
     *          代理 ID
     */
    @CacheEvict(key = "#id")
    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer id) {
        NetworkProxy proxy = networkProxyMapper.selectById(id);
        if (proxy == null) {
            throw new BizException(ErrorCode.BIZ_NETWORK_PROXY_NOT_FOUND);
        }

        List<Integer> referencedStorageIds = findReferencedStorageIds(id);
        if (!referencedStorageIds.isEmpty()) {
            String storageNames = resolveStorageNames(referencedStorageIds);
            log.warn("拒绝删除被引用的网络出站代理, id={}, 引用存储源={}", id, storageNames);
            throw new BizException(ErrorCode.BIZ_NETWORK_PROXY_IN_USE,
                    "代理「" + proxy.getName() + "」正在被以下存储源使用，无法删除：" + storageNames);
        }

        networkProxyMapper.deleteById(id);
        auditLogService.success(AuditLogActionEnum.NETWORK_PROXY_DELETE, "NETWORK_PROXY", id,
                proxy.getName(), "删除网络出站代理", buildAuditDetail(proxy, null));
        log.info("删除网络出站代理, id={}, name={}", id, proxy.getName());
    }

    /**
     * 按 storage_source_config 中的 proxyId 配置项反查引用该代理的存储源。
     *
     * @param   proxyId
     *          代理 ID
     *
     * @return  引用该代理的存储源 ID 列表(去重)
     */
    private List<Integer> findReferencedStorageIds(Integer proxyId) {
        List<StorageSourceConfig> configList = storageSourceConfigMapper.selectList(
                Wrappers.<StorageSourceConfig>lambdaQuery()
                        .eq(StorageSourceConfig::getName, StorageConfigConstant.PROXY_ID_KEY)
                        .eq(StorageSourceConfig::getValue, String.valueOf(proxyId)));
        return configList.stream()
                .map(StorageSourceConfig::getStorageId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
    }

    /**
     * 根据存储源 ID 列表拼接存储源名称提示文案。
     *
     * @param   storageIds
     *          存储源 ID 列表
     *
     * @return  逗号分隔的存储源名称(查不到名称时回退为 id=xxx)
     */
    private String resolveStorageNames(List<Integer> storageIds) {
        return storageIds.stream()
                .map(storageId -> {
                    StorageSource storageSource = storageSourceMapper.selectById(storageId);
                    if (storageSource != null && StringUtils.isNotBlank(storageSource.getName())) {
                        return storageSource.getName();
                    }
                    return "id=" + storageId;
                })
                .collect(Collectors.joining("、"));
    }

    /**
     * 校验保存参数, 不合法直接抛出 {@link ErrorCode#BIZ_NETWORK_PROXY_PARAM_INVALID}。
     *
     * @param   request
     *          保存请求
     */
    private void validate(SaveNetworkProxyRequest request) {
        if (StringUtils.isBlank(request.getName())) {
            throw new BizException(ErrorCode.BIZ_NETWORK_PROXY_PARAM_INVALID, "代理名称不能为空");
        }
        if (StringUtils.isBlank(request.getType()) || !isSupportedType(request.getType())) {
            throw new BizException(ErrorCode.BIZ_NETWORK_PROXY_PARAM_INVALID, "代理协议仅支持 HTTP / SOCKS");
        }
        if (StringUtils.isBlank(request.getHost())) {
            throw new BizException(ErrorCode.BIZ_NETWORK_PROXY_PARAM_INVALID, "代理主机不能为空");
        }
        if (request.getPort() == null || request.getPort() < 1 || request.getPort() > 65535) {
            throw new BizException(ErrorCode.BIZ_NETWORK_PROXY_PARAM_INVALID, "代理端口需在 1-65535 之间");
        }
    }

    /**
     * 判断协议是否为支持的 HTTP / SOCKS(不含 NONE)。
     *
     * @param   type
     *          协议字符串
     *
     * @return  是否支持
     */
    private boolean isSupportedType(String type) {
        String upper = type.trim().toUpperCase();
        return ProxyType.HTTP.name().equals(upper) || ProxyType.SOCKS.name().equals(upper);
    }

    private Map<String, Object> buildAuditDetail(NetworkProxy oldProxy, NetworkProxy newProxy) {
        List<Map<String, Object>> changes = new ArrayList<>();
        AuditValueFormatter.addChange(changes, "name", value(oldProxy, NetworkProxy::getName),
                value(newProxy, NetworkProxy::getName));
        AuditValueFormatter.addChange(changes, "type", value(oldProxy, NetworkProxy::getType),
                value(newProxy, NetworkProxy::getType));
        AuditValueFormatter.addChange(changes, "host", value(oldProxy, NetworkProxy::getHost),
                value(newProxy, NetworkProxy::getHost));
        AuditValueFormatter.addChange(changes, "port", value(oldProxy, NetworkProxy::getPort),
                value(newProxy, NetworkProxy::getPort));
        AuditValueFormatter.addChange(changes, "username", value(oldProxy, NetworkProxy::getUsername),
                value(newProxy, NetworkProxy::getUsername));
        AuditValueFormatter.addChange(changes, "password", value(oldProxy, NetworkProxy::getPassword),
                value(newProxy, NetworkProxy::getPassword));
        AuditValueFormatter.addChange(changes, "remark", value(oldProxy, NetworkProxy::getRemark),
                value(newProxy, NetworkProxy::getRemark));
        return AuditValueFormatter.buildChangeDetail(changes);
    }

    private <T> T value(NetworkProxy proxy, java.util.function.Function<NetworkProxy, T> getter) {
        return proxy == null ? null : getter.apply(proxy);
    }

}