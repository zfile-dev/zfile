package im.zhaojun.zfile.module.user.extension;

/**
 * 解析当前 WebDAV 服务端请求的用户名，其他请求返回 null。
 */
public interface WebDavUsernameProvider {

    String getUsername();

}