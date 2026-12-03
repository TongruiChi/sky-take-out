# 0001 Java 21 和 Spring Boot 迁移检查点

状态：已决定迁移顺序；生产版本未决。

## 现场

在 `main@267313f` 上，JDK 11 可以完成构建及 HTTP 回归。JDK 21 上旧 Lombok 1.18.20 在 `sky-common` 编译阶段报 `NoSuchFieldError: JCTree$JCImport.qualid`。此前已保存 [基线和运行说明](../../RUNBOOK.md)。

## 候选与决定

- 保持 JDK 11 / Boot 2.7：旧接口可以作为对照，但不满足开发目标。
- 一步升到受支持的新主线：缩短过渡期，但编译工具链、Jakarta、MVC 和业务变更叠加，难定位问题。
- 先 Java 21 / Boot 3，再决定产品主线：保留独立可回滚节点，并用相同的 MySQL、Redis、HTTP 断言检查。采用这一项。

Boot 3.5.16 只作为迁移检查点。Spring 官方已结束 3.5.x 的 OSS 支持，当前没有商业支持，不把这条分支当成生产运行环境。Lombok 版本的最低功能要求是有 JDK 21 支持，最终取值还要通过实际依赖解析和构建。

## 实施与验证

1. 更新 Maven 父 POM 和 Java 版本。迁移受影响的 Servlet、WebSocket 等导入。
2. 修改 MySQL、MyBatis、PageHelper、Druid、Redis 的依赖或配置入口；保留交易 HTTP 路径和鉴权边界。
3. 用 `mvn -B -ntp clean verify` 构建，使用相同 MySQL、Redis 与 [HTTP 脚本](../../scripts/smoke_baseline.py)复验；旧代码通过的断言新版必须一并通过。
4. 回退到本工作分支的基线验收提交即可复现旧服务，本步骤不包含数据库 schema 更新。

[Spring Boot 3 迁移指南](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-3.0-Migration-Guide) · [Spring 3.5.16 支持公告](https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/) · [Lombok 变更记录](https://projectlombok.org/changelog)。
