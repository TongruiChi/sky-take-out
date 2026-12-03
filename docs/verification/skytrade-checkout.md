# SkyTrade 下单切片的真实 MySQL 验收

环境：Java 21、Spring Boot 3.5.16 迁移检查点、MySQL 8.4.7。使用新建的回环测试库，没有生产数据，使用的是内部服务入口而非旧 HTTP 下单端点。

| 场景 | 实测断言 |
| --- | --- |
| 同一用户同一意图，20 个线程同时开始 | 20 次全部拿到同一订单 ID 和 25.00；表中 1 张订单、1 条明细；库存 9 → 7，即只扣 2 件一次 |
| 同键同参 & 同键异参 | 明细顺序和分行变更后仍按总数量识别为同一意图；调价后重放拿到原 10.90；数量改变被拒；库存只扣首次 |
| 两个用户争抢最后 1 件 | 1 次成功，1 次库存不足；库存为 0；表中 1 张订单 |
| 两个 SKU 中第二项缺货 | 前一项库存 5 不变，订单及明细都是 0；补货后用同一键提交成功，得到 25.00 |
| Flyway | 空 checkout 库实装 V1/V2；旧库显式接管 V1 后只追加 V2 三表、分类条数不变，复跑新增迁移 0 |

定向验收共 **5 项通过，0 失败、0 跳过**。运行方式：在确认是一次性回环 MySQL 的前提下，设置 `SKY_CHECKOUT_SMOKE=true`、`SKY_CHECKOUT_URL`（只允许 `sky_checkout_test`）、`SKY_CHECKOUT_USER` 和 `SKY_CHECKOUT_PASSWORD`；旧库验收另依赖 [Flyway 测试变量](./flyway-baseline.md)。

```bash
mvn -B -ntp -f sky-take-out/pom.xml \
  -Dtest=SchemaMigrationTest,SkyTradeCheckoutMySqlTest -Dsurefire.failIfNoSpecifiedTests=false clean verify
```

结论只覆盖这组负载与失效场景，不能代替接口联调、长时间并发或生产容量验收。
