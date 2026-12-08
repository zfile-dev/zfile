package im.zhaojun.zfile.module.storage.service.base;

import im.zhaojun.zfile.module.storage.model.result.FilenameEncodingDetectResult;

/**
 * 文件名按可配置编码传输的存储源（FTP、SFTP），支持检测服务器实际使用的文件名编码。
 *
 * @author zhaojun
 */
public interface FilenameEncodingDetectable {

    /**
     * 不使用表单中选择的编码，单独建立一次连接读取基路径下文件名的原始字节，据此给出候选编码。
     *
     * @return  检测结果
     */
    FilenameEncodingDetectResult detectFilenameEncoding() throws Exception;

}