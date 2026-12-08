package im.zhaojun.zfile.module.log.mapper;

import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.mybatis.MyDatabaseIdProvider;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.log.model.dto.DownloadStorageOptionDTO;
import im.zhaojun.zfile.module.log.model.entity.DownloadLog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link DownloadLogMapper} 集成测试。
 *
 * <p>验证 V121 迁移新增的 storage_name 快照列可落库读取，已删除存储源（无快照名）历史行
 * 仍可被存储源选项查询覆盖。</p>
 *
 * @author zhaojun
 */
@SpringBootTest(
        classes = DownloadLogMapperIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@DisplayName("DownloadLogMapper 集成测试")
class DownloadLogMapperIntegrationTest {

    @Autowired
    private DownloadLogMapper downloadLogMapper;

    @MockitoBean
    private SystemConfigService systemConfigService;

    @Test
    @DisplayName("storage_name 快照列可落库，存储源选项覆盖已删除存储源")
    void storageNameSnapshot_retainedAndQueryable() {
        insert("local", "我的本地存储", "directLink");
        insert("local", "我的本地存储", "file");
        insert("removed", null, "directLink");

        // 存储源选项：每个 key 一项，含已删除存储源（快照名为 null）
        List<DownloadStorageOptionDTO> options = downloadLogMapper.getStorageOptions();
        Map<String, DownloadStorageOptionDTO> optionByKey = options.stream()
                .collect(Collectors.toMap(DownloadStorageOptionDTO::getStorageKey, Function.identity(), (a, b) -> a));
        assertTrue(optionByKey.containsKey("local"));
        assertTrue(optionByKey.containsKey("removed"));
        assertEquals("我的本地存储", optionByKey.get("local").getStorageName());
        assertNull(optionByKey.get("removed").getStorageName());
    }

    private void insert(String storageKey, String storageName, String downloadType) {
        DownloadLog downloadLog = new DownloadLog();
        downloadLog.setDownloadType(downloadType);
        downloadLog.setPath("/" + storageKey + ".txt");
        downloadLog.setStorageKey(storageKey);
        downloadLog.setStorageName(storageName);
        downloadLog.setCreateTime(new Date());
        downloadLogMapper.insert(downloadLog);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import({
            DataSourceBeanPostProcessor.class,
            MyDatabaseIdProvider.class
    })
    static class TestApplication {
    }

}