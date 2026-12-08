package im.zhaojun.zfile.module.share.migration;

import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.share.model.dto.ShareEntryDTO;
import im.zhaojun.zfile.module.share.model.enums.ShareEntryTypeEnum;
import lombok.extern.slf4j.Slf4j;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.migration.Context;
import org.flywaydb.core.api.migration.JavaMigration;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;

/**
 * 将只包含一个文件夹条目的存量分享改为以该文件夹为分享根目录，与新建分享的存储方式一致。
 * 分享条目 JSON 解析失败的记录保持原样并记录警告，不中断迁移；三种数据库共用此迁移，以 Spring Bean 注册给 Flyway。
 *
 * @author zhaojun
 */
@Slf4j
@Component
public class ShareLinkSingleFolderRootMigration implements JavaMigration {

    private static final MigrationVersion VERSION = MigrationVersion.fromVersion("163");

    @Override
    public MigrationVersion getVersion() {
        return VERSION;
    }

    @Override
    public String getDescription() {
        return "share link single folder as root";
    }

    @Override
    public Integer getChecksum() {
        return null;
    }

    @Override
    public boolean canExecuteInTransaction() {
        return true;
    }

    @Override
    public void migrate(Context context) throws Exception {
        Connection connection = context.getConnection();
        int count = 0;
        try (PreparedStatement select = connection.prepareStatement("select id, share_path, share_item from share_link");
             ResultSet resultSet = select.executeQuery();
             PreparedStatement update = connection.prepareStatement(
                     "update share_link set share_path = ?, share_item = ? where id = ?")) {
            while (resultSet.next()) {
                int id = resultSet.getInt("id");
                String folderName = resolveSingleFolderName(id, resultSet.getString("share_item"));
                if (folderName == null) {
                    continue;
                }
                update.setString(1, StringUtils.concat(resultSet.getString("share_path"), folderName));
                update.setString(2, "[]");
                update.setInt(3, id);
                update.addBatch();
                count++;
            }
            if (count > 0) {
                update.executeBatch();
            }
        }
        log.info("单文件夹分享已改为以文件夹为分享根目录, 共 {} 条", count);
    }

    private String resolveSingleFolderName(int id, String shareItem) {
        if (StringUtils.isBlank(shareItem)) {
            return null;
        }
        List<ShareEntryDTO> entries;
        try {
            entries = JsonUtil.parseArray(shareItem, ShareEntryDTO.class);
        } catch (RuntimeException e) {
            log.warn("分享条目解析失败，保持原样, id: {}", id, e);
            return null;
        }
        if (entries == null || entries.size() != 1) {
            return null;
        }
        ShareEntryDTO entry = entries.getFirst();
        if (entry == null || entry.getType() != ShareEntryTypeEnum.FOLDER || StringUtils.isBlank(entry.getName())) {
            return null;
        }
        return entry.getName().trim();
    }

}