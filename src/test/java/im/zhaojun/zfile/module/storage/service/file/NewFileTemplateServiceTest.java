package im.zhaojun.zfile.module.storage.service.file;

import im.zhaojun.zfile.module.storage.model.enums.NewFileTemplateTypeEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link NewFileTemplateService} 新建文件模板服务测试.
 *
 * @author zhaojun
 */
@DisplayName("NewFileTemplateService 新建文件模板服务测试")
class NewFileTemplateServiceTest {

    private final NewFileTemplateService service = new NewFileTemplateService();

    @Nested
    @DisplayName("resolve")
    class ResolveTest {

        @Test
        @DisplayName("TXT 模板大小为 0")
        void resolve_txtSizeZero() throws Exception {
            NewFileTemplateService.NewFileTemplate template = service.resolve(NewFileTemplateTypeEnum.TXT);

            assertEquals(0L, template.size());
            assertArrayEquals(new byte[0], template.inputStreamSupplier().get().readAllBytes());
        }

        @Test
        @DisplayName("JSON 模板内容为默认空对象")
        void resolve_jsonContent() throws Exception {
            NewFileTemplateService.NewFileTemplate template = service.resolve(NewFileTemplateTypeEnum.JSON);

            assertEquals(3L, template.size());
            assertEquals("{}\n", new String(template.inputStreamSupplier().get().readAllBytes(), StandardCharsets.UTF_8));
        }

        @Test
        @DisplayName("OOXML 模板存在时应从 classpath 读取")
        void resolve_ooxmlTemplatePresent() throws Exception {
            ClassPathResource resource = new ClassPathResource(NewFileTemplateTypeEnum.DOCX.getClasspathTemplate());

            NewFileTemplateService.NewFileTemplate template = service.resolve(NewFileTemplateTypeEnum.DOCX);

            assertTrue(resource.exists());
            assertTrue(template.size() > 0);
            assertArrayEquals(resource.getInputStream().readAllBytes(),
                    template.inputStreamSupplier().get().readAllBytes());
        }

    }

}