package im.zhaojun.zfile.module.log.model;

/**
 * 可按短链 key 或存储源与路径生成访问地址的下载记录。
 *
 * @author zhaojun
 */
public interface DownloadLinkHolder {

    String getShortKey();

    String getStorageKey();

    String getPath();

    void setShortLink(String shortLink);

    void setPathLink(String pathLink);

}