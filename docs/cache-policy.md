# 高频读缓存（Task 15 / R43）

缓存默认关闭。开启前需使用完整的首次建库 SQL 建立版本表、初始行及全部相关触发器。使用早期结构的旧库继续保持关闭。`APP_CACHE_ENABLED=true` 时，Structured 与 DDD 通过 Spring Cache 把已通过准入的身份与权限投影保存在 Redis。

## 入口与工作负载

| 入口 | 业务调用场景 | 缓存命名空间 |
| --- | --- | --- |
| `GET /api/me` | 管理端导航、回到工作区和重新核验会话 | `rbac-identity` |
| `GET /api/me/permissions` | 「我的权限」页面打开或刷新 | `rbac-permissions` |
| `GET /auth/me` | 外部应用读取统一主体、角色和权限投影 | `rbac-application-identity` |
| `GET /auth/permissions/{permission}` | 外部应用按权限短码执行业务准入 | `rbac-application-identity` |
| `GET /auth/api-permissions/{operationId}` | 外部应用按操作标识执行业务准入 | `rbac-application-identity` |

基线从管理端会话与个人权限查询、课程身份与两类门禁三个入口场景构造。用相同虚构账号和相同 MySQL 数据，每条路径分别执行 30 次冷 HTTP 和 30 次暖 HTTP。冷相位每次请求前只清理本测试的对应缓存，暖相位先预热一次，随后才开始计数。该工作负载用于复跑同等请求量，生产流量分布仍待抽样。此前的课程接入日志显示业务读取主要访问 `/auth/me`，已有 `/api/me` 查询负载记录。匿名探活请求应排除在调用频率统计之外。 [课程调用记录](history/verification/release-evidence.md) · [管理读取负载](history/verification/ui-performance-evidence.md)

列表、审计及按多个筛选条件分页的接口仍从数据库读取。登录和退出不使用身份投影缓存。外部目录的权限判断也复用当前事务内已通过准入的应用投影，目录结果每次实时查询。

## 版本、键与授权

- MySQL 首次建库创建单行 `authorization_cache_state`，授权相关表和接入元数据的触发器在原写事务更新版本 UUID。事务提交后版本与授权同时可见，回滚时两者同时撤回。RBAC2 规则、角色继承、部门、可信根导入来源及账号变更也走该版本。授权日志不更新版本。
- 两套实现的授权投影读取使用 `REPEATABLE_READ`。版本和授权数据来自同一个 MySQL 快照，在途请求只会访问或写回该快照对应的键，撤权提交后开始的请求读取新键。
- 每次请求实时校验令牌和账号状态。管理端核对当前登录资格。外部端核对应用状态，并在 Redis 查询前重新确认本应用当前的有效授权和已配置的登录资格。成功后才读取或装配权限投影。
- Redis 键为 `<前缀>:cache:<命名空间>:<MySQL 版本>:u<人员 ID>`，外部投影另含 `:s<应用短码>`。默认前缀 `rbac` 可用 `APP_CACHE_NAMESPACE` 区分，Redis 中仅存对应投影。重新建库的初始 UUID 也隔离旧库键。
- Redis 连接或解码失败时跳过缓存结果，按当前 MySQL 快照装配。故障恢复后仍按 MySQL 当前版本查键。TTL 默认 60 秒，由 `APP_CACHE_TTL_SECONDS` 配置，用于回收缓存键。
- 默认 Redis 连接和读取超时为 500 ms，可通过 `REDIS_CONNECT_TIMEOUT` 和 `REDIS_TIMEOUT` 修改。独立指标 `rbac.cache.requests{cache,result}` 计数命中、未命中、读取错误。Redis 不纳入服务存活检查。

## 本机复跑

使用首次建库 SQL 的本机隔离 MySQL。按照现有后端测试配置设置 `RBAC_CORE_USER_TEST_DB_URL`、`RBAC_CORE_RESOURCE_TEST_DB_URL`、`RBAC_CORE_ROLE_TEST_DB_URL`、`RBAC_CORE_TEST_DB_USER` 和 `RBAC_CORE_TEST_DB_PASSWORD`。启动只在回环监听、关闭持久化的一次性 Redis，将其端口写入 `RBAC_CACHE_REDIS_PORT`。

```powershell
# 在仓库根设置一次性 Redis 的实际端口，再从 backend 执行。
$env:RBAC_CACHE_REDIS_PORT = '6380'
$selectors = 'R43EffectivePermissionCacheHttpTest,R43ApplicationIdentityCacheHttpTest,R43CacheRedisUnavailableHttpTest,R43CacheBaselineHttpTest,R42RoleConstraintHttpTest'
Push-Location backend
try {
    foreach ($strategy in 'structured','ddd') {
        $env:APP_BACKEND_STRATEGY = $strategy
        mvn "-Dtest=$selectors" '-Djacoco.skip=true' test
        if ($LASTEXITCODE -ne 0) { throw "R43/R42 verification failed for $strategy" }
        Copy-Item target/cache-baseline.json "target/cache-baseline-$strategy.json"
        Copy-Item target/cache-external-baseline.json "target/cache-external-baseline-$strategy.json"
    }
} finally {
    Pop-Location
}
```

用例只接受回环地址，使用随机命名空间，清理仅扫描本次测试的键。未选择 Redis 端口时仅跳过 Redis 命中相关用例，持续连接失败和 MySQL 版本回滚仍可验证。基线的 `queriesPerRequest` 来自 Hibernate 语句计数，包含每次缓存读取的授权版本查询，命中率以 30 次计时请求为分母。

## 本机冷暖测量

JDK 21、MySQL 8.4.8 和 Redis 7.0.15。表中耗时为 HTTP 毫秒数，统计包含真实准入和数据库授权版本。每个相位包含 30 次请求，冷命中率 0%，暖命中率 100%。

| 策略 | 请求 | SQL/请求 冷→暖 | 平均 ms 冷→暖 | P50 ms 冷→暖 | P95 ms 冷→暖 |
| --- | --- | --- | --- | --- | --- |
| Structured | `/api/me` | 12.00 → 6.00 | 20.93 → 11.48 | 20.57 → 11.13 | 27.61 → 14.53 |
| Structured | `/api/me/permissions` | 14.00 → 6.00 | 26.48 → 13.68 | 24.41 → 13.57 | 35.73 → 16.24 |
| Structured | `/auth/me` | 10.00 → 9.00 | 20.58 → 26.12 | 20.05 → 25.42 | 25.39 → 31.28 |
| Structured | `/auth/permissions/MTR` | 12.00 → 11.00 | 29.90 → 26.91 | 28.83 → 23.93 | 38.96 → 62.42 |
| Structured | `/auth/api-permissions/createTerm` | 13.00 → 12.00 | 32.15 → 29.40 | 30.66 → 26.04 | 38.97 → 62.45 |
| DDD | `/api/me` | 15.00 → 10.00 | 22.27 → 11.28 | 20.42 → 10.80 | 32.32 → 15.40 |
| DDD | `/api/me/permissions` | 16.00 → 10.00 | 24.42 → 14.82 | 22.50 → 14.11 | 27.45 → 18.88 |
| DDD | `/auth/me` | 11.00 → 11.00 | 25.23 → 23.70 | 23.11 → 22.92 | 36.46 → 29.24 |
| DDD | `/auth/permissions/MTR` | 13.00 → 13.00 | 26.95 → 20.37 | 24.80 → 19.97 | 31.78 → 27.01 |
| DDD | `/auth/api-permissions/createTerm` | 14.00 → 14.00 | 27.07 → 21.26 | 25.34 → 20.37 | 36.07 → 26.28 |

两个管理入口的暖读减少数据库查询。Structured 的外部暖读各减少一条查询，DDD 仍需读取相同的领域事实以完成当次准入，查询数与冷读相同。耗时来自单机短样本，生产命中率和延迟需结合业务流量确认。

验证结果见[测试与验收](testing-acceptance.md#task15-redis-cache)。网络分区、Redis Sentinel/Cluster、生产命中率和内存上限属于后续运行环境验证。
