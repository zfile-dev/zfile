package im.zhaojun.zfile.module.update.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.update.model.UpdateCheckResult;
import im.zhaojun.zfile.module.update.service.UpdateCheckService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 更新检测控制器.
 *
 * @author zhaojun
 */
@Tag(name = "更新检测模块")
@ApiSort(100)
@RestController
@RequiredArgsConstructor
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/update")
public class UpdateCheckController {

    private final UpdateCheckService updateCheckService;

    /**
     * 检测新版本并返回结构化更新内容.
     *
     * @return  更新检测结果
     */
    @Operation(summary = "检测新版本", description = "从 ZFile 文档站读取更新元数据，比较当前后端版本并返回更新内容")
    @GetMapping("/check")
    public AjaxJson<UpdateCheckResult> checkUpdate() {
        return AjaxJson.getSuccessData(updateCheckService.checkUpdate());
    }

}