package im.zhaojun.zfile.module.favorite.service;

import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 为普通登录用户的文件列表回填收藏状态。
 *
 * @author zhaojun
 */
@Service
@RequiredArgsConstructor
public class FavoriteStatusEnricher {

    private final FavoriteQueryService favoriteQueryService;

    /**
     * 按当前列表中的路径批量回填当前用户的收藏状态，匿名用户不处理。
     * 只供普通浏览和搜索调用，分享与 WebDAV 场景由调用方跳过。
     *
     * @param   storageId
     *          存储源 ID
     * @param   userRootPath
     *          当前用户在存储源下的授权根路径
     * @param   fileItems
     *          文件列表
     */
    public void enrich(Integer storageId, String userRootPath, List<FileItemResult> fileItems) {
        Integer userId = ZFileAuthUtil.getCurrentUserId();
        if (UserConstant.isAnonymousUserId(userId)
                || storageId == null || fileItems == null || fileItems.isEmpty()) {
            return;
        }

        List<String> paths = fileItems.stream()
                .map(item -> StringUtils.concat(userRootPath, item.getFullPath()))
                .toList();
        Map<String, Integer> favoriteIds = favoriteQueryService.findIdsByPaths(userId, storageId, paths);
        for (int i = 0; i < fileItems.size(); i++) {
            FileItemResult item = fileItems.get(i);
            Integer favoriteId = favoriteIds.get(paths.get(i));
            item.setFavoriteId(favoriteId);
            item.setFavorited(favoriteId != null);
        }
    }

}