# 迭代 6 · 阶段 2 Cart 接口与测试记录

负责人：华天遥  
分支：`iteration6-huatianyao`  
契约来源：《接口设计》§12.4–§12.8、《迭代6 分工安排》、SRS v6.0 §7.4/§7.6

## 一、本次交付

| 类型 | 文件 | 说明 |
|---|---|---|
| Controller | `src/main/java/com/group7/shop/controller/AgentCartController.java` | `/carts` 四端点 |
| Service | `src/main/java/com/group7/shop/service/AgentCartService.java` | 商品 id 解析、服务端定价、全量替换、过期/取消校验 |
| Config | `src/main/java/com/group7/shop/config/AgentCartAuthWebConfig.java` | 把 Bearer 鉴权补注册到 `/carts/**` |
| DTO | `src/main/java/com/group7/shop/dto/AgentCart*.java`、`AgentBuyer*.java`、`AgentTotalView.java` | agent 协议 `snake_case` 请求/响应 |
| Test | `src/test/java/com/group7/shop/agent/AgentCartIntegrationTest.java` | 10 例集成测试 |

同时，为让我的分支可编译可测试，先落地了迭代 6 基线提交 `d573c75`：李婉婷的金额/错误/幂等/API-Version/三表/agent-buyer 地基，以及李宇轩的 Bearer/feed/发现文档。

## 二、接口实现口径

| 方法 | 路径 | 行为 |
|---|---|---|
| `POST` | `/carts` | 创建 Cart，返回 201 和完整 `Cart` |
| `GET` | `/carts/{id}` | 检索；不存在/过期/取消均返回 404 `CART_NOT_FOUND` |
| `PUT` | `/carts/{id}` | `line_items` 全量替换，按当前商品价格重新估算 |
| `POST` | `/carts/{id}/cancel` | 取消，返回最终 Cart 快照，之后检索 404 |

请求只接受：

```json
{
  "line_items": [
    { "id": "P-1002", "quantity": 2 }
  ],
  "buyer": { "email": "buyer@example.com" }
}
```

响应要点：

```json
{
  "id": "cart-...",
  "line_items": [
    {
      "id": "P-1002",
      "item": { "id": "P-1002", "name": "不锈钢保温杯 500ml", "unit_amount": 8900 },
      "quantity": 2,
      "totals": [{ "type": "subtotal", "amount": 17800 }]
    }
  ],
  "buyer": { "email": "buyer@example.com" },
  "currency": "CNY",
  "totals": [
    { "type": "subtotal", "amount": 17800 },
    { "type": "total", "amount": 17800 }
  ],
  "continue_url": "https://shop.example.com/carts/cart-...",
  "expires_at": "2026-12-15T10:00:00Z"
}
```

## 三、关键设计决策

1. **服务端权威定价**：请求只带 `id` + `quantity`，名称和单价从 `products` 表读取，金额通过 `MoneyUtils.yuanToFen()` 转分，禁止浮点手算。
2. **商品 id 统一**：`line_items[].id` 与 `line_items[].item.id` 均为 `P-{productId}`；反解统一调用 `AgentProductId.decode()`，非法 id 返回 `PRODUCT_NOT_FOUND`。
3. **重复商品合并**：同一 Cart 内重复商品 id 合并数量，避免出现同商品多行；`quantity < 1` 返回 `INVALID_PARAMS`。
4. **不碰库存**：Cart 只估算价格，不调用 `lockStock`、不扣减库存、不改变商品状态，测试中断言库存与锁定库存不变。
5. **全量替换**：`PUT /carts/{id}` 不保留任何旧行；agent 要“加一件”必须先 GET 回读再 PUT 完整清单。
6. **有效期**：创建时 `expires_at = now + 24h`；GET/PUT/cancel 都检查有效期，过期按不存在处理。
7. **取消状态**：数据库 `status` 从 `active` 改为 `canceled`；cancel 响应返回最终快照，之后 GET 返回 404。
8. **Bearer 覆盖**：李宇轩的 `AgentAuthWebConfig` 按职责只覆盖 `/api/agent/**`；我新增 `AgentCartAuthWebConfig` 覆盖 `/carts/**`，未改队友文件。
9. **JSON 存储**：当前项目没有 Jackson `databind` 依赖，`agent_carts.line_items` 使用受控紧凑 JSON `[{"id":"P-1","quantity":2}]` 手工序列化/反序列化；响应 JSON 由 Spring MVC 正常输出，`snake_case` 字段用 `@JsonProperty` 映射。
10. **幂等**：`POST /carts` 与 `POST /carts/{id}/cancel` 由李婉婷的 `AgentIdempotencyFilter` 统一处理；重复 Key 回放缓存响应并带 `Idempotent-Replayed: true`。

## 四、用例表

| 编号 | 用例 | 预期 | 实测 |
|---|---|---|---|
| TC-AGENT-CART-01 | 创建 Cart | 201；`P-{id}`、`unit_amount=8900`、`totals=17800`、24h 过期 | 通过 |
| TC-AGENT-CART-02 | 重复商品 id | 合并为 1 行，数量 3，金额 26700 | 通过 |
| TC-AGENT-CART-03 | 检索 Cart | 200，字段与创建一致 | 通过 |
| TC-AGENT-CART-04 | 全量替换 | 旧行清除，新行按当前商品计价 | 通过 |
| TC-AGENT-CART-05 | 取消 Cart | 返回最终快照，再 GET 404 `CART_NOT_FOUND` | 通过 |
| TC-AGENT-CART-06 | 过期 Cart | GET 404 `CART_NOT_FOUND` | 通过 |
| TC-AGENT-CART-07 | 不存在 Cart / 非法 id / 非法数量 | 分别 404/404/400，协议错误对象 | 通过 |
| TC-AGENT-CART-08 | 请求头校验 | Bearer 401、版本 400、幂等 Key 400 | 通过 |
| TC-AGENT-CART-09 | 幂等重放 | 同 Key 不重复建 Cart，带 `Idempotent-Replayed: true` | 通过 |
| TC-AGENT-CART-10 | 不扣库存 | 商品 `stock` / `lockedStock` 不变 | 通过 |

## 五、测试命令与结果

```bash
mvn -q -DskipTests compile
mvn -q -Dtest=AgentFeedIntegrationTest test
mvn -q -Dtest=AgentCartIntegrationTest test
mvn -q test
```

结果：

- `AgentCartIntegrationTest`：`Tests run: 10, Failures: 0, Errors: 0, Skipped: 0`
- `AgentFeedIntegrationTest`：`Tests run: 8, Failures: 0, Errors: 0, Skipped: 0`
- 全量回归：17 个测试类，共 **171 例**，`Failures: 0, Errors: 0, Skipped: 0`

## 六、待确认/后续联调点

1. `line_items[].totals[].type` 本协议 Wiki 未枚举固定值，当前按 `subtotal`；顶层 totals 同时给出 `subtotal` 与 `total`，便于平台渲染和 checkout 读取。
2. `continue_url` 当前指向 Cart 自身；若平台要求指向结算入口，可改为 `/checkout_sessions` 并同时通知周琳皓。
3. 与周琳皓对接 checkout 时，Cart 对外暴露的稳定字段是 `line_items[].id`、`line_items[].quantity`、`item.unit_amount`、`totals`；checkout 应重新按商品表现价校验，不直接信任 Cart 的估算金额。
4. 本分支未推送远端；后续如主线先合入他人版本，需要 rebase/merge 后再推送。
