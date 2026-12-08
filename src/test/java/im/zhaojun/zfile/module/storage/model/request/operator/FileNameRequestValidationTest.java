package im.zhaojun.zfile.module.storage.model.request.operator;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("文件操作名称参数校验")
class FileNameRequestValidationTest {

    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();

    private static final Validator VALIDATOR = FACTORY.getValidator();

    @AfterAll
    static void closeFactory() {
        FACTORY.close();
    }

    @ParameterizedTest(name = "separator={0}")
    @ValueSource(strings = {"/", "\\"})
    @DisplayName("上传、重命名和新建文件的名称包含路径分隔符时只拒绝名称字段")
    void validate_nameWithSeparator_rejectsNameField(String separator) {
        UploadFileRequest upload = new UploadFileRequest();
        upload.setStorageKey("local");
        upload.setName("docs" + separator + "file.txt");
        RenameFileRequest rename = new RenameFileRequest();
        rename.setStorageKey("local");
        rename.setName("old.txt");
        rename.setNewName("folder" + separator + "new.txt");
        NewFileRequest newFile = new NewFileRequest();
        newFile.setStorageKey("local");
        newFile.setName("folder" + separator + "readme");
        newFile.setTemplateType("txt");

        assertEquals(List.of("name"), violatedFields(VALIDATOR.validate(upload)));
        assertEquals(List.of("newName"), violatedFields(VALIDATOR.validate(rename)));
        assertEquals(List.of("name"), violatedFields(VALIDATOR.validate(newFile)));
    }

    private static <T> List<String> violatedFields(Set<ConstraintViolation<T>> violations) {
        return violations.stream().map(violation -> violation.getPropertyPath().toString()).sorted().toList();
    }

}