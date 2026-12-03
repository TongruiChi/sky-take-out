# Java 21 / Boot 3 迁移检查点验收

在 JDK 21.0.2、Maven 3.9.11 和 Spring Boot 3.5.16 下执行 `mvn -B -ntp -f sky-take-out/pom.xml clean verify`，四个 reactor 项目全部成功。原 fork 没有现成单元测试；这个命令通过指编译及打包，不等于单测通过。

在隔离 MySQL 8.4.7、Redis 7.2.10 上启动打包 JAR，用 [同一份基线脚本](../../scripts/smoke_baseline.py) 回归：

| 断言 | 观察 |
| --- | --- |
| 员工登录与分类分页 | 各 HTTP 200，业务码成功，分页有 2 条 |
| 无令牌管理端营业写入 | HTTP 401 |
| 有令牌切换营业和打烊 | 四次写入/读取 HTTP 200，用户端分别读回 1、0 |
| OpenAPI 分组 | admin/user 均返回实际 JSON 对象及各自断言路径 |

OpenAPI 额外复验：在隔离服务上 GET `/v3/api-docs/admin`、`/v3/api-docs/user`，分别断言 `paths` 含 `/admin/employee/login`、`/user/shop/status`。Redis 包含 `SHOP_STATUS`。测试完成后停止临时服务。

定位记录：[版本决策](../adr/0001-runtime-version.md) · [接口文档选型](../adr/0002-openapi-migration.md) · [OpenAPI 字节二次编码](../engineering-notes/boot3-openapi-json-encoding.md)。

未验证真实支付、完整下单、容量、生产安全扫描和数据迁移。Boot 3 检查点不得宣称生产就绪。
