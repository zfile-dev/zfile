package im.zhaojun.zfile.module.storage.convert;

import im.zhaojun.zfile.module.readme.model.ResolvedReadme;
import im.zhaojun.zfile.module.storage.model.request.base.PatchStorageSourceFields;
import im.zhaojun.zfile.module.storage.model.request.base.SaveStorageSourceRequest;
import im.zhaojun.zfile.module.storage.model.result.StorageSourceAdminResult;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceAllParamDTO;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceDTO;
import im.zhaojun.zfile.module.storage.model.result.StorageSourceConfigResult;
import im.zhaojun.zfile.module.storage.model.result.StorageSourceResult;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.MappingTarget;
import org.mapstruct.NullValuePropertyMappingStrategy;
import org.mapstruct.ReportingPolicy;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * StorageSource 转换器
 *
 * @author zhaojun
 */
@Component
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface StorageSourceConvert {


    /**
     * 将 StorageSource 转换为 StorageSourceResult
     *
     * @param   list
     *          StorageSource 列表
     *
     * @return  StorageSourceResult 列表
     */
    List<StorageSourceResult> entityToResultList(List<StorageSource> list);


    /**
     * 将 StorageSource 转换为 StorageSourceConfigResult
     *
     * @param   storageSource
     *          StorageSource 实体
     *
     * @return  StorageSourceConfigResult 实体
     */
    StorageSourceConfigResult entityToConfigResult(StorageSource storageSource, ResolvedReadme readme);


    /**
     * 将 StorageSource 转换为 StorageSourceAdminResult
     *
     * @param   list
     *          StorageSource 列表
     *
     * @return  StorageSourceAdminResult 列表
     */
    List<StorageSourceAdminResult> entityToAdminResultList(List<StorageSource> list);


    StorageSourceDTO entityToDTO(StorageSource storageSource, StorageSourceAllParamDTO storageSourceAllParam);


    /**
     * 将 SaveStorageSourceRequest 转换为 StorageSource
     *
     * @param   saveStorageSourceRequest
     *          SaveStorageSourceRequest 实体
     *
     * @return  StorageSource 实体
     */
    StorageSource saveRequestToEntity(SaveStorageSourceRequest saveStorageSourceRequest);

    /**
     * 基于已有存储源 DTO 构造保存请求，用于编辑合并。
     */
    SaveStorageSourceRequest dtoToSaveRequest(StorageSourceDTO dto);

    /**
     * 将局部补丁中的非空字段合并到目标保存请求。
     */
    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    void applyFields(PatchStorageSourceFields patch, @MappingTarget SaveStorageSourceRequest target);

    StorageSourceAllParamDTO copyAllParam(StorageSourceAllParamDTO source);

}