package im.zhaojun.zfile.module.storage.service;

import cn.hutool.core.convert.Convert;
import cn.hutool.core.util.ReflectUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.event.StorageSourceCopyEvent;
import im.zhaojun.zfile.module.storage.event.StorageSourceDeleteEvent;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceParamDef;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceAllParamDTO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.FtpParam;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * 存储源拓展配置 Service
 *
 * @author zhaojun
 */
@Service
@Slf4j
public class StorageSourceConfigService {

    @Resource
    private StorageSourceConfigQueryService storageSourceConfigQueryService;

    @Resource
    private StorageSourceConfigCommandService storageSourceConfigCommandService;

    /**
     * 根据存储源 ID 查询存储源拓展配置, 并按照存储源 id 排序
     *
     * @param   storageId
     *          存储源 ID
     *
     * @return  存储源拓展配置列表
     */
    public List<StorageSourceConfig> selectStorageConfigByStorageId(Integer storageId) {
        return storageSourceConfigQueryService.selectStorageConfigByStorageId(storageId);
    }


    public List<StorageSourceConfig> reloadStorageConfig(Integer storageId) {
        return storageSourceConfigQueryService.reloadStorageConfig(storageId);
    }

    /**
     * 获取指定存储源的指定参数名称
     *
     * @param   storageId
     *          存储源 id
     *
     * @param   name
     *          参数名
     *
     * @return  参数信息
     */
    public StorageSourceConfig findByStorageIdAndName(Integer storageId, String name) {
        return selectStorageConfigByStorageId(storageId)
                .stream()
                .filter(storageSourceConfig -> StringUtils.equals(name, storageSourceConfig.getName()))
                .findFirst()
                .map(config -> {
                    // 刷新流程会修改参数值，写入成功前不能改变共享缓存。
                    StorageSourceConfig copy = new StorageSourceConfig();
                    BeanUtils.copyProperties(config, copy);
                    return copy;
                })
                .orElse(null);
    }


    /**
     * 根据存储源 id 删除所有设置
     *
     * @param   storageId
     *          存储源 ID
     */
    public int deleteByStorageId(Integer storageId) {
        return storageSourceConfigCommandService.deleteByStorageId(storageId);
    }


    /**
     * 监听存储源删除事件，根据存储源 id 删除相关的存储源参数
     *
     * @param   storageSourceDeleteEvent
     *          存储源删除事件
     */
    @EventListener
    public void onStorageSourceDelete(StorageSourceDeleteEvent storageSourceDeleteEvent) {
        Integer storageId = storageSourceDeleteEvent.getId();
        int updateRows = deleteByStorageId(storageId);
        if (log.isDebugEnabled()) {
            log.debug("删除存储源 [id {}, name: {}, type: {}] 时，关联删除存储源参数 {} 条",
                    storageId,
                    storageSourceDeleteEvent.getName(),
                    storageSourceDeleteEvent.getType().getDescription(),
                    updateRows);
        }
    }


    /**
     * 批量保存
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   configList
     *          实体对象集合
     */
    public void saveBatch(Integer storageId, Collection<StorageSourceConfig> configList) {
        storageSourceConfigCommandService.saveBatch(storageId, configList);
    }

    /**
     * 批量更新存储源设置
     *
     * @param   storageSourceConfigList
     *          存储源设置列表
     */
    public void updateBatch(Integer storageId, List<StorageSourceConfig> storageSourceConfigList) {
        storageSourceConfigCommandService.updateBatch(storageId, storageSourceConfigList);
    }


    /**
     * 写入存储源的单个参数，已有该参数时更新值，没有时新增
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   type
     *          存储源类型
     *
     * @param   name
     *          参数名
     *
     * @param   title
     *          参数显示名称
     *
     * @param   value
     *          参数值
     */
    public void saveValue(Integer storageId, StorageTypeEnum type, String name, String title, String value) {
        storageSourceConfigCommandService.saveValue(storageId, type, name, title, value);
    }


    /**
     * 为新建存储源的初始参数对象填入参数定义中声明的默认值，应在合并用户显式提交的参数前调用。
     *
     * @param   storageType
     *          存储源类型
     * @param   target
     *          新建存储源的参数对象
     */
    public void applyDefaultValues(StorageTypeEnum storageType, StorageSourceAllParamDTO target) {
        if (storageType == null || target == null) {
            return;
        }
        List<StorageSourceParamDef> definitions = StorageSourceContext.getStorageSourceParamListByType(storageType);
        for (StorageSourceParamDef definition : definitions) {
            String defaultValue = definition.getDefaultValue();
            if (StringUtils.isEmpty(defaultValue) || !ReflectUtil.hasField(StorageSourceAllParamDTO.class, definition.getKey())) {
                continue;
            }
            ReflectUtil.setFieldValue(target, definition.getKey(), defaultValue);
        }
    }

    /**
     * 将存储源所有参数转换成指定存储类型的参数对象列表
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   storageType
     *          存储源类型
     *
     * @param   storageSourceAllParam
     *          存储源所有参数
     */
    public List<StorageSourceConfig> storageSourceAllParamToConfigList(Integer storageId, StorageTypeEnum storageType, StorageSourceAllParamDTO storageSourceAllParam) {
        if (storageType == StorageTypeEnum.FTP && !FtpParam.isValidProtocol(storageSourceAllParam.getFtpProtocol())) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "FTP 连接协议必须为 FTP、显式 FTPS 或隐式 FTPS");
        }

        List<StorageSourceConfig> result = new ArrayList<>();

        List<StorageSourceParamDef> storageSourceParamList = StorageSourceContext.getStorageSourceParamListByType(storageType);

        for (StorageSourceParamDef storageSourceParam : storageSourceParamList) {
            Object fieldValue = ReflectUtil.getFieldValue(storageSourceAllParam, storageSourceParam.getKey());
            String fieldStrValue = Convert.toStr(fieldValue);

            boolean paramRequired = storageSourceParam.isRequired();
            if (paramRequired && StringUtils.isEmpty(fieldStrValue)) {
                String errMsg = String.format("参数「%s」不能为空", storageSourceParam.getName());
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, errMsg);
            }

            String paramDefaultValue = storageSourceParam.getDefaultValue();
            if (StringUtils.isNotEmpty(paramDefaultValue) && StringUtils.isEmpty(fieldStrValue)) {
                fieldStrValue = paramDefaultValue;
            }

            StorageSourceConfig storageSourceConfig = new StorageSourceConfig();
            storageSourceConfig.setTitle(storageSourceParam.getName());
            storageSourceConfig.setName(storageSourceParam.getKey());
            storageSourceConfig.setValue(fieldStrValue);
            storageSourceConfig.setType(storageType);
            storageSourceConfig.setStorageId(storageId);
            result.add(storageSourceConfig);
        }

        return result;
    }

    /**
     * 监听存储源复制事件, 复制存储源时, 复制存储源参数配置
     *
     * @param   storageSourceCopyEvent
     *          存储源复制事件
     */
    @EventListener
    public void onStorageSourceCopy(StorageSourceCopyEvent storageSourceCopyEvent) {
        Integer fromId = storageSourceCopyEvent.getFromId();
        Integer newId = storageSourceCopyEvent.getNewId();

        List<StorageSourceConfig> storageSourceConfigList = selectStorageConfigByStorageId(fromId);
        storageSourceConfigCommandService.copyToStorageId(newId, storageSourceConfigList);

        log.info("复制存储源 ID 为 {} 的存储源参数配置到存储源 ID 为 {} 成功, 共 {} 条", fromId, newId, storageSourceConfigList.size());
    }

}