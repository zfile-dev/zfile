package im.zhaojun.zfile.module.link.event;

/**
 * 过期短链清理事件，在删除过期短链记录之前同步发布，供监听方清理关联的下载日志。
 *
 * @author zhaojun
 */
public record DeleteExpireLinkEvent() {
}