# 迭代 6 · Agent 结算会话与订单落库

周琳皓 · 2026-12-16 · `iteration6-zhoulinhao` · [接口设计 §12.6](https://github.com/zjsu-group7/online-shop/wiki/接口设计)

## 调用方式

所有请求携带 `Authorization: Bearer <平台密钥>`、`API-Version: 2026-11-19`。POST 用 JSON，每个新操作使用独立的 `Idempotency-Key`（UUID v4），重试同一请求沿用原键。

| 方法与路径 | 请求 | 成功结果 |
|---|---|---|
| POST /checkout_sessions | `{"currency":"CNY","buyer":{"id":"u1"},"line_items":[{"id":"P-1","quantity":2}]}` | 201 in_progress |
| POST /checkout_sessions/{id} | `{"line_items":[{"id":"P-1","quantity":1}]}` | 200 全量替换后重新报价 |
| GET /checkout_sessions/{id} | 无 | 200 当前会话，完成后含原订单 |
| POST /checkout_sessions/{id}/complete | `{"buyer":{"email":"buyer@example.org"}}`，可省略 | 200 completed，返回 order.id、checkout_session_id 和 permalink_url |
| POST /checkout_sessions/{id}/cancel | 无 | 200 canceled，仅进行中可取消 |

商品编号取自 feed。按契约传 Cart 的 line_items 中的 id 与 quantity，也支持用 `{"cart_id":"<有效购物车ID>"}` 代替清单，二者互斥。金额通过 MoneyUtils 转分，返回 line_items、totals、messages 和 links。下单按数据库现价重算，忽略客户端报价。

## 业务边界

- 在同一事务内锁定会话，合并同商品数量，按商品 ID 排序加行锁。任一缺货返回 409 STOCK_NOT_ENOUGH，保留 in_progress，允许修改重试。
- 复用 OrderService.checkout 的待支付订单与快照保存逻辑。订单归 agent-buyer，地址为空，买家外部编号和邮箱存入 buyer_ref、buyer_email。锁定库存后由原支付流程实扣，Web 仍允许部分缺货。
- 相同键命中公共缓存时原样回放，带 Idempotent-Replayed。不同键再次完成返回 409 ORDER_ALREADY_EXISTS，在协议错误对象旁附原 order。终态不可修改或取消（405）。错误对象包含 type、code、message、param。
- 集成基线为 main dd3443a、李婉婷 563c20c、李宇轩 6e34c1d，另取华天遥的 Cart 提交 2f2ce09，保留原作者。仅引入 Cart 增量，避免带入旧地基。未包含独立 chat 分支。

## 验证记录

JDK 17、Maven 3.9.9、Spring Boot 4.0.8、H2、MockMvc。执行 `mvn clean package`，本机使用离线依赖和 Mockito 启动代理，避免 Windows 动态挂载受限。单独复测用 `mvn -Dtest=AgentCheckoutIntegrationTest test`。

| 用例 | 实测结果 |
|---|---|
| feedCartCheckoutAndOrder | 读取 feed、创建 Cart、结算落库。两件单价 1998 分，改价后成交快照单价 2001 分，总额 4002 分，库存 3、锁定 2，订单待支付 |
| shortageIsAtomicAndRetryable | 两种商品中一种缺货，409，未创建订单、两者库存不变。调整数量后生成两条明细 |
| replayConflictAndCompletedState | 同键回放一致，换键返回 409 和原订单，仅新增一单，终态修改及取消 405 |
| canceledSessionCannotReopen | 取消后仍可查询，无法更新或完成，未占库存 |
| invalidAndMissing | 非法请求、数量、币种返回 400，未知商品、Cart、会话返回 404 |
| credentialsRequiredEvenForCachedPost | 缓存命中前缺凭证 401、错版本 400，缺幂等键 400 |
| duplicateProductsCannotBypassStock | 同一商品两行各 2 件合并为 4 件，库存 3 时返回 409 |
| concurrentCompleteCreatesOneOrder | 同一会话并发完成，一次 200、一次 409，仅锁 1 件 |
| competingSessionsCannotOversell | 两会话各买 2 件争抢 3 件库存，一次 200、一次 409，仅锁 2 件 |

最终构建 181/181 通过，失败、错误、跳过均为 0，其中上述 9 项全部通过。以临时 H2 启动 `java -jar target/online-shop.jar`，HTTP 验证 feed 200、未知会话 404 SESSION_NOT_FOUND，验证后停止。

一次中间构建中旧版 StockStatusRuleTest.failRequeueGoesToQueueTail 队尾断言失败。该逻辑用当前时间重新排队，时间相同时按 ID 排序，可能与时间精度有关，根因未确认。未改动该模块，原样复测通过。公网平台、隧道和 chat 联调由团队另验。
