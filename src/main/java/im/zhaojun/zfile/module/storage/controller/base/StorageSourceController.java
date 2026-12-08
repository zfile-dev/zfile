package im.zhaojun.zfile.module.storage.controller.base;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.storage.convert.StorageSourceConvert;
import im.zhaojun.zfile.module.storage.model.bo.InitializationInfoBO;
import im.zhaojun.zfile.module.storage.model.bo.RefreshTokenCacheBO;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceAllParamDTO;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceDTO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.request.admin.CopyStorageSourceRequest;
import im.zhaojun.zfile.module.storage.model.request.admin.UpdateStorageSortRequest;
import im.zhaojun.zfile.module.storage.model.request.base.SaveStorageSourceRequest;
import im.zhaojun.zfile.module.storage.model.result.SaveStorageSourceResult;
import im.zhaojun.zfile.module.storage.model.result.StorageSourceAdminResult;
import im.zhaojun.zfile.module.storage.model.result.StorageTokenStatusResult;
import im.zhaojun.zfile.module.storage.service.StorageSourceCapabilityService;
import im.zhaojun.zfile.module.storage.service.StorageConnectionTestService;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.model.request.BrowseStoragePathRequest;
import im.zhaojun.zfile.module.storage.model.request.TestStorageConnectionRequest;
import im.zhaojun.zfile.module.storage.model.result.StoragePathItemResult;
import im.zhaojun.zfile.module.storage.model.result.TestStorageConnectionResult;
import im.zhaojun.zfile.module.storage.model.result.FilenameEncodingDetectResult;
import im.zhaojun.zfile.module.storage.model.result.WebdavCopyCapabilityResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Parameters;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 存储源基础设置模块接口
 *
 * @author zhaojun
 */
@Tag(name = "存储源模块-基础")
@ApiSort(3)
@RestController
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin")
public class StorageSourceController {

    @Resource
    private StorageSourceService storageSourceService;

    @Resource
    private StorageSourceConvert storageSourceConvert;

    @Resource
    private StorageSourceCapabilityService storageSourceCapabilityService;

    @Resource
    private StorageConnectionTestService storageConnectionTestService;

    @ApiOperationSupport(order = 1)
    @Operation(summary = "获取所有存储源列表", description ="获取所有添加的存储源列表，按照排序值由小到大排序")
    @GetMapping("/storages")
    public AjaxJson<List<StorageSourceAdminResult>> storageList() {
        List<StorageSource> list = storageSourceService.findAllOrderByOrderNum();

        List<StorageSourceAdminResult> storageSourceAdminResults = storageSourceConvert.entityToAdminResultList(list);

        for (int i = 0; i < storageSourceAdminResults.size(); i++) {
            StorageSource storageSource = list.get(i);
            StorageSourceAdminResult storageSourceAdminResult = storageSourceAdminResults.get(i);
            Integer storageId = storageSourceAdminResult.getId();

            RefreshTokenCacheBO.RefreshTokenInfo refreshTokenInfo = RefreshTokenCacheBO.getRefreshTokenInfo(storageId);
            if (refreshTokenInfo != null) {
                storageSourceAdminResult.setRefreshTokenInfo(StorageTokenStatusResult.from(refreshTokenInfo));
            }

            InitializationInfoBO initInfo = storageSourceService.getInitializationInfo(storageSource);
            storageSourceAdminResult.setInitializationInfo(initInfo);

            storageSourceAdminResult.setProxyDownloadLimitConfigurable(
                    storageSourceCapabilityService.isProxyDownloadLimitConfigurable(storageId));
            storageSourceAdminResult.setProxyUploadLimitConfigurable(
                    storageSourceCapabilityService.isProxyUploadLimitConfigurable(storageId));

            StorageSourceAllParamDTO storageParam = storageSourceService.findDTOById(storageId).getStorageSourceAllParam();
            storageSourceAdminResult.setStorageProxyLimitSpeed(storageParam.getProxyLimitSpeed());
            storageSourceAdminResult.setStorageProxyUploadLimitSpeed(storageParam.getProxyUploadLimitSpeed());
        }

        return AjaxJson.getSuccessData(storageSourceAdminResults);
    }


    @ApiOperationSupport(order = 2)
    @Operation(summary = "获取指定存储源参数", description ="获取指定存储源基本信息及其参数")
    @Parameter(in = ParameterIn.PATH, name = "storageId", description = "存储源 id", required = true, schema = @Schema(type = "integer"))
    @GetMapping("/storage/{storageId}")
    public AjaxJson<StorageSourceDTO> storageItem(@PathVariable Integer storageId) {
        StorageSourceDTO storageSourceDTO = storageSourceService.findDTOById(storageId);
        return AjaxJson.getSuccessData(storageSourceDTO);
    }


    @ApiOperationSupport(order = 3)
    @Operation(summary = "保存存储源参数", description ="保存存储源的所有参数")
    @PostMapping("/storage")
    @DemoDisable
    public AjaxJson<SaveStorageSourceResult> saveStorageItem(@RequestBody @Valid SaveStorageSourceRequest saveStorageSourceRequest) {
        SaveStorageSourceResult result = storageSourceService.saveStorageSource(saveStorageSourceRequest);
        return AjaxJson.getSuccessData(result);
    }


    @ApiOperationSupport(order = 4)
    @Operation(summary = "删除存储源", description ="删除存储源基本设置和拓展设置")
    @Parameter(in = ParameterIn.PATH, name = "storageId", description = "存储源 id", required = true, schema = @Schema(type = "integer"))
    @DeleteMapping("/storage/{storageId}")
    @DemoDisable
    public AjaxJson<Void> deleteStorageItem(@PathVariable Integer storageId) {
        storageSourceService.deleteById(storageId);
        return AjaxJson.getSuccess();
    }


    @ApiOperationSupport(order = 5)
    @Operation(summary = "启用存储源", description ="开启存储源后可在前台显示")
    @Parameter(in = ParameterIn.PATH, name = "storageId", description = "存储源 id", required = true, schema = @Schema(type = "integer"))
    @PostMapping("/storage/{storageId}/enable")
    @DemoDisable
    public AjaxJson<Void> enable(@PathVariable Integer storageId) {
        storageSourceService.enable(storageId);
        return AjaxJson.getSuccess();
    }


    @ApiOperationSupport(order = 6)
    @Operation(summary = "停止存储源", description ="停用存储源后不在前台显示")
    @Parameter(in = ParameterIn.PATH, name = "storageId", description = "存储源 id", required = true, schema = @Schema(type = "integer"))
    @PostMapping("/storage/{storageId}/disable")
    @DemoDisable
    public AjaxJson<Void> disable(@PathVariable Integer storageId) {
        storageSourceService.disable(storageId);
        return AjaxJson.getSuccess();
    }


    @ApiOperationSupport(order = 7)
    @Operation(summary = "更新存储源顺序")
    @PostMapping("/storage/sort")
    @DemoDisable
    public AjaxJson<Void> updateStorageSort(@RequestBody List<UpdateStorageSortRequest> updateStorageSortRequestList) {
        storageSourceService.updateStorageSort(updateStorageSortRequestList);
        return AjaxJson.getSuccess();
    }


    @ApiOperationSupport(order = 8)
    @Operation(summary = "校验存储源 key 是否重复")
    @Parameter(in = ParameterIn.QUERY, name = "storageKey", description = "存储源 key", required = true, schema = @Schema(type = "string"))
    @GetMapping("/storage/exist/key")
    public AjaxJson<Boolean> existKey(String storageKey) {
        boolean exist = storageSourceService.existByStorageKey(storageKey);
        return AjaxJson.getSuccessData(exist);
    }


    @ApiOperationSupport(order = 9)
    @Operation(summary = "设置是否读取 readme.md")
    @Parameters({
        @Parameter(in = ParameterIn.PATH, name = "storageId", description = "存储源 id", required = true, schema = @Schema(type = "integer")),
        @Parameter(in = ParameterIn.PATH, name = "status", description = "是否读取 readme.md", required = true, schema = @Schema(type = "boolean"))
    })
    @PostMapping("/storage/{storageId}/compatibility_readme/{status}")
    @DemoDisable
    public AjaxJson<Void> changeCompatibilityReadme(@PathVariable Integer storageId, @PathVariable Boolean status) {
        storageSourceService.changeCompatibilityReadme(storageId, status);
        return AjaxJson.getSuccess();
    }


    @ApiOperationSupport(order = 10)
    @Operation(summary = "复制存储源", description ="复制存储源配置")
    @PostMapping("/storage/copy")
    @DemoDisable
    public AjaxJson<Integer> copyStorage(@RequestBody @Valid CopyStorageSourceRequest copyStorageSourceRequest) {
        Integer id = storageSourceService.copy(copyStorageSourceRequest);
        return AjaxJson.getSuccessData(id);
    }


    @ApiOperationSupport(order = 11)
    @Operation(summary = "测试存储源连接", description = "使用尚未保存的参数临时建立连接验证连通性, 不落库")
    @PostMapping("/storage/test-connection")
    public AjaxJson<TestStorageConnectionResult> testConnection(@RequestBody TestStorageConnectionRequest request) {
        TestStorageConnectionResult result =
                storageConnectionTestService.testConnection(request.getType(), request.getStorageSourceAllParam());
        return AjaxJson.getSuccessData(result);
    }


    @ApiOperationSupport(order = 12)
    @Operation(summary = "浏览存储源路径", description = "使用尚未保存的参数临时建立连接, 列出指定路径下的文件夹供选择基础路径")
    @PostMapping("/storage/browse-path")
    public AjaxJson<List<StoragePathItemResult>> browsePath(@RequestBody BrowseStoragePathRequest request) {
        List<StoragePathItemResult> result = storageConnectionTestService.browsePath(
                request.getType(), request.getStorageSourceAllParam(), request.getPath());
        return AjaxJson.getSuccessData(result);
    }


    @ApiOperationSupport(order = 13)
    @Operation(summary = "浏览已保存存储源路径", description = "编辑已存在存储源时按 storageId 浏览, 自动刷新 OAuth token, 解决 access token 过期导致浏览失败")
    @PostMapping("/storage/{storageId}/browse-path")
    public AjaxJson<List<StoragePathItemResult>> browsePathForEdit(@PathVariable Integer storageId,
                                                                   @RequestBody BrowseStoragePathRequest request) {
        List<StoragePathItemResult> result = storageConnectionTestService.browsePathForEdit(
                storageId, request.getType(), request.getStorageSourceAllParam(), request.getPath());
        return AjaxJson.getSuccessData(result);
    }


    @ApiOperationSupport(order = 14)
    @Operation(summary = "测试已保存存储源连接", description = "编辑已存在存储源时按 storageId 测试连接, 自动刷新 OAuth token, 解决回显占位 / 过期 token 导致测试失败")
    @PostMapping("/storage/{storageId}/test-connection")
    public AjaxJson<TestStorageConnectionResult> testConnectionForEdit(@PathVariable Integer storageId,
                                                                       @RequestBody TestStorageConnectionRequest request) {
        TestStorageConnectionResult result = storageConnectionTestService.testConnectionForEdit(
                storageId, request.getType(), request.getStorageSourceAllParam());
        return AjaxJson.getSuccessData(result);
    }


    /**
     * 探测未保存 WebDAV 存储源的跨目录文件复制能力.
     *
     * @param   request
     *          存储源类型与当前表单参数
     * @return  WebDAV 文件复制能力探测结果
     */
    @ApiOperationSupport(order = 15)
    @Operation(summary = "探测 WebDAV 文件复制能力", description = "会在 WebDAV 基路径内创建并清理小型临时文件，给出建议的复制回退级别")
    @PostMapping("/storage/webdav/probe-copy-capability")
    @DemoDisable
    public AjaxJson<WebdavCopyCapabilityResult> probeWebdavCopyCapability(
            @RequestBody TestStorageConnectionRequest request) {
        WebdavCopyCapabilityResult result = storageConnectionTestService.probeWebdavCopyCapability(
                request.getType(), request.getStorageSourceAllParam());
        return AjaxJson.getSuccessData(result);
    }


    /**
     * 探测已保存 WebDAV 存储源的跨目录文件复制能力.
     *
     * @param   storageId
     *          已保存存储源 ID
     * @param   request
     *          存储源类型与当前表单参数
     * @return  WebDAV 文件复制能力探测结果
     */
    @ApiOperationSupport(order = 16)
    @Operation(summary = "探测已保存 WebDAV 文件复制能力", description = "按 storageId 处理编辑态凭据后，使用当前表单参数执行探测")
    @PostMapping("/storage/{storageId}/webdav/probe-copy-capability")
    @DemoDisable
    public AjaxJson<WebdavCopyCapabilityResult> probeWebdavCopyCapabilityForEdit(
            @PathVariable Integer storageId, @RequestBody TestStorageConnectionRequest request) {
        WebdavCopyCapabilityResult result = storageConnectionTestService.probeWebdavCopyCapabilityForEdit(
                storageId, request.getType(), request.getStorageSourceAllParam());
        return AjaxJson.getSuccessData(result);
    }

    /**
     * 检测 FTP 或 SFTP 存储源的文件名编码.
     *
     * @param   request
     *          存储源类型与当前表单参数
     * @return  文件名编码检测结果
     */
    @ApiOperationSupport(order = 17)
    @Operation(summary = "检测文件名编码", description = "使用当前表单参数连接 FTP 或 SFTP 服务器，读取基路径下文件名的原始字节，给出推荐编码和各候选编码的示例文件名")
    @PostMapping("/storage/detect-filename-encoding")
    @DemoDisable
    public AjaxJson<FilenameEncodingDetectResult> detectFilenameEncoding(@RequestBody TestStorageConnectionRequest request) {
        FilenameEncodingDetectResult result = storageConnectionTestService.detectFilenameEncoding(
                request.getType(), request.getStorageSourceAllParam());
        return AjaxJson.getSuccessData(result);
    }

}