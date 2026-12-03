# 原始交易后台基线验收

- 源码：`main@267313f`；Spring Boot 2.7.3，JDK 11，Maven 3.9.11。没有修改业务代码。
- 运行手册：[RUNBOOK](../../RUNBOOK.md)，包含隔离 MySQL、Redis 的启动前提。演示员工必须是临时账号，初始化脚本只对一次性库执行。
- 可执行验证：`python3 scripts/smoke_baseline.py --base-url http://127.0.0.1:8080 --allow-test-writes`。用环境变量 `SKY_SMOKE_EMPLOYEE_USERNAME` 和 `SKY_SMOKE_EMPLOYEE_PASSWORD` 提供临时账号；脚本不打印密码、令牌或响应正文。只接受回环地址，不对实际店铺执行。
- 2026-12-03 UTC 云端实跑通过：员工登录和分类分页 HTTP 200，未认证写入 401，管理端写 1/0 后用户端分别读回 1/0。测试只针对旧基线，不含完整下单或支付。
