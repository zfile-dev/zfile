package im.zhaojun.zfile.module.user.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import tools.jackson.databind.JsonNode;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import im.zhaojun.zfile.module.user.model.request.BatchSaveUserPreferenceRequest;
import im.zhaojun.zfile.module.user.service.UserPreferenceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 用户个人偏好接口。
 *
 * @author zhaojun
 */
@Slf4j
@Tag(name = "用户个人偏好接口")
@ApiSort(9)
@RestController
@RequestMapping("/user/preference")
@SaCheckLogin
public class UserPreferenceController {

    @Resource
    private UserPreferenceService userPreferenceService;

    @ApiOperationSupport(order = 0)
    @Operation(summary = "获取当前用户个人偏好")
    @GetMapping("/list")
    public AjaxJson<Map<String, JsonNode>> list() {
        Integer userId = ZFileAuthUtil.getCurrentUserId();
        return AjaxJson.getSuccessData(userPreferenceService.listByUserId(userId));
    }

    @ApiOperationSupport(order = 2)
    @Operation(summary = "批量保存当前用户个人偏好")
    @PostMapping("/batch")
    @DemoDisable
    public AjaxJson<Void> batchSave(@Valid @RequestBody BatchSaveUserPreferenceRequest request) {
        Integer userId = ZFileAuthUtil.getCurrentUserId();
        userPreferenceService.batchSave(userId, request.getPreferences());
        return AjaxJson.getSuccess();
    }

}