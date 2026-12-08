package im.zhaojun.zfile.module.storage.service.base;

import im.zhaojun.zfile.module.storage.model.param.OneDriveParam;

/**
 * @author zhaojun
 */
public abstract class AbstractOneDriveServiceBase<P extends OneDriveParam> extends AbstractMicrosoftDriveService<P> {

    @Override
    public String getType() {
        return "me";
    }

}