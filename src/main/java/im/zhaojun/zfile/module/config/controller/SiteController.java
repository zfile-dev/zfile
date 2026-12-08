package im.zhaojun.zfile.module.config.controller;

import im.zhaojun.zfile.core.config.ZFileProperties;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import im.zhaojun.zfile.module.config.convert.SystemConfigConvert;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.model.enums.GuestHomepageModeEnum;
import im.zhaojun.zfile.module.config.model.result.FrontSiteConfigResult;
import im.zhaojun.zfile.module.config.service.SiteConfigCustomizer;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.model.request.base.FileListConfigRequest;
import im.zhaojun.zfile.module.storage.model.result.StorageSourceConfigResult;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.tus.TusUploadConstant;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Objects;

/**
 * 面向前台的站点基础模块接口
 *
 * @author zhaojun
 */
@Tag(name = "站点基础模块")
@ApiSort(1)
@Slf4j
@RequestMapping("/api/site")
@RestController
@RequiredArgsConstructor
public class SiteController {

    private final ZFileProperties zFileProperties;

    private final StorageSourceService storageSourceService;

    private final SystemConfigService systemConfigService;

    private final SystemConfigConvert systemConfigConvert;

    private final SiteConfigCustomizer siteConfigCustomizer;

    @ApiOperationSupport(order = 1)
    @Operation(summary = "获取站点全局设置", description = "获取站点全局设置, 包括是否页面布局、列表尺寸、公告、配置信息")
    @GetMapping("/config/global")
    public AjaxJson<FrontSiteConfigResult> globalConfig() {
        SystemConfigDTO systemConfig = systemConfigService.getSystemConfig();

        FrontSiteConfigResult frontSiteConfigResult = systemConfigConvert.toFrontSiteConfigResult(systemConfig);
        frontSiteConfigResult.setTusUploadUri(TusUploadConstant.DEFAULT_UPLOAD_URI);

        frontSiteConfigResult.setDemoSite(zFileProperties.isDemoSite());
        if (zFileProperties.isDemoSite()) {
            frontSiteConfigResult.setShareExpireOptions(List.of(15, 30, 60));
            frontSiteConfigResult.setShareExpireDefault(60);
        }

        boolean guestUser = Objects.equals(ZFileAuthUtil.getCurrentUserId(), UserConstant.ANONYMOUS_ID);
        boolean guestEnabled = systemConfig.getGuestHomepageMode() != GuestHomepageModeEnum.DEFAULT;
        frontSiteConfigResult.setGuest(guestUser && guestEnabled);

        siteConfigCustomizer.customizeFrontSiteConfig(frontSiteConfigResult);

        return AjaxJson.getSuccessData(frontSiteConfigResult);
    }


    @ApiOperationSupport(order = 2)
    @Operation(summary = "获取存储源设置", description = "获取某个存储源的设置信息, 包括是否启用, 名称, 存储源类型, 存储源配置信息")
    @PostMapping("/config/storage")
    public AjaxJson<StorageSourceConfigResult> storageList(@Valid @RequestBody FileListConfigRequest fileListConfigRequest) {
        StorageSourceConfigResult storageSourceConfigResult = storageSourceService.getStorageConfigSource(fileListConfigRequest);
        return AjaxJson.getSuccessData(storageSourceConfigResult);
    }


    @ApiOperationSupport(order = 3)
    @Operation(summary = "获取用户存储源路径", description = "获取用户存储源路径")
    @GetMapping("/config/userRootPath/{storageKey}")
    public AjaxJson<String> getUserRootPath(@PathVariable("storageKey") String storageKey) {
        AbstractBaseFileService<?> baseFileService = StorageSourceContext.getByStorageKey(storageKey);
        if (baseFileService == null || baseFileService.getCurrentUserBasePath() == null) {
            return AjaxJson.getSuccessData("");
        }
        return AjaxJson.getSuccessData(baseFileService.getCurrentUserBasePath());
    }

}