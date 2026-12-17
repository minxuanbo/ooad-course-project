# 高频读缓存（Task 15 / R43）

[总体结构图](backend-design.md#2-总体结构)中的 Redis 是可选的授权投影缓存。Functional 在副作用外壳访问缓存，纯决策不读 Redis。FullPower 的两个响应式身份 GET 另走响应式客户端。下文保留各次采样的实际策略，未采样的实现不套用同一收益。

缓存默认关闭。开启前需使用完整的首次建库 SQL 建立版本表、初始行及全部相关触发器。使用早期结构的旧库继续保持关闭。`APP_CACHE_ENABLED=true` 时，四种策略把通过逐请求准入的身份与权限投影使用 AES-GCM 加密后写入 Redis。同步用例通过 Spring Cache，FullPower 的两个响应式身份入口使用 Reactive Redis，二者共用存储键、加密和 JSON 格式。密文认证绑定完整缓存键。新键段为 `protected`，旧版投影按原 TTL 自然过期。

## 入口与工作负载

### 业务调用量抽样

在独立回环环境关闭 Redis 缓存，以采样版本的 Vue、RBAC、课程后端和本机课程接入网关运行同一组虚构用户工作流。浏览器用系统管理员、部门经理各登录一次，依次查看总览、人员管理、部门管理和「我的权限」。课程端用教师、学生、课程管理员分别登录，读取本人档案，并分别打开任课列表与教学班、选课列表与里程碑、全局课程与鉴权日志等业务入口。采样脚本驱动真实管理页面和课程 HTTP 接口。 [R43 工作流](../frontend/e2e/r43-cache-workload.spec.mjs)

在 RBAC 后端记录成功的 GET，匿名探活、登录写请求及静态文件不入表。统计在 RBAC 侧完成。采样版本的课程短码判断计入 `/auth/me`。新版课程登录还读取 `/auth/api-permissions` 集合，下表不包含该版本的重新采样。 [网关转发逻辑](../integrations/course/local_identity_gateway.py) · [正式网关对应逻辑](../integrations/course/deployment_gateway.py)

| RBAC 实际收到的读路径 | Structured | DDD |
| --- | ---: | ---: |
| `/auth/me` | 25 | 25 |
| `/api/me` | 8 | 8 |
| `/api/me/permissions` | 2 | 2 |
| `/api/overview` | 2 | 2 |
| `/api/users` | 2 | 2 |
| `/api/departments` | 2 | 2 |
| `/api/departments/tree` | 2 | 2 |
| `/api/authorization-logs` | 1 | 1 |
| `/auth/permissions/{permission}` | 0 | 0 |
| `/auth/api-permissions/{operationId}` | 0 | 0 |
| **成功读取合计** | **44** | **44** |

本次抽样的 Structured 和 DDD 中，`/auth/me` 和 `/api/me` 合计占 75%。这是本机工作流的调用分布，生产流量、角色比例与操作密度可能不同。

### 缓存选路与复用

| 路径 | 选用依据及使用方式 | 缓存命名空间 |
| --- | --- | --- |
| `GET /api/me` | 管理端每次导航重复读取，暖读减少抽样两种实现的 SQL | `rbac-identity` |
| `GET /auth/me` | 课程身份，以及课程业务请求经网关触发的逐次准入，均集中读取该投影 | `rbac-application-identity` |
| `GET /api/me/permissions` | 两类管理工作流均读取的权限详情，冷读成本较高，暖读每次减少 6 至 8 条 SQL，作为补充优化 | `rbac-permissions` |
| `GET /auth/permissions/{permission}` | 直接调用时复用已有外部身份投影，依据其中短码当次判断 | `rbac-application-identity` |
| `GET /auth/api-permissions/{operationId}` | 直接调用时复用已有外部身份投影，读取操作元数据后当次判断 | `rbac-application-identity` |

两个外部门禁入口从同一个人员与应用的投影取数，权限短码和 operationId 的判断结果不单独写入 Redis。外部目录的准入使用同一投影，目录结果实时查询。列表、审计及按筛选条件分页的结果仍从数据库读取。登录和退出也不使用投影缓存。外部暖读的本机样本没有显示稳定的 SQL 或尾延迟收益，保留默认关闭的配置，启用收益以实际负载为准。

### 复跑调用量抽样

1. 参照[课程本地联调](initialization.md#reproduction-6-课程系统本地联调)的原版独立副本、组件端口和服务配置，启动独立回环服务。各策略分别准备两个空库，RBAC 执行完整首次建库 SQL，课程后端完成自身建表。跳过万人导入与正式课程接入，直接使用下面的虚构数据。设置 `UI_FIXTURE_PASSWORD` 为本次虚构账号的口令，从仓库根运行 `python scripts/course_integration_fixture.py --r25 --output-dir .local/r43-fixtures`，输出目录每次使用新路径，或者两套策略复用同一份已生成的夹具和口令。分别将两份 SQL 导入对应数据库。
2. RBAC 进程设置 `APP_IDENTITY_ENABLED=true`、`APP_CACHE_ENABLED=false`，添加 Tomcat 参数 `--server.tomcat.accesslog.enabled=true`、`--server.tomcat.accesslog.rotate=false`、`--server.tomcat.accesslog.buffered=false`、`--server.tomcat.accesslog.pattern="%m %U %s"`。用 `server.tomcat.accesslog.directory` 指向本次独立日志目录。服务就绪后仅运行下面的工作流，切换策略时更换日志目录。
3. 检查所有目标均指向本次回环服务。管理 Vue 的 API_TARGET 和课程接入网关的上游均指向本次 RBAC，课程后端的 IDENTITY_BASE_URL 指向本次接入网关。首次运行时在 `frontend` 目录安装 Playwright Chromium（`npx playwright install chromium`），再设置 `UI_ACCEPTANCE=1`、`UI_BASE_URL` 和 `R43_COURSE_BASE_URL` 为相应的 `http://127.0.0.1:<端口>`（管理 Vue 和课程后端），保留同一 `UI_FIXTURE_PASSWORD`，运行 `npm run test:e2e -- r43-cache-workload.spec.mjs`。该工作流只执行登录与读取，每套策略应有 5 项通过。
4. 将 `$rbacAccessLog` 设为 RBAC 本次 access log 的路径后汇总。下例把外部门禁参数归为同一路径模板。

```powershell
Get-Content -LiteralPath $rbacAccessLog | ForEach-Object {
    if ($_ -match '^GET (/(?:api|auth)/\S+) 2\d\d$') {
        $Matches[1] -replace '^(/auth/(?:api-)?permissions)/[^/]+$', '$1/{参数}'
    }
} | Group-Object | Sort-Object Count -Descending | Select-Object Count, Name
```

## 版本、键与授权

- MySQL 首次建库创建单行 `authorization_cache_state`，授权相关表和接入元数据的触发器在原写事务更新版本 UUID。事务提交后版本与授权同时可见，回滚时两者同时撤回。RBAC2 规则、角色继承、部门、可信根导入来源及账号变更也走该版本。授权日志不更新版本。
- 授权投影读取使用 `REPEATABLE_READ`。版本和授权数据来自同一个 MySQL 快照，在途请求只会访问或写回该快照对应的键，撤权提交后开始的请求读取新键。
- 每次请求实时校验令牌和账号状态。管理端核对当前登录资格。外部端核对应用状态，并在 Redis 查询前重新确认本应用当前的有效授权和已配置的登录资格。成功后才读取或装配权限投影。
- Redis 键为 `<前缀>:cache:<命名空间>:protected:<MySQL 版本>:u<人员 ID>`，外部投影另含 `:s<应用短码>`。默认前缀 `rbac` 可用 `APP_CACHE_NAMESPACE` 区分，Redis 中仅存对应投影。当前版本及作用域下的键存在且可成功解码时才命中。重新建库的初始 UUID 也隔离旧库键。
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

JDK 21、MySQL 8.4.8 和 Redis 7.0.15。按已列入口每条独立回放 30 次冷读和 30 次暖读。此处的等量请求用于比较开销，业务频次见上面的独立抽样。表中耗时为 HTTP 毫秒数，统计包含真实准入和数据库授权版本。每个相位包含 30 次请求，冷命中率 0%，暖命中率 100%。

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

验证结果见[测试与验收](testing-acceptance.md#task15-redis-cache)。 Hibernate 查询计数保持 MVC 基线口径。FullPower 新旧路径的同数据对照另见[响应式验收](testing-acceptance.md#task18-reactive)。网络分区、Redis Sentinel/Cluster、生产命中率和内存上限属于后续运行环境验证。
