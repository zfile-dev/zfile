# 测试运行说明

常规测试执行 `mvn test`，默认不运行 `@Tag("external")` 用例。外部测试须通过
`-Pexternal-tests -Dtest=测试类名` 显式选择，不能把“未执行”视作测试通过。

## 外部数据库测试

每个测试类使用**独立的一次性空库 / 空 schema**。这些测试会执行 Flyway 迁移，部分还会写入固定 ID
的样本数据；不会自动回滚迁移或清理数据库。禁止使用生产库、开发中的业务库或复用上次测试的库。
运行时除该类对应的 JDBC URL、用户名和密码属性外，还须显式设置
`-Dzfile.test.disposable-database=true`。校验器会在迁移前拒绝非空目标 schema；即使库为空，
此开关也不意味着任意库都适合测试。PostgreSQL 测试使用当前连接的默认 schema，
MySQL 测试使用当前连接的数据库。

示例（URL 必须指向专用的全新测试库）：

```bash
mvn test -Pexternal-tests -Dtest=PostgresqlDatabaseIntegrationTest \
  -Dzfile.test.postgresql.url='jdbc:postgresql://127.0.0.1:5432/zfile_disposable_test' \
  -Dzfile.test.postgresql.username=test_user \
  -Dzfile.test.postgresql.password='YOUR_TEST_PASSWORD' \
  -Dzfile.test.disposable-database=true
```
