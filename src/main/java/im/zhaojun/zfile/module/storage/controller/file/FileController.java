package im.zhaojun.zfile.module.storage.controller.file;

import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.annotation.ProLicenseGuard;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.user.service.UserService;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import im.zhaojun.zfile.module.storage.convert.StorageSourceConvert;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.request.base.FileItemRequest;
import im.zhaojun.zfile.module.storage.model.request.base.FileListRequest;
import im.zhaojun.zfile.module.storage.model.result.FileInfoResult;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.model.result.StorageSourceResult;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.service.query.FileQueryAppService;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseItemAppRequest;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseItemCoreResult;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseListAppRequest;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseListCoreResult;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseSceneTypeEnum;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 文件列表相关接口, 如展示存储源列表, 展示文件列表, 搜索文件列表等.
 *
 * @author zhaojun
 */
@Tag(name = "文件列表模块")
@ApiSort(2)
@RequestMapping("/api/storage")
@RestController
public class FileController {

    @Resource
    private StorageSourceService storageSourceService;

    @Resource
    private StorageSourceConvert storageSourceConvert;

    @Resource
    private FileQueryAppService fileQueryAppService;

    @Resource
    private UserService userService;


    @ApiOperationSupport(order = 1)
    @Operation(summary = "获取存储源列表", description = "获取所有已启用的存储源, 并且按照后台顺序排序")
    @GetMapping("/list")
    @ProLicenseGuard
    public AjaxJson<List<StorageSourceResult>> storageList() {
        Integer currentUserId = ZFileAuthUtil.getCurrentUserId();
        List<StorageSource> storageList = storageSourceService.findAllEnableOrderByOrderNum(currentUserId);
        List<StorageSourceResult> storageSourceResultList =
                storageSourceConvert.entityToResultList(storageList);
        if (!userService.isAdmin(currentUserId)) {
            storageSourceResultList.forEach(storageSourceResult -> storageSourceResult.setId(null));
        }
        return AjaxJson.getSuccessData(storageSourceResultList);
    }


    @ApiOperationSupport(order = 2)
    @Operation(summary = "获取文件列表", description = "获取某个存储源下, 指定路径的文件&文件夹列表")
    @PostMapping("/files")
    public AjaxJson<FileInfoResult> list(@Valid @RequestBody FileListRequest fileListRequest) throws Exception {
        BrowseListCoreResult browseListCoreResult = fileQueryAppService.list(BrowseListAppRequest.builder()
                .sceneType(BrowseSceneTypeEnum.NORMAL)
                .storageKey(fileListRequest.getStorageKey())
                .path(fileListRequest.getPath())
                .folderPassword(fileListRequest.getPassword())
                .foldersOnly(fileListRequest.isFoldersOnly())
                .deferUrls(fileListRequest.isDeferUrls())
                .urlNames(fileListRequest.getUrlNames())
                .orderBy(fileListRequest.getOrderBy())
                .orderDirection(fileListRequest.getOrderDirection())
                .rewriteFileUrl(true)
                .build());
        return AjaxJson.getSuccessData(new FileInfoResult(browseListCoreResult.getFiles(),
                browseListCoreResult.getPasswordPattern(), browseListCoreResult.getCacheInfo(),
                browseListCoreResult.isDeferredUrls()));
    }


    @ApiOperationSupport(order = 3)
    @Operation(summary = "获取单个文件信息", description = "获取某个存储源下, 单个文件的信息")
    @PostMapping("/file/item")
    public AjaxJson<FileItemResult> fileItem(@Valid @RequestBody FileItemRequest fileItemRequest) throws Exception {
        BrowseItemCoreResult browseItemCoreResult = fileQueryAppService.getItem(BrowseItemAppRequest.builder()
                .sceneType(BrowseSceneTypeEnum.NORMAL)
                .storageKey(fileItemRequest.getStorageKey())
                .path(fileItemRequest.getPath())
                .folderPassword(fileItemRequest.getPassword())
                .verifyParentFolderPassword(true)
                .rewriteFileUrl(true)
                .build());
        return AjaxJson.getSuccessData(browseItemCoreResult.getFileItem());
    }

}