# 测试与验收

**2026-12-18 个人工作台与菜单定向回归**

在本机隔离 MySQL、Redis 和 MongoDB 上运行 R03–R05、R07、R19、R27、R32、R33 和 R36，Structured、DDD、Functional、FullPower 各 131 项通过。各策略复用相同场景。重点核对本人应用筛选、撤权、最近登录与公司统计隔离，以及三项详情随菜单读取、写操作独立拒绝。

前端类型检查与生产构建通过，73 项单元、98 项可控响应渲染、10 项布局及 6 项隔离服务浏览器验证通过。Python 离线测试 23 项通过。新标签页检查登记地址与隔离属性，未验证外部系统登录。本轮未执行全量后端回归或线上验收。

**2026-12-17 前端界面复核**

[PR #120](https://github.com/minxuanbo/ooad-course-project/pull/120) 对应前端变更 `2c38e97`。旧版 `e3033d0` 的加号偏离按钮中心约 2.59 像素，且缺少独立授权规则区。修订后偏移为 0。OpenAPI 类型一致性与 Vue 类型检查通过，67 项单元和 93 项 Chrome 渲染通过。复核了桌面与 390 像素宽度。渲染使用可控 HTTP 夹具，未连接真实后端或线上库。见 [R17](../frontend/render-tests/r17-applications.spec.mjs) 和 [R42](../frontend/render-tests/r42-role-constraints.spec.mjs)。

当前 [R01–R45 验证结果](#task19-checks) 与下列早期版本的实测分开记录。 [需求说明](requirements.md)

2026-11-29 在 Task 1 独立工作树对 `56437d6` 执行了下列回归，各项均无失败、错误或跳过。

| 测试 | 通过数 |
| --- | --- |
| 后端 Maven 完整套件，MySQL 8.4 隔离库 | Structured 387 项，DDD 387 项 |
| RBAC 前端 | 单元 54 项，构建后渲染 25 项，模拟浏览器布局 8 项 |
| 真实 Chrome 浏览器 | Structured 后端与虚构账号夹具，15 项 |
| Python | 接入及审计脚本 46 项，后端工具 9 项 |

验证中修正了迁移后的文件引用、基线读取范围以及浏览器夹具和断言。角色表单覆盖键盘保存、结果持久化和按 Escape 关闭后的焦点恢复。基线的保存刷新期间原按钮可能禁用，焦点不会回到该按钮。本次使用本机隔离数据库，未生成 JaCoCo 报告。

本页按验证目标组织执行入口与证据。设计文字、打包、静态审核、运行测试及老师验收分别记录；旧版本成绩不替代新修改后的实测。

## 现场检查与实测边界

按老师给出的顺序演示。以下分工按岗位列出，组内现场指定姓名。四套指 RBAC 的 Structured、DDD、FullPower 和 Functional。老师的课程工程保持原样，使用 `64ef8e8` 独立导出。记录每次演练的提交、镜像摘要、实际策略、开始与结束时间、脱敏请求编号和异常处置。同一站若更换制品，单独记录。本文未填入任何正式集群的本轮通过结论。

### 五站顺序与失败处理

| 站点与演示人 | 入口及前置 | 现场操作与预期 | 已有证据与失败恢复 |
| --- | --- | --- | --- |
| 1 运维同学 | 获授权的 manager、发布清单和备份校验，[Swarm 服务定义](../deploy/stack.yml) | 按[部署第 6 节](../deploy/README.md#6-老师验收与日志)展示节点、任务、副本、镜像和健康状态。应用期望副本为 1，node-exporter 按符合条件的节点数核对。只公开课程与 RBAC 前端 | 本机已校验 12 种配置组合。实际节点和镜像未核验。副本不足先看任务错误与节点条件，必要时恢复旧清单，禁止重做初始化 |
| 2 前端与接入同学 | 两个前端、隔离浏览器会话、非维护者演示账号和授权管理员。准备有教师档案、有学生档案及无档案的虚构员工，均具课程准入 | 打开 RBAC 层日志，重复读本人身份，执行下文的授撤。分别查看 Redis、MongoDB、课程独立审计。用课程原前端选端，核对授权集合与单项，再验证对象级拒绝 | [新版接入验证](#course-identity-113)是本机结果。正式数据待查。若端别不符先核对课程档案和主体绑定，禁止强行改绑。演练结束恢复临时授权 |
| 3 测试同学 | [需求](requirements.md)选择 R01、R02、R05、R15、R16，打开同编号用例和测试文件 | 正确凭据与登录资格应成功，无效凭据返回 401。授撤后原会话权限变化，锁后撤权和最后维护者检查应阻止非法写入。对应源码见下表 | 已核对 45 条需求与 314 份编号测试引用。失败时分开检查测试夹具、实际 Controller 响应和事务后关联。只在专库复验，不向部署库运行回归 |
| 4 设计同学 | [体系结构与设计原则](backend-design.md#17-四套实现的设计与差异)、[领域模型](domain-model.md#人员授权的两个领域模型) | 固定同一替换请求，指出 Structured 的事务脚本、DDD 的新对象、满血人员主动查询角色目录，再展开 Functional 的纯计划与外壳。逐项说明七项原则的局限 | 对照 56 项接口及 2 类离线入口，89 组图件。若图与运行版本冲突，核对提交、方法和生成源后重绘 |
| 5 后端同学 | [构建依赖](../backend/pom.xml)、内网指标和日志，四个独立的本机测试环境 | 按下表先展示依赖与开关，再用真实调用和专库断言说明技术的使用。每次只启一套，切换后重新登录 | [本机后端回归](#course-identity-113)已有四套记录。现场同版切换待做。启动失败查看选型、驱动及网络，回到上一次可用策略，不在一个服务中混用两套 |

### 第二站的复现路径

1. 管理端使用只由一个临时角色提供公司统计读取权的普通员工，登录资格单独保留。管理员用另一账号操作。员工登录后直接请求 `GET /api/overview` 并重复读取 `GET /api/me`。记录身份投影 TTL、当前版本和命中指标增量。撤销唯一总览来源，原令牌继续请求 `GET /api/overview` 应为 403。再次读取本人身份应成功且不含原能力。恢复授权再读总览应成功。仍可访问时先检查其他直接角色和父链。
2. 从成功登录和拒绝响应各取一个 X-Request-Id，按[部署指南](../deploy/README.md#62-用同一员工关联三个观察点)投影 MongoDB 的 request_id、event_type、allowed 和 http_status。运行日志显示调用与耗时，RBAC 审计记录准入决定，课程业务审计在独立 MySQL。不得展示 JWT、密码、完整号码或真实档案。
3. 课程按所选入口先查本地档案。只有课程登录资格、无其他全局码时，RBAC 集合应为 `{"operationIds":[]}`。有相应档案才能进入所选端，缺档案时原版课程可先返回 404。对有授权的教师，在课程服务日志追踪 listApiPermissions 和 SpringSecurityLoginContextGateway.authenticate，与 RBAC 的 [apiPermissions](../backend/src/main/java/com/municipal/rbaccore/api/identity/ApplicationIdentityController.java) 对时。用同一应用会话对照集合与单项 CV，区分单项返回 false、HTTP 拒绝与未知码。在独立演示库选一门已有的申请状态课程（APPLICATION=1），当前教师不是该门课的教学组长。通过课程后端 `POST /courses/{courseId}/submit-review` 核对 403，再由有权者回读仍为申请状态。CourseDetailController.submitCourseReview 进入 DddCourseService.submitCourseReview 或满血版 Course.submitReview，调用 requireLeader 判断该门课的教学组长，CV 不能代替这项检查。该对象级演示仍待现场验证。课程 Security 上下文由课程装配，RBAC 不定义师生身份。对照 [R25 本机探针](../scripts/r25_course_login_probe.py) 的仅登录、教师任课、学生选课、全局权限集合和逐项断言。该脚本依赖隔离夹具且会临时改权，不向现场业务库运行。
4. 双端演示使用不同浏览器上下文并注意单会话撤销。若重登使旧令牌失效，先重新建立基线。验证撤权期间保持原令牌，避免把 401 当成 403。匿名入口探针只证明请求被拒绝，不能证明有凭据的授权码判断。

### 第三站的测试源码

| 需求与等价类 | 后端入口 | 前端入口 |
| --- | --- | --- |
| R01 登录成功，R02 凭据错误 | [成功](../backend/src/test/java/com/municipal/rbaccore/r01/R01ManagementLoginHttpTest.java) · [拒绝](../backend/src/test/java/com/municipal/rbaccore/r02/R02ManagementLoginRejectionHttpTest.java) | [R01 登录渲染](../frontend/render-tests/r01-login-render.spec.mjs) · [R02 浏览器](../frontend/e2e/r02-structured.spec.mjs) |
| R05 原令牌撤权与恢复 | [人员撤权](../backend/src/test/java/com/municipal/rbaccore/r05/R05PersonnelRevocationHttpTest.java) | [R05 工作流](../frontend/e2e/r05-structured.spec.mjs) |
| R15 只核验实际增删，R16 末位保护 | [授撤](../backend/src/test/java/com/municipal/rbaccore/r15/R15PersonnelRoleGrantHttpTest.java) · [维护者](../backend/src/test/java/com/municipal/rbaccore/r16/R16HttpMaintenanceProtectionTest.java) | [R15 锁定项](../frontend/tests/r15-management.test.mjs) · [R16 拒绝与草稿](../frontend/e2e/r16-structured.spec.mjs) |

### 第五站的 Spring 技术核对

下表按 `backend/src/main/java/com/municipal/rbaccore` 下的实际类定位。课程端对照第二站的 SpringSecurityLoginContextGateway.authenticate 和 requireLeader，分别确认全局码装载和课程对象判定。运行证据须绑定当次请求。依赖可解析、Bean 已装配、一次请求实际使用了该组件是三个不同的检查点。

| 依赖 | 装配与调用位置 | 可观察证据 |
| --- | --- | --- |
| starter-web、starter-aop | MVC 的 UserController.replaceRoles 调用公共端口。@Managed 经 [ManagedAspect.authorize](../backend/src/main/java/com/municipal/rbaccore/infrastructure/security/ManagedAspect.java) 校验，LayerLoggingAspect 记录调用 | 记录同一请求的层日志与状态。比较有权、无权和撤权后的请求，不能用按钮隐藏证明服务器鉴权 |
| starter-data-jpa、Spring 事务 | 管理写使用 Service 事务、READ_COMMITTED 和可信根锁。锁后重读当前操作者。DDD 和满血通过仓储适配器写回，保留 K17 和约束后才提交 | 查看 [R16 的并发及回滚断言](../backend/src/test/java/com/municipal/rbaccore/r16/R16PersonnelMaintenanceProtectionTest.java)、[等待根锁后重新鉴权](../backend/src/test/java/com/municipal/rbaccore/r16/R16ResourceContractTest.java)和 [R42 约束 HTTP](../backend/src/test/java/com/municipal/rbaccore/r42/R42RoleConstraintHttpTest.java)。列表快照与写锁的隔离选择见[事务设计](backend-design.md#9-事务与一致性) |
| spring-webflux、spring-data-r2dbc、r2dbc-pool、r2dbc-mysql | [FullPowerReactiveConfiguration](../backend/src/main/java/com/municipal/rbaccore/config/FullPowerReactiveConfiguration.java) 默认在满血产品路径启用，外部端点另需身份开关。ReactiveIdentityRouting 只分流两个身份 GET，R2dbcIdentitySource.snapshot 用 TransactionalOperator 在 REPEATABLE_READ 快照读取 | 查 ReactiveIdentityHttp、R2dbcIdentitySource.snapshot 日志，按 path 对比 rbac.fullpower.reactive.requests 的变化并核对 rbac.fullpower.reactive.connections。R45 还对比处理前后 Hibernate 预编译语句计数，要求没有新增 JDBC 查询。结合 [R45](../backend/src/test/java/com/municipal/rbaccore/r45/R45ReactiveIdentityHttpTest.java) 的路由、MVC 目录、超时、取消与归还连接断言。不能由线程名推断整套后端响应式 |
| starter-cache、starter-data-redis | APP_CACHE_ENABLED=true 时 [CacheConfiguration](../backend/src/main/java/com/municipal/rbaccore/infrastructure/cache/CacheConfiguration.java) 装配同步 CacheManager。满血的响应式身份读使用 ReactiveRedisIdentityCache | 观察带 protected 段的键、TTL 和 rbac.cache.requests 标签，按[缓存验证](cache-policy.md)比较冷暖读和故障回退。缓存关闭或错误回源不能记作命中 |
| starter-data-mongodb | [MongoAuditStore.append](../backend/src/main/java/com/municipal/rbaccore/infrastructure/logging/MongoAuditStore.java) 使用副本集事务与多数派写。请求过滤器和响应式拒绝路径把事件交给审计适配器 | 以请求编号核对 authorization_logs。对照 [R27](../backend/src/test/java/com/municipal/rbaccore/r27/R27AuditRecordingHttpTest.java) 和 [R29](../backend/src/test/java/com/municipal/rbaccore/r29/R29AuditStoreRecoveryTest.java)。写入故障需追查 AuditWriteFailure，健康页不能证明已落库 |

### 现场问答

- **怎样扩展 RBAC2？** 从 [StandardConstraintTypes](../backend/src/main/java/com/municipal/rbaccore/service/ddd/domain/model/constraint/StandardConstraintTypes.java) 的 description、accepts 和 permits 看表单声明、定义合法性与成员判定。基数允许零项，互斥限制最多一项，共现要求触发后具备全部配套项。新规则须在四套各自的规则注册处接入，覆盖直接配置与父链去重、创建规则时的存量冲突和写后回滚。若改变字段或枚举范围，同步契约与页面。
- **为什么有三种保护？** [BCryptPasswordHashing](../backend/src/main/java/com/municipal/rbaccore/infrastructure/security/BCryptPasswordHashing.java) 对口令加盐并用 matches 验证。[PersonnelProtection](../backend/src/main/java/com/municipal/rbaccore/infrastructure/persistence/protection/PersonnelProtection.java) 用 AES-GCM 保护需要解密的字段，用 HMAC 做手机号检索索引及关联完整性校验。用 [R44](../backend/src/test/java/com/municipal/rbaccore/r44/R44RoleMembershipHttpTest.java) 核对被篡改的关系。课堂不改正式数据。
- **为何不等 TTL 到期？** 授权关系与版本在同一 MySQL 事务更新。提交后下一次读改用新版本，回滚则两者都不变。Redis 故障回源，MySQL 无法确认准入时不能凭旧投影放行。用 [R43](../backend/src/test/java/com/municipal/rbaccore/r43/R43CacheRedisUnavailableHttpTest.java) 对照。
- **Swarm 重启后会怎样？** 两端后端单副本，stop-first 期间可能短时不可用。RBAC 进程内会话随重启失效。先查任务与依赖再重新登录。不得将重启描述为高可用切换。

### 本轮记录

2026-12-17，配置基线为 [#117](https://github.com/minxuanbo/ooad-course-project/pull/117)。本机 16 项后端工具测试通过，12 种两端策略组合渲染通过。用本机 HTTP 替身核对入口检查脚本的 12 个预期响应，用 Docker 命令替身核对 FullPower 两个首次授权阶段的参数。后两项没有启动真实容器。仓库静态核对未发现上述五类 Spring 路径缺少构建依赖。正式演练待 [#102](https://github.com/minxuanbo/ooad-course-project/issues/102) 完成，实际结果、演示人、请求编号和恢复记录在 [#103](https://github.com/minxuanbo/ooad-course-project/issues/103) 按站核销。

## 1. 当前状态与证据

<a id="course-identity-113"></a>

### 新版课程适配 · #113

2026-12-17 使用老师原版 `64ef8e8` 的独立导出，未应用补丁。RBAC 与课程分别以 DDD、FullPower 同策略联调，每组使用独立的本机 MySQL、MongoDB、Redis 与回环网关。按[接入说明](course-integration.md)运行 R25，各 66 项真实 HTTP 检查通过。FullPower 组合使用原版课程生产前端、关闭 Mock，在 Chrome 核对 6 个选端场景。上一版本的 142 项对应旧入口。

教师入口在课程日志中可追到 `listApiPermissions`、`SpringSecurityLoginContextGateway.authenticate`，RBAC 日志可追到 `ApplicationIdentityController.apiPermissions`。同一会话撤权后全局目录从 200 变为 403，恢复后为 200。未记录令牌或口令。测试验证调用路径和实际访问结果，未读取 JVM 内存。无档案账号 RBAC 准入成功，原版课程两端均为 404。

审查发现原版课程允许改绑已有教师档案，已在接入网关增加冲突核对。复验使用 Structured RBAC 和 FullPower 课程，68 项 HTTP、6 项原版课程 Chrome、5 项双系统工作流及 53 项脚本测试通过。回读 14 号教师和 16 号学生，原主体 17、28 均未改变。上述 66 项是增加冲突检查前的批次。另以 Functional RBAC 和 Structured 课程实测过相同的 66 项和 5 项工作流。

RBAC 后端全量在四个本机隔离环境各执行 547 项。Structured、DDD、Functional 各通过 541 项，跳过 FullPower 专属 R45 的 6 项。FullPower 全部通过。审查增加同名免鉴权旧操作与停用短码冲突断言后，R23、R41 在四套各复验 8 项，均通过。前端类型检查、契约同源核对和两张身份类图复核通过。未部署，未更新远端 Apifox。

<a id="task19-checks"></a>

### Task 19 · 需求与同版回归

2026-12-17 在 `66c6b6f` 基础上补齐测试，见 `acc9f95` 和 [#100](https://github.com/minxuanbo/ooad-course-project/issues/100)。各批次使用独立工作目录。两批清单分别核对 backend、api、deploy 下 784 个文件的 SHA-256，与提交内容一致。前端、脚本按各自入口单独运行。未改生产代码、HTTP 契约或正式环境。

| 入口 | 通过 | 跳过 | 范围 |
| --- | ---: | ---: | --- |
| Structured | 539 | 6 | Maven 全量 |
| DDD | 539 | 6 | Maven 全量 |
| Functional | 539 | 6 | Maven 全量 |
| FullPower | 545 | 0 | Maven 全量，包含 R45 的 6 项 |
| Vue 单元 / 渲染 / 布局 | 67 / 89 / 10 | 0 | 渲染、布局使用模拟响应。类型检查与生产构建通过 |
| RBAC Chrome | 26 | 0 | FullPower 产品包，真实 HTTP，启用缓存 |
| 双系统工作流 | 5 | 0 | 2 项管理页面，3 项课程 HTTP |
| R25 课程登录 | 142 | 0 | 真实 HTTP 检查，既有独立课程接入副本 |
| Python | 51 / 13 | 0 | scripts/tests 与 backend/scripts/tests |

最终复跑无失败或错误。前三套跳过的都是限定 FullPower 的 R45。共享套件包括针对特定实现的白盒测试，四套的数量不能相加作为独立需求覆盖数。R05 修正总览提示断言并隔离测试角色，避免异常退出影响 R08、R13。R29 从角色布局用例拆出日志详情，分别验证有权查看和缺权隐藏。R03 分开验证已登记登录项和旧接入，R09 区分未知部门与已删除部门。

**审查修订后的复验**

上表全量结果对应 `acc9f95`。随后调整了测试和文档，未修改生产实现。以下结果单列，不与上一批相加。

- 在相同的四套隔离环境中，按下方 Maven 命令追加 `-Dtest=R03ExternalIdentityContractTest,R07ScopedOverviewHttpTest,R13DepartmentRolePermissionUnionHttpTest,R35BootstrapAuthorizationHttpTest,R40InitialAdministratorOrderingHttpTest,R42RoleConstraintHttpTest`，每套 26 项通过，失败、错误、跳过均为 0。复核首次授权在写人员角色及回执失败时均整体回滚、无初始化来源时按 ID 分页、违反共现约束后原关联未变。
- R31 新增跨应用同码、筛选无结果、清空确认和重新打开的渲染场景。重新执行 `npm run test:render`，生产构建成功，全部 90 项通过，0 跳过。该场景使用模拟 HTTP。
- 需求链接校验覆盖 R01–R45 与 313 份编号测试源码，未发现引用错误。分别在内存中删去 R45 和重复引用 R01 的同一源码，均能检出。脚本检查文件和编号，业务断言见[逐项核验](requirements/coverage.md)。

**复跑条件**

- JDK 21、MySQL 8.4.8、MongoDB 8.0.17 单节点测试副本集、Redis 5.0.14.1、Node.js 24.18.0。根据[专库配置](../backend/README.md#2-本地回归与隔离)按策略准备 6 个测试库，设置回环 MongoDB、Redis、测试加密密钥和 `APP_BACKEND_STRATEGY`，分别运行 `mvn -B -ntp -o -f backend/pom.xml -Djacoco.skip=true -DfailIfNoTests=true test`。本轮不生成 JaCoCo。
- 在 frontend 执行 `npm ci`、`npm run typecheck`、`npm test`、`npm run test:render` 和 `npx playwright test --config playwright.layout.config.mjs`。用[虚构 UI 夹具](../scripts/ui_acceptance_fixture.py)新建隔离库，设置 `UI_ACCEPTANCE=1`、回环 `UI_BASE_URL`、`API_TARGET` 及夹具口令。使用本机 Chrome 跑 `npm run test:e2e -- --grep-invert TC-R43`，R43 在[双系统夹具](cache-policy.md)另跑。这里复核工作流，不重测历史吞吐。
- 在仓库根执行 `python scripts/verify_requirement_links.py`。配置临时课程审计 MySQL 的 `DEPLOY_TEST_DB_FILE` 后分别执行 `python -m unittest discover -s scripts/tests` 与 `python -m unittest discover -s backend/scripts/tests`。R25 使用 [--r25-only 探针](../scripts/verify_course_integration.py)，只指向新建虚构数据的回环 RBAC 和课程服务。
- R29-G 另用四套产品包分别验证。记录登录事件后只停止本轮专用 MongoDB，匿名详情返回 401，未获权的列表返回 403，已获权的列表和详情均返回 503。创建角色仍返回 201。按原目录恢复后回读旧记录及最新请求，断连期间的失败事件没有补写。

**现场核对**

打开[需求说明](requirements.md)的 R05 和[认证用例](requirements/authentication-cases.md)，对照[浏览器测试](../frontend/e2e/r05-structured.spec.mjs)与[写入回滚测试](../backend/src/test/java/com/municipal/rbaccore/r05/R05ResourceContractTest.java)。同一会话保留登录权，停用提供总览的角色后接口拒绝，恢复后允许。再看数据库拒绝映射写入时原令牌的读取结果。

本次课程联调使用原有接入副本的 DDD 产品包。新版课程 `64ef8e8` 需要全量 API 权限接口，差异见 [#113](https://github.com/minxuanbo/ooad-course-project/issues/113)。未验证该新版、Swarm 部署或正式数据，未对课程前端做本轮浏览器验收。

<a id="task18-reactive"></a>

### Task 18 · FullPower 高频身份响应式读取

2026-12-12 至 13 日，在本机隔离 MySQL 8.4.8、MongoDB 8.0.17 及 Redis 5.0.14.1 验证。以 `451e9c6` 运行 FullPower Maven 全量 536 项，零失败、错误或跳过。审查修订 `a5ce176` 通过 55 项定向回归，包含新增的主动取消。Structured、DDD、Functional 以 `451e9c6` 各通过 58 项身份、装配和环境边界测试，并以 `a5ce176` 各通过 14 项最终共享边界复跑。三个策略用最终产品包各自启动并通过管理端、外部端的真实登录及身份读取，WebFlux 路由计数均为零。 [R45 用例](requirements/platform-cases.md#tc-r45--满血版响应式身份)

以 `a5ce176` 的同一个 JAR 和一份固定虚构数据，在本机同一 MySQL、MongoDB、Redis 服务运行两种 FullPower 配置。每组 8 并发、500 次请求，包含 300 次外部身份成功读取、100 次管理身份成功读取和 100 次预期 401。分别以关闭缓存和启用后预热测量。各组身份字段与目录首批、越界空批结果相同，非法分页均返回 400，意外错误为 0。两组 WebFlux 相位的路由计数分别为 300 次外部和 200 次管理请求，MVC 相位均为零。

| Redis | FullPower 入口 | 请求/秒 | 外部身份 P50 / P95 (ms) | 管理身份 P50 / P95 (ms) | 匿名拒绝 P50 / P95 (ms) | 抽样峰值 JDBC / R2DBC / R2DBC 等待 |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| 关闭 | MVC | 222.63 | 30.77 / 56.08 | 38.48 / 73.17 | 26.85 / 57.33 | 6 / 0 / 0 |
| 关闭 | WebFlux | 293.39 | 23.13 / 37.07 | 24.54 / 47.51 | 24.89 / 40.19 | 0 / 8 / 2 |
| 预热 | MVC | 306.03 | 25.31 / 41.78 | 23.87 / 41.23 | 18.60 / 37.18 | 7 / 0 / 0 |
| 预热 | WebFlux | 410.23 | 16.78 / 33.79 | 16.60 / 37.39 | 13.61 / 32.56 | 0 / 6 / 2 |

超时和取消单独核对。在隔离 MySQL 持有人员表锁时，真实 HTTP 返回现行 500 错误模型。另主动取消同一应用用例的订阅，解除测试锁前观察到 R2DBC 事务收到取消信号，解锁后连接归还，随后 HTTP 恢复成功。Redis 故障回退、登录权限撤回、应用隔离及数据签名由真实回归验证。取消测试覆盖应用订阅，未模拟代理链路断开。短时回环数据只对应本机样本，未部署。 [脚本](../backend/scripts/compare-reactive-identity.py) · [连接与事务](backend-design.md#44-fullpower-高频身份读取)

复跑时使用两个回环产品实例，一套设置 `APP_FULLPOWER_REACTIVE_ENABLED=false`，另一套保持默认。均设置 `APP_BACKEND_STRATEGY=fullpower`、`APP_IDENTITY_ENABLED=true`，仅本机暴露 Actuator 的 `metrics`，使用相同虚构账号、应用和目录事实。为两个实例设置独立 `APP_CACHE_NAMESPACE`。从当前 shell 提供 `RBAC_COMPARE_ADMIN_ACCOUNT`、`RBAC_COMPARE_EXTERNAL_ACCOUNT`、`RBAC_COMPARE_PASSWORD` 和 `RBAC_COMPARE_SYSTEM`。外部账号需拥有部门目录权限。使用 R25 虚构数据时可使用角色已分配的课程管理员。分别关闭、开启 Redis 各复跑一次。 [R25 夹具](../scripts/course_integration_fixture.py)

```powershell
python backend/scripts/compare-reactive-identity.py --baseline http://127.0.0.1:18081 --reactive http://127.0.0.1:18082 --workers 8 --requests 500 --output .local/task18-comparison.json
```

### Task 17 · FullPower 满血模型

2026-12-11 在基线 `776684f` 验证 Task 17。JDK 21、每策略独立的本机 MySQL 8.4.8 与回环 Redis 7.0.15 下，使用 `mvn -B -ntp -o -f backend/pom.xml -Djacoco.skip=true -DfailIfNoTests=true test` 分别运行四套后端。审查修订 `d18d5ec` 的 Structured、DDD、Functional、FullPower 各通过 515 项，失败、错误和跳过均为 0。最终源码 `3cd25c2` 仅调整 FullPower 的 API 状态更新冲突转译，FullPower 重跑 515 项全部通过，其他三套不装配该适配器。

最终 FullPower Maven 构建、实际运行的产品 JAR 和最终工作树核对了 971 个输入，JAR 的 701 个生产 class 与完整回归构建一致。产品 JAR 在独立 MySQL 中通过 10 项 HTTP 检查，包含循环拒绝、合法重提、授予后通过及撤权后同一 JWT 的下一请求被拒绝。后端工具通过 10 项 Python 测试。R15、R19、R41、R42 增加聚合白盒测试，R36 核对三个 Java 入口的策略装配与依赖。 [满血模型设计及差异图](backend-design.md#43-fullpower-的聚合与领域协作)

独立产品 JAR 的万人初始化演练因并行打包占用同一 JAR 中断。离线装配与 MySQL 初始化事务以 Maven 回归为证据。验证限于本机，未重新部署、生成 JaCoCo 报告或联调 #94 加密、#95 MongoDB 和 #99 WebFlux/R2DBC。

### Task 11 · RBAC2 授权约束

2026-12-10 在 `3836da4` 基线上对两种策略运行隔离 MySQL 8.4.8 回归。新增 HTTP 测试在基线以创建入口返回 404 复现缺口。Structured 和 DDD 各通过 479 项完整 Maven 测试，失败、错误和跳过均为 0。两次完整构建与真实浏览器使用的 JAR 的 484 个生产 class 内容一致。完整回归快照之后仅两个分页实现与 R42 对应断言更新，最终 Structured 和 DDD 各重跑 11 项 R42 Maven 测试，失败、错误和跳过均为 0。

R42 验证用户角色和角色权限的基数、互斥与共现，包括直接和继承来源去重、停用保留配置、空配置主体、新规则类型注册、先撤权再取得锁、并发冲突、接入整笔回滚、错误状态一致性和分页边界。前端通过类型检查、生产构建、66 项单元、85 项 Chrome 渲染及 8 项布局测试。真实 Chrome 分别连接两个隔离后端，各通过 1 项创建规则、拒绝授予、移除规则并重试的用例。合并人员管理补项前，OpenAPI 1.15.0 的 YAML 与 JSON 语义一致，包含 53 项操作、41 条路径及 106 个模型。两组 UML 已生成并目检。验证限于本机隔离环境。 [R42 用例及源码](requirements/roles-cases.md#tc-r42--rbac2-授权约束)

2026-12-10 将人员管理补项所在的 `b306902` 合入 Task 11 分支，Structured 与 DDD 在独立本机 MySQL 8.4.8 中各通过 480 项完整 Maven 测试，失败、错误和跳过均为 0。两套构建核对 824 个输入和 485 个生产 class，后者与浏览器使用的 JAR 一致。R42 证明携带有效角色快照的请求仍须通过 RBAC2，违规时保留原角色。R39 验证过期快照拒绝、员工新增与电话号码回读。

前端通过类型检查、生产构建、66 项单元、89 项 Chrome 渲染和 8 项布局测试。真实 Chrome 连接两套隔离后端，各通过 3 项 R39/R42 端到端用例。OpenAPI 1.15.0 包含 53 项操作、41 条路径及 107 个模型，YAML、JSON 与生成类型一致，OpenAPI 3.1 校验通过。验证限于本机隔离环境。

### Task 10 · RBAC1 角色继承

2026-12-07 在以 `bc96e1f` 为基线的 Task 10 工作树上验证。JDK 21 与各自独立的本机 MySQL 8.4.8 专库下，Structured 和 DDD 各通过 466 项 Maven 测试，失败、错误和跳过均为 0。两套隔离构建共核对 798 个测试输入，与浏览器及课程联调使用的后端 JAR 逐一比对了 450 个生产 class，内容一致。

R41 覆盖多层多父、循环和并发成环、部门适用性及完整可授权限子集、最后维护者保护、直接或继承来源去重、API 与登录资格即时撤销。定向 RED 在基线复现角色继承接口返回 404。RBAC 前端通过类型检查、生产构建、65 项单元测试和 80 项 Chrome 渲染测试。真实 Chrome 连接两套本机后端，各通过 23 项端到端用例，核对继承编辑、循环反馈与回读。 [R41 用例及源码](requirements/roles-cases.md#tc-r41--角色继承与有效授权)

两套 RBAC 后端分别与独立课程 DDD 副本运行 136 项 HTTP 检查。仅通过父角色获得课程登录资格的账号按课程库档案进入教师或学生端，同时覆盖双身份、无档案、拒绝和退出。OpenAPI 1.14.0 同步 YAML、JSON 和前端类型，共 49 个操作、39 条路径及 100 个模型。角色继承表用首次建库 SQL 创建。验证限于本机隔离环境，未部署、未联调正式环境或生成 JaCoCo 报告。 [课程登录边界](course-integration.md) · [角色继承图件](design/README.md)

2026-12-09 在 PR #93 复审修订中，新增定向断言先复现仅持有其他应用权限的父角色触发课程条件门禁。修订后，Structured 和 DDD 在本机隔离 MySQL 8.4.8 各通过 466 项 Maven 测试，失败、错误和跳过均为 0。两次隔离构建和浏览器、课程及本机预览使用的后端 JAR 共 450 个生产 class 文件，逐一比对一致。

前端类型检查和生产构建通过。真实 Chrome 连接两套 RBAC 后端各通过 24 项端到端测试。新增用例以同一个员工会话验证继承得到的人员菜单和独立「有效权限」按钮，并依次撤销两项授权。R25 专用夹具的课程登录权限由父角色提供，夹具单元测试 2 项通过，两套 RBAC 后端分别连接本机课程 DDD 副本完成 136 项 HTTP 检查。已更新并目检部门可用角色配置类图。验证限于本机隔离环境。 [课程夹具](course-integration.md) · [R41 用例](requirements/roles-cases.md#tc-r41--角色继承与有效授权)

2026-12-09 在 Task 10 的界面复查中，旧版定向用例返回 1 个根节点，新版首次目录返回登录资格与七个同级菜单。两套后端隔离 MySQL 完整 Maven 套件各通过 466 项，零失败、错误或跳过，450 个生产 class 与本机预览 JAR 逐一一致。Maven 快照核对期间仅前端 R32 渲染断言更新，其最终版通过独立前端回归。前端类型检查、生产构建、66 项单元及 80 项 Chrome 渲染通过。实测本机预览的菜单基础读取、角色行操作样式及部门角色筛选对齐。

同日使用两套 RBAC 后端分别连接本机课程 DDD 副本，各通过 142 项 HTTP 检查。仅授课程 LOGIN 且无师生角色和档案的夹具账号可完成课程登录与本人查询，两个工作区的业务查询均返回 403。验证在本机隔离环境执行。 [课程用例](requirements/course-login-cases.md)

同日复核居中弹窗和角色继承分页。前端类型检查、生产构建、66 项单元、80 项 Chrome 渲染及 8 项布局测试通过。Structured 和 DDD 在各自隔离 MySQL 中各通过 24 项真实 Chrome 端到端测试。实测候选每页最多 6 条，翻页与搜索可用，小视口中保存按钮仍可见。另在本机演示库创建部门可用角色，仅挂载工程部，分配给虚构员工并回读登录资格和人员管理菜单。 [角色用例](requirements/roles-cases.md)

2026-12-09 在 PR #93 的角色简化修订中，旧版 R15 定向用例复现课程接入生成的角色未进入部门待添加目录。Structured 与 DDD 在各自隔离的本机 MySQL 8.4.8 专库中各通过 468 项完整 Maven 测试，均无失败、错误或跳过。最终 R15 断言另外在 Structured 定向复跑通过 6 项，覆盖课程角色未挂载时拒绝、挂载后按权限子集授予、持有人阻止移除，以及撤权后解除挂载。 [R15 用例与源码](requirements/coverage.md#r15--按授予级别及权限子集筛选)

RBAC 前端类型检查、生产构建、66 项单元、82 项 Chrome 渲染和 8 项布局测试通过。真实 Chrome 连接两套隔离后端，各通过 5 项专项用例。本机样本库副本确认课程的教师、学生和课程管理员角色均出现在部门待添加目录，内置系统管理员未进入该目录。OpenAPI YAML 与 JSON 语义一致，两套部门角色类图已更新并目检。验证在本机隔离环境执行。

### Task 9 · 领域建模与双策略 API 对照

2026-12-06 对后端源码树 `2c107912156be53cf8f2538f9f0a40f0ff6e1b86` 进行验证。JDK 21 与各自独立的本机 MySQL 8.4.8 专库下，Structured 和 DDD 各通过 459 项完整 Maven 测试，失败、错误和跳过均为 0。测试输入的 785 个文件在两套隔离构建及工作树之间逐个核对。两个独立构建和浏览器使用的后端 JAR 共 435 个生产 class 文件，内容逐个一致。

新增及调整的用例覆盖权限构造及映射替换的同应用约束、请求 ID 精确匹配和重复快照、部门角色调动与授撤、应用配置快照。R22 在真实数据库构造旧的跨应用关联，核对短码拒绝、管理端完整回读、元数据修改时保留关联以及显式修复后用原令牌恢复访问。R37 继续核对角色关联写入失败时保留原权限及重试后保存结果。 [逐项覆盖](requirements/coverage.md)

RBAC 前端类型检查、Vite 生产构建及 65 项单元测试通过。真实 Chrome 连接两套隔离后端，各通过 22 项端到端用例，覆盖人员授撤、调动、部门维护、角色选权、API 映射与应用配置。重新生成并目检 17 组受影响的 UML 图件。OpenAPI 1.13.0 和数据库结构沿用当前主线。验证在本机隔离环境执行，未部署、联调正式环境或生成 JaCoCo 报告。 [双策略 API 复现](backend-design.md#20-双策略-api-对照与演示)

### Task 8 · 人员新增与有效权限

首次提交 33f45e0 的验收记录为 MySQL 9.6.0 下两策略各 448 项 Maven 测试、75 项前端构建渲染。该记录对应初次提交。

复审在一次性 Structured 副本运行新增 HTTP 用例。超出 BCrypt 上限的多字节口令曾返回 500，修订后返回 400 且不写入。获授独立详情读取权后可查全组织员工。按管理子树过滤的过渡实现会拒绝跨部门读取，新用例覆盖跨部门成功、未知人员 404 和撤权后原会话被拒绝。另更新了仍按数组读取本人权限的 R19 目录名称用例。

修订在 JDK 21 和各自独立的 MySQL 8.4.8 专库中通过 Structured、DDD 各 449 项完整 Maven 测试，失败、错误和跳过均为 0。两套构建与实际浏览器运行 JAR 的 433 个生产 class 文件逐一一致。

RBAC 前端类型检查、Vite 生产构建、65 项单元测试及 78 项 Chrome 渲染测试通过。真实 Chrome 连接两套本机后端和虚构人员夹具，各通过 22 项端到端用例。R33 实证获授可打开跨部门人员详情，缺独立授予时按钮隐藏且接口返回 403。R39 完成新增、检索、部门和空角色集合回读。500 错误界面使用渲染测试夹具验证。验证限于本机隔离环境，未部署、联调正式环境或生成 JaCoCo 报告。

OpenAPI 1.13.0 的 YAML、JSON 和前端类型同步，共 47 个操作、38 条路径和 96 个模型。新增员工、有效权限详情各补一组 Structured/DDD 差异顺序图，同时更新受影响的类图。17 项完整维护能力保留原有判定。 [后端设计](backend-design.md#17-四套实现的设计与差异) · [权限与人员覆盖](requirements/coverage.md#r33--查本人及人员有效权限)

2026-12-10 在 `3836da4` 的独立工作树验证电话号码与可选初始角色补项。JDK 21 和独立本机 MySQL 下，Structured 与 DDD 各通过 469 项完整 Maven 测试，失败、错误和跳过均为 0。两套构建的 798 个测试输入经过核对。R06/R08/R39 定向 HTTP 回归两套各通过 13 项，覆盖全组织电话读取、空号码及旧的初始角色快照被拒时保留已授角色。

前端类型检查与生产构建通过，66 项单元、86 项构建后 Chrome 渲染、8 项布局测试通过。真实 Chrome 连接 Structured 和 DDD，各通过 2 项 R39 端到端用例，核对直接新增保留空角色、电话号码回读及新增后保存角色。渲染用例还覆盖跳过、一级账号隐藏入口和冲突后重新读取。OpenAPI 1.14.1 的 YAML、JSON 与生成类型一致，重新生成并目检人员角色类图及差异顺序图。验证限于本机隔离环境，未验证正式环境或生成 JaCoCo 报告。 [人员用例](requirements/organization-cases.md)

2026-12-06 的菜单修订 4997464 首次将「我的权限」移到左侧导航，归入当时的「组织管理」分组。Chrome 先复现旧界面缺少菜单，以及详情读取发现撤回登录资格后仍停留在原页的问题。该修订通过前端类型检查、Vite 构建、65 项单元测试及 80 项 Chrome 渲染测试。使用模拟 HTTP 验证两菜单同级、仅登录可见、直达及刷新、确认撤权后返回登录和原有人员详情抽屉。上面的双策略 Maven 和真实后端端到端证据属于菜单修订前的 a0f9b54。 [R33 渲染用例](../frontend/render-tests/r33-effective-permissions.spec.mjs)

随后在左侧导航末尾设置独立的「个人中心」分组，将「我的权限」归入该组。通过前端类型检查、Vite 构建、65 项单元测试和 80 项 Chrome 渲染测试。另复跑 R33，确认五个分组均可见时「个人中心」始终排在最后。以上导航使用模拟 HTTP。 [R33 渲染用例](../frontend/render-tests/r33-effective-permissions.spec.mjs)

2026-12-03 验证 Task 4 补项 [PR #85](https://github.com/minxuanbo/ooad-course-project/pull/85) 的修订 `af2f2db`。该版本已纳入 Task 6 主线。Structured 和 DDD 在 JDK 21 与独立的本机 MySQL 8.4.8 下各通过 436 项完整 Maven 测试，失败、错误和跳过均为 0。两套构建和浏览器使用的 JAR 有 426 个一致的生产 class。按 SHA-256 核对测试输入，测试期间后续差异限于 OpenAPI 的调动文字和 UML 生成配置。

修订前的定向 HTTP 用例复现四项问题。DDD 漏报显式获准的共享角色，导致按角色核对的操作结果不符。调动可恢复原节点失效的关系。角色新建可直接指定历史归属，部门改名可夹带显式空的角色字段。双策略回归覆盖四项修复及节点复用、空节点清理、现有分配和跨应用权限并集。 [角色授权用例](requirements/roles-cases.md) · [逐项覆盖](requirements/coverage.md)

Vite 构建、65 项前端单元、68 项 Chrome 渲染和 8 项布局测试通过。真实 Chrome 连接两套本机后端及各自的虚构数据专库，各通过 20 项端到端验证。OpenAPI 1.12.0 的 YAML 与 JSON 语义一致，共 45 个操作、37 条路径和 94 个模型。重新生成并目检 5 组相关 UML 图件。该轮未部署或联调正式环境，未生成 JaCoCo 报告。

2026-12-03 对 Task 6（#72）验证登录根、菜单基础读取、独立操作、只读角色兼容与撤权刷新。后端自 `38376f6` 构建，按 SHA-256 核对与最终分支的后端、契约及数据输入一致。JDK 21、两套本机隔离 MySQL 8.4.8 下，Structured 和 DDD 各通过 425 项完整 Maven 测试，失败、错误和跳过均为 0。两套构建与浏览器实测 JAR 的 421 个生产 class 文件逐个一致。 [R32 用例与覆盖](requirements/coverage.md#r32--菜单与登录资格选权)

在 `e32bab9` 的 RBAC 前端通过 Vite 构建、65 项单元、68 项 Chrome 构建渲染及 8 项桌面和窄屏布局测试。真实 Chrome 连接本机 Structured、DDD 后端及各自的虚构数据专库，两套各通过 21 项端到端测试。渲染覆盖跨应用选权、折叠和搜索、所选名称、目录部分撤权及身份核验恢复后继续使用草稿。独立接入脚本 51 项通过。对首次课程接入生成的 SQL 使用隔离 MySQL 执行并回读登录根、子菜单和操作关系，核对旧回执摘要、角色获授短码及原 API 映射。

OpenAPI 1.11.0 的 YAML 与 JSON 语义一致，45 项操作、37 条路径、94 个模型。重新生成并目检 6 组相关 UML 图件。验证限于本机隔离环境，未部署、未联调正式环境或生成 JaCoCo 报告。

2026-12-03 对 Task 1 补项（#82）提交 `fd6ec02` 完成当前主线 `675b7a4` 的验证。JDK 21、本机独立的 MySQL 8.4.8 专库中，Structured 和 DDD 各通过 419 项完整 Maven 测试，失败、错误和跳过均为 0。两套构建、实测 JAR 与主线的 419 个生产 class 文件内容一致。 [逐条覆盖核验](requirements/coverage.md)

真实 HTTP 补测两种登录入口的凭据类别、按响应请求 ID 回读单条审计、两条外部目录的分页与字段、日志批量上下界、空集及游标签名。R12 在候选计数之后、查询条目之前通过另一 HTTP 请求启用候选，原页总数和 ID 保持一致，下一请求读到新状态。仅在一次性副本将同一 Structured 入口的隔离级别改为 `READ_COMMITTED`，该用例因总数为 1、实际有 2 条而失败。R16 核对等待共同根锁期间的权限变化、目标调动、锁后拒绝及数据不发生部分写入。其余列表入口的逐项隔离实测范围见覆盖核验。

RBAC 前端通过 Vite 构建、60 项单元、52 项构建渲染和 8 项布局测试。真实 Chrome 分别连接两套后端及其独立数据库，各 21 项通过。首轮 R14 有一次查询等待超时，修订测试等待创建及列表刷新完成后，两套回归均通过。Python 接入和审计 48 项、后端脚本 9 项全部通过，无跳过。课程审计存储使用独立的本机 MySQL 专库。

两策略均通过实际 JAR 的 `ImportCommand` 和 `BootstrapAuthorizationCommand` 完成导入、预览、拒绝覆盖预览文件、首次授权及重复执行。逐库核对 110 个有效部门、10001 个启用账号及不同的口令哈希、10112 条来源和 1 份授权回执。两策略实际 JAR 连接缺表库均拒绝启动，检查确认未建表。 [离线入口复现](initialization.md)

本轮使用本机隔离环境，未部署或生成 JaCoCo 报告。课程业务双系统联调引用对应版本的历史证据。#75 仍待合入，正式补验基线需在其合入后重新确定。R32、R33 及其他尚缺测试的场景在覆盖核验中标明。

2026-12-03 对 Task 9 前置（#84）源码提交 `c4db384` 验证入口鉴权、事务和 JPA 边界。JDK 21 与各自新建的本机 MySQL 8.4.8 专库下，Structured 和 DDD 各通过 406 项完整 Maven 测试，失败、错误和跳过均为 0。独立构建的 419 个生产 class 文件逐一比较，内容一致。

旧版复现了匿名请求因分页错误先返回 400、绑定可识别的目标未先核对范围、外部目录范围拒绝被记为允许、一次外部操作重复查询组织祖先，以及应用诊断重复读取目标、角色定义锁后重复鉴权。修订后的回归覆盖 401、403、400 的顺序、同一拒绝仅记录一次、同个请求只读一次外部祖先事实、等待根锁时撤权或目标调动、最后维护者与写入回滚。R06 核对组织递归查询及墓碑，R34 核对登录字段排序规则及导入失败副作用。 [入口与事务](backend-design.md#102-请求入口业务复核与审计) · [JPA 查询依据](database-design.md#jpa-原生查询)

11 组相关 UML 图件重新生成并目检。OpenAPI YAML 和 JSON 语义一致，45 项操作、37 条路径、94 个模型。验证限于当前源码及本机隔离库，未部署、未联调正式环境或生成 JaCoCo 报告。

2026-11-30 对 Task 5 的统一登录修订完成 R25 回归。使用老师固定提交 `990cea2` 和三份接入补丁生成独立副本，核对生成源码与实测源码一致。旧版复现了缺少入口 `role` 时返回 400。JDK 21 和 MySQL 8.4.8 隔离专库下，RBAC 与课程后端的 Structured、DDD 四种组合各通过 136 次 HTTP 检查，覆盖仅授 `LOGIN`、教师、学生、双身份、无档案、拒绝、退出及课程对象鉴权。逐组比对登录前后的师生绑定，结果一致。 [R25 用例与源码](requirements/course-login-cases.md)

课程后端 58 项定向 Maven 测试全部通过，RBAC 两策略各通过 1 项 R25 Maven 测试。课程 Vue 构建、66 项单元/组件、2 项模拟浏览器和 4 项真实 Chrome 联调均通过。RBAC 前端构建、60 项单元和 52 项渲染通过。Python 通过 46 项，R27/R29 的独立部署审计库用例因未配置专用连接而跳过。验证限于本机隔离环境，未部署或生成 JaCoCo 报告。

2026-12-01 的 Task 4 补项初版验证如下。

Issue #83 的实现提交为 [7f6a7cc](https://github.com/minxuanbo/ooad-course-project/commit/7f6a7cc)。在 JDK 21 与两个本机 MySQL 8.4.8 隔离实例上，Structured 和 DDD 各运行完整 Maven 套件 405 项，失败、错误和跳过均为 0。Structured 使用独立测试 JVM 及 ASCII 临时目录，DDD 使用进程内测试。两次后端验证的生产源码、测试、POM 和 SQL 做了同源校验。

定向 RED 在原版复现无所属部门创建返回 400 和无法配置节点可用角色。修复后的 HTTP 回归核对同一角色在两个获准节点复用、第三节点拒绝新授、调动及空节点删除、移除关系时保护既有持有人、跨应用重复授权去重，以及旧令牌撤权后的权限重算。应用预置角色的跨应用选权也通过。 [角色授权用例](requirements/roles-cases.md)

前端 60 项单元、51 项构建渲染和 8 项布局测试通过，Vite 构建通过。真实 Chrome 连接本机 Structured 与独立合成数据库，2 项 R14 端到端用例通过，验证键盘维护及相同角色在两个部门配置、选权和独立移除。OpenAPI 1.11.0 的 YAML 与 JSON 同源，仍为 45 个操作、37 条路径和 94 个模型。更新后的 UML 与 ER 图已检查中文字体和布局。

此轮为源码验收，尚待正式库结构变更及部署审核。未核验全量 JaCoCo 覆盖率门槛。既有库的兼容步骤见[数据库设计](database-design.md#4-双实现共用存储)。

2026-11-30 对 Task 3 单一启停修订 `0664f42` 完成验证。旧版定向验证复现新增应用仍为启用，以及列表仍有单独的统一登录列。JDK 21、本机 MySQL 8.4.8 隔离专库下，DDD 与 Structured 各 397 项 Maven 用例通过，失败、错误和跳过均为 0。Vite 构建、60 项前端单元、51 项构建渲染及 8 项布局通过。真实 Chrome 连接本机 Structured 后端，共 21 项通过。

两策略另用虚构员工通过 HTTP 实测。停用期间可保存配置和按权限子集分配角色，配置不足时拒绝启用，完成配置后员工权限按角色区分。停用阻断新登录和原令牌的受控操作，重新启用可继续使用保留的配置及授权。OpenAPI YAML 与 JSON 同源，45 个操作、37 条路径和 94 个模型均可追溯。临时数据库已关闭，未部署、未联调正式环境或课程业务，未生成 JaCoCo 报告。

2026-11-30 对 Task 3 用语修订 `76ae3b7` 验证「启用状态」和「统一登录」。旧版 R17 因列表列名不符而失败。修订后 Vite 构建、60 项单元、49 项构建渲染和 8 项布局测试通过。DDD 与 Structured 在本机隔离 MySQL 各通过 16 项 R17、R20 定向后端回归，失败、错误和跳过均为 0。真实 Chrome 连接 Structured 后端的 R18、R20 共 2 项通过。验证覆盖启用、停用、允许登录、暂停登录、状态筛选、诊断提示和授权保留。

2026-11-30 对 Task 3 前端修订 `237de12` 验证应用配置内新增角色。旧版定向用例因缺少新增入口失败。修订后 Vite 构建、60 项单元、48 项构建渲染和 8 项布局测试通过。真实 Chrome 连接本机隔离 MySQL 上的 Structured 后端，21 项用例通过。R20 核对新角色建立即选中、读取到新指纹、保存前授权为空，以及保存后原 API 草稿与显式授权一并写入。渲染用例另覆盖读取失败后只重试读取、并发修改时保留草稿及缺少创建资格。

该修订沿用既有角色创建和配置接口，后端源码与下述双策略回归一致。本轮浏览器回归未接入正式环境。

2026-11-30 对 Task 3 源码提交 `f515c1b` 验证应用登记、API 与权限配置、角色授权及开放登录。JDK 21 连接本机新建的 MySQL 8.4.8 隔离专库，分别执行 `mvn -B -o -f backend/pom.xml -Djacoco.skip=true -DfailIfNoTests=true test`。DDD 和 Structured 各 396 项通过，失败、错误和跳过均为 0。定向 RED 复现了旧入口拒绝显式保存和开放请求，以及开放检查误判部分失效的映射和已保存的登录授权。

RBAC 前端通过 60 项单元、Vite 构建、44 项构建渲染和 8 项布局测试。Chrome 连接实际 Structured 后端及本机虚构数据库的 20 项用例均通过，覆盖登记后直接进入配置、两类 API 草稿仅在保存时写入、登录仍未开放且没有默认角色授权。接入及审计 Python 测试 46 项、后端工具测试 9 项通过。OpenAPI YAML 与 JSON 等价，保留 45 个操作、37 条路径和 94 个模型。 [应用与界面用例](requirements/applications-cases.md)

浏览器实测采用 Structured，DDD 的行为由本机 Maven HTTP 回归验证。本轮未部署，未对线上环境或老师课程业务执行联调，未生成 JaCoCo 报告。

Task 4 确认两个入口均支持新建和维护部门自定义角色。2026-11-29 对 `7c27b19` 复跑，60 项前端单元、Vite 构建、38 项构建渲染、8 项布局均通过。Chrome 连接实际 Structured 后端和本机 MySQL 8.4.8 虚构数据库，19 项用例全部通过。R14 核对从工程部节点新建后到全组织角色页配置同一角色，以及从角色页选择财务部新建后到部门节点读回。同一角色的 ID 和所属部门在两处读回一致。单元与渲染用例另检查目录读取授权、读取失败重试及归属部门消失后的重新选择。

Task 4 经确认增加部门自定义角色的所属节点入口。2026-11-29 对前端修订 `7a5af49` 复跑，56 项单元、Vite 构建、36 项构建渲染及 8 项布局测试通过。使用 Structured 的已验证后端编译产物和本机新建的 MySQL 8.4.8 虚构数据库，18 项真实 Chrome 用例通过。R14 从工程部创建固定归属的角色，在界面配置权限、改名、停用和重新启用，通过部门筛选和全组织目录 API 回读。渲染用例覆盖缺少权限树读取权及写资格撤销时的草稿和拒绝反馈。该修订的后端源码与下述双策略回归一致。

2026-11-29 对 Task 4 提交 `24aaf92` 运行回归。JDK 21 与本机 MySQL 8.4.8 隔离专库下，使用 `mvn -B -o -f backend/pom.xml -Djacoco.skip=true -DfailIfNoTests=true test` 分别运行 Structured 和 DDD。两套各 391 项通过，失败、错误和跳过均为 0。回归检查全组织读取、独立 API 授权、总览和写入范围、根锁后重鉴权及最后维护者保护。

RBAC 前端通过 55 项单元测试，Vite 构建成功。Chrome 通过 31 项构建渲染及 8 项布局测试，两组使用虚构 HTTP 夹具。连接实际 Structured 后端及本机隔离数据库的 17 项 Chrome 用例全部通过，覆盖从部门名单授撤、锁定角色保留、独立候选读取和跨范围只读。DDD 的行为由 Maven HTTP 回归验证。本轮未生成 JaCoCo 报告。

定向 RED 在旧版本上复现局部账号跨部门读取失败及部门名单缺少角色调整入口。复跑前修正了调动后的会话回读、角色详情授权和浏览器权限树夹具。浏览器最终从独立编译产物启动，避免 Maven 复编译影响运行中的验证服务。

Task 2 清除了生产源码中 44 处显式 `readOnly = true`，对齐了两策略的查询快照与根锁写事务。2026-11-29 对 `b330435` 使用 JDK 21 与本机 MySQL 8.4.8 隔离专库，分别为 DDD 和 Structured 执行 `mvn -B -o -f backend/pom.xml -Djacoco.skip=true -DfailIfNoTests=true test`。两套各通过 387 项，失败、错误和跳过均为 0。 [事务与一致性](backend-design.md#9-事务与一致性)

回归覆盖现有的锁后重鉴权、并发最后维护者保护与事务回滚用例。逐入口 MySQL 会话隔离、并发分页的计数与条目快照、JDBC 往返及性能未做专项测量。未生成 JaCoCo 报告。

2026-11-25 的版本已修正角色选权的当前系统摘要。54项单元、25项构建渲染通过，正式9项配套只读HTTP/10项行为检查、19次浏览器API均200，七监控目标UP，见[本轮前端发布](history/verification/release-evidence.md#permission-selection-summary-release-20261125)。仅前端镜像变化，后端及最终JaCoCo未变，本轮不重跑后端回归。

2026-11-24 的版本新增六步接入向导及数据库操作元数据，并将初始受管范围调整为RBAC和课程。两策略各365项、418份class一致、合并六项100%及原门槛通过；前端54单元/22构建渲染、Python46项通过，Apifox1.8.0的45/37/94语义差异0，见[本轮源码证据](history/verification/implementation-evidence.md#application-onboarding-wizard-20261124)。该版正式104项HTTP和12组浏览器通过，39次浏览器API均200，七监控目标UP，见[发布证据](history/verification/release-evidence.md#application-onboarding-release-20261125)。最终报告仅保留[当前JaCoCo](reports/jacoco/final-rbac/README.md)。

原应用管理25fdc21的115项HTTP与11组浏览器成绩仅对应[当时版本](history/verification/release-evidence.md#application-management-release-20261124)。此前性能计时只对应其原环境，见[加载实测](history/verification/ui-performance-evidence.md#authorization-loading-performance-20261124)，不能据此断言本轮响应时间。

各版源码及覆盖率证据见[后端档案](history/verification/implementation-evidence.md)，两系统上线与备份见[部署档案](history/verification/release-evidence.md)，UI与性能见[界面档案](history/verification/ui-performance-evidence.md)。历史成绩不混作当前成绩。

## 2. 验证矩阵

| 对象 | 必须检查的行为 |
| --- | --- |
| 初始化 | 原件摘要、110组织/10001账号、独立BCrypt盐、只读预览、重复保留维护、来源完整及整批回滚；课程绑定与有效身份数分开 |
| 登录/JWT | 工号手机号唯一定位；歧义/停用/错口令拒绝；签名/issuer/受众/必填声明/严格到期，无权限快照，单会话退出，重启失效，普通员工不能凭课程角色进入管理端 |
| 实时授权 | 原JWT在角色、权限、API、应用或人员状态提交后重判；有效链OR不误撤；等待写锁者锁后重鉴权 |
| 人员与组织 | 全组织读取、部门节点定义角色和人员授撤、管理子树、本人/同级/上级保护与管理员例外、角色差集、lockedRoleIds、调动双范围、类型/空节点/人数 |
| 共享定义与并发 | 直接权限集合替换、同应用映射、树不变量、共享根锁、同一人完整K17、并发与故障全回滚 |
| 查询与日志 | 先范围/筛选/计数再分页，最小脱敏、稳定快照total、游标绑定及每批重验；北京时间展示/筛选与UTC存储边界 |
| 外部协议/课程 | 9项直连及经支撑，目录最小字段/范围，operationId配置、204；短码完整映射、业务审计独立、课程对象权限及来源缺口响应 |
| 前端 | 真实Vue、身份切换、窄屏/键盘、读失败禁保存、草稿/取消/晚响应、失权及两个本机Origin |
| 架构与映射 | 四策略独立决策、Functional 纯决策与副作用分离、FullPower 聚合协作端口、DDD不依赖JPA/Entity/structured、仓储仅领域类型、真实CloneFactory赋值、record/final构造器映射完整性与返回值、业务组装例外、中文Javadoc及注解独行 |
| 文档与契约 | YAML/JSON一致，56操作/44路径/113模型/K17及独立LOGIN；全部操作及离线入口可追溯，顺序图只画差异，链接与源码锚点有效；Apifox仅在明确授权同步后回读 |
| 部署与监控 | Stack配置可解析、Secrets不泄露、内部端口隔离；promtool校验真实配置/规则及CPU负载、重置、缺样本；线上健康与指标采集另行验证 |

## 3. 需求与测试源码对应

需求表链接整份用例文档和对应测试源码。用例写明前置条件、数据、操作和预期结果。黑盒结合 HTTP、界面及离线入口核对状态、错误码和结果数据。白盒核对领域规则、映射、事务及分层。逐条覆盖核验列出 R01–R45 的等价类、入口、具体断言和适用的验证证据。 [逐条覆盖核验](requirements/coverage.md)

后续任务交付后，将新增行为的测试与验收结果更新到相应用例。角色操作示例分别检查全组织读取和管理子树写入。

## 4. 执行方法

后端使用JDK21、真实MySQL8.4及固定CloneFactory0.0.2。按[回归专库配置](../backend/README.md#2-本地回归与隔离)为每策略准备6个可丢弃专库，运行`mvn -f backend/pom.xml clean package`，产品万人库与测试库隔离。独立JAR探针见[运行验收器](../backend/scripts/accept-runtime.py)，不以mock数据库、skipTests或旧JAR替代通过。

跨策略 JaCoCo 按[覆盖率复现](../backend/README.md#7-jacoco-跨策略复现)分别clean完整测试后保存摘要与exec，核对全部生产字节码一致再合并，并将合并数据交给原pom六项零遗漏检查。单元端口故障测试与真实MySQL契约分开说明，不把合并覆盖率替代线上验收。

前端执行 `npm run typecheck`、`npm test`、`npm run build`。类型检查包括 OpenAPI 生成声明一致性、HTTP 签名编译期用例和 Vue 模板检查。R09 浏览器验收会停用专用夹具账号，重跑前使用新建或重新装载的隔离夹具。浏览器夹具及显式启用方法见[UI复现](history/verification/ui-performance-evidence.md#structured-ui-acceptance)。两系统HTTP/浏览器验证脚本见scripts目录帮助，含写入的探针只指向明确验收环境。服务器验收和离线监控命令见[部署](../deploy/README.md)及[监控](../deploy/monitoring.md)。纯文档改动无需重跑全部MySQL，配置改动使用实际工具验证。

Task 7 的 TypeScript 迁移在 Node.js 24.18.0 和本机 Chrome 验证。OpenAPI 类型一致性、TypeScript 与 Vue 模板检查、生产构建均通过。65 项前端单元、68 项渲染及 8 项布局用例通过，覆盖权限树展开与已选、跨应用授权草稿、路由守卫、撤权刷新和受保护操作。渲染及布局测试采用可控 HTTP 夹具。 [Task 7](https://github.com/minxuanbo/ooad-course-project/issues/74)

Task 10 的自定义角色及部门挂载在本机隔离 MySQL 完整回归，Structured 和 DDD 各 467 项通过。新增挂载用例在修订前的 716c07a 上可复现默认角色缺少部门配置候选。前端类型检查、生产构建、66 项单元、80 项渲染及 8 项布局检查通过。最终后端的角色流程经本机 Chrome 两策略各 2 项通过。验证范围为本机隔离环境。 [PR #93](https://github.com/minxuanbo/ooad-course-project/pull/93)

PR #93 的公司总览、权限展示和应用启用修订在本机隔离 MySQL 回归。Structured 和 DDD 各 467 项通过。修订前可复现局部账号只看到本部门统计、无角色获授时启用失败和人员菜单未汇总。现行用例覆盖公司根统计、实际映射移除后更新菜单显示、无角色预先获授时启用成功及个人登录仍按权限拒绝。类型检查、生产构建、66 项前端单元、82 项渲染、8 项布局和两套真实 Chrome 各 6 项专项通过。旧验收库的副本验证公司根有 37 个待添加自定义角色。 [PR #93](https://github.com/minxuanbo/ooad-course-project/pull/93)

每份记录注明提交/来源、环境、执行命令、结果及未验证范围；涉及业务代码时记录RED/GREEN。原始日志、截图、凭据、CSV、JAR和数据库保存在忽略目录，只提交脱敏结论。[保留证据索引](history/README.md)说明用途；Git保存已清理旧版本，不保留另一套过期现行规范。

<a id="role-verification-guide"></a>

## 自定义角色操作与验证

应用管理及独立RBAC登录权限已于2026-11-24晚部署；正式验收与备份见[发布记录](history/verification/release-evidence.md#application-management-release-20261124)。用管理员、部门领导、部门普通员工三个独立浏览器会话验证，不共享同一浏览器的登录存储。先记录各账号的部门、基础角色及完整已有角色，保留teacher/student/course-admin等原有关联；本方案不会自动在正式库创建测试角色。

<a id="role-verification-guide-1-选择验证对象"></a>

### 1. 选择验证对象

选择部门A的有效部门经理或其上级领导L、任职于A的普通员工U，以及另一分公司普通员工V。L须有部门目录、人员列表、角色详情、候选及分配人员角色的实际API，U的有效基础级别须低于L。管理员在角色页查看L已有的完整Permission集合，后面部门角色只选其中的有效项；API等价不等于拥有相同Permission。

<a id="role-verification-guide-2-部门自定义角色"></a>

### 2. 由部门管理者授撤自定义角色

1. 管理员在“角色与权限”新建编码`verify_dept_reader`、名称“部门人员查阅验证”的自定义角色。随后打开部门A的“部门角色”，从已有定义中将该角色设为可用。可在第二个节点选用同一 ID，确认第三个未配置节点拒绝新授。
2. 从部门A的“部门角色”或“角色与权限”配置该角色。只选“登录RBAC”和“查询人员”两项，分别对应登录与人员读取。保存前确认这两个Permission均在L当前有效集合内；若L缺少某项，选用其现有权限。保存后从另一入口读回同一角色 ID 及权限。
3. L进入部门管理，从A的“查看员工”定位U，根据U归属选直属或包含下级，查看当前角色并打开“调整角色”。新增测试角色并确认。候选可见，保存成功后名单刷新，U的有效基础级别和管理范围保持原值。
4. U使用独立会话登录，获准按全组织查询人员。首页不请求公司统计、人员和全局日志，资源页按读取权开放。人员页隐藏无权写按钮，直接调用对应写API返回403。
5. L可在名单中查看V、本人、同级或上级的角色，尝试直接请求对应人员的候选或写入时受范围或人员保护拒绝。权限超出L完整权限集合的部门角色不会出现在候选，提交同样拒绝。L 的人员授撤权限不包含定义、节点配置或角色权限的修改。
6. L从U撤回该部门角色后，U原JWT下一请求立即按剩余权限判断。若其他角色也授予同一API，访问仍可能成功，这是OR语义；如连LOGIN也无有效链，管理本人读取及再次登录均403。

部门可用角色按员工当前任职节点及显式配置计算授予资格。领导从自身管理范围内按级别和完整权限子集授撤。仍有持有者时移除配置返回 409，先完成显式撤权后再移除。调动时按目的节点规则保留仍适用的历史部门角色，撤下其余历史部门角色。新建的默认自定义角色继续随员工保留，调动后按新的任职节点计算授撤资格。

<a id="role-verification-guide-3-全局自定义角色"></a>

### 3. 由系统管理员集中授撤自定义角色

1. 管理员在“角色与权限”新建编码`verify_global_reader`、名称“全局人员查阅验证”的自定义角色，不配置部门可用关系。只选“登录RBAC”和“查询人员”两项权限。
2. 由启用、可信根直属、有效五级管理员给U分配，保留原有角色。U因此取得全组织人员的读取权。该角色没有所属部门，也没有授予额外管理级别或写入范围。
3. L打开U的角色抽屉，这个全局角色应显示为锁定保留项；L可以调整其他获准变化，不能新增或删除这个角色。若人为提交删除应403，不能因U持有它而冻结U全部管理。
4. 管理员撤回该全局角色，U使用原JWT复查。再次确认授权链按当前事实生效，而不是等退出或JWT过期。

<a id="role-verification-guide-4-补充验证登录和单个按钮"></a>

### 4. 补充验证登录和单个按钮

为避免已有基础角色干扰，可由管理员给无RBAC登录资格的普通员工临时分配只含LOGIN的验证角色。第一次登录应进入个人工作台，此时可从侧栏打开「我的权限」。再为该角色加入某个MENU的显式读取映射后，侧栏新增该业务入口，该页隐藏未授权的写按钮。只授单个按钮而未授父MENU不会自动补父Permission，但若按钮本身明确映射了页面读取API，前端按实际API能力显示入口。

课程三身份不代表RBAC管理权限；课程Teacher/Student绑定、负责班级、课程与小组对象范围继续由课程系统检查。

<a id="role-verification-guide-5-恢复与证据"></a>

### 5. 恢复与证据

完成后由有权人员撤销本次新增的角色关联，再停用验证角色；当前没有角色删除接口。恢复依据最初记录的完整角色集合，不重跑初始化重置所有用户。保留请求ID与真实允许/拒绝日志，不删除历史日志。测试中最后维护者冲突409属于预期保护，不应通过先撤掉自己的关键能力继续操作。

规则位置：[人员、角色和应用需求](requirements.md)、[API契约](api-contract.md)、[领域规则](domain-model.md)。自动化对应：[部门角色授撤与调动](../backend/src/test/java/com/municipal/rbaccore/r09/R09RoleTransferCleanupHttpTest.java)、[全局自定义及锁定项](../backend/src/test/java/com/municipal/rbaccore/r15/R15PersonnelRoleGrantHttpTest.java)、[登录及单菜单](../backend/src/test/java/com/municipal/rbaccore/r03/R03ApplicationManagementContractTest.java)。

<a id="task15-redis-cache"></a>


## Task 13 · 人员数据与直接授权完整性

本轮从 GitHub 主线 35861c1 开始。在本机隔离的 MySQL 8.4.8 上使用 111 条虚构组织来源、10,000 条虚构员工及一个初始化管理员。产品 JAR 完成首次导入和基础授权。数据库核对出 10,001 个 BCrypt 工作因子 10 的哈希、10,001 个加密姓名以及 10,000 个加密手机号。课程首次接入前验证 Java 写入的人员、直接授权和加密来源，发布后再次验签并核对重复运行沿用回执。

Structured、DDD、FullPower 和 Functional 都执行 R44 与生产 BCrypt 配置用例。真实 HTTP 覆盖工号与手机号登录、错误口令、字面姓名搜索、账号与两类直接关系被修改后的拒绝审计、并发新增同一手机号及 RBAC2 互斥约束后的成员与签名回滚。产品 JAR 也在万人新库验证了 Structured、DDD 和 FullPower 的双入口登录、错误口令拒绝和姓名检索。

初次验收时姓名查询的逐字段与逐行方法日志造成超时。停止记录这类例行回调后复跑；完整性异常仍由请求审计单独记录。实际验收范围为 RBAC 人员库及课程身份绑定，未执行正式发布。

2026-12-11 复审补项以 `c430297` 为代码基线。在隔离 MySQL 8.4.8、Redis 5.0.14.1 上，Structured 和 DDD 各通过 38 项定向测试，失败、错误和跳过均为 0。覆盖并发授权事实读取、角色候选分页及实体加载量、人员资料和缓存密文、授权关系保护、万人导入和初始化管理员排序。此前采用相同实现的查询和缓存边界，在四种策略分别通过 36 项定向测试。后端 Python 工具通过 12 项，课程接入 Python 用例通过 49 项，另有 2 项因未配置独立课程审计库而跳过。

同一代码基线的 Structured 和 DDD 产品 JAR 均完成离线导入入口装配，并在缺少工作簿时拒绝且保持人员和来源零写入。万人导入在隔离 MySQL 的 R34 用例中执行，复审未重新执行产品 JAR 的完整万人验收，也未部署。现行口令入口包括登录验证和初始化、新增人员时的口令设置，产品没有改密 API。 [人员数据与直接授权用例](requirements/platform-cases.md) · [Redis 读投影](cache-policy.md)

## Task 14 · MongoDB 审计日志

2026-12-11，以 `dc71421` 的产品源码在各自隔离的 MySQL 8.4.8、MongoDB 8.0.17 单节点副本集及 Redis 5.0.14.1 上执行 Maven 全量回归。Structured 和 DDD 各通过 531 项，失败、错误及跳过均为 0。覆盖真实 MongoDB 读写、筛选与游标首尾、并发事务下的快照、按 ID 回读、权限和脱敏，以及序号缺失或落后时拒绝读取。随后两策略分别复跑 11 项 R28/R29 定向用例，确认仅有日志列表权时详情返回 403 且只记录一次拒绝。全部通过。 [审计与交付用例](requirements/platform-cases.md)

两套产品 JAR 分别使用新建的测试库及 MongoDB 数据目录，测试主动停止 MongoDB 进程再用原目录重启。离线期间匿名与未授权请求仍返回 401 和 403，具备日志权限的查询返回 503，创建角色返回 201 且已实际提交到 MySQL。恢复后原 RBAC 进程能回读旧日志，新的鉴权事件可按请求 ID 找到。断连期间写入失败的事件无自动补录。旧 MySQL 日志未导入，首次建库不创建旧审计表。 [存储、故障与留存](backend-design.md#65-rbac-审计存储与故障行为)

Vue 67 项单元测试、类型检查、生产构建和后端 Python 工具 13 项通过。OpenAPI 1.16.0 的 YAML 与 JSON 语义一致，含 54 项操作、42 条路径及 107 个模型。验证使用本机隔离环境，未执行 Swarm 部署或修改线上数据。 [OpenAPI](../api/openapi.yaml) · [运行配置](../backend/README.md)

## Task 15 · 高频读 Redis 缓存

原 PR 在 MySQL 9.6 和 Redis 5.0.14.1 上报告两策略各 479 项测试。该结果属于并入 Task 11 及本轮授权缓存修复前的提交。旧版依赖 Redis 版本和 HTTP 完成回调，复审发现读取快照及故障恢复的失效缺口。当前口径见[缓存策略](cache-policy.md)。

2026-12-10 复审修复时，同步包含 RBAC2 的 `main`。对隔离 MySQL 8.4.8 和回环 Redis 7.0.15，Structured 和 DDD 完整 Maven 回归各通过 496 项，失败、错误和跳过均为 0。全量回归核对 840 个输入。同一后端实现的 R43、架构边界、模型表与 R42 定向回归各通过 29 项，覆盖撤权后的 Redis 恢复、实际双实例、同一 MySQL 读快照、外部 LOGIN 撤回以及 RBAC2 暖缓存拒绝与合法重试。修复前版本在新增的 MySQL 授权版本断言失败，修复后通过。 在补齐可信根导入来源的版本触发器后，使用最终 SQL 复跑 R34、R35、R43，两套策略各通过 26 项，零失败、错误和跳过。

五条接口各采集 30 次冷读和 30 次暖读。管理端暖读减少 SQL，DDD 的三个外部入口暖读仍需要当次领域事实，SQL 数量保持一致。已验证 OpenAPI 和 Vue 与本轮合入基线一致，重新生成并目检两套通用应用身份类图和差异顺序图。验证限于本机隔离环境，未部署。 [冷暖数据与复跑步骤](cache-policy.md)

2026-12-10 补充选路验证。以 PR #106 的 `0e838bd` 后端、项目 Vue、固定课程源码的补丁副本及本机接入网关，分别运行 Structured 与 DDD。真实浏览器覆盖两个管理角色，课程 HTTP 覆盖教师、学生和课程管理员，两套各 5 个工作流通过。每套由 RBAC 后端记录 44 次成功读取，`/auth/me` 25 次、`/api/me` 8 次。两条直接外部门禁均为 0 次，课程侧转接产生的调用计入 `/auth/me`。该抽样关闭缓存，与前述等量冷暖测试分别统计。同一版本的 Vue 构建及 66 项单元测试通过。 [路径计数、选路及复跑](cache-policy.md#业务调用量抽样)

<a id="task16-functional"></a>

## Task 16 · 独立函数式 RBAC

2026-12-10，以 `d3dd445` 的现行契约为基线，对 `0b878cd` 的后端、测试及配置在 JDK 21、MySQL 8.4.8、Redis 7.0.15 上做隔离回归。三套策略使用相同的输入快照和 HTTP 断言，各自在独立 MySQL 实例运行。Structured、DDD、Functional 分别通过 **508** 项，失败、错误和跳过均为 **0**。验证包含登录与逐请求鉴权、角色继承和防环、锁后授撤与最后维护者、RBAC2 两类关系的约束及回滚重试、外部操作授权和 Redis 失效及回退。新增的纯函数用例直接断言原始路由事实、继承图、委派及外部门禁的决策边界。后端 Python 工具测试 10 项通过。 [源码与图件入口](backend-design.md#42-functional-的核心与副作用边界) · [R36 用例](requirements/platform-cases.md#tc-r36--策略切换契约与依赖)

Functional 的生产 JAR 使用 `APP_BACKEND_STRATEGY=functional` 绑定回环地址启动，在全新的虚构 RBAC 库完成 10 次真实 HTTP。通过管理 API 新建角色，提交自身作为父级得到 409，之后提交合法父边并授予课程虚构用户。该用户通过外部登录换取令牌，`GET /auth/api-permissions/createTerm` 返回允许。移除父关系后，以同一令牌重试返回 `allowed=false`。相关路径可通过同一 HTTP 测试入口复跑。 [继承 HTTP](../backend/src/test/java/com/municipal/rbaccore/r41/R41RoleHierarchyHttpTest.java) · [外部继承 HTTP](../backend/src/test/java/com/municipal/rbaccore/r41/R41InheritedExternalIdentityHttpTest.java)

从仓库根执行下列命令。按照[隔离配置](../backend/README.md#2-本地回归与隔离)为各策略配置独立 MySQL 实例的六个测试专库，并设置回环 Redis 的 `RBAC_CACHE_REDIS_PORT`。三种策略只切换环境变量和数据库实例，使用相同 Maven 命令。

```powershell
$env:APP_BACKEND_STRATEGY = 'functional' # 另用 structured 和 ddd 各在独立实例复跑
mvn -f backend/pom.xml '-Djacoco.skip=true' clean test
mvn -f backend/pom.xml '-Djacoco.skip=true' '-DskipTests' package
python -B -m unittest discover -s backend/scripts/tests
```

Task 17 满血模型、Task 13 数据保护和 Task 14 MongoDB 集成后，再按最终契约完成四策略对照验收。本次是本机测试和打包验证。
