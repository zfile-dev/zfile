package im.zhaojun.zfile.module.storage.service.query.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 浏览作用域信息。
 *
 * @author zhaojun
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BrowseScope {

    private String shareKey;

    private String shareBasePath;

    private Integer shareUserId;

    /**
     * 当前分享是否配置为忽略文件夹密码
     */
    private boolean ignoreFolderPassword;

}