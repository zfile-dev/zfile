package im.zhaojun.zfile.module.storage.util;

import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * FileComparator 文件比较器测试
 *
 * @author zhaojun
 */
@DisplayName("FileComparator 文件比较器测试")
class FileComparatorTest {

    @ParameterizedTest(name = "{0} {1} folderFirst={2}")
    @CsvSource(delimiter = ';', value = {
            "name; asc; true; x_dir, y_dir, file1.txt, file2.txt, file10.txt",
            "name; desc; true; y_dir, x_dir, file10.txt, file2.txt, file1.txt",
            "name; asc; false; file1.txt, file2.txt, file10.txt, x_dir, y_dir",
            "size; asc; true; y_dir, x_dir, file2.txt, file1.txt, file10.txt",
            "size; desc; false; file10.txt, file1.txt, file2.txt, y_dir, x_dir",
            "time; asc; true; x_dir, y_dir, file10.txt, file2.txt, file1.txt",
            "time; desc; true; y_dir, x_dir, file1.txt, file2.txt, file10.txt"
    })
    @DisplayName("按字段和方向排序，文件名按自然顺序比较；开启目录优先时目录始终在文件前")
    void sort_byFieldAndDirection(String orderBy, String direction, boolean folderFirst, String expectedNames) {
        List<FileItemResult> files = new ArrayList<>(List.of(
                createFile("file10.txt", FileTypeEnum.FILE, 300L, 2000L),
                createFile("y_dir", FileTypeEnum.FOLDER, 0L, 3000L),
                createFile("file2.txt", FileTypeEnum.FILE, 100L, 4000L),
                createFile("x_dir", FileTypeEnum.FOLDER, 0L, 1000L),
                createFile("file1.txt", FileTypeEnum.FILE, 200L, 5000L)));

        files.sort(new FileComparator(orderBy, direction, folderFirst));

        assertEquals(List.of(expectedNames.split(", ")), files.stream().map(FileItemResult::getName).toList());
    }

    @Test
    @DisplayName("中文文件名按其中的数字自然排序")
    void sortByName_chineseFileName() {
        FileComparator comparator = new FileComparator("name", "asc", true);

        assertTrue(comparator.compare(createFile("文件10.txt", FileTypeEnum.FILE, 100L, 0L),
                createFile("文件2.txt", FileTypeEnum.FILE, 100L, 0L)) > 0);
    }

    @Test
    @DisplayName("大小相同的文件比较结果为相等")
    void sortBySize_sameSize() {
        FileComparator comparator = new FileComparator("size", "asc", true);

        assertEquals(0, comparator.compare(createFile("a.txt", FileTypeEnum.FILE, 100L, 0L),
                createFile("b.txt", FileTypeEnum.FILE, 100L, 0L)));
    }

    private FileItemResult createFile(String name, FileTypeEnum type, Long size, long time) {
        FileItemResult item = new FileItemResult();
        item.setName(name);
        item.setType(type);
        item.setSize(size);
        item.setTime(new Date(time));
        return item;
    }

}