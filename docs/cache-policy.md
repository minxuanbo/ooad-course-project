# 高频读缓存策略（Task 15 / R43）

本页记录 RBAC 管理端与外部身份入口的高频读缓存：选中哪些接口、键和版本如何组成、写入后如何失效、Redis 不可用时如何降级，以及本机隔离 Redis 的复跑证据。缓存默认关闭，只有显式设置 `APP_CACHE_ENABLED=true` 才启用。

## 选路依据

按页面初始化和外部应用逐请求门禁的调用形态，先用同一数据与请求量采集冷、暖基线，再选路。以下接口每次页面进入或每次外部业务请求都会读取，且结果由角色继承、部门范围和启用状态共同派生：

| 接口 | 用途 | 策略 |
| --- | --- | --- |
| `GET /api/me` | 管理端本人身份、动态路由、管理级别和全局范围 | Structured / DDD |
| `GET /api/me/permissions` | 管理端跨应用有效权限并集与来源角色 | Structured / DDD |
| `GET /auth/me` | 外部应用身份、角色编码、短权限码和 API 映射 | Structured / DDD |
| `GET /auth/permissions/{permission}` | 外部应用单权限门禁 | Structured / DDD |
| `GET /auth/api-permissions/{operationId}` | 外部应用按操作标识门禁 | Structured / DDD |

页面列表、审计、角色/部门分页与人员详情不进入缓存：请求参数组合多、增长快、单次访问稀疏，缓存收益低于失效成本。

## 键与作用域

Spring Cache 命名空间与固定值类型：

| 命名空间 | 值类型 | 键组成 |
| --- | --- | --- |
| `rbac-identity` | `IdentityResult` | `版本 + ":u" + 人员ID` |
| `rbac-permissions` | `EffectivePermissionsResult` | `版本 + ":u" + 人员ID` |
| `rbac-application-identity` | `ApplicationIdentityResult` | `版本 + ":u" + 人员ID + ":s" + 应用短码` |

物理键为 `rbac:cache:<命名空间>:<键>`，共享版本保存在 `rbac:cache:version`。版本、人员和应用共同隔离作用域；组织范围、全局标记和继承来源已包含在人员投影内，随人员当前部门与角色链重算。

命中条件：调用方已通过上文请求级准入；Redis 中存在与当前共享版本、人员编号和环境短码一致的未过期键；读取与反序列化成功。任一条件不成立即按未命中查询数据库。

## 请求级准入

缓存只保存**准入检查之后**的投影。每次请求仍执行：

1. Bearer 令牌受众与签发者校验；
2. 账号存在且启用；
3. 管理端有效 RBAC 登录，或外部应用已登记、启用、CONNECTED 且账号有目标应用登录资格；
4. 外部目录与操作门禁：令牌、应用和账号每请求重验；`/auth/api-permissions/{operationId}` 每次重读操作元数据，`/auth/me` 等返回的路由集合来自当前授权投影（写提交后失效，故下一请求按新状态判断）。

缓存命中不会跳过上述检查。Meter 计数 `rbac.cache.requests{cache,result}` 区分 `hit`、`miss`、`error`。

## 失效与 TTL

- 任一成功（HTTP <400）的非 `GET/HEAD/OPTIONS` 业务写请求完成后，`CacheInvalidationInterceptor` 在 Controller 返回（业务事务已提交）后推进 `rbac:cache:version`。登录、退出只改进程内会话，不推进版本，避免每次登录清空全部用户快照；失败响应不推进。下一读请求使用新版本，旧键只等 TTL 回收。
- 失效按版本整体推进，不按业务表逐项登记；写频率远低于读频率，换取不遗漏人员和角色继承、部门挂载、应用启停、权限映射等全部写入口。
- 多实例共享同一 Redis 版本号；任一实例成功写后推进，其他实例下一请求即失效。角色继承、应用启停、权限映射等写入口都通过同一 MVC 失效点覆盖。
- 键在写入时带 TTL，默认 `60` 秒（`APP_CACHE_TTL_SECONDS`）。TTL 同时兜底写后推进失败或 Redis 短暂不可用后恢复的场景。
- 同一版本内的并发读共享同一快照；版本在方法调用前捕获，旧快照回写落在旧版本键，不会覆盖新版本。

## Redis 不可用时

启用缓存但 Redis 连接失败时：

- 版本读取失败返回本次调用独有的负数版本，键生成不抛错且不可能命中旧快照；
- 读取、写入、删除和命名空间清理均捕获连接与序列化异常；
- 按未命中执行真实数据库查询，响应成功，不把缓存故障转成业务错误；应用与账号准入仍逐请求执行；
- 连接/读取超时默认 `500ms`，可在 `application-core-runtime.yml` 通过 `REDIS_TIMEOUT`、`REDIS_CONNECT_TIMEOUT` 覆盖。
- 缓存是可选加速层，`management.health.redis.enabled=false`，Redis 故障不会让健康检查变红导致编排器重启服务；命中率、未命中率和故障次数通过 `rbac.cache.requests{cache,result}` 指标观察。

## 本机复跑

环境：本机 MySQL 9.6（`127.0.0.1:3307`，六个隔离测试库）、Windows Redis 5.0.14.1（`127.0.0.1:6380`，独立数据目录、关闭持久化）、Maven 3.8.5，Structured 与 DDD 分别运行。

```bash
# 隔离 Redis（工作目录自选，不提交二进制）
redis-server --port 6380 --bind 127.0.0.1 --dir <临时目录> --save "" --appendonly no

# 缓存行为、隔离、TTL、并发、写后失效、跨实例版本
RBAC_CORE_USER_TEST_DB_URL='jdbc:mysql://127.0.0.1:3307/rbac_core_t11_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC' \
RBAC_CORE_TEST_DB_USER=root RBAC_CORE_TEST_DB_PASSWORD= \
APP_BACKEND_STRATEGY=structured|ddd \
mvn -Dtest=R43EffectivePermissionCacheHttpTest test

# 外部应用身份缓存
RBAC_CORE_RESOURCE_TEST_DB_URL='jdbc:mysql://127.0.0.1:3307/rbac_core_t07_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC' \
RBAC_CORE_TEST_DB_USER=root RBAC_CORE_TEST_DB_PASSWORD= \
APP_BACKEND_STRATEGY=structured|ddd \
mvn -Dtest=R43ApplicationIdentityCacheHttpTest test

# Redis 不可用时回退
... mvn -Dtest=R43CacheRedisUnavailableHttpTest test

# 冷暖基线（结果写入 backend/target/cache-baseline.json）
... mvn -Dtest=R43CacheBaselineHttpTest test
```

未启动 Redis 时，缓存行为用例通过 JUnit assumption 跳过；默认回归（`APP_CACHE_ENABLED=false`）不需要 Redis。

## 采集结果（2026-12-10，本机隔离环境）

同一数据库、同一账号、同一 30 次请求序列；冷相位每次请求前清空 Redis，暖相位先填充再重复读取。`queries` 来自 Hibernate `prepareStatementCount`，包含令牌、账号和准入查询。

| 策略 | 接口 | 相位 | 命中率 | 查询/请求 | 平均 ms | P50 ms | P95 ms |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Structured | `/api/me/permissions` | 冷 | 0% | 13.0 | 56.6 | 53.3 | 84.7 |
| Structured | `/api/me/permissions` | 暖 | 100% | 5.0 | 26.2 | 26.0 | 33.3 |
| Structured | `/api/me` | 冷 | 0% | 11.0 | 42.0 | 40.7 | 56.7 |
| Structured | `/api/me` | 暖 | 100% | 5.0 | 22.4 | 21.6 | 31.7 |
| DDD | `/api/me/permissions` | 冷 | 0% | 15.0 | 51.0 | 48.7 | 65.8 |
| DDD | `/api/me/permissions` | 暖 | 100% | 9.0 | 24.6 | 24.7 | 30.3 |
| DDD | `/api/me` | 冷 | 0% | 14.0 | 35.3 | 36.0 | 42.5 |
| DDD | `/api/me` | 暖 | 100% | 9.0 | 23.1 | 22.2 | 31.3 |

阈值以采集基线为准并写进用例：暖相位命中率 ≥95%、冷相位命中率 0%、暖相位每请求查询数严格低于冷相位。实测暖命中率 100%；Structured 每请求查询减少 8 条（`/api/me/permissions`）和 6 条（`/api/me`），DDD 各减少 6 条和 5 条。暖相位保留的 5–9 条查询是逐请求令牌、账号状态和准入检查，不随缓存跳过。延迟为单机短样本，只作相对比较，不作为部署 SLA。

## 已验证与未验证

已在本机隔离 MySQL 与 Redis 验证：miss/hit、TTL 过期、写提交后失效、撤权直接改库后命中与写后重算、角色继承变更与应用停用后下一请求生效、人员与缓存键隔离、同版本 8 并发读、跨实例共享版本推进、Redis 连接拒绝时回退、Structured 与 DDD 双策略、冷暖命中率/延迟/查询负载基线。

直接绕过应用写入口修改数据库不会推进版本，旧快照最多保留一个 TTL；这不是应用内的撤权路径。未验证：多进程真实部署下的网络分区与恢复抖动、Redis Sentinel/Cluster、长期 TTL 与内存上限、生产流量下的延迟分布。#73 的 RBAC2 规则变更尚未合入 `main`，其集成验收待 Task 11 合入后补跑。部署启用前需在目标栈增加 Redis 服务并设置 `APP_CACHE_ENABLED`、`REDIS_HOST`、`REDIS_PORT`、`APP_CACHE_TTL_SECONDS`。
