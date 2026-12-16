# opsllm · 运维智能服务（LangChain / LangGraph）

给 `netops/backend/ops` 调的两个能力：**规程问答**（/qa）和**告警根因分析**（/rca）。
后端 `AiClient` 只会调这两个 POST，任何异常它都收敛成 `Optional.empty()` 后退化成离线结论 ——
所以本服务的原则是：**宁可降级，也不 500**。

## 启动

```powershell
cd D:\Paper\netops\opsllm
.\.venv\Scripts\python.exe -m uvicorn app.main:app --host 127.0.0.1 --port 8081
```

依赖已装在 `.venv`；重装用 `pip install -r requirements.txt`。

健康检查：`GET http://127.0.0.1:8081/health`

```json
{"status":"up","clauses":19,"llm":true,"chat":true,"model":"deepseek-chat","retrieval":"bm25","cache":true,"rca_graph":["select","judge","validate"]}
```

`llm=false` 表示没读到 key（走 mock/rule），不是服务挂了；`chat` 表示通用助手对话链是否可用（与 `llm` 同源）。

## 配置

`.env`（已被 `.gitignore` 忽略，模板见 `.env.example`）：

| 键 | 默认 | 说明 |
| --- | --- | --- |
| AI_BASE_URL | https://api.deepseek.com/v1 | 兼容 OpenAI 协议即可 |
| AI_API_KEY | 空 | 空＝降级模式 |
| AI_MODEL | deepseek-chat | |
| TOP_K | 4 | 每问检索条款数 |
| MIN_SCORE | 3.0 | BM25 低于此分当作「资料里没有」 |

## 代码结构

```
app/
  config.py     pydantic-settings 读 .env
  schemas.py    与后端 AiDtos 一一对应的报文模型
  corpus.py     规程 md -> List[Document]（按「第N条」切，metadata: id/doc/clause）
  retriever.py  BM25 包成 langchain BaseRetriever（ClauseRetriever）；查询侧带口语→书面词的同义词扩展
  llm.py        ChatOpenAI 工厂，无 key 返回 None
  prompts.py    qa / chat / rca 三套 ChatPromptTemplate
  chains.py     LCEL：qa_chain() / chat_chain() / rca_chain()，外加引用校验
  graph.py      LangGraph 三步图：select -> judge -> validate
  qa.py         QaService：检索 -> 命中走规程 RAG，没命中走通用助手对话（chat）
  rca.py        RcaService：一次 analyze 调整张图
  main.py       FastAPI：/health /qa /rca
```

## 问答（POST /qa）

请求 `{"question": "...", "top_k": 4, "history": [{"role": "user", "content": "..."}, {"role": "assistant", "content": "..."}]}`，返回 `{answer, sources[], hit, mode}`。`history` 可选，前端带最近 8 条，后端再截到最近 12 条。

两条路径：

1. **规程问答（RAG）**：检索命中条款 → 把 `[S1] [S2]` 编号喂给模型，回答里必须带编号；`hit` 就是「引用是否合法」的校验结果，`sources` 给出条款原文，前端展示出处。
2. **通用助手对话（chat）**：检索没命中 → 不再直接回「资料里没有相关规定」，而是走通用助手链自然回答（寒暄、概念解释、写作、翻译、编程、常识都可以；也可结合 `history` 接上下文）。`mode=chat`、`sources=[]`、`hit=false`；若问题像运维专业问题但规程库没收录，会先说明「规程库未检索到直接条款」再给通用建议。

| 情况 | mode | 行为 |
| --- | --- | --- |
| 命中条款、有 key、正常 | llm | 模型依据条款作答 + [Sn] 引用 |
| 命中条款、有 key、调用失败 | mock | 回答里写明「模型调用失败：…」并附原文 |
| 命中条款、无 key | mock | 直接给检索到的原文 |
| 未命中、有 key、正常 | chat | 通用助手自然对话（可带最近几轮上下文） |
| 未命中、有 key、调用失败 | mock | 提示模型调用失败，请稍后重试 |
| 未命中、无 key | rule | 「资料里没有相关规定。」 |

## 根因（POST /rca）

请求 `{alarms[], links[], window_minutes}`，返回 `{rootCauseAlarmNo, rootCauseDevice, reason, suggestion, evidence[], confidence, mode}`。

```
START -> select（规则打分：级别权重 + 0.5×链路度数 + 最早告警）
       -> judge（模型判断，只在 select 给出的候选里挑）
       -> validate（不在候选里 / 调模型失败 -> 用规则结论；mode=rule）
       -> END
```

单条告警直接跳过 judge（省一次调用），走 validate 输出规则结论。

## 已验证

- `/qa`「光模块收光功率过低…」→ mode=llm，引用 [S1][S3]，sources 命中《光传输设备故障处理规程》第五条。
- 换说法实测：`设备掉线了怎么办` → 命中《光传输设备故障处理规程》第四条 设备离线处置（同义词 掉线→离线）；
  `端口环回导致广播风暴怎么处理` → 命中同规程第七条 环路风暴处置（环回→环路）；`今天天气怎么样` → 有 key 时 `mode=chat` 正常闲聊，无 key 时 `rule`。
- 通用对话实测（经后端 `/api/ai/ask`）：`你好，你是谁？` → mode=chat 正常自我介绍；`我今天心情有点差，陪我聊两句` → mode=chat 共情回应；
  多轮追问（history 带「我叫小陈，在成都做通信运维」）`我刚才说我叫什么？在哪个城市？` → 答出「小陈 / 成都」；
  `光模块收光功率过低怎么处理` → 仍走 mode=llm、hit=true、sources=2 条；带 history 时同理不串味。
- `/rca` 三条级联告警 → mode=llm，root=ALBURST0001，confidence 0.85，evidence 3 条。
- 无 key 实例 → /qa mode=mock、/rca mode=rule，都不抛异常。
- 把 AI_BASE_URL 指到不可达地址 → /qa mode=mock（带失败原因）、/rca mode=rule。
- 经后端：`POST /api/ai/ask` → `mode=llm, degraded=false`；`POST /api/alarms/{id}/rca` → `mode=llm, degraded=false`。

## 缓存（Redis）

问答与根因结果都缓存在 Redis 里（`app/cache.py`，自写最小 RESP 客户端，不引 redis 包）：

- 键：`netops:llm:qa:<sha256(payload)[:24]>`、`netops:llm:rca:<sha256(payload)[:24]>`，payload 是请求体的规范化 JSON。
- TTL：`CACHE_TTL`，默认 3600 秒。
- **只缓存 mode=llm 的结果**：mock / rule 是降级输出，缓存下来会把临时故障固化。
- Redis 连不上就当作没有缓存：连接失败后 5 秒内快速失败（`_down_until`），不会拖慢每次请求。
- `/health` 里的 `"cache": true|false` 就是 Redis 探测结果。

实测：同一问题第二次请求 897ms → 16ms；`KEYS 'netops:*'` 能看到 `netops:llm:qa:*`，TTL 约 3600。

## 已知限制

- 检索是 BM25（ASCII 按词、中文按 bigram）+ **查询侧同义词扩展**（`retriever.py` 的 `SYNONYMS`：掉线/断线/失联→离线、断电/停电→失电、环回→环路、光衰→光功率 等，只扩查询不动索引），没有向量召回；规程里完全没写的主题仍会如实返回「资料里没有相关规定」。
- 条款按「第N条」切分，规程文件如果不是这个格式会切不出内容。
- 多轮上下文只用于通用对话兜底（`history`）；规程问答仍是按当前问题单轮检索，不把历史揉进 RAG 提示词。
