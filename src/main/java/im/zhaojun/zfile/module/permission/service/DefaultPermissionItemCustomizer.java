package im.zhaojun.zfile.module.permission.service;

import im.zhaojun.zfile.module.permission.model.result.SimplePermissionItemResult;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import org.springframework.stereotype.Component;

/**
 * 不补充权限项信息的默认实现，没有其他 {@link PermissionItemCustomizer} 时生效。
 *
 * @author zhaojun
 */
@Component
public class DefaultPermissionItemCustomizer implements PermissionItemCustomizer {

    @Override
    public void customize(FileOperatorTypeEnum operatorType, SimplePermissionItemResult item) {
    }

}