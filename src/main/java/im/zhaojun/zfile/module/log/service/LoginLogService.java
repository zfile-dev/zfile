package im.zhaojun.zfile.module.log.service;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import im.zhaojun.zfile.module.log.mapper.LoginLogMapper;
import im.zhaojun.zfile.module.log.model.entity.LoginLog;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.util.List;

@Service
public class LoginLogService {

    @Resource
    private LoginLogMapper loginLogMapper;

    @Resource
    private AuditLogService auditLogService;

    public void save(LoginLog loginLog) {
        loginLogMapper.insert(loginLog);
    }

    public Page<LoginLog> selectPage(Page<LoginLog> pages, Wrapper<LoginLog> queryWrapper) {
        return loginLogMapper.selectPage(pages, queryWrapper);
    }

    /**
     * 根据主键删除登录日志并记录审计日志.
     *
     * @param   id
     *          登录日志 ID
     * @return  实际删除数量
     */
    public int removeById(Integer id) {
        int deletedCount = loginLogMapper.deleteById(id);
        auditLogService.success(AuditLogActionEnum.LOGIN_LOG_DELETE, "LOGIN_LOG", id,
                null, "删除登录日志，共 " + deletedCount + " 条");
        return deletedCount;
    }

    /**
     * 根据主键集合批量删除登录日志并记录审计日志.
     *
     * @param   ids
     *          登录日志 ID 集合
     * @return  实际删除数量
     */
    public int removeBatchByIds(List<Integer> ids) {
        int deletedCount = loginLogMapper.deleteByIds(ids);
        auditLogService.success(AuditLogActionEnum.LOGIN_LOG_BATCH_DELETE, "LOGIN_LOG", null,
                null, "批量删除登录日志，共 " + deletedCount + " 条");
        return deletedCount;
    }

    /**
     * 根据查询条件批量删除登录日志并记录审计日志.
     *
     * @param   queryWrapper
     *          登录日志查询条件
     * @return  实际删除数量
     */
    public int deleteByQueryWrapper(Wrapper<LoginLog> queryWrapper) {
        int deletedCount = loginLogMapper.delete(queryWrapper);
        auditLogService.success(AuditLogActionEnum.LOGIN_LOG_BATCH_DELETE, "LOGIN_LOG", null,
                null, "按查询条件删除登录日志，共 " + deletedCount + " 条");
        return deletedCount;
    }

}