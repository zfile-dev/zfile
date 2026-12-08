package im.zhaojun.zfile.core.util;

import cn.hutool.core.io.FileUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.io.File;
import java.nio.charset.StandardCharsets;

/**
 * 将本地文件封装为 ResponseEntity 的工具类。
 *
 * @author zhaojun
 */
public class FileResponseUtil {

    /**
     * 以 inline 方式、application/octet-stream 类型返回整个文件，不支持 Range 请求
     *
     * @param   file
     *          文件对象
     *
     * @param   fileName
     *          Content-Disposition 中的文件名，为空时使用文件自身名称
     *
     * @return  文件响应
     */
    public static ResponseEntity<Resource> exportSingleThread(File file, String fileName) {
        if (!file.exists()) {
            throw new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST);
        }

        MediaType mediaType = MediaType.APPLICATION_OCTET_STREAM;

        HttpHeaders headers = new HttpHeaders();

        if (StringUtils.isEmpty(fileName)) {
            fileName = file.getName();
        }

        ContentDisposition contentDisposition = ContentDisposition
                .builder("inline")
                .filename(fileName, StandardCharsets.UTF_8)
                .build();
        headers.setContentDisposition(contentDisposition);

        return ResponseEntity
                .ok()
                .headers(headers)
                .contentLength(file.length())
                .contentType(mediaType)
                .body(new InputStreamResource(FileUtil.getInputStream(file)));
    }

}