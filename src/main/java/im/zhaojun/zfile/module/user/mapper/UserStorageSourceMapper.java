package im.zhaojun.zfile.module.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import im.zhaojun.zfile.module.user.model.dto.UserStorageSourceDetailDTO;
import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface UserStorageSourceMapper extends BaseMapper<UserStorageSource> {

    int deleteByUserId(@Param("userId") Integer userId);

    int deleteByStorageId(@Param("storageId") Integer storageId);

    List<UserStorageSourceDetailDTO> getDTOListByUserIds(@Param("userIds") List<Integer> userIds);

    UserStorageSource getByUserIdAndStorageId(@Param("userId") Integer userId, @Param("storageId") Integer storageId);

    /**
     * 按主键更新存储源用户权限，限速字段为 null 时也写入。
     *
     * @param   userStorageSource
     *          存储源用户权限行，需含 id
     * @return  更新条数
     */
    int updateStoragePermissionById(@Param("row") UserStorageSource userStorageSource);

    List<UserStorageSource> selectPermissionTargets(@Param("storageId") Integer storageId,
                                                    @Param("userIds") List<Integer> userIds);

    int updateOperationPermissions(@Param("row") UserStorageSource row, @Param("enableAccess") boolean enableAccess);

    List<UserStorageSource> selectByStorageId(@Param("storageId") Integer storageId);

    List<UserStorageSource> selectByUserId(@Param("userId") Integer userId);

    List<UserStorageSource> selectExistingStorageGrants(@Param("userId") Integer userId);

    List<UserStorageSource> selectUserGrants(@Param("userId") Integer userId, @Param("storageIds") List<Integer> storageIds);

    long countCustomProxyLimitSpeedByStorageId(@Param("storageId") Integer storageId);

}