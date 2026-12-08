package im.zhaojun.zfile.module.favorite.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import im.zhaojun.zfile.core.util.DuplicateKeyUtils;
import im.zhaojun.zfile.module.favorite.mapper.FileFavoriteMapper;
import im.zhaojun.zfile.module.favorite.model.entity.FileFavorite;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 文件收藏命令服务，负责写入与删除。
 *
 * @author zhaojun
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FavoriteCommandService {

    private final FileFavoriteMapper fileFavoriteMapper;

    /**
     * 新增收藏；遇到重复记录时返回 false。
     *
     * @param   favorite
     *          收藏实体，须已设置 userId、storageId、filePath、pathHash、fileName、fileType
     *
     * @return  是否实际新增（已存在返回 false）
     */
    public boolean add(FileFavorite favorite) {
        try {
            fileFavoriteMapper.insert(favorite);
            return true;
        } catch (RuntimeException e) {
            if (!DuplicateKeyUtils.isDuplicateKey(e)) {
                throw e;
            }
            return false;
        }
    }

    /**
     * 按收藏 ID 删除当前用户的收藏。
     *
     * @param   userId
     *          用户 ID
     * @param   favoriteId
     *          收藏 ID
     * @return  删除条数
     */
    public int removeById(Integer userId, Integer favoriteId) {
        return fileFavoriteMapper.delete(Wrappers.<FileFavorite>lambdaQuery()
                .eq(FileFavorite::getUserId, userId)
                .eq(FileFavorite::getId, favoriteId));
    }

    /**
     * 按收藏 ID 批量删除指定用户的收藏，用于清除失效收藏。
     *
     * <p>叠加 userId 条件，避免越权删除他人收藏。
     *
     * @param   userId
     *          用户 ID
     *
     * @param   ids
     *          收藏 ID 列表
     *
     * @return  删除条数
     */
    public int removeByIds(Integer userId, List<Integer> ids) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        return fileFavoriteMapper.delete(Wrappers.<FileFavorite>lambdaQuery()
                .eq(FileFavorite::getUserId, userId)
                .in(FileFavorite::getId, ids));
    }

}