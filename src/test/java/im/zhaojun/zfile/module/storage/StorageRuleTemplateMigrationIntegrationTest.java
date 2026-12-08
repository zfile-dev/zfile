package im.zhaojun.zfile.module.storage;

import im.zhaojun.zfile.testutil.DisposableDatabaseGuard;
import im.zhaojun.zfile.core.util.PatternMatcherUtils;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("存储源规则模板完整迁移")
class StorageRuleTemplateMigrationIntegrationTest {

    private static final String SCRIPT = "V151__normalize_storage_rule_templates.sql";

    @TempDir
    private Path tempDir;

    @Nested
    @DisplayName("数据库迁移")
    class DatabaseMigration {

        @Test
        @DisplayName("SQLite 自动转换旧模板且保留自定义与不一致数据")
        void migrate_sqlite_shouldNormalizeOnlyRecognizedTemplates() throws Exception {
            verifyMigration("jdbc:sqlite:" + tempDir.resolve("rules.db"), null, null, "sqlite");
        }

        @Test
        @Tag("external")
        @EnabledIfSystemProperty(named = "zfile.test.rule-migration.jdbc-url", matches = ".+")
        @DisplayName("外部数据库完整迁移及重复执行保持规则语义")
        void migrate_externalDatabase_shouldNormalizeOnlyRecognizedTemplates() throws Exception {
            String url = System.getProperty("zfile.test.rule-migration.jdbc-url");
            DisposableDatabaseGuard.requireEmptySchema(url,
                    System.getProperty("zfile.test.rule-migration.username"),
                    System.getProperty("zfile.test.rule-migration.password"));
            verifyMigration(url, System.getProperty("zfile.test.rule-migration.username"),
                    System.getProperty("zfile.test.rule-migration.password"),
                    url.startsWith("jdbc:postgresql:") ? "postgresql" : "mysql");
        }

    }

    private void verifyMigration(String url, String username, String password, String dialect) throws Exception {
        String location = "db/migration-" + dialect;
        Flyway.configure().dataSource(url, username, password).locations("classpath:" + location)
                .target("150").load().migrate();
        Map<String, List<Map<String, String>>> expected = new LinkedHashMap<>();
        try (Connection connection = DriverManager.getConnection(url, username, password)) {
            for (String table : List.of("filter_config", "readme_config", "password_config")) {
                List<Sample> samples = samples(table);
                insertSamples(connection, table, samples);
                List<Map<String, String>> rows = snapshot(connection, table);
                assertEquals(samples.size(), rows.size());
                for (int i = 0; i < samples.size(); i++) {
                    Sample sample = samples.get(i);
                    rows.get(i).put("expression", sample.expectedExpression());
                    rows.get(i).put("match_mode", sample.expectedMode());
                    rows.get(i).put("match_target", sample.expectedTarget());
                }
                expected.put(table, rows);
            }
        }
        Flyway flyway = Flyway.configure().dataSource(url, username, password)
                .locations("classpath:" + location).target("151").load();
        assertEquals(1, flyway.migrate().migrationsExecuted);
        assertEquals("151", flyway.info().current().getVersion().getVersion());
        assertEquals(0, flyway.migrate().migrationsExecuted);
        try (Connection connection = DriverManager.getConnection(url, username, password)) {
            for (String table : expected.keySet()) {
                assertEquals(expected.get(table), snapshot(connection, table), table);
            }
            assertTrue(PatternMatcherUtils.testCompatibilityGlobPattern(
                    expected.get("password_config").getFirst().get("expression"), "/secret"));
            ScriptUtils.executeSqlScript(connection, new ClassPathResource(location + "/" + SCRIPT));
            for (String table : expected.keySet()) {
                assertEquals(expected.get(table), snapshot(connection, table), table + " 重复执行");
            }
        }
    }

    private List<Sample> samples(String table) {
        String nameMode = "FOLDER_NAME_CONTAINS";
        String childMode = "FOLDER_AND_CHILDREN";
        List<Sample> samples = new ArrayList<>(List.of(
                new Sample(nameMode, "secret", "/**/*secret*/**", nameMode, "secret", "/{,**/}*secret*/**"),
                new Sample(null, null, "/**/*secret*/**", nameMode, "secret", "/{,**/}*secret*/**"),
                new Sample(nameMode, null, "/**/*secret*/**", nameMode, "secret", "/{,**/}*secret*/**"),
                new Sample(nameMode, "中文_%", "/**/*中文_%*/**", nameMode, "中文_%", "/{,**/}*中文_%*/**"),
                new Sample(childMode, "/docs", "/docs/*", childMode, "/docs", "/docs{,/*}"),
                new Sample(null, null, "/docs/*", childMode, "/docs", "/docs{,/*}"),
                new Sample(childMode, "/docs", "docs/*", childMode, "/docs", "/docs{,/*}"),
                new Sample(childMode, "/", "/*", childMode, "/", "/{,*}"),
                new Sample(null, null, "/*", childMode, "/", "/{,*}"),
                new Sample(childMode, "/中文/资料_%", "/中文/资料_%/*", childMode, "/中文/资料_%", "/中文/资料_%{,/*}"),
                unchanged("CUSTOM_GLOB", "/**/*secret*/**", "/**/*secret*/**"),
                unchanged("CUSTOM_GLOB", "/docs/*", "/docs/*"),
                unchanged("CUSTOM_GLOB", "/*", "/*"),
                unchanged(nameMode, "Secret", "/**/*secret*/**"),
                unchanged(nameMode, "secret ", "/**/*secret*/**"),
                unchanged(nameMode, "different", "/**/*secret*/**"),
                unchanged(childMode, "/Docs", "/docs/*"),
                unchanged(childMode, "/other", "/docs/*"),
                unchanged("folder_name_contains", "secret", "/**/*secret*/**"),
                unchanged("FOLDER_AND_DESCENDANTS", "/docs", "/docs/**"),
                unchanged("FOLDER_ONLY", "/docs", "/docs"),
                unchanged(nameMode, "secret", "/{,**/}*secret*/**"),
                unchanged(childMode, "/docs", "/docs{,/*}"),
                unchanged(null, null, "/**/*a?b*/**"),
                unchanged(null, null, "/**/*a[b]*/**"),
                unchanged(null, null, "/**/*{a,b}*/**"),
                unchanged(null, null, "/**/*a/b*/**"),
                unchanged(null, null, "/**/* secret*/**"),
                unchanged(null, null, "/****/**"),
                unchanged(null, null, "/docs//nested/*"),
                unchanged(null, null, "/docs/**/secret/*"),
                unchanged(null, null, "/docs/[ab]/*"),
                unchanged(null, null, "/"),
                unchanged(null, null, ""),
                unchanged(null, null, null)));
        String keyword = "a".repeat(246);
        samples.add(new Sample(nameMode, keyword, "/**/*" + keyword + "*/**", nameMode, keyword, "/{,**/}*" + keyword + "*/**"));
        String path = "/" + "a".repeat(252);
        samples.add(new Sample(childMode, path, path + "/*", childMode, path, path + "{,/*}"));
        if (table.equals("filter_config")) {
            String extensionMode = "FILE_EXTENSION";
            samples.addAll(List.of(
                    new Sample(extensionMode, "db", "/**/*.db", extensionMode, "db", "/{,**/}*.db"),
                    new Sample(null, null, "/**/*.db", extensionMode, "db", "/{,**/}*.db"),
                    new Sample(null, null, "**/*.db", extensionMode, "db", "/{,**/}*.db"),
                    new Sample(extensionMode, "db", "**/*.db", extensionMode, "db", "/{,**/}*.db"),
                    new Sample(extensionMode, "DB", "/**/*.DB", extensionMode, "DB", "/{,**/}*.DB"),
                    unchanged(extensionMode, "DB", "/**/*.db"),
                    unchanged("CUSTOM_GLOB", "/**/*.db", "/**/*.db"),
                    unchanged(extensionMode, "db", "/{,**/}*.db"),
                    unchanged(null, null, "/**/*.tar.gz"),
                    unchanged(null, null, "/**/*."),
                    unchanged(null, null, "/**/*.db "),
                    unchanged(null, null, "/**/*.[db]")));
        } else {
            samples.add(unchanged(null, null, "/**/*.db"));
        }
        return samples;
    }

    private Sample unchanged(String mode, String target, String expression) {
        return new Sample(mode, target, expression, mode, target, expression);
    }

    private void insertSamples(Connection connection, String table, List<Sample> samples) throws Exception {
        String sql = "INSERT INTO " + table + " (id, storage_id, description, expression, match_mode, match_target,"
                + " effective_start_time, effective_end_time) VALUES (?, 98765, 'rule-migration', ?, ?, ?, ?, ?)";
        try (var statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < samples.size(); i++) {
                Sample sample = samples.get(i);
                statement.setInt(1, 91000 + i);
                statement.setString(2, sample.expression());
                statement.setString(3, sample.mode());
                statement.setString(4, sample.target());
                statement.setTimestamp(5, java.sql.Timestamp.valueOf("2026-01-01 00:00:00"));
                statement.setTimestamp(6, java.sql.Timestamp.valueOf("2027-01-01 00:00:00"));
                statement.executeUpdate();
            }
        }
        try (var statement = connection.createStatement()) {
            String fields = switch (table) {
                case "filter_config" -> "mode = 'inaccessible'";
                case "password_config" -> "password = 'migration-test'";
                case "readme_config" -> "readme_text = 'keep content', path_mode = 'relative', display_mode = 'bottom'";
                default -> throw new IllegalArgumentException(table);
            };
            statement.executeUpdate("UPDATE " + table + " SET " + fields + " WHERE storage_id = 98765");
        }
    }

    private List<Map<String, String>> snapshot(Connection connection, String table) throws Exception {
        List<Map<String, String>> rows = new ArrayList<>();
        try (var statement = connection.createStatement();
             var result = statement.executeQuery("SELECT * FROM " + table + " WHERE storage_id = 98765 ORDER BY id")) {
            var metadata = result.getMetaData();
            while (result.next()) {
                Map<String, String> row = new LinkedHashMap<>();
                for (int i = 1; i <= metadata.getColumnCount(); i++) {
                    row.put(metadata.getColumnName(i), result.getString(i));
                }
                rows.add(row);
            }
        }
        return rows;
    }

    private record Sample(String mode, String target, String expression,
                          String expectedMode, String expectedTarget, String expectedExpression) {
    }

}