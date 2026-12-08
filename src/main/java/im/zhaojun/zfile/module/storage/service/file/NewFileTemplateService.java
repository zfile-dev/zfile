package im.zhaojun.zfile.module.storage.service.file;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.storage.model.enums.NewFileTemplateTypeEnum;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.function.Supplier;

/**
 * 新建文件模板服务.
 *
 * @author zhaojun
 */
@Service
public class NewFileTemplateService {

    private static final byte[] EMPTY_BYTES = new byte[0];

    private static final byte[] JSON_BYTES = "{}\n".getBytes(StandardCharsets.UTF_8);

    public NewFileTemplate resolve(NewFileTemplateTypeEnum templateType) {
        byte[] bytes = switch (templateType) {
            case TXT, MARKDOWN -> EMPTY_BYTES;
            case JSON -> JSON_BYTES;
            case DOCX, XLSX, PPTX -> readClasspathTemplate(templateType.getClasspathTemplate());
        };
        return NewFileTemplate.of(bytes);
    }

    private byte[] readClasspathTemplate(String path) {
        ClassPathResource resource = new ClassPathResource(path);
        try (InputStream inputStream = resource.getInputStream()) {
            return inputStream.readAllBytes();
        } catch (IOException e) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "加载新建文件模板失败: " + e.getMessage(), e);
        }
    }

    /**
     * 新建文件模板内容.
     *
     * @param   inputStreamSupplier
     *          输入流供应器，每次调用应返回新的输入流
     * @param   size
     *          模板大小
     */
    public record NewFileTemplate(Supplier<InputStream> inputStreamSupplier, Long size) {

        /**
         * 根据字节数组创建新建文件模板.
         *
         * @param   bytes
         *          模板字节内容
         * @return  新建文件模板
         */
        public static NewFileTemplate of(byte[] bytes) {
            byte[] content = bytes == null ? EMPTY_BYTES : bytes;
            return new NewFileTemplate(() -> new ByteArrayInputStream(content), (long) content.length);
        }

    }

}