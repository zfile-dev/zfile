package im.zhaojun.zfile.module.config.service;

import cn.hutool.crypto.digest.DigestUtil;
import im.zhaojun.zfile.core.config.datasource.DatabaseType;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.event.SystemConfigUpdatedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.InputStream;
import java.sql.SQLException;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

@Service
public class FileIconService {

    private static final long GRACE_MILLIS = Duration.ofDays(1).toMillis();

    private final JdbcTemplate jdbc;

    private final NamedParameterJdbcTemplate named;

    private final String upsert;

    public FileIconService(DataSource dataSource) throws SQLException {
        String conflict = DatabaseType.fromDataSource(dataSource).orElseThrow() == DatabaseType.MYSQL
                ? "ON DUPLICATE KEY UPDATE " : "ON CONFLICT(hash) DO UPDATE SET ";
        upsert = "INSERT INTO file_icon_asset (hash, content, byte_size, expires_at) VALUES (?, ?, ?, ?) "
                + conflict + "expires_at = CASE WHEN file_icon_asset.expires_at IS NULL THEN NULL ELSE ? END";
        jdbc = new JdbcTemplate(dataSource);
        named = new NamedParameterJdbcTemplate(jdbc);
    }

    public String upload(InputStream input) throws IOException {
        byte[] svg = FileIconSvg.read(input);
        String hash = DigestUtil.sha256Hex(svg);
        long expires = System.currentTimeMillis() + GRACE_MILLIS;
        jdbc.update(upsert, hash, svg, svg.length, expires, expires);
        return hash;
    }

    public Map<String, Integer> sizes(Set<String> hashes) {
        Map<String, Integer> sizes = new HashMap<>();
        if (!hashes.isEmpty()) {
            named.query("SELECT hash, byte_size FROM file_icon_asset WHERE hash IN (:hashes)",
                    Map.of("hashes", hashes), rs -> {
                        sizes.put(rs.getString(1), rs.getInt(2));
                    });
        }
        return sizes;
    }

    public byte[] read(String hash, boolean dark) {
        byte[] data = jdbc.query("SELECT content FROM file_icon_asset WHERE hash = ?", (rs, index) -> rs.getBytes(1), hash)
                .stream().findFirst().orElseThrow(() -> new BizException(ErrorCode.BIZ_NOT_FOUND));
        return dark ? FileIconSvg.render(data, true) : data;
    }

    // 配置行已写入且仍持有锁。校验或引用切换失败时，整个显示设置一起回滚。
    @EventListener
    public void onConfigUpdated(SystemConfigUpdatedEvent event) {
        for (var change : event.getChanges()) {
            if ("fileIconConfig".equals(change.newSystemConfig().getName())) {
                bind(FileIconRules.references(change.newSystemConfig().getValue()));
            }
        }
    }

    private void bind(Set<String> hashes) {
        jdbc.update("UPDATE file_icon_asset SET expires_at = ? WHERE expires_at IS NULL",
                System.currentTimeMillis() + GRACE_MILLIS);
        if (hashes.isEmpty()) {
            return;
        }
        var params = Map.of("hashes", hashes);
        int count = named.update("UPDATE file_icon_asset SET expires_at = NULL WHERE hash IN (:hashes)", params);
        if (count != hashes.size()) {
            throw new BizException(ErrorCode.BIZ_FILE_ICON_INVALID, "图标不存在或已过期，请重新上传");
        }
        Long size = named.queryForObject("SELECT SUM(byte_size) FROM file_icon_asset WHERE hash IN (:hashes)",
                params, Long.class);
        if (size != null && size > 10 * 1024 * 1024) {
            throw new BizException(ErrorCode.BIZ_FILE_ICON_TOO_LARGE, "图标总大小不能超过 10 MB");
        }
    }

    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT5M")
    public void cleanExpired() {
        jdbc.update("DELETE FROM file_icon_asset WHERE expires_at < ?", System.currentTimeMillis());
    }

}