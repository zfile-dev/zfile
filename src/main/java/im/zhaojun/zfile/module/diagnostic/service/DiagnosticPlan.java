package im.zhaojun.zfile.module.diagnostic.service;

import im.zhaojun.zfile.module.diagnostic.model.result.DiagnosticItemResult;

import java.util.List;
import java.util.function.Supplier;

/**
 * 一次系统诊断的执行计划。
 *
 * <p>诊断项在计划阶段就全部确定，任务创建时即可把完整清单返回给前端占位渲染，探针结束后再逐项填充结论。</p>
 *
 * @param   effectiveBackendAddress
 *          本次诊断实际用于生成回调和代理下载链接的 ZFile 后端地址
 * @param   browserOrigin
 *          管理员浏览器当前访问来源
 * @param   probes
 *          按展示顺序排列的探针清单
 *
 * @author zhaojun
 */
public record DiagnosticPlan(String effectiveBackendAddress, String browserOrigin, List<Probe> probes) {

    /**
     * 单个诊断探针。
     *
     * @param   key
     *          稳定诊断项标识
     * @param   category
     *          诊断分类
     * @param   name
     *          诊断项名称
     * @param   action
     *          探针执行逻辑，自行捕获业务异常并返回脱敏结果；结果的标识、分类和名称由
     *          {@link SystemDiagnosticService#execute} 按本探针填入
     */
    public record Probe(String key, String category, String name, Supplier<DiagnosticItemResult> action) {
    }

}