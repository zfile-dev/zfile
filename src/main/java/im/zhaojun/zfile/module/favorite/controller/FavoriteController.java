package im.zhaojun.zfile.module.favorite.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.favorite.model.request.FavoriteAddRequest;
import im.zhaojun.zfile.module.favorite.model.request.FavoriteListRequest;
import im.zhaojun.zfile.module.favorite.model.request.FavoriteRemoveRequest;
import im.zhaojun.zfile.module.favorite.model.result.FavoriteResult;
import im.zhaojun.zfile.module.favorite.model.result.FavoriteStorageResult;
import im.zhaojun.zfile.module.favorite.service.FavoriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * @author zhaojun
 */
@Tag(name = "文件收藏模块")
@ApiSort(4)
@RequestMapping("/api/favorite")
@RestController
@SaCheckLogin
public class FavoriteController {

    @Resource
    private FavoriteService favoriteService;

    @ApiOperationSupport(order = 1)
    @Operation(summary = "添加文件收藏", description = "收藏指定文件或文件夹，重复收藏幂等")
    @PostMapping("/add")
    @DemoDisable
    public AjaxJson<Integer> add(@Valid @RequestBody FavoriteAddRequest request) {
        return AjaxJson.getSuccessData(favoriteService.addFavorite(request));
    }

    @ApiOperationSupport(order = 2)
    @Operation(summary = "取消文件收藏", description = "按收藏 ID 取消文件收藏")
    @DeleteMapping("/remove")
    @DemoDisable
    public AjaxJson<Void> remove(@Valid @ModelAttribute FavoriteRemoveRequest request) {
        favoriteService.removeFavorite(request);
        return AjaxJson.getSuccess();
    }

    @ApiOperationSupport(order = 3)
    @Operation(summary = "查询收藏列表", description = "分页查询当前用户收藏，可选按存储源筛选，对当前页做失效校验")
    @GetMapping("/list")
    public AjaxJson<List<FavoriteResult>> list(@Valid @ModelAttribute FavoriteListRequest request) {
        Page<FavoriteResult> page = favoriteService.getFavoritePage(request);
        return AjaxJson.getPageData(page.getTotal(), page.getRecords());
    }

    @ApiOperationSupport(order = 4)
    @Operation(summary = "清除失效收藏", description = "批量删除当前用户源文件已失效的收藏")
    @DeleteMapping("/invalid")
    @DemoDisable
    public AjaxJson<Integer> clearInvalid() {
        return AjaxJson.getSuccessData(favoriteService.clearInvalidFavorites());
    }

    @ApiOperationSupport(order = 5)
    @Operation(summary = "查询收藏存储源", description = "按当前用户全部收藏统计数量，仅返回可见且有收藏的存储源，并按照后台顺序排序")
    @GetMapping("/storages")
    public AjaxJson<List<FavoriteStorageResult>> storages() {
        return AjaxJson.getSuccessData(favoriteService.getFavoriteStorages());
    }

}