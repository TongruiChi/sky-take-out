# 苍穹外卖云端基线运行记录

## 基线

- 用户 fork：`https://github.com/TongruiChi/sky-take-out`。`main` 与远端 `decided-design-downloads-2026-12-02` 在核对时均为 `267313f948bba2001fbc497995a39ef61f2c621f`。
- 使用浅克隆，本地工作分支 `work/sky-resume-prep`。后端根目录是仓库内第二层 `sky-take-out/`。子模块为 `sky-common`、`sky-pojo`、`sky-server`。
- 保持源代码与 POM 不变，没有推送或操作默认分支。记录中的账号与库为云端隔离样例。

## 构建

```bash
git clone --depth=1 --single-branch --branch main https://github.com/TongruiChi/sky-take-out.git
cd sky-take-out/sky-take-out
# JAVA_HOME 指向 JDK 11，mvn -v 核对 Maven 实际使用的 Java。
mvn -B -ntp clean package
```

- Amazon Corretto **11.0.33** + Maven **3.9.11**：构建成功，产物 `sky-server/target/sky-server-1.0-SNAPSHOT.jar`。原基线无单测可执行。
- 原版父 POM 是 Spring Boot **2.7.3**，Lombok **1.18.20**。同一代码用 JDK **21.0.2** 构建时在 `sky-common` 编译阶段失败：`NoSuchFieldError: JCTree$JCImport.qualid`。这属于旧依赖的 JDK 兼容问题；不代表迁移已开始或完成。

## 启动条件

- MySQL 本地隔离库，初始化文件是仓库自带的 `资料/day01/数据库/sky.sql`。这个文件含 `DROP TABLE`，**仅导入新建的一次性数据库，不要对接真实库执行**。
- Redis 使用空的隔离实例。管理端先调用营业状态写接口，再读用户端。如用 `redis-cli SET` 直接写普通字符串，会和基线 `RedisTemplate` 的值序列化不一致；本次只用 `redis-cli EXISTS SHOP_STATUS` 辅助检查。
- 覆盖 `sky.datasource.*`、`sky.redis.*` 和 JWT 配置。生产值不加入仓库；不沿用教程配置里的开发身份或云端密钥。
- 仅监听 `127.0.0.1`；OSS 配置使用本地占位，没调用 OSS、微信登录、真实支付或地图服务。此云环境禁止 MySQL Unix socket，MySQL 改用标准 TCP 启动选项 `--socket='' --bind-address=127.0.0.1`；Java JDBC 走 TCP。

```bash
java -jar sky-server/target/sky-server-1.0-SNAPSHOT.jar \
  --server.address=127.0.0.1 --server.port=8080 \
  --sky.datasource.host=127.0.0.1 --sky.datasource.port=3306 \
  --sky.datasource.database=sky_take_out --sky.datasource.username=LOCAL_USER \
  --sky.redis.host=127.0.0.1 --sky.redis.port=6379 --sky.redis.database=0
```

密码、JWT 密钥和实际有用的外部配置从本地未跟踪的配置或环境变量读入；示例省略了这些值。上面是平台无关的命令示意，云端实测使用的是隔离端口。

## 真实 HTTP 验证

环境：MySQL **8.4.7**（仓库脚本建表 11 张）、Redis **7.2.10**（`PING → PONG`）。Tomcat 启动约 6 秒。管理端使用一次性本地员工夹具请求正式登录入口，未使用生产账号。

| 步骤 | 观察结果 |
|---|---|
| `POST /admin/employee/login` | HTTP 200、`code=1`，成功取得本地员工登录令牌 |
| `GET /admin/category/page?page=1&pageSize=2` | HTTP 200、`code=1`，合计 10 条、当页 2 条 |
| 无令牌 `PUT /admin/shop/1` | HTTP 401 |
| 有令牌 `PUT /admin/shop/1`，随后 `GET /user/shop/status` | 两次 HTTP 200，读取 `code=1, data=1` |
| 有令牌 `PUT /admin/shop/0`，随后 `GET /user/shop/status` | 两次 HTTP 200，读取 `code=1, data=0` |
| `redis-cli EXISTS SHOP_STATUS` | `1` |

以上只验证了基线启动、MySQL 登录和目录查询、Redis 营业状态读写及其 HTTP 路由，不等于端到端下单、支付或迁移完成。运行验证结束后，已停止这次的临时服务。

## 下一阶段需要什么

- 若以 GitHub 的 `main@267313f` 为准，继续基础迁移、交易演示和模拟支付不需要用户再提供任何账号或密钥。如果电脑上的 `STO`、`Sky2` 或另一个分支有尚未同步的成果，只需提供正确的分支/提交、只读访问，或不含敏感文件的源代码包。
- 微信小程序真机登录、真实支付回调、OSS 以及地图集成不在这次验证范围。用户要验证真实外部集成时，再通过安全途径提供相应**测试环境**配置；不要把生产密钥发到聊天。
- 当前只能说旧基线可复现。Java 21 / Boot 3、Flyway、交易可靠性、SkyMenu AI 和发布准备要另外验证，不用旧基线的结果替代。
