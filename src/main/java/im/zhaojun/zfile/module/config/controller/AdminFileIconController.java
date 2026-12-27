package im.zhaojun.zfile.module.config.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.config.service.FileIconService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.Map;
import java.util.Set;

@RestController
@SaCheckLogin
@SaCheckRole("admin")
@RequiredArgsConstructor
public class AdminFileIconController {

    private final FileIconService fileIconService;

    @DemoDisable
    @PostMapping(value = "/api/admin/file-icon/upload", consumes = "image/svg+xml")
    public AjaxJson<String> upload(HttpServletRequest request) throws IOException {
        return AjaxJson.getSuccessData(fileIconService.upload(request.getInputStream()));
    }

    @PostMapping("/api/admin/file-icon/sizes")
    public AjaxJson<Map<String, Integer>> sizes(
            @RequestBody @Size(max = 600) Set<@Pattern(regexp = "[a-f0-9]{64}") String> hashes) {
        return AjaxJson.getSuccessData(fileIconService.sizes(hashes));
    }

}