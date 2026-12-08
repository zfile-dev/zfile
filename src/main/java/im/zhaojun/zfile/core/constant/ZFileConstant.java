package im.zhaojun.zfile.core.constant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

/**
 * ZFile 常量
 *
 * @author zhaojun
 */
@Configuration
public class ZFileConstant {

    private static final long DEFAULT_TEXT_MAX_FILE_SIZE_KB = 512L;

    /**
     * 文本预览允许读取的最大文件大小 (KB), 由 zfile.preview.text.maxFileSizeKb 配置, 未配置时为 512.
     */
    public static Long TEXT_MAX_FILE_SIZE_KB = DEFAULT_TEXT_MAX_FILE_SIZE_KB;

    @Value("${zfile.preview.text.maxFileSizeKb:" + DEFAULT_TEXT_MAX_FILE_SIZE_KB + "}")
    public void setTextMaxFileSizeKb(Long maxFileSizeKb) {
        ZFileConstant.TEXT_MAX_FILE_SIZE_KB = maxFileSizeKb;
    }

}