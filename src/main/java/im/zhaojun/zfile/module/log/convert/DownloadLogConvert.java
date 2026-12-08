package im.zhaojun.zfile.module.log.convert;

import im.zhaojun.zfile.module.log.model.entity.DownloadLog;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.log.model.result.DownloadLogResult;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.springframework.stereotype.Component;

/**
 * 下载日志实体类转换器
 *
 * @author zhaojun
 */
@Component
@Mapper(componentModel = "spring")
public interface DownloadLogConvert {

    @Mapping(source = "downloadLog.id", target = "id")
    @Mapping(source = "downloadLog.downloadType", target = "downloadType")
    @Mapping(source = "downloadLog.shareKey", target = "shareKey")
    @Mapping(source = "downloadLog.fileCount", target = "fileCount")
    @Mapping(source = "downloadLog.fileList", target = "fileList")
    @Mapping(source = "downloadLog.storageName", target = "storageName")
    @Mapping(source = "storageSource.type", target = "storageType")
    @Mapping(target = "shortLink", ignore = true)
    @Mapping(target = "pathLink", ignore = true)
    DownloadLogResult entityToResultList(DownloadLog downloadLog, StorageSource storageSource);

}