package im.zhaojun.zfile.module.onlyoffice.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.onlyoffice.model.request.OnlyOfficeConfigTestRequest;
import im.zhaojun.zfile.module.onlyoffice.model.result.OnlyOfficeConfigTestResult;
import im.zhaojun.zfile.module.onlyoffice.service.OnlyOfficeConfigTestService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * OnlyOffice 管理接口。
 *
 * <p>仅管理员可访问；类级注解与 {@code /api/admin/**} 拦截器为两层独立校验。</p>
 *
 * @author zhaojun
 */
@Tag(name = "OnlyOffice 管理接口")
@RestController
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/onlyoffice")
public class OnlyOfficeAdminController {

    @Resource
    private OnlyOfficeConfigTestService onlyOfficeConfigTestService;

    @ApiOperationSupport(order = 1)
    @Operation(summary = "测试 OnlyOffice 配置",
            description = "校验 OnlyOffice 服务地址连通性与 Secret 是否匹配(healthcheck + CommandService version 命令)。")
    @PostMapping("/test")
    @DemoDisable
    public AjaxJson<OnlyOfficeConfigTestResult> test(@RequestBody OnlyOfficeConfigTestRequest request) {
        OnlyOfficeConfigTestResult result = onlyOfficeConfigTestService.test(
                request.getOnlyOfficeUrl(), request.getOnlyOfficeSecret());
        return AjaxJson.getSuccessData(result);
    }

}