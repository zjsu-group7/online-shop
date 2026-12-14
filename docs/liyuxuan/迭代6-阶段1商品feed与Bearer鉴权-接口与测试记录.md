# 迭代 6 · 阶段 1 商品 feed 与 Bearer 鉴权

> 负责人：李宇轩　|　分支：`iteration6-liyuxuan`　|　基线：`iteration6-liwanting`（李婉婷地基已完成）
> 契约来源：《接口设计》§12.4 / §12.8，《需求规格说明书》§7.4–7.5

## 一、交付文件

| 文件 | 作用 |
|---|---|
| `config/AgentAuthInterceptor.java` | Bearer 鉴权；401 返回协议错误对象 |
| `config/AgentAuthWebConfig.java` | 仅注册 `/api/agent/**`，排除 `/.well-known/**` |
| `service/AgentFeedService.java` | 查在售商品、转分、拼图片、补类别 |
| `controller/AgentFeedController.java` | `GET /api/agent/feed` |
| `controller/AgentDiscoveryController.java` | `GET /.well-known/acp.json` |
| `common/AgentProductId.java` | `P-{id}` 编解码，供 Cart / checkout 复用 |
| `dto/AgentFeedItem.java`、`dto/AgentFeedResponse.java` | 协议响应结构（snake_case） |
| `src/test/.../agent/AgentFeedIntegrationTest.java` | 8 例集成测试，全绿 |

未改动任何既有文件（含 `AgentWebConfig`、`AgentApiVersionInterceptor`、三张 agent 表实体）。

## 二、商品 feed

`GET /api/agent/feed?page=1&size=50`　鉴权：Bearer　版本头：`API-Version: 2026-11-19`

| 参数 | 默认 | 规则 |
|---|---|---|
| `page` | 1 | 非正整数或非数字 → 400 `INVALID_PARAMS`（`$.query.page`） |
| `size` | 50 | 超过 100 按 **100 截断**；小于 1 → 400（`$.query.size`） |

字段来源（全部真实数据，不编造）：

| 协议字段 | 来源 | 说明 |
|---|---|---|
| `id` | `AgentProductId.encode` | `"P-" + productId` |
| `sku` | `AgentProductId.encodeSku` | `"SKU-" + productId`，可选 |
| `price` | `MoneyUtils.yuanToFen(product.price)` | 整数分，无浮点、无舍入 |
| `stock` | `product.availableStock()` | 库存 − 已锁定（本次修复：锁定中的货不算可售） |
| `category` | `categories.name` | 二级类别名；未挂类别为 `null` |
| `description` | `Product.description` 去标签 | 富文本 → 纯文本，避免智能体读到 `<p>` |
| `images` | `product_images` + `agent.public-base-url` | 公网 https 绝对地址；无图回退 `/placeholder.png` |
| `attributes` | `{category_id}` | 结构化补充，越全越易被自然语言命中 |
| `created_at` | `Product.createdAt` | ISO-8601 UTC |
| `updated_at` | `max(createdAt, lastTradeFailedAt)` | 商品表无独立更新时间字段，按此口径（见 §六） |

只返回 `status = ON_SALE` 商品；按 `createdAt desc, id desc` 排序；每页条数即响应中的 `size`。

## 三、Bearer 鉴权

- 请求头：`Authorization: Bearer <agent.api-key>`，key 读 `application.yml` 的 `agent.api-key`（环境变量 `AGENT_API_KEY`）。
- 这是**静态共享密钥**，不是 JWT：无签发、无过期、无用户身份，只表示「调用方是本组登记的接入方」。
- 与 Web 的 `X-Token`（`SellerAuthInterceptor` / `CustomerAuthInterceptor`）完全隔离，两套凭证互不通用。
- 比对用 `MessageDigest.isEqual`（常量时间），失败响应带 `WWW-Authenticate: Bearer`，且不在日志/响应中回显任何凭证。
- 未配置 key 时 fail-closed：所有 agent 接口一律 401，启动日志打 WARN。
- `OPTIONS` 预检直接放行（浏览器直连场景不带 Authorization）。

## 四、错误码（本阶段涉及部分）

| HTTP | type | code | 触发 |
|---|---|---|---|
| 401 | `invalid_request` | `UNAUTHORIZED` | Bearer 缺失 / 无效 / 服务端未配置 key |
| 400 | `invalid_request` | `INVALID_PARAMS` | `API-Version` 缺失或不支持；`page`/`size` 非法 |
| 404 | `invalid_request` | `PRODUCT_NOT_FOUND` | `AgentProductId.decode` 遇到非法商品 id |

响应体统一为 `{type, code, message, param}`，**不套** Web 的 `{code, message, data}`。
为此 `page`/`size` 以字符串接收后在 Service 内解析：若交给 Spring 绑定 int，类型转换异常会落到全局 handler 返回 Web 包装，违反契约。

## 五、验收标准（GWT）

### US-A01 平台智能体发现商品

1. 给定库中 3 件在售、1 件冻结、1 件下架商品，当平台带有效 Bearer 调 `GET /api/agent/feed` 时，那么只返回 3 件在售商品，`total=3`。
2. 给定某商品售价 89.00 元，当调 feed 时，那么该商品 `price=8900`（整数分，无小数点）。
3. 给定某商品 `id=1002`，当调 feed 时，那么 `id="P-1002"`、`sku="SKU-1002"`，且该 id 可反解回 1002。

### US-A02 库存与图片真实可售

1. 给定商品库存 120、已锁定 3，当调 feed 时，那么该商品 `stock=117`。
2. 给定商品有图 `/uploads/cup.jpg`、`agent.public-base-url=https://shop.example.com`，当调 feed 时，那么 `images[0]="https://shop.example.com/uploads/cup.jpg"`。
3. 给定商品无图，当调 feed 时，那么 `images[0]` 为占位图，不返回空数组。

### US-A03 agent 接口鉴权与版本

1. 给定请求未带 `Authorization`，当调 feed 时，那么返回 401，body 为 `{"type":"invalid_request","code":"UNAUTHORIZED","message":...,"param":"$.headers.Authorization"}`。
2. 给定只带 Web 卖家 `X-Token`、不带 `Authorization`，当调 feed 时，那么返回 401（两套凭证不通用）。
3. 给定 Bearer 正确但未带 `API-Version`，当调 feed 时，那么返回 400，`code=INVALID_PARAMS`、`param="$.headers.API-Version"`。

### US-A04 分页边界与发现文档

1. 给定 60 件在售商品，当调 `size=200` 时，那么响应 `size=100`、`products` 长度 60，不报错。
2. 给定 `page=abc`，当调 feed 时，那么返回 400 且 body 为协议错误对象（不是 `{code,message,data}`）。
3. 给定服务已启动，当匿名 `GET /.well-known/acp.json` 时，那么返回 200，含 `protocol.name=acp`、`endpoints.feed` 为公网绝对地址。

## 六、用例表新增（接续 TC-32）

| 编号 | 用例名称 | 前置条件 | 主要步骤 | 预期结果 | 实测 |
|---|---|---|---|---|---|
| TC-A01 | feed 鉴权拦截 | 未带 Authorization；仅带 X-Token | 调 `/api/agent/feed` | 均 401，body 为协议错误对象 | 通过（自动） |
| TC-A02 | API-Version 校验 | Bearer 正确 | 不带版本头调 feed | 400 `INVALID_PARAMS` | 通过（自动） |
| TC-A03 | feed 字段与金额 | 存在 1 件 89.00 元在售商品，锁定 3 件 | 调 feed | `id=P-{id}`、`price=8900`、`stock=库存−3` | 通过（自动） |
| TC-A04 | feed 仅返回在售 | 在售/冻结/下架各 1 件 | 调 feed | 只返回在售 1 件 | 通过（自动） |
| TC-A05 | 分页上限截断 | 商品若干 | `size=200` | `size=100`，不报错 | 通过（自动） |
| TC-A06 | 图片公网化 | 商品有相对路径图 | 调 feed | 返回 `https://<base>/uploads/...` | 通过（自动） |
| TC-A07 | 发现文档匿名可访问 | 服务已启动 | 匿名 GET `/.well-known/acp.json` | 200，含 endpoints | 通过（自动） |

## 七、自测记录

```
mvn -o test -Dtest=AgentFeedIntegrationTest
Tests run: 8, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

人工冒烟（把 `<KEY>` 换成 `agent.api-key` 的值）：

```bash
# 1) 鉴权失败：401
curl -i http://localhost:8080/api/agent/feed -H "API-Version: 2026-11-19"

# 2) 正常：200，金额为分、id 为 P-{id}
curl -s http://localhost:8080/api/agent/feed?page=1&size=50 \
  -H "Authorization: Bearer <KEY>" -H "API-Version: 2026-11-19"

# 3) 发现文档：匿名 200
curl -s http://localhost:8080/.well-known/acp.json
```

## 八、遗留与配合项

1. **`/carts/**`、`/checkout_sessions/**` 目前无 Bearer 保护**：它们是根路径，不在 `/api/agent/**` 下。本分支按职责边界未注册这两组（`AgentAuthInterceptor` 已声明为 `@Component`，两位负责人可自行注入注册，或由李婉婷在 `AgentWebConfig` 追加一行）。
2. **`updated_at` 口径**：商品表无独立更新时间字段，本实现取 `max(createdAt, lastTradeFailedAt)`，需在 `agent-api.md` 固化。
3. **feed 无过滤参数**：协议只定义 `page`/`size`，智能体需拉全量自行检索；因此 `description` 与 `attributes` 的完整度直接决定可发现性，发布商品时不要留空。
4. `chat` 上线后需在发现文档补 `endpoints.chat`（当前刻意只声明已存在的入口，避免文档与能力不一致）。
