package im.zhaojun.zfile.module.config.service;

import cn.hutool.core.convert.Convert;
import cn.hutool.core.util.EnumUtil;
import cn.hutool.core.util.ObjUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.util.ClassUtils;
import im.zhaojun.zfile.core.util.EnumConvertUtils;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.config.annotation.JSONStringParse;
import im.zhaojun.zfile.module.config.event.SystemConfigChange;
import im.zhaojun.zfile.module.config.mapper.SystemConfigMapper;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.model.entity.SystemConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.lang.reflect.Field;
import java.util.*;

/**
 * 系统配置加载与变更解析组件。
 *
 * @author zhaojun
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SystemConfigLoader {

    private static final String SERIAL_VERSION_UID_FIELD_NAME = "serialVersionUID";

    private static final Set<String> REQUIRED_SESSION_FIELDS = Set.of("sessionExpireOptions", "sessionExpireDefault");

    private final SystemConfigMapper systemConfigMapper;

    private final Class<SystemConfigDTO> systemConfigClazz = SystemConfigDTO.class;

    private final Map<String, ConfigFieldMeta> systemConfigFieldMap = initSystemConfigFieldMap();

    private Map<String, ConfigFieldMeta> initSystemConfigFieldMap() {
        Field[] fields = systemConfigClazz.getDeclaredFields();
        Map<String, ConfigFieldMeta> fieldMap = new HashMap<>(fields.length * 2);
        for (Field field : fields) {
            String name = field.getName();
            if (SERIAL_VERSION_UID_FIELD_NAME.equals(name)) {
                continue;
            }
            fieldMap.put(name, buildFieldMeta(name, field));
        }
        return Collections.unmodifiableMap(fieldMap);
    }

    private ConfigFieldMeta buildFieldMeta(String name, Field field) {
        field.setAccessible(true);

        Class<?> fieldType = field.getType();
        boolean jsonField = field.isAnnotationPresent(JSONStringParse.class);
        boolean collectionJsonField = jsonField && Collection.class.isAssignableFrom(fieldType);
        Class<?> genericType = collectionJsonField ? ClassUtils.getGenericType(field) : null;

        return new ConfigFieldMeta(name, field, fieldType, EnumUtil.isEnum(fieldType),
                jsonField, collectionJsonField, genericType);
    }

    /**
     * 从数据库加载完整系统配置 DTO。
     *
     * @return  系统配置 DTO
     */
    public SystemConfigDTO loadSystemConfig() {
        SystemConfigDTO systemConfigDTO = new SystemConfigDTO();
        List<SystemConfig> systemConfigList = systemConfigMapper.findAll();

        for (SystemConfig systemConfig : systemConfigList) {
            String key = systemConfig.getName();
            ConfigFieldMeta fieldMeta = systemConfigFieldMap.get(key);
            // 迁移脚本两个版本共用，开源版数据库也有捐赠版配置项；部分配置项由专用服务直接读写，或已退役但仍保留在表中。
            // DTO 中没有对应字段属于正常情况。
            if (fieldMeta == null) {
                log.debug("从数据库加载字段填充到 DTO 时，未找到对应字段: {}", key);
                continue;
            }

            try {
                applyConfigValue(systemConfigDTO, systemConfig, fieldMeta);
            } catch (IllegalAccessException | RuntimeException e) {
                log.error("从数据库加载字段填充到 DTO 失败, key: {}, value: {}",
                        key, LogSanitizer.sanitizeValue(key, systemConfig.getValue()), e);
                if (REQUIRED_SESSION_FIELDS.contains(key)) {
                    throw new IllegalStateException("会话有效期配置读取失败: " + key, e);
                }
            }
        }

        return systemConfigDTO;
    }

    /**
     * 从数据库加载系统配置 Map，key 为配置项名称。
     *
     * @return  系统配置 Map
     */
    public Map<String, SystemConfig> loadSystemConfigMap() {
        List<SystemConfig> systemConfigList = systemConfigMapper.findAll();
        Map<String, SystemConfig> result = new HashMap<>(systemConfigList.size() * 2);

        for (SystemConfig systemConfig : systemConfigList) {
            String key = systemConfig.getName();
            if (key == null) {
                log.warn("加载系统配置 Map 时发现 name 为空的记录, id: {}", systemConfig.getId());
                continue;
            }

            SystemConfig previous = result.put(key, systemConfig);
            if (previous != null) {
                log.warn("加载系统配置 Map 时发现重复字段，后者将覆盖前者: {}", key);
            }
        }

        return result;
    }

    /**
     * 提取 DTO 中需要落库的配置变更；null 字段视为未参与更新，序列化后与数据库值相同的字段不产生变更项。
     *
     * @param   systemConfigDTO
     *          目标系统配置 DTO
     *
     * @param   systemConfigMapInDb
     *          当前数据库中的系统配置 Map
     *
     * @return  变更项列表
     */
    public List<SystemConfigChange> buildChanges(SystemConfigDTO systemConfigDTO, Map<String, SystemConfig> systemConfigMapInDb) {
        List<SystemConfigChange> changes = new ArrayList<>(systemConfigFieldMap.size());

        for (ConfigFieldMeta fieldMeta : systemConfigFieldMap.values()) {
            String key = fieldMeta.name();

            Object val;
            try {
                val = fieldMeta.field().get(systemConfigDTO);
            } catch (IllegalAccessException e) {
                log.error("读取系统配置字段失败: {}", key, e);
                throw new SystemException(ErrorCode.SYSTEM_ERROR.getCode(), "读取系统配置字段失败: " + key, e);
            }
            if (val == null) {
                continue;
            }

            SystemConfig originalSystemConfig = systemConfigMapInDb.get(key);
            if (originalSystemConfig == null) {
                log.error("系统配置表缺少待保存字段: {}", key);
                throw new SystemException(ErrorCode.SYSTEM_ERROR.getCode(), "系统配置表缺少待保存字段: " + key);
            }

            String newValStr;
            try {
                newValStr = serializeFieldValue(fieldMeta, val);
            } catch (RuntimeException e) {
                log.error("序列化系统配置字段失败: {}", key, e);
                throw new SystemException(ErrorCode.SYSTEM_ERROR.getCode(), "序列化系统配置字段失败: " + key, e);
            }
            if (newValStr == null) {
                log.error("序列化系统配置字段结果为空: {}", key);
                throw new SystemException(ErrorCode.SYSTEM_ERROR.getCode(), "序列化系统配置字段结果为空: " + key);
            }
            if (ObjUtil.equals(originalSystemConfig.getValue(), newValStr)) {
                continue;
            }

            changes.add(new SystemConfigChange(originalSystemConfig, buildNewSystemConfig(originalSystemConfig, newValStr)));
        }

        return changes;
    }

    private void applyConfigValue(SystemConfigDTO systemConfigDTO, SystemConfig systemConfig, ConfigFieldMeta fieldMeta)
            throws IllegalAccessException {
        Object convertVal = deserializeFieldValue(fieldMeta, systemConfig.getValue());
        fieldMeta.field().set(systemConfigDTO, convertVal);
    }

    private Object deserializeFieldValue(ConfigFieldMeta fieldMeta, String value) {
        if (fieldMeta.enumField()) {
            Object enumValue = EnumConvertUtils.convertStrToEnum(fieldMeta.fieldType(), value);
            if (enumValue == null && value != null && !value.isEmpty()) {
                log.warn("从数据库加载字段填充到 DTO 时，未找到枚举字段 {} 的对应值: {}", fieldMeta.name(), value);
            }
            return enumValue;
        }
        if (fieldMeta.collectionJsonField()) {
            return JsonUtil.parseArray(value, fieldMeta.genericType());
        }
        if (fieldMeta.jsonField()) {
            return JsonUtil.parseObject(value, fieldMeta.fieldType());
        }
        return Convert.convert(fieldMeta.fieldType(), value);
    }

    private String serializeFieldValue(ConfigFieldMeta fieldMeta, Object val) {
        if (fieldMeta.enumField()) {
            return EnumConvertUtils.convertEnumToStr((Enum<?>) val);
        }
        if (fieldMeta.jsonField()) {
            return JsonUtil.toJson(val);
        }
        return Convert.toStr(val);
    }

    private SystemConfig buildNewSystemConfig(SystemConfig originalSystemConfig, String newValStr) {
        SystemConfig newSystemConfig = new SystemConfig();
        newSystemConfig.setId(originalSystemConfig.getId());
        newSystemConfig.setName(originalSystemConfig.getName());
        newSystemConfig.setValue(newValStr);
        newSystemConfig.setTitle(originalSystemConfig.getTitle());
        return newSystemConfig;
    }

    private record ConfigFieldMeta(
            String name,
            Field field,
            Class<?> fieldType,
            boolean enumField,
            boolean jsonField,
            boolean collectionJsonField,
            Class<?> genericType
    ) {
    }

}