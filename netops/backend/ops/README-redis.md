# Redis 用法（后端 ops）

Redis 在这个服务里只做三件事：验证码、告警去重、缓存与限流。**它不是数据源**：
所有 Redis 调用都 try/catch 包着，连不上就当未命中/未限流，接口不会因为 Redis 挂掉而失败。

## 键空间

| 键 | 类型 | TTL | 写入方 | 说明 |
|---|---|---|---|---|
| netops:captcha:{key} | string | 120s | CaptchaService | 图形验证码答案，Redis 不可用回落本机 Map |
| netops:alarm:dedupe:{deviceId}:{type}:{时间窗} | string(setIfAbsent) | 10min | AlarmService.markInRedis | 10 分钟窗口内的重复告警；不可用时回落数据库同键+时间窗判断 |
| netops:login:fail:{username} | string(INCR) | 5min | LoginGuard.onFailure | 连续失败次数，首次写入时设 TTL |
| netops:login:lock:{username} | string | 15min | LoginGuard.onFailure | 失败满 5 次写入；存在即拒绝登录（正确密码也拒） |
| netops:cache:dict:{dictType} | string(JSON) | 300s | CacheService | sys_dict 按类型缓存 |
| netops:cache:sites:{ver}:all | string(JSON) | 60s | CacheService | 站点下拉全量，写操作 bump 版本号 |
| netops:cache:overview:{ver}:d{days} | string(JSON) | 30s | CacheService | 统计概览，工单/告警状态变更即 bump |
| netops:cache:ver:{name} | string(INCR) | 无 | CacheService.bump | 版本号；旧版本的缓存条目到期自然消失，不用 SCAN 删 |

opsllm 侧的检索/根因结果缓存另有一套键（netops:llm:*），见 opsllm/README.md。

## 登录限流

- 同一用户名 5 分钟内失败 5 次 → 锁 15 分钟，抛 BizException(429, "登录失败次数过多，请 15 分钟后再试")。
- GlobalExceptionHandler 把 code=429 映射成 HTTP 429（此前只映射 401/403/404，其余全落 400）。
- 验证码先校验：验证码错了不计入失败次数，避免有人用错验证码把别人锁死。
- 登录成功清空计数与锁。

## 缓存失效策略

不用「写时删具体键」，而用版本号：CacheService.bump("stats") 让版本 +1，
新请求的键名随之改变（旧键留到 TTL 到期）。写入方：

- TicketService：dispatch / submit / accept / reject
- AlarmService：ingest（新告警）、confirm（建单）
- SiteService：create / update / delete

## 构建说明（本机没有 mvn）

改完后端只能打补丁：源码在 src/main/java，编译用 D:\\TemurinJDK\\bin：

1. 解出运行期依赖：fat jar 的 BOOT-INF/lib（108 个 jar）与 BOOT-INF/classes，放到 .tmp/opsfix 下；
2. 编译：**必须带 -parameters**，否则 @PathVariable 取不到参数名；
   javac -encoding UTF-8 --release 17 -parameters -nowarn -cp "D:\\Paper\\.tmp\\opsfix\\appcls;D:\\Paper\\.tmp\\opsfix\\lib\\*" -d "D:\\Paper\\.tmp\\opsfix\\classes" <改动的 .java>
3. 打包：目录结构必须是 BOOT-INF/classes。直接 -C classes 会把类写进 jar 根目录，被 AppClassLoader 先加载到，启动时报 NoClassDefFoundError；
   jar --update --file target\\ops-0.0.1-SNAPSHOT.jar -C "D:\\Paper\\.tmp\\opsfix\\stage" BOOT-INF/classes

改之前的原始 jar 备份：target/ops-0.0.1-SNAPSHOT.jar.bak-before-redis。

## 两个坑（都踩过）

1. **Jackson 版本**：Boot 4 自带 Jackson 3（tools.jackson.*）。Jackson 2 的 mapper 没有 JavaTimeModule，
   序列化带 LocalDateTime 的实体会抛 Java 8 date/time not supported，而异常被吞掉就表现为「缓存永远不命中」。
   CacheService 现在用 tools.jackson.databind.json.JsonMapper。
2. **@PathVariable 参数名**：javac 不加 -parameters 时反射拿不到参数名，
   /api/meta/dicts/{dictType} 会 500：Name for argument of type [String] not specified。
