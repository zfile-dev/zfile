package im.zhaojun.zfile.module.favorite.service;

import cn.hutool.crypto.SecureUtil;
import im.zhaojun.zfile.module.favorite.mapper.FileFavoriteMapper;
import im.zhaojun.zfile.module.favorite.model.entity.FileFavorite;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 文件收藏查询服务。
 *
 * @author zhaojun
 */
@Service
@RequiredArgsConstructor
public class FavoriteQueryService {

    private static final int LOOKUP_BATCH_SIZE = 500;

    private final FileFavoriteMapper fileFavoriteMapper;

    /**
     * 收藏写入和按哈希查询共用绝对路径 MD5。
     *
     * @param   absolutePath
     *          存储源根目录下的绝对路径
     * @return  路径 MD5
     */
    public static String hashPath(String absolutePath) {
        return SecureUtil.md5(absolutePath);
    }

    public Map<String, Integer> findIdsByPaths(Integer userId, Integer storageId, List<String> paths) {
        if (userId == null || storageId == null || paths == null || paths.isEmpty()) {
            return Collections.emptyMap();
        }
        if (paths.size() > LOOKUP_BATCH_SIZE) {
            // 多读一条判断收藏是否取全，超限时仍按路径分批查询，避免漏掉后面的命中项。
            List<FileFavorite> favorites = fileFavoriteMapper.findLimitedByStorage(userId, storageId, LOOKUP_BATCH_SIZE + 1);
            if (favorites.isEmpty()) {
                return Collections.emptyMap();
            }
            if (favorites.size() <= LOOKUP_BATCH_SIZE) {
                Map<String, Integer> candidates = new HashMap<>();
                for (FileFavorite favorite : favorites) {
                    candidates.put(favorite.getFilePath(), favorite.getId());
                }
                Map<String, Integer> matches = new HashMap<>();
                for (String path : paths) {
                    Integer id = candidates.get(path);
                    if (id != null) {
                        matches.put(path, id);
                    }
                }
                return matches;
            }
        }

        Map<String, Integer> ids = new HashMap<>();
        for (int start = 0; start < paths.size(); start += LOOKUP_BATCH_SIZE) {
            List<String> batch = paths.subList(start, Math.min(start + LOOKUP_BATCH_SIZE, paths.size()));
            List<String> hashes = batch.stream().map(FavoriteQueryService::hashPath).toList();
            for (FileFavorite favorite : fileFavoriteMapper.findByAbsolutePaths(userId, storageId, batch, hashes)) {
                ids.put(favorite.getFilePath(), favorite.getId());
            }
        }
        return ids;
    }

}