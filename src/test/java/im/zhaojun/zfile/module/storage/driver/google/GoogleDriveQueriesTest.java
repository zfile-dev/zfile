package im.zhaojun.zfile.module.storage.driver.google;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Google Drive Query 编码")
class GoogleDriveQueriesTest {

    @Test
    @DisplayName("按文件夹名称查询时严格编码特殊字符")
    void getDriveIdByPathParam_specialCharacters() {
        URI uri = new GoogleDriveQueries(null).byName("a+b & c#d", "parent+id", false);
        String query = uri.getRawQuery();

        assertTrue(query.contains("q=%27parent%2Bid%27%20in%20parents%20and%20name%20%3D%20%27a%2Bb%20%26%20c%23d%27%20and%20trashed%20%3D%20false"));
        assertFalse(query.contains("%2527"));
        assertFalse(query.contains("a+b"));
        assertFalse(query.contains(" c#d"));
        assertFalse(query.contains("DEFAULT_PAGE_SIZE"));
    }

    @Test
    @DisplayName("分页令牌只编码一次")
    void getFileListParam_pageTokenEncodedOnce() {
        URI uri = new GoogleDriveQueries(null).children("root", "next+page/token==", false);
        String query = uri.getRawQuery();
        String decodedQuery = uri.getQuery();

        assertTrue(query.contains("pageToken=next%2Bpage%2Ftoken%3D%3D"));
        assertFalse(query.contains("pageToken=next%252Bpage"));
        assertFalse(query.contains("DEFAULT_PAGE_SIZE"));
        assertTrue(decodedQuery.contains("fields=files(id,name,mimeType,shortcutDetails,size,modifiedTime),nextPageToken"));
        assertTrue(decodedQuery.contains("q='root' in parents and trashed = false"));
        assertTrue(decodedQuery.contains("pageSize=1000"));
    }

}