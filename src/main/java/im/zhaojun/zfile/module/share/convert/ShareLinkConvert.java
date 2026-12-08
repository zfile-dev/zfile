package im.zhaojun.zfile.module.share.convert;

import im.zhaojun.zfile.module.share.model.entity.ShareLink;
import im.zhaojun.zfile.module.share.model.result.ShareLinkResult;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;
import org.springframework.stereotype.Component;

/**
 * 分享链接转换器
 *
 * @author zhaojun
 */
@Component
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface ShareLinkConvert {

    /**
     * ShareLink 实体转换为 ShareLinkResult
     *
     * @param   shareLink
     *          分享链接实体
     *
     * @return  分享链接结果
     */
    ShareLinkResult toShareLinkResult(ShareLink shareLink);

}