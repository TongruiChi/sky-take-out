# Flyway 基线的双路径验收

**实际环境**：JDK 21.0.2 / Boot 3.5.16 / MySQL 8.4.7，Flyway 版本由 Boot BOM 管理。两套 schema 同在一台仅监听回环地址的临时实例。已停止临时服务，没有触碰实际业务库。

| 路径 | 实测 |
| --- | --- |
| fresh | 最初 0 表；应用 1 次 V1，得到与旧库相同的业务列和索引；validate 通过；再 migrate 为 0 |
| legacy | 原教程 SQL 的数据已导入，共 11 张表，分类有数据；确认结构一致后显式 baseline 到 1；不执行 V1，migrate 为 0，validate 通过，分类条数未变 |

定向 JUnit：1 项通过、0 失败、0 跳过。普通构建不触碰数据库；只有设置 `SKY_SCHEMA_SMOKE=true` 才运行该验收。测试要求独立空库 `sky_migrate_fresh`、预先导入原脚本的隔离库 `sky_migrate_legacy`，以及有权限的临时账号；变量为 `SKY_SCHEMA_FRESH_URL`、`SKY_SCHEMA_LEGACY_URL`、`SKY_SCHEMA_USER` 和 `SKY_SCHEMA_PASSWORD`。脚本只接受显式回环端口。

```bash
mvn -B -ntp -f sky-take-out/pom.xml -Dtest=SchemaMigrationTest -Dsurefire.failIfNoSpecifiedTests=false test
```

Flyway 报 MySQL 8.4 超过当前依赖声明的已测试范围（8.1），本次实测不代表厂商支持。进入生产版本门槛时，另核对选定数据库和迁移组件的支持矩阵。本阶段没有新增下单功能。
