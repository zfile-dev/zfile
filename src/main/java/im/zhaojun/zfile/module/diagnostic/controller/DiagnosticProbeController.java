package im.zhaojun.zfile.module.diagnostic.controller;

import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.module.diagnostic.service.DiagnosticProbeTokenService;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 反向访问探测端点。
 *
 * @author zhaojun
 */
@Hidden
@RestController
@RequestMapping("/api/diagnostic")
public class DiagnosticProbeController {

    @Resource
    private DiagnosticProbeTokenService diagnosticProbeTokenService;

    /**
     * 响应一次反向访问探测。
     *
     * @param   token
     *          探测令牌
     * @param   request
     *          当前请求，用于记录探测来源地址
     * @return  固定探测内容；令牌无效或已过期时返回 404
     */
    @GetMapping(value = "/probe/{token}", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> probe(@PathVariable String token, HttpServletRequest request) {
        if (!diagnosticProbeTokenService.consume(token, ClientIpUtils.getClientIp(request))) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_PLAIN)
                .cacheControl(CacheControl.noStore())
                .body(DiagnosticProbeTokenService.PROBE_CONTENT);
    }

}