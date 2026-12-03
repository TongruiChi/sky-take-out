# 0003 空库迁移与存量库接管分开

状态：在隔离 MySQL 8.4.7 上验证；不是生产接管授权。

## 选择

原教程 SQL 同时创建数据库、删除表、插入演示数据。不能把该文件原样当成生产 V1。也不能用 `baselineOnMigrate=true` 把任意非空库直接标成 V1。

- 空库：使用从原版 11 张表提取的结构 DDL。V1 不包含删除、切库和种子数据，方便重复检查。
- 已有库：先校验结构、索引、所选库和备份，再由操作者显式记录 version 1 基线。接管不是重跑 V1，不修改业务数据。测试在与原版 SQL 一致的隔离副本上演示这条路径。
- 服务默认不迁移。空库或已经验证、接管过的库可显式启用 `SKY_FLYWAY_ENABLED=true`；`cleanDisabled` 保持开启。

## 风险与回退

MySQL DDL 不应假定能被应用事务回滚；上线需另验备份恢复和旧二进制对新模式的兼容。隔离环境实测通过不消除 Flyway 对 MySQL 版本支持范围的警告，生产候选需验证受支持的依赖组合。

[Flyway：Baseline 命令](https://documentation.red-gate.com/flyway/reference/commands/baseline) · [Validate 命令](https://documentation.red-gate.com/flyway/reference/commands/validate)。
