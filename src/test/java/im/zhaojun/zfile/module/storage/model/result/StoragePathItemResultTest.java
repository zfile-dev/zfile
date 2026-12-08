package im.zhaojun.zfile.module.storage.model.result;

import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link StoragePathItemResult} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("StoragePathItemResult 单元测试")
class StoragePathItemResultTest {

    @Test
    @DisplayName("只保留目录并按原顺序复制路径字段")
    void foldersOf_keepsFoldersInOrder() {
        List<StoragePathItemResult> result = StoragePathItemResult.foldersOf(List.of(
                item("docs", "/data", FileTypeEnum.FOLDER),
                item("a.txt", "/data", FileTypeEnum.FILE),
                item("img", "/data", FileTypeEnum.FOLDER)));

        assertEquals(2, result.size());
        assertEquals("docs", result.get(0).getName());
        assertEquals("/data", result.get(0).getPath());
        assertEquals("/data/docs", result.get(0).getFullPath());
        assertEquals(FileTypeEnum.FOLDER, result.get(0).getType());
        assertEquals("img", result.get(1).getName());
        assertEquals("/data/img", result.get(1).getFullPath());
    }

    @Test
    @DisplayName("没有目录时返回空列表")
    void foldersOf_noFolders_returnsEmpty() {
        assertTrue(StoragePathItemResult.foldersOf(List.of(item("a.txt", "/", FileTypeEnum.FILE))).isEmpty());
    }

    private static FileItemResult item(String name, String path, FileTypeEnum type) {
        FileItemResult item = new FileItemResult();
        item.setName(name);
        item.setPath(path);
        item.setType(type);
        item.setUrl("https://download.example.com" + path + "/" + name);
        return item;
    }

}