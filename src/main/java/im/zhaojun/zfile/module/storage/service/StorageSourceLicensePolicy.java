package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

/**
 * 存储源数量授权策略扩展点。免费版与开源版最多支持 8 个存储源，捐赠版 Pro / Max 授权不限制；
 * 既有超额存储源不受影响，仅阻止继续新增或复制。
 *
 * @author zhaojun
 */
public interface StorageSourceLicensePolicy {

    int FREE_MAX_STORAGES = 8;

    /**
     * 校验当前授权是否允许新增或复制存储源；达到上限时抛出业务异常。
     */
    void checkCanCreateStorageSource();

    /**
     * 获取当前授权允许的最大存储源数，不限制时返回 null。
     *
     * @return  最大存储源数或 null
     */
    Integer getMaxStorageSources();

    /**
     * 统计当前存储源总数（含启用与停用）。
     *
     * @return  存储源总数
     */
    long countStorageSources();

    @Component
    class Default implements StorageSourceLicensePolicy {

        @Resource
        private StorageSourceMapper storageSourceMapper;

        @Override
        public void checkCanCreateStorageSource() {
            Integer maxStorageSources = getMaxStorageSources();
            if (maxStorageSources != null && countStorageSources() >= maxStorageSources) {
                throw new BizException(ErrorCode.BIZ_LICENSE_STORAGE_LIMIT_EXCEEDED);
            }
        }

        @Override
        public Integer getMaxStorageSources() {
            return FREE_MAX_STORAGES;
        }

        @Override
        public long countStorageSources() {
            Long count = storageSourceMapper.selectCount(null);
            return count == null ? 0L : count;
        }

    }

}