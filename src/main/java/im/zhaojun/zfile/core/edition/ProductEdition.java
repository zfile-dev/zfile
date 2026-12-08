package im.zhaojun.zfile.core.edition;

/**
 * 当前运行的产品版本。
 *
 * @author zhaojun
 */
public interface ProductEdition {

    /**
     * 匿名统计上报使用的安装包版本类型。
     *
     * @return  版本名
     */
    String telemetryName();

    /**
     * 是否配置了授权码，与授权当前是否有效分开统计。
     *
     * @return  是否配置授权码
     */
    default boolean telemetryLicenseConfigured() {
        return false;
    }

}