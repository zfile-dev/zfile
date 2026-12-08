package im.zhaojun.zfile.module.storage.context;

import cn.hutool.core.util.ReflectUtil;
import cn.hutool.extra.spring.SpringUtil;
import im.zhaojun.zfile.core.exception.biz.InvalidStorageSourceBizException;
import im.zhaojun.zfile.core.util.ClassUtils;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.model.bo.InitializationInfoBO;
import im.zhaojun.zfile.module.storage.model.bo.RefreshTokenCacheBO;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceParamDef;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceInitDTO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.IStorageParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.RefreshTokenService;
import im.zhaojun.zfile.module.storage.support.StorageSourceSupport;
import lombok.extern.slf4j.Slf4j;
import org.springframework.aop.support.AopUtils;

import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 缓存各存储源已初始化的 Service，避免重复初始化。
 *
 * @author zhaojun
 */
@Slf4j
public class StorageSourceContext {

    /**
     * 临时存储源操作.
     *
     * @param   <T>
     *          操作结果类型
     */
    @FunctionalInterface
    public interface TempStorageAction<T> {

        /**
         * 使用已初始化的临时存储源执行操作.
         *
         * @param   service
         *          临时存储源 Service
         * @return  操作结果
         */
        T execute(AbstractBaseFileService<?> service) throws Exception;

    }

    /**
     * 存储源 ID -> 存储源 Service
     */
    private static final Map<Integer, AbstractBaseFileService<IStorageParam>> DRIVES_SERVICE_MAP = new ConcurrentHashMap<>();


    /**
     * 存储源 Key -> 存储源 ID
     */
    private static final Map<String, Integer> STORAGE_KEY_ID_MAP = new ConcurrentHashMap<>();


    /**
     * 存储源枚举类型 -> 存储源 Service
     * 启动时一次性初始化后不可变
     */
    private static volatile Map<StorageTypeEnum, AbstractBaseFileService> storageTypeEnumFileServiceMap = Collections.emptyMap();

    /**
     * 缓存每个存储源参数的字段列表，使用线程安全的 ConcurrentHashMap
     */
    private static final Map<Class<?>, Map<String, Field>> PARAM_CLASS_FIELD_NAME_MAP_CACHE = new ConcurrentHashMap<>();

    /**
     * 按存储类型登记各存储类型的 Service 原型, 不初始化具体存储源;
     * 启用的存储源由 {@link StorageSourceInitializer} 随后逐个调用 {@link #init} 初始化.
     */
    static void load(Map<String, AbstractBaseFileService> storageTypeServiceNameMap) {
        Map<StorageTypeEnum, AbstractBaseFileService> enumMap = new HashMap<>();
        for (AbstractBaseFileService value : storageTypeServiceNameMap.values()) {
            enumMap.put(value.getStorageTypeEnum(), value);
        }
        StorageSourceContext.storageTypeEnumFileServiceMap = Collections.unmodifiableMap(enumMap);
    }


    /**
     * 根据存储源 id 获取对应的 Service.
     *
     * @param   storageId
     *          存储源 ID
     *
     * @return  存储源对应的 Service
     */
    public static AbstractBaseFileService<IStorageParam> getByStorageId(Integer storageId) {
        if (storageId == null) {
            throw new InvalidStorageSourceBizException((Integer) null);
        }
        AbstractBaseFileService<IStorageParam> abstractBaseFileService = DRIVES_SERVICE_MAP.get(storageId);
        if (abstractBaseFileService == null) {
            throw new InvalidStorageSourceBizException(storageId);
        }
        return abstractBaseFileService;
    }


    /**
     * 根据存储源 key 获取对应的 Service.
     *
     * @param   key
     *          存储源 key
     *
     * @return  存储源对应的 Service
     */
    public static AbstractBaseFileService<?> getByStorageKey(String key) {
        if (key == null) {
            return null;
        }
        Integer storageId = STORAGE_KEY_ID_MAP.get(key);
        if (storageId == null) {
            return null;
        }
        return getByStorageId(storageId);
    }


    /**
     * 根据存储源类型获取对应的 Service.
     *
     * @param   storageTypeEnum
     *          存储源类型(枚举)
     *
     * @return  存储源对应的 Service
     */
    public static AbstractBaseFileService<?> getByStorageTypeEnum(StorageTypeEnum storageTypeEnum) {
        return storageTypeEnumFileServiceMap.get(storageTypeEnum);
    }


    /**
     * 根据存储类型获取对应的存储源的参数列表.
     *
     * @param   type
     *          存储类型: {@link StorageTypeEnum}
     *
     * @return  指定类型存储源的参数列表, 见 {@link StorageSourceSupport#getStorageSourceParamList(AbstractBaseFileService)}
     */
    public static List<StorageSourceParamDef> getStorageSourceParamListByType(StorageTypeEnum type) {
        AbstractBaseFileService<?> fileService = storageTypeEnumFileServiceMap.get(type);
        return fileService == null ? Collections.emptyList() : StorageSourceSupport.getStorageSourceParamList(fileService);
    }


    /**
     * 初始化指定存储源的 Service, 添加到上下文环境中.
     *
     * @param   storageSourceInitDTO
     *          存储源初始化对象
     */
    public static void init(StorageSourceInitDTO storageSourceInitDTO) {
        Integer storageId = storageSourceInitDTO.getId();
        String storageName = storageSourceInitDTO.getName();
        String key = storageSourceInitDTO.getKey();
        StorageTypeEnum storageTypeEnum = storageSourceInitDTO.getType();

        AbstractBaseFileService<IStorageParam> baseFileService = getInitStorageBeanByStorageType(storageTypeEnum);
        if (baseFileService == null) {
            throw new InvalidStorageSourceBizException(storageId);
        }

        IStorageParam initParam = getInitParam(baseFileService, storageSourceInitDTO.getStorageSourceConfigList());

        try {
            baseFileService.init(storageName, storageId, initParam);
            baseFileService.testConnection();
        } catch (Exception | Error failure) {
            try {
                baseFileService.destroy();
            } catch (Exception | Error cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            } finally {
                RefreshTokenCacheBO.removeRefreshTokenInfo(storageId);
            }
            throw failure;
        }

        DRIVES_SERVICE_MAP.put(storageId, baseFileService);
        STORAGE_KEY_ID_MAP.put(key, storageId);
    }


    /**
     * 获取指定存储源初始状态的 Service.
     *
     * @param   storageTypeEnum
     *          存储源类型
     *
     * @return  存储源对应未初始化的 Service
     */
    private static AbstractBaseFileService<IStorageParam> getInitStorageBeanByStorageType(StorageTypeEnum storageTypeEnum) {
        AbstractBaseFileService<?> prototype = storageTypeEnumFileServiceMap.get(storageTypeEnum);
        return prototype == null ? null : SpringUtil.getBean(prototype.getClass());
    }


    /**
     * 获取指定存储源的初始化参数.
     */
    private static IStorageParam getInitParam(AbstractBaseFileService<?> baseFileService, List<StorageSourceConfig> storageSourceConfigList) {
        Class<?> beanTargetClass = AopUtils.getTargetClass(baseFileService);
        Class<?> paramClass = ClassUtils.getClassFirstGenericsParam(beanTargetClass);

        // 获取存储器参数 key -> 存储器 field 对照关系，如果缓存中有，则从缓存中取.
        Map<String, Field> fieldMap = new HashMap<>();
        if (PARAM_CLASS_FIELD_NAME_MAP_CACHE.containsKey(paramClass)) {
            fieldMap = PARAM_CLASS_FIELD_NAME_MAP_CACHE.get(paramClass);
        } else {
            Field[] fields = ReflectUtil.getFieldsDirectly(paramClass, true);
            List<String> ignoreFieldNameList = new ArrayList<>();
            for (Field field : fields) {
                String key;

                StorageParamItem storageParamItem = field.getDeclaredAnnotation(StorageParamItem.class);
                // 没有注解或注解中没有配置 key 则使用字段名.
                if (storageParamItem == null || StringUtils.isEmpty(storageParamItem.key())) {
                    key = field.getName();
                } else {
                    key = storageParamItem.key();
                }

                if (storageParamItem != null && storageParamItem.ignoreInput()) {
                    ignoreFieldNameList.add(key);
                }

                // 如果 map 中包含此 key, 则是父类的, 跳过.
                if (fieldMap.containsKey(key)) {
                    continue;
                }

                if (!ignoreFieldNameList.contains(key)) {
                    fieldMap.put(key, field);
                }
            }
            PARAM_CLASS_FIELD_NAME_MAP_CACHE.put(paramClass, fieldMap);
        }

        IStorageParam iStorageParam = ReflectUtil.newInstance(paramClass.getName());

        Map<String, Field> fieldMapCopy = new HashMap<>(fieldMap);

        for (StorageSourceConfig storageSourceConfig : storageSourceConfigList) {
            String name = storageSourceConfig.getName();
            String value = storageSourceConfig.getValue();
            try {
                Field field = fieldMap.get(name);
                ReflectUtil.setFieldValue(iStorageParam, field, value);
                fieldMapCopy.remove(name);
            } catch (Exception e) {
                log.warn("存储源 {} 从数据库获取存储源参数进行初始化时为字段 {} 初始化失败, value: {}",
                        baseFileService, name, LogSanitizer.sanitizeValue(name, value), e);
            }
        }

        if (!fieldMapCopy.isEmpty()) {
            List<StorageSourceParamDef> storageSourceParamList = StorageSourceSupport.getStorageSourceParamList(baseFileService);
            Map<String, StorageSourceParamDef> storageSourceParamDefMap = storageSourceParamList.stream()
                    .collect(Collectors.toMap(StorageSourceParamDef::getKey, Function.identity()));

            // 如果还有字段没有填充值, 则使用默认值填充.
            for (Map.Entry<String, Field> entry : fieldMapCopy.entrySet()) {
                Field field = entry.getValue();
                StorageSourceParamDef storageSourceParamDef = storageSourceParamDefMap.get(entry.getKey());
                if (storageSourceParamDef == null) {
                    continue;
                }

                String defaultValue = storageSourceParamDef.getDefaultValue();
                if (StringUtils.isBlank(defaultValue)) {
                    continue;
                }
                ReflectUtil.setFieldValue(iStorageParam, field, defaultValue);
                if (log.isDebugEnabled()) {
                    log.debug("存储源 {} 数据库未设置字段 {} 值，使用默认值 {}", baseFileService, entry.getKey(), defaultValue);
                }
            }
        }

        return iStorageParam;
    }


    /**
     * 临时连接测试使用的存储源 ID 序列, 从 -1 递减, 保证并发临时建连互不干扰,
     * 且为负数永不与真实存储源 ID(正数)冲突.
     */
    private static final AtomicInteger TEMP_STORAGE_ID_SEQ = new AtomicInteger(0);


    /**
     * 生成下一个临时存储源 ID(负数), 供临时连接测试/路径浏览使用.
     *
     * @return  临时存储源 ID(负数)
     */
    public static int nextTempStorageId() {
        // 原子递减并保证恒为负数: 接近 Integer.MIN_VALUE 时复位为 -1, 既避免溢出为正与真实存储源 ID 冲突,
        // 又消除"读取-判断-复位"非原子带来的并发重复 ID
        return TEMP_STORAGE_ID_SEQ.updateAndGet(prev -> prev <= Integer.MIN_VALUE + 1 ? -1 : prev - 1);
    }


    /**
     * 判断存储源是否不支持使用未保存参数进行连接探测。
     *
     * @param   type
     *          存储源类型
     *
     * @return  是否不支持连接探测
     */
    public static boolean isConnectionProbeUnsupported(StorageTypeEnum type) {
        AbstractBaseFileService<?> service = getByStorageTypeEnum(type);
        return service instanceof RefreshTokenService rts && !rts.supportsConnectionProbe();
    }


    /**
     * 使用临时参数列出目录，不加入存储源上下文缓存；结束后销毁服务并清理临时令牌缓存。
     *
     * @param   type
     *          存储源类型
     *
     * @param   configList
     *          存储源参数 name-value 列表
     *
     * @param   path
     *          要列举的相对路径, 为空时列根目录
     *
     * @param   tempStorageId
     *          临时存储源 ID(负数, 由 {@link #nextTempStorageId()} 生成)
     *
     * @return  该路径下的文件项列表
     */
    public static List<FileItemResult> listFileWithTempConfig(StorageTypeEnum type,
            List<StorageSourceConfig> configList, String path, int tempStorageId) throws Exception {
        String folderPath = StringUtils.isEmpty(path) ? StringUtils.SLASH : path;
        return executeWithTempConfig(type, configList, tempStorageId,
                baseFileService -> baseFileService.fileListInStorageRoot(folderPath));
    }


    /**
     * 使用临时参数初始化存储源并执行指定操作，完成后立即销毁，不进入运行时缓存.
     *
     * @param   type
     *          存储源类型
     * @param   configList
     *          存储源参数 name-value 列表
     * @param   tempStorageId
     *          临时存储源 ID
     * @param   action
     *          要执行的临时存储源操作
     * @param   <T>
     *          操作结果类型
     * @return  操作结果
     */
    public static <T> T executeWithTempConfig(StorageTypeEnum type, List<StorageSourceConfig> configList,
            int tempStorageId, TempStorageAction<T> action) throws Exception {
        AbstractBaseFileService<IStorageParam> baseFileService = getInitStorageBeanByStorageType(type);
        if (baseFileService == null) {
            throw new InvalidStorageSourceBizException((Integer) null);
        }

        IStorageParam initParam = getInitParam(baseFileService, configList);
        try (StorageContextFlag.Scope ignored = StorageContextFlag.CONNECTION_PROBE.enter()) {
            baseFileService.init("__temp_connection_test__", tempStorageId, initParam);
            return action.execute(baseFileService);
        } finally {
            try {
                baseFileService.destroy();
            } catch (Exception e) {
                log.warn("临时存储源 Service 销毁失败, tempStorageId: {}", tempStorageId, e);
            }
            // 清除临时连接可能写入的 Token 缓存。
            RefreshTokenCacheBO.removeRefreshTokenInfo(tempStorageId);
        }
    }

    /**
     * 销毁指定存储源的 Service.
     *
     * @param   storageSource
     *          存储源类
     */
    public static void destroy(StorageSource storageSource) {
        Integer id = storageSource.getId();
        String key = storageSource.getKey();
        log.info("清理存储源上下文对象, storageId: {}, storageKey: {}", id, key);
        AbstractBaseFileService<IStorageParam> abstractBaseFileService = DRIVES_SERVICE_MAP.remove(id);
        if (abstractBaseFileService != null) {
            abstractBaseFileService.destroy();
        }

        STORAGE_KEY_ID_MAP.remove(key);

        // 清理 token 缓存
        RefreshTokenCacheBO.removeRefreshTokenInfo(id);

        // 清理初始化状态缓存
        InitializationInfoBO.removeInitializationInfo(id);
    }


}