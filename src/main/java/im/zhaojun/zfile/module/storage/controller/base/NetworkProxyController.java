package im.zhaojun.zfile.module.storage.controller.base;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.storage.model.request.admin.NetworkProxyCheckRequest;
import im.zhaojun.zfile.module.storage.model.request.admin.SaveNetworkProxyRequest;
import im.zhaojun.zfile.module.storage.model.request.admin.UpdateNetworkProxyTestConfigRequest;
import im.zhaojun.zfile.module.storage.model.result.NetworkProxyResult;
import im.zhaojun.zfile.module.storage.model.result.NetworkProxyTestConfigResult;
import im.zhaojun.zfile.module.storage.model.result.ProxyTestResult;
import im.zhaojun.zfile.module.storage.service.NetworkProxyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 网络出站代理管理接口。
 *
 * @author zhaojun
 */
@Tag(name = "存储源模块-网络代理池")
@ApiSort(5)
@RestController
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/proxy")
public class NetworkProxyController {

    @Resource
    private NetworkProxyService networkProxyService;

    @ApiOperationSupport(order = 1)
    @Operation(summary = "获取代理池列表", description = "获取所有网络出站代理, 不含健康 / 延迟信息(由前端异步逐行回填)")
    @GetMapping("/list")
    public AjaxJson<List<NetworkProxyResult>> list() {
        return AjaxJson.getSuccessData(networkProxyService.list());
    }


    @ApiOperationSupport(order = 2)
    @Operation(summary = "新增 / 编辑代理", description = "按 id 是否存在区分新增或编辑")
    @PostMapping("/save")
    @DemoDisable
    public AjaxJson<Integer> save(@RequestBody SaveNetworkProxyRequest request) {
        return AjaxJson.getSuccessData(networkProxyService.save(request));
    }


    @ApiOperationSupport(order = 3)
    @Operation(summary = "删除代理", description = "删除前反查是否被存储源引用, 被引用则拒绝并提示引用方")
    @Parameter(in = ParameterIn.PATH, name = "id", description = "代理 id", required = true, schema = @Schema(type = "integer"))
    @DeleteMapping("/{id}")
    @DemoDisable
    public AjaxJson<Void> delete(@PathVariable Integer id) {
        networkProxyService.delete(id);
        return AjaxJson.getSuccess();
    }


    @ApiOperationSupport(order = 4)
    @Operation(summary = "监控检查代理连通性", description = "按 proxyId 或直接参数 + 可选 targetUrl 探测代理是否连通, 返回健康 / 状态码 / 延迟")
    @PostMapping("/check")
    @DemoDisable
    public AjaxJson<ProxyTestResult> check(@RequestBody NetworkProxyCheckRequest request) {
        return AjaxJson.getSuccessData(networkProxyService.check(request));
    }


    @ApiOperationSupport(order = 5)
    @Operation(summary = "获取代理测试配置", description = "获取持久化的代理连通性测试目标地址与超时时间")
    @GetMapping("/test-config")
    public AjaxJson<NetworkProxyTestConfigResult> getTestConfig() {
        return AjaxJson.getSuccessData(networkProxyService.getTestConfig());
    }


    @ApiOperationSupport(order = 6)
    @Operation(summary = "更新代理测试配置", description = "持久化代理连通性测试目标地址与超时时间, 留空恢复默认值")
    @PostMapping("/test-config")
    @DemoDisable
    public AjaxJson<NetworkProxyTestConfigResult> updateTestConfig(
            @RequestBody UpdateNetworkProxyTestConfigRequest request) {
        return AjaxJson.getSuccessData(networkProxyService.updateTestConfig(request));
    }

}