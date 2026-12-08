package im.zhaojun.zfile.module.storage.service.base;

import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.model.param.SharePointParam;

/**
 * @author zhaojun
 */
public abstract class AbstractSharePointServiceBase<P extends SharePointParam> extends AbstractMicrosoftDriveService<P> {

    /**
     * 访问所选文档库的驱动器；早期创建、未保存文档库的存储源访问网站的默认文档库。
     */
    @Override
    public String getType() {
        String site = "sites/" + param.getSiteId();
        return StringUtils.isBlank(param.getListId()) ? site : site + "/lists/" + param.getListId();
    }

}