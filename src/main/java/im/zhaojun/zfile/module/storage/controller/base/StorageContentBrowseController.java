package im.zhaojun.zfile.module.storage.controller.base;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.storage.model.request.BrowseStorageContentRequest;
import im.zhaojun.zfile.module.storage.model.result.StorageContentBrowseResult;
import im.zhaojun.zfile.module.storage.service.StorageContentBrowseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 存储源内容浏览接口。
 *
 * @author zhaojun
 */
@Tag(name = "存储源模块-内容浏览")
@ApiSort(4)
@RestController
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/storage")
public class StorageContentBrowseController {

    @Resource
    private StorageContentBrowseService storageContentBrowseService;

    /**
     * 浏览已保存存储源的当前层文件或目录。
     *
     * @param   storageId
     *          存储源 ID
     * @param   request
     *          浏览请求
     * @return  当前层资源与双路径坐标
     */
    @ApiOperationSupport(order = 1)
    @Operation(summary = "浏览已保存存储源内容", description = "从存储源基础目录按模拟用户根路径列出当前层资源")
    @Parameter(in = ParameterIn.PATH, name = "storageId", description = "存储源 id", required = true,
            schema = @Schema(type = "integer"))
    @PostMapping("/{storageId}/content/browse")
    public AjaxJson<StorageContentBrowseResult> browse(@PathVariable Integer storageId,
                                                       @RequestBody BrowseStorageContentRequest request) {
        return AjaxJson.getSuccessData(storageContentBrowseService.browse(storageId, request));
    }

}