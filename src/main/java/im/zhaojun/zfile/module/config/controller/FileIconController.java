package im.zhaojun.zfile.module.config.controller;

import im.zhaojun.zfile.module.config.service.FileIconService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.Duration;

@RestController
@RequiredArgsConstructor
public class FileIconController {

    private final FileIconService fileIconService;

    @GetMapping("/api/site/file-icon/{hash:[0-9a-f]{64}}")
    public ResponseEntity<byte[]> read(@PathVariable String hash, @RequestParam(defaultValue = "false") boolean dark) {
        byte[] content = fileIconService.read(hash, dark);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("image/svg+xml"))
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
                .body(content);
    }

}