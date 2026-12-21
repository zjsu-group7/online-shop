# 迭代 6 · 阶段 4 商家智能体 chat 接口与 DeepSeek 集成

> 负责人：邱圣洁　|　分支：`integration/iteration6`（原 `iteration6-qiushengjie`）　|　日期：2026-12-21
> 契约来源：《接口设计》§6 商家智能体 chat、《接入协议》横切要求（Bearer / API-Version / Idempotency-Key）

## 一、交付文件

| 文件 | 作用 |
|---|---|
| `controller/AgentChatController.java` | `POST /api/agent/chat` 入口 |
| `dto/AgentChatRequest.java` | 入参：`session_id`、`question`、`context`（可选 Map） |
| `dto/AgentChatResponse.java` | 出参：`answer`、`products`（`P-{id}` 列表） |
| `service/AgentChatService.java` | 业务编排：校验 → 商品关联 → FAQ 优先 → DeepSeek 生成 → 降级兜底 |
| `service/AgentFaqKnowledgeBase.java` | 本地 FAQ 知识库（定制 / 售后 / 规格三类） |
| `service/DeepSeekClient.java` | DeepSeek Chat Completions 调用封装（超时、错误处理） |
| `static/agent.html` | 商家智能体体验页（feed 商品列表 + 对话 + 接口调用详情） |
| `static/index.html` | 买家端顶部新增「智能体体验」入口 |
| `agent_e2e_test.ps1` | Agent 全链路自测脚本（含 chat 的 FAQ / LLM 两条用例） |
| `src/test/.../agent/AgentChatIntegrationTest.java` | 12 例 chat 集成测试，全绿 |
| `controller/AgentDiscoveryController.java` | 发现文档 `/.well-known/acp.json` 补登记 `chat` 端点与能力 |

## 二、接口契约

`POST /api/agent/chat`

请求头（横切由地基统一处理，Controller 不重复写）：

| 请求头 | 要求 | 失败返回 |
|---|---|---|
| `Authorization` | `Bearer <agent.api-key>`（静态共享密钥） | 401 `UNAUTHORIZED`，`param=$.headers.Authorization` |
| `API-Version` | 固定 `2026-11-19` | 400 `INVALID_PARAMS`，`param=$.headers.API-Version` |
| `Idempotency-Key` | 其它 agent POST 必带（UUID v4，≤255 字符）；**chat 为只读咨询接口，平台智能体调用不带该头时直接放行**，带键仍按幂等缓存/回放（`Idempotent-Replayed: true`） | 其它路径缺键 400 `INVALID_PARAMS`，`param=$.headers.Idempotency-Key` |
| `Content-Type` | `application/json` | — |

请求体：

```json
{
  "session_id": "s-1",
  "question": "这个可以刻字定制吗？",
  "context": {
    "product_id": "P-1",
    "history": [
      {"role": "user", "content": "你好"},
      {"role": "assistant", "content": "你好，请问有什么可以帮您"}
    ]
  }
}
```

- `session_id`：调用方维护，后端无状态不存会话；多轮上下文通过 `context.history` 每次带入。
- `question`：必填，空白返回 400 `INVALID_PARAMS`（`param=$.question`）。
- `context`：可选。`product_id` 兼容 `productId` 及 `P-{id}` / 纯数字；`history` 兼容 `messages` / `conversation`，最多取最近 10 条。

响应（协议对象，不套 Web 的 `{code,message,data}`）：

```json
{
  "answer": "本店支持商品定制：可提供刻字、印 logo 或定制图案等服务……",
  "products": ["P-1"]
}
```

`products` 组成：先回传 `context.product_id`（若有），再追加问题文本匹配到的在售商品（去重，最多 5 个）。

## 三、处理流程

1. **参数校验**：`question` 为空 → 400。
2. **商品关联**：
   - `context.product_id` → `P-{id}` 放入 `products`；
   - 遍历在售商品，商品名与问题文本完整包含，或商品名任意 2 字片段出现在问题中即视为关联，追加 `P-{id}`。
3. **FAQ 优先**：`faq.match(question)` 命中关键词 → 直接返回固定话术（毫秒级、零成本、无幻觉）。
4. **DeepSeek 生成**：FAQ 未命中 → 组装消息 `system（含当前商品名称/描述/价格背景） + history + user question` 调 DeepSeek。
5. **降级兜底**：DeepSeek 未配置 key、超时、返回空或任何异常 → 返回 `FALLBACK_ANSWER`（"抱歉，我暂时无法准确回答这个问题……"），不向调用方暴露 500。

## 四、商家知识库

本地规则型 FAQ，覆盖商家客服最高频的三类咨询：

| 类别 | 关键词 | 固定话术要点 |
|---|---|---|
| 定制 | 定制、定做、刻字、印字、印logo、印刷、图案、个性化 | 支持刻字/印 logo/定制图案；下单备注或先联系卖家确认工期费用；定制商品一般不支持下单后无理由退换 |
| 售后 | 退货、退款、换货、售后、保修、坏了、质量问题、退换 | 签收 7 天内无理由退货（不影响二次销售）；质量问题 15 天内换货或保修；订单详情页发起申请并上传凭证 |
| 规格 | 尺寸、规格、尺码、大小、颜色、材质、参数、长宽、重量、容量 | 以商品详情页标注为准；页面未列可直接说明想了解的参数，由智能体查询或转接卖家 |

匹配实现：问题转小写后，对每个 `FaqEntry` 的关键词列表执行 `anyMatch(q::contains)`，命中即返回对应话术；未命中返回 `Optional.empty()` 交给 DeepSeek。

选型取舍：FAQ 仅三类几十条，硬编码即可做到零依赖、毫秒级、确定性强；未引入 Embedding + 向量库（RAG）。已知局限：关键词覆盖不全（换说法可能不命中）、多类关键词同时出现可能误命中；后续 FAQ 规模扩大时可改为向量检索，或加关键词权重/排除词。

## 五、DeepSeek 接入

- 调用方式：Spring 6 `RestClient`，`POST {base-url}/chat/completions`，`Authorization: Bearer <api-key>`。
- 模型：`deepseek-flash`，`max_tokens=800`；`system` 提示限定只回答购物相关问题，不编造商品信息。
- 配置：`agent.deepseek.api-key`（环境变量 `AGENT_DEEPSEEK_API_KEY`，yml 不保存明文）、`agent.deepseek.base-url`（默认 `https://api.deepseek.com`）。
- 超时：连接超时 **5s**、读取超时 **10s**（总上限约 15s）。
  - 连接 5s：覆盖 DNS/TLS/网络抖动，又不让用户等待过久；
  - 读取 10s：覆盖 Flash 模型正常响应（简单问题 1–2s、复杂问题 4–6s、高峰长尾 8–9s），超过 15s 对客服场景体验已不可接受；
  - 超时/异常不抛给调用方，由 `AgentChatService` 捕获后降级为兜底话术。
- 无状态：不保存会话，多轮由调用方通过 `history` 传入。

## 六、商家智能体体验页（agent.html）

- 左侧调用 `GET /api/agent/feed` 展示在售商品，点击商品设为当前咨询商品（写入 `context.product_id`）。
- 右侧调用 `POST /api/agent/chat` 对话，展示 `answer` 与 `products` 标签；提供 4 个快捷问题（刻字定制、退货、容量材质、非 FAQ 问题）。
- 顶部可填写 API Key（存 localStorage），底部可展开最近一次接口调用详情（URL、请求头、请求体、HTTP 状态、响应）。
- 买家端首页顶部已加「智能体体验」入口。

## 七、测试记录

环境：JDK 17、Spring Boot 4.0.8、H2、MockMvc。执行 `mvn test`。

### 7.1 `AgentChatIntegrationTest`（12 例，全绿）

| 用例 | 验证点 |
|---|---|
| faqCustomizationHit | FAQ 定制类命中，answer 含「定制/刻字」，回传 `context.product_id` |
| faqAfterSaleHit | FAQ 售后类命中，answer 含「售后政策 / 7 天」 |
| faqSpecHit | FAQ 规格类命中，answer 含「规格参数 / 商品详情页」 |
| nonFaqFallsBackWhenDeepSeekNotConfigured | 未配置 DeepSeek key 时返回 200 兜底话术，不 500 |
| productsEchoContextAndMatchByName | `context.product_id` 回传；问题提到商品名片段「保温杯」自动匹配商品 |
| multiTurnHistoryIsAccepted | 带 `history` 多轮上下文正常返回 |
| blankQuestionIsInvalid | `question` 空白 → 400 `INVALID_PARAMS`（`$.question`） |
| missingBearerIsUnauthorized | 缺 Authorization → 401 `UNAUTHORIZED` |
| missingApiVersionIsRejected | 缺 API-Version → 400 `INVALID_PARAMS` |
| chatWithoutIdempotencyKeyIsAccepted | 平台调用不带 Idempotency-Key → chat 仍正常返回 200 |
| idempotentReplay | 同 Idempotency-Key 重复请求回放响应并带 `Idempotent-Replayed: true` |
| discoveryDeclaresChat | `/.well-known/acp.json` 匿名可访问，含 `chat` 能力与端点 |

### 7.2 全链路与手动验证

- `agent_e2e_test.ps1`：覆盖 feed、鉴权 401、版本 400、Cart 增删改查、Checkout 创建/完成/幂等/404、chat FAQ 命中与 LLM 路径。
- 本地起 `java -jar target/online-shop.jar` 实测：FAQ 三类命中返回固定话术；非 FAQ 问题（配置了 `AGENT_DEEPSEEK_API_KEY`）走 DeepSeek 返回自然语言回复并注入商品背景（材质、价格）。
- 浏览器端到端验证 `agent.html`：商品列表加载 3 个商品、点击切换当前咨询商品、点击快捷问题返回含「定制」的回复、无错误气泡。
- 全量回归 `mvn test`：193 例全部通过（原 181 例 + 新增 12 例），失败/错误/跳过均为 0。

## 八、已知边界与后续

1. 公网联调由团队另验：cpolar 实例需拉取 `integration/iteration6` 重新打包重启，并配置 `AGENT_API_KEY`、`AGENT_DEEPSEEK_API_KEY`、`AGENT_PUBLIC_BASE_URL`；未配 DeepSeek key 时非 FAQ 问题只能返回兜底话术。
2. 关键词匹配为规则实现，存在覆盖不全与误命中可能，改进方向见 §四。
3. 演示页 `agent.html` 与 `agent_e2e_test.ps1` 中默认填了统一平台 key；若仓库公开或对外演示，建议改为页面手动输入 / 环境变量读取。
