package im.zhaojun.zfile.module.user.event;

import im.zhaojun.zfile.module.user.model.entity.User;
import lombok.Data;

/**
 * 删除用户事件
 *
 * @author zhaojun
 */
@Data
// 用户规则缓存使用 SpEL 读取 id。
public class UserDeleteEvent {

    private Integer id;

    private String username;

    public UserDeleteEvent(User user) {
        this.id = user.getId();
        this.username = user.getUsername();
    }

}