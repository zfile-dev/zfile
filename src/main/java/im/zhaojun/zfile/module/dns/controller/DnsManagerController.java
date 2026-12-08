package im.zhaojun.zfile.module.dns.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.dns.request.DnsTestRequest;
import im.zhaojun.zfile.module.dns.request.UpdateDnsNotifyRequest;
import im.zhaojun.zfile.module.dns.request.UpdateDnsSettingRequest;
import im.zhaojun.zfile.module.dns.result.DnsCheckResult;
import im.zhaojun.zfile.module.dns.result.DnsStatusResult;
import im.zhaojun.zfile.module.dns.service.DnsManagementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * @author zhaojun
 */
@Slf4j
@Tag(name = "系统DNS管理")
@ApiSort(10)
@RestController
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin")
public class DnsManagerController {

    @Resource
    private DnsManagementService dnsManagementService;

    @ApiOperationSupport(order = 10)
    @Operation(summary = "获取当前 DNS 状态")
    @GetMapping("/config/dns")
    public AjaxJson<DnsStatusResult> getDnsStatus() {
        return AjaxJson.getSuccessData(dnsManagementService.getDnsStatus());
    }

    @ApiOperationSupport(order = 11)
    @Operation(summary = "获取系统 DNS 列表")
    @GetMapping("/config/dns/system-servers")
    public AjaxJson<List<String>> getSystemDnsServers() {
        return AjaxJson.getSuccessData(dnsManagementService.getSystemDnsServers());
    }

    @ApiOperationSupport(order = 12)
    @Operation(summary = "在线测试 DNS")
    @PostMapping("/config/dns/test")
    public AjaxJson<DnsCheckResult> testDns(@Valid @RequestBody DnsTestRequest request) {
        return AjaxJson.getSuccessData(dnsManagementService.testDns(request));
    }

    @ApiOperationSupport(order = 13)
    @Operation(summary = "保存 DNS 设置")
    @PutMapping("/config/dns")
    @DemoDisable
    public AjaxJson<DnsStatusResult> updateDnsSetting(@Valid @RequestBody UpdateDnsSettingRequest request) {
        return AjaxJson.getSuccessData(dnsManagementService.updateDnsSetting(request));
    }

    @ApiOperationSupport(order = 14)
    @Operation(summary = "设置 DNS 登录提醒开关")
    @PutMapping("/config/dns/notify")
    @DemoDisable
    public AjaxJson<DnsStatusResult> updateDnsNotify(@Valid @RequestBody UpdateDnsNotifyRequest request) {
        return AjaxJson.getSuccessData(dnsManagementService.updateLoginNotifyDisabled(request.getDisabled()));
    }

}