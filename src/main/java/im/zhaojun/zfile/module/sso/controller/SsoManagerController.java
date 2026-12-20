package im.zhaojun.zfile.module.sso.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.sso.model.entity.SsoConfig;
import im.zhaojun.zfile.module.sso.model.request.CheckProviderDuplicateRequest;
import im.zhaojun.zfile.module.sso.model.request.SsoConfigOrderRequest;
import im.zhaojun.zfile.module.sso.model.request.SsoTestExchangeRequest;
import im.zhaojun.zfile.module.sso.model.response.OidcDiscoveryResponse;
import im.zhaojun.zfile.module.sso.model.response.SsoTestResult;
import im.zhaojun.zfile.module.sso.service.OidcDiscoveryService;
import im.zhaojun.zfile.module.sso.service.SsoCommandService;
import im.zhaojun.zfile.module.sso.service.SsoQueryService;
import im.zhaojun.zfile.module.sso.service.SsoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.Collection;
import java.util.List;

/**
 * 单点登录管理接口
 *
 * @author OnEvent
 */
@Slf4j
@Tag(name = "单点登录管理接口")
@RestController
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/sso")
@RequiredArgsConstructor
class SsoManagerController {

    private final SsoService ssoService;

    private final SsoQueryService ssoQueryService;

    private final SsoCommandService ssoCommandService;

    private final OidcDiscoveryService oidcDiscoveryService;

    public record LoginOption(Integer id, String name, boolean enabled) {

    }

    @GetMapping("/login-options")
    @Operation(summary = "登录策略可选择的单点登录应用")
    public AjaxJson<List<LoginOption>> loginOptions() {
        return AjaxJson.getSuccessData(ssoQueryService.list().stream()
                .map(app -> new LoginOption(app.getId(), app.getName(),
                        Boolean.TRUE.equals(app.getEnabled()) && Boolean.TRUE.equals(app.getIdentityConfigConfirmed())))
                .toList());
    }

    /**
     * 查询全部 SSO 服务商配置。
     *
     * @return  SSO 服务商配置列表
     */
    @GetMapping("/providers")
    @Operation(summary = "SSO 服务商列表")
    public AjaxJson<Collection<SsoConfig>> list() {
        List<SsoConfig> ssoConfigList = ssoQueryService.list();
        return AjaxJson.getSuccessData(ssoConfigList);
    }

    /**
     * 新增或更新 SSO 服务商配置。
     *
     * @param   ssoConfig
     *          SSO 服务商配置
     * @return  保存后的配置
     */
    @PostMapping("/provider")
    @Operation(summary = "保存 SSO 服务商")
    @DemoDisable
    public AjaxJson<SsoConfig> saveOrUpdateProvider(@RequestBody @Valid SsoConfig ssoConfig) {
        return AjaxJson.getSuccessData(ssoCommandService.saveOrUpdate(ssoConfig));
    }

    /**
     * 更新 SSO 登录方式排序。
     *
     * @param   request
     *          SSO 登录方式排序请求
     * @return  操作结果
     */
    @PostMapping("/providers/order")
    @Operation(summary = "更新 SSO 登录方式排序")
    @DemoDisable
    public AjaxJson<Void> updateOrder(@RequestBody @Valid SsoConfigOrderRequest request) {
        ssoCommandService.updateOrder(request.getIds());
        return AjaxJson.getSuccess();
    }

    /**
     * 删除 SSO 服务商配置。
     *
     * @param   id
     *          SSO 配置 ID
     * @return  操作结果
     */
    @DeleteMapping("/provider/{id}")
    @Operation(summary = "删除 SSO 服务商")
    @DemoDisable
    public AjaxJson<Void> deleteProvider(@PathVariable Integer id) {
        ssoCommandService.deleteProvider(id);
        return AjaxJson.getSuccess();
    }

    /**
     * 检查服务商标识是否重复。
     *
     * @param   request
     *          重复检查参数
     * @return  是否重复
     */
    @GetMapping("/provider/checkDuplicate")
    @Operation(summary = "检查服务商简称是否重复")
    public AjaxJson<Boolean> checkDuplicate(@ModelAttribute CheckProviderDuplicateRequest request) {
        Integer id = request.getId();
        String provider = request.getProvider();
        return AjaxJson.getSuccessData(ssoCommandService.checkDuplicateProvider(id, provider));
    }

    /**
     * 读取 OIDC Discovery 文档。
     *
     * @param   url
     *          Discovery 地址
     * @return  OIDC 必要端点
     */
    @GetMapping("/discovery")
    @DemoDisable
    @Operation(summary = "读取 OIDC Discovery 文档")
    public AjaxJson<OidcDiscoveryResponse> discovery(@RequestParam("url") String url) {
        return AjaxJson.getSuccessData(oidcDiscoveryService.discover(url));
    }

    @GetMapping("/provider/{id}/test")
    @Operation(summary = "测试 SSO 登录")
    public AjaxJson<String> testLogin(@PathVariable("id") Integer id) {
        return AjaxJson.getSuccessData(ssoService.startTestLogin(id));
    }

    @PostMapping("/test/exchange")
    @Operation(summary = "兑换 SSO 测试结果")
    public AjaxJson<SsoTestResult> exchangeTest(@Valid @RequestBody SsoTestExchangeRequest request) {
        return AjaxJson.getSuccessData(ssoService.exchangeTestResult(request.getCode()));
    }

}