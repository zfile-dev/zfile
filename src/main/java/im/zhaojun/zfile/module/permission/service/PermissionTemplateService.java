package im.zhaojun.zfile.module.permission.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.permission.mapper.PermissionTemplateMapper;
import im.zhaojun.zfile.module.permission.model.entity.PermissionTemplate;
import im.zhaojun.zfile.module.permission.model.request.SavePermissionTemplateRequest;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 权限模板服务, 负责查询缓存、写入与缓存失效。
 *
 * @author zhaojun
 */
@Slf4j
@Service
@CacheConfig(cacheNames = "permissionTemplate")
public class PermissionTemplateService {

    @Resource
    private PermissionTemplateMapper permissionTemplateMapper;

    @Resource
    private AuditLogService auditLogService;

    /**
     * 查询全部权限模板, 按 ID 升序。
     *
     * @return  权限模板列表
     */
    @Cacheable(key = "'list'")
    public List<PermissionTemplate> list() {
        return permissionTemplateMapper.selectList(
                Wrappers.<PermissionTemplate>lambdaQuery().orderByAsc(PermissionTemplate::getId));
    }

    public PermissionTemplate requireTemplate(Integer id) {
        PermissionTemplate template = permissionTemplateMapper.selectById(id);
        if (template == null) {
            throw new BizException(ErrorCode.BIZ_PERMISSION_TEMPLATE_NOT_FOUND);
        }
        return template;
    }

    /**
     * 新增或编辑权限模板。
     *
     * @param   request
     *          保存请求
     *
     * @return  保存后的模板 ID
     */
    @CacheEvict(allEntries = true)
    public Integer save(SavePermissionTemplateRequest request) {
        validate(request);

        PermissionTemplate template = new PermissionTemplate();
        template.setName(request.getName());
        template.setPermissions(request.getPermissions());

        if (request.getId() == null) {
            permissionTemplateMapper.insert(template);
            auditLogService.success(AuditLogActionEnum.PERMISSION_TEMPLATE_CREATE, "PERMISSION_TEMPLATE",
                    template.getId(), template.getName(), "创建权限模板", buildAuditDetail(null, template));
            log.info("新增权限模板, id={}, name={}, permissionSize={}",
                    template.getId(), template.getName(), template.getPermissions().size());
            return template.getId();
        }

        PermissionTemplate old = requireTemplate(request.getId());
        template.setId(request.getId());
        permissionTemplateMapper.updateById(template);
        auditLogService.success(AuditLogActionEnum.PERMISSION_TEMPLATE_UPDATE, "PERMISSION_TEMPLATE",
                template.getId(), template.getName(), "更新权限模板", buildAuditDetail(old, template));
        log.info("编辑权限模板, id={}, name={}, permissionSize={}",
                template.getId(), template.getName(), template.getPermissions().size());
        return template.getId();
    }

    /**
     * 删除权限模板。
     *
     * @param   id
     *          模板 ID
     */
    @CacheEvict(allEntries = true)
    public void delete(Integer id) {
        PermissionTemplate template = requireTemplate(id);
        permissionTemplateMapper.deleteById(id);
        auditLogService.success(AuditLogActionEnum.PERMISSION_TEMPLATE_DELETE, "PERMISSION_TEMPLATE",
                id, template.getName(), "删除权限模板", buildAuditDetail(template, null));
        log.info("删除权限模板, id={}, name={}", id, template.getName());
    }

    /**
     * 校验保存参数, 不合法直接抛出 {@link ErrorCode#BIZ_PERMISSION_TEMPLATE_PARAM_INVALID}。
     *
     * @param   request
     *          保存请求
     */
    private void validate(SavePermissionTemplateRequest request) {
        if (StringUtils.isBlank(request.getName())) {
            throw new BizException(ErrorCode.BIZ_PERMISSION_TEMPLATE_PARAM_INVALID, "模板名称不能为空");
        }
        if (request.getPermissions() == null) {
            throw new BizException(ErrorCode.BIZ_PERMISSION_TEMPLATE_PARAM_INVALID, "权限集合不能为空");
        }
    }

    private Map<String, Object> buildAuditDetail(PermissionTemplate oldTemplate,
                                                 PermissionTemplate newTemplate) {
        List<Map<String, Object>> changes = new ArrayList<>();
        AuditValueFormatter.addChange(changes, "name", value(oldTemplate, PermissionTemplate::getName),
                value(newTemplate, PermissionTemplate::getName));
        AuditValueFormatter.addChange(changes, "permissions",
                value(oldTemplate, PermissionTemplate::getPermissions),
                value(newTemplate, PermissionTemplate::getPermissions));
        return AuditValueFormatter.buildChangeDetail(changes);
    }

    private <T> T value(PermissionTemplate template,
                        java.util.function.Function<PermissionTemplate, T> getter) {
        return template == null ? null : getter.apply(template);
    }

}