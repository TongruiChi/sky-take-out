# 后端检查点的 CI 和认证日志检查

- CI 调用 `scripts/verify_checkout_mysql.sh`。提供仅用于验收的空 MySQL 服务，设置 `SKY_VERIFY_DISPOSABLE=true`、`SKY_VERIFY_ADMIN_USER`、`SKY_VERIFY_ADMIN_PASSWORD` 及本地端口 `SKY_VERIFY_PORT`。脚本拒绝已存在目标 schema 的实例，不删除或复用库。临时 MySQL 应由调用方停止销毁。
- 实测：云端用 MySQL 8.4.7 执行了同一脚本，5 项通过、0 跳过。随后在同一实例再次执行，被现有 schema 检查拒绝。GitHub Actions 的结果以仓库运行记录为准；工作流定义不是通过凭证。
- 安全收敛：旧代码在 INFO 日志中打印员工登录 DTO、微信登录 code 或完整 JWT。本次去掉这四处敏感输出，不更改登录校验或响应。开启正常应用日志实跑了员工登录、401、营业状态、分类分页及 OpenAPI，未在日志中看到本地测试密码或被移除的日志项；没有调用真实微信。未声称完成全应用的敏感数据审计。
- 恢复：事务演练先使第二项库存不足，数据库保留首项库存且无半单；补足库存后，用同一键重试成功。Redis 断连与重连、应用回滚、生产容量、监控告警和外部支付均不是本次验证结论。

远端 CI 只读取仓库，使用隔离 MySQL 服务和固定 JDK 21，不调用支付或任何外部业务账户。
