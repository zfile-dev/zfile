package im.zhaojun.zfile.module.config.convert;

import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.model.request.*;
import im.zhaojun.zfile.module.config.model.result.*;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;
import org.springframework.stereotype.Component;

/**
 * 系统配置转换器
 *
 * @author zhaojun
 */
@Component
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface SystemConfigConvert {

    SystemConfigDTO toSystemConfigDTO(UpdateSecuritySettingRequest security, UpdateSessionConfigRequest session);

    SystemConfigDTO toSystemConfigDTO(UpdateGuestConfigRequest guest, UpdateAccessSettingRequest access);

    FrontSiteConfigResult toFrontSiteConfigResult(SystemConfigDTO systemConfigDTO);

    SiteConfigResult toSiteConfigResult(SystemConfigDTO systemConfigDTO);

    ViewConfigResult toViewConfigResult(SystemConfigDTO systemConfigDTO);

    SecurityConfigResult toSecurityConfigResult(SystemConfigDTO systemConfigDTO);

    GuestConfigResult toGuestConfigResult(SystemConfigDTO systemConfigDTO);

    SessionConfigResult toSessionConfigResult(SystemConfigDTO systemConfigDTO);

    ShareConfigResult toShareConfigResult(SystemConfigDTO systemConfigDTO);

    AccessConfigResult toAccessConfigResult(SystemConfigDTO systemConfigDTO);

    LinkConfigResult toLinkConfigResult(SystemConfigDTO systemConfigDTO);

    UploadConfigResult toUploadConfigResult(SystemConfigDTO systemConfigDTO);

    SystemConfigDTO toSystemConfigDTO(UpdateSiteSettingRequest request);

    SystemConfigDTO toSystemConfigDTO(UpdateViewSettingRequest request);

    SystemConfigDTO toSystemConfigDTO(PatchViewConfigRequest request);

    SystemConfigDTO toSystemConfigDTO(UpdateSecuritySettingRequest request);

    SystemConfigDTO toSystemConfigDTO(UpdateGuestConfigRequest request);

    SystemConfigDTO toSystemConfigDTO(UpdateAccessSettingRequest request);

    SystemConfigDTO toSystemConfigDTO(UpdateSessionConfigRequest request);

    SystemConfigDTO toSystemConfigDTO(UpdateLinkSettingRequest request);

    SystemConfigDTO toSystemConfigDTO(UpdateShareConfigRequest request);

    SystemConfigDTO toSystemConfigDTO(UpdateUploadSettingRequest request);

    SystemConfigDTO toSystemConfigDTO(UpdateMonitorSettingRequest request);

    SystemConfigDTO toSystemConfigDTO(UpdateFavoriteSettingRequest request);

}