package im.zhaojun.zfile.module.favorite.service;

import cn.hutool.crypto.SecureUtil;
import im.zhaojun.zfile.module.favorite.mapper.FileFavoriteMapper;
import im.zhaojun.zfile.module.favorite.model.entity.FileFavorite;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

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
     * 计算写入收藏记录的绝对路径 MD5。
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
        Map<String, Integer> ids = new HashMap<>();
        for (int start = 0; start < paths.size(); start += LOOKUP_BATCH_SIZE) {
            List<String> batch = paths.subList(start, Math.min(start + LOOKUP_BATCH_SIZE, paths.size()));
            for (FileFavorite favorite : fileFavoriteMapper.findByAbsolutePaths(userId, storageId, batch)) {
                ids.put(favorite.getFilePath(), favorite.getId());
            }
        }
        return ids;
    }

}