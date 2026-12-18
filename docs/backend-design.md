# 市政公司统一权限管理系统 · 后端设计方案

业务依据为[需求说明](requirements.md)，领域语义见[领域模型](#92-领域模型)，存储见[数据库设计](database-design.md)，HTTP契约见[OpenAPI](../api/openapi.yaml)。本文按模块职责、依赖方向、业务不变量和交互差异说明现行后端设计。

同一后端工程提供 Structured、DDD、Functional 和 FullPower 四套实现，共用 HTTP 契约、Vue 和 MySQL。实际验证范围见[测试与验收](backend-test-cases.md#验证记录)。

[实现选择](#3-四种实现选择方式) · [四套包图](#91-包图) · [概念模型图](#921-概念模型图) · [同一接口对照](#93-同一-api-的四种实现) · [七项设计原则](#94-七项设计原则) · [接口索引](#96-接口索引)

## 1. 设计目标

单仓库、单后端应用，共用 HTTP、数据库契约、前端和初始化来源。各策略应在身份、授权、范围、错误、持久化状态、回滚和并发下保持一致。技术基线为Java21、Boot3.5.6、JPA、MySQL8.4、AOP及真实CloneFactory0.0.2。

本RBAC自己保存口令并认证，不照搬课程项目的外部统一身份。课程按通用身份协议显式接入；授权投影可选使用 Redis，默认关闭。课程示例的语音与文件存储不属于 RBAC。

默认首次授权管理RBAC自身权限，通用应用目录按登记事实读取，课程独立配置接入，共用Vue、47 项管理 HTTP 操作与9项可选通用应用身份操作、稳定 HTTP 错误、MySQL 首次 SQL 和独立 MongoDB 审计集合、固定五级角色及17项完整维护能力集合K。初始只配置RBAC及课程；新增第三个系统无需修改后端，实际登录、短码及 API 仍要求应用启用。课程身份适配职责见[课程接入](course-integration.md)，各策略独立计算权限，不将业务实现放入共享port。

共享用例端口隔离HTTP与业务实现，领域仓储隔离领域与持久化，配置互斥装配所选策略。RBAC负责本地账号认证与通用应用授权；课程业务及Teacher/Student绑定属于独立课程系统。

## 2. 总体结构

[![RBAC 四层总体结构与四套业务实现](design/overall-architecture.png)](design/overall-architecture.svg)

以人员授权为例，Vue 发出一次请求，共享 API 校验输入，再由启动时选中的一套实现处理。底部的存储供各策略按需使用。课程前端只调用自己的后端，课程后端经接入服务访问统一身份协议。完整数据流和按 Java 依赖绘制的四张包图见[第 9.1 节](#91-包图)。

### 2.1 分层职责

| 实际模块 | 当前责任 |
| --- | --- |
| api.auth/user/department/role/resource/audit及shared | 共享HTTP、DTO/VO、输入校验、CloneFactory映射及响应/错误适配 |
| service.port | 独立用例接口、Command/Query/Result与支撑抽象，无Entity/MVC/Spring依赖 |
| service.structured | 事务脚本、范围/有效授权/可授予/根锁/K及初始化；直接使用JPA仓储 |
| service.ddd | 应用服务收集事实，领域对象计算新状态，领域仓储保存 |
| service.fullpower | 聚合通过领域协作接口按需取得事实并改变自身，应用服务管理事务和保存 |
| service.functional | 事务外壳读写 JPA，纯函数只根据输入值计算授撤计划、继承和约束 |
| infrastructure.persistence.ddd / fullpower | 为两套领域实现分别提供仓储适配器，负责模型与实体之间的转换 |
| infrastructure.persistence.entity/repository | Entity/JpaRepository，保留表结构、关系与查询，不作为DDD聚合 |
| infrastructure.security/web/logging/excel | BCrypt与身份索引、MVC预检/过滤器、最小日志、游标与来源读取 |
| config / bootstrap | 扫描/数据源守卫/秘密装配，以及RbacApplication、ImportCommand、BootstrapAuthorizationCommand |

API与Vue只依赖共享用例/HTTP契约，业务实现相互独立；持久化模型和技术支撑可以复用，业务判断不放入公共技术类。所有策略使用同一套数据库结构。

### 2.2 依赖方向

Controller 只依赖用例端口。Structured 在事务服务中调用 JPA。Functional 的事务外壳可以调用 JPA，纯函数核心不读数据库。DDD 与 FullPower 各自的应用服务依赖用例端口、领域模型和领域仓储，基础设施适配器实现仓储并访问 JPA。FullPower 的领域对象还可依赖同一领域内的协作接口，不持有 Spring 组件或持久化实体。

结果转换和异常翻译留在各自应用层。共有端口不执行组织、授权或约束决策。四套实现之间不互调。

### 2.3 一个请求的包路径

管理业务请求经请求标识过滤器和 MVC 入口门禁后，解析 DTO 并调用 Controller。切面关联入口授权与最终审计，选定的用例在事务内通过仓储读写 MySQL。请求追踪沿 `RequestContext` 传递，认证技术由 `IdentityTokenStore` 和 `PasswordHashing` 封装。写入在共同根锁内独立重验。 [入口与审计](#82-请求入口业务复核与审计)

## 3. 四种实现选择方式

在启动前选择一套实现。以下配置与环境变量 `APP_BACKEND_STRATEGY=structured` 等价。更改后重启进程，前端请求、部署的接口定义和数据结构不变。

```yaml
app:
  backend-strategy: structured
```

配置 `app.backend-strategy=structured|ddd|functional|fullpower` 选择业务实现，亦可使用环境变量 `APP_BACKEND_STRATEGY`。默认 structured，未知值在创建数据源前失败。RuntimeStrategySelector 负责产品和首次授权，ImportStrategySelector 负责离线导入。两者共用 BackendStrategy 解析规则。运行时同时切换所有用例与 ManagementAuthorization、ManagementAccessUseCase、MaintenanceProtection；命令进程只装配当前入口需要的业务。

[`BackendStrategy`](../backend/src/main/java/com/municipal/rbaccore/config/BackendStrategy.java) · [`RuntimeStrategySelector`](../backend/src/main/java/com/municipal/rbaccore/config/RuntimeStrategySelector.java) · [`ImportStrategySelector`](../backend/src/main/java/com/municipal/rbaccore/config/ImportStrategySelector.java)

### 3.1 四种实现的边界

| 比较项 | Structured | DDD | Functional | FullPower |
| --- | --- | --- | --- | --- |
| 配置值 | `structured` | `ddd` | `functional` | `fullpower` |
| 服务职责 | 在事务脚本内查询、分支、修改实体 | 在应用层准备授权事实和聚合，调用领域行为后保存 | 外壳取得输入，执行纯函数返回的变更计划 | 在事务中装载对象并提供受限协作入口，保存变更后的对象 |
| 读取方式 | 直接调用 JPA 仓储 | 经领域仓储及读模型网关，由适配器访问 JPA | 外壳访问 JPA，核心只接收不可变输入 | 通过独立领域仓储和目录，聚合按需查询。两条本人路径另用 R2DBC |
| 人员授撤 | 服务核对实际增删，调用实体增删方法 | `UserRoleAssignment` 验证选择并产生新的人员快照 | `RoleAssignments.plan` 产生增删集合或拒绝原因 | `User.changeRoles` 调用角色目录，验证后改变自身 |
| 继承防环 | 服务从候选父角色遍历可达节点 | 继承图检查请求并返回父边变更 | 对不可变父图调用 `wouldCycle` | 角色通过目录取得相关关系，决定是否改变父边 |
| 失败时观察什么 | 事务回滚后重读实体 | 旧对象不变，未提交新快照 | 相同输入产生相同拒绝结果，外壳不执行失败计划 | 校验失败对象不留下部分变更，写后冲突由事务回滚 |
| 设计代价 | 跨用例规则易散落在服务中 | 需要维护领域快照与持久化映射 | 要明确事实的新鲜度，控制转换成本 | 对象协作可能触发额外查询，需约束目录查询范围 |

同一 `UserManagementUseCase` 的四个实现如下。一次启动只注册其中一个，控制器不通过条件分支切换。

[`StructuredUserManagementService`](../backend/src/main/java/com/municipal/rbaccore/service/structured/user/StructuredUserManagementService.java) · [`DddUserManagementService`](../backend/src/main/java/com/municipal/rbaccore/service/ddd/application/user/DddUserManagementService.java) · [`FunctionalUserManagementService`](../backend/src/main/java/com/municipal/rbaccore/service/functional/user/FunctionalUserManagementService.java) · [`FullPowerUserManagementService`](../backend/src/main/java/com/municipal/rbaccore/service/fullpower/application/user/FullPowerUserManagementService.java)

例如员工当前持有角色 7 和 9，提交 7 和 12。四套都要保留 7、检查能否撤回 9 和新增 12。只要其中一项不允许，回读仍为 7 和 9。对照[人员授权](#人员角色整体替换personnel)可看出，四套实现获取候选、校验授予条件及改变状态的位置各不相同。

### 3.2 Functional 的核心与副作用边界

`APP_BACKEND_STRATEGY=functional` 互斥装配独立用例和权限门禁，覆盖产品 HTTP、原始数据导入及首次批量授权。同一标准 Maven 产物包含四套策略。Structured 与 DDD 继续从各自的应用服务执行。技术层共享 MySQL/JPA、JWT、BCrypt、OpenAPI 和审计适配器。

| 路径 | 输入和函数结果 | 边界副作用 |
| --- | --- | --- |
| 管理 API | `ManagementAuthority.effectiveRoutes` 从当前原始路由事实判定同应用且完整启用的来源链 | 仓储读取账号、角色、权限、路由和应用状态，门禁在写锁后重新调用 |
| 角色父关系及外部身份 | `RoleInheritance` 接收不可变编号图，`RoleAccess.sources` 给出每个直接角色的有效来源，`ApplicationPermissions` 判断实际登录资格及操作路由 | 只读事务装载账号、角色父边和已登记映射，检查通过后缓存协议投影，写入时统一使用根锁 |
| 人员授撤与角色选权 | `RoleAssignments` 返回实际增删或拒绝，`PermissionAssignments` 比较权限集合与登记范围，`ManagementAuthority` 独立判断管理级别和完整维护资格 | 根锁后重鉴权，应用层读取部门可用及角色级别事实，随后按函数的增删计划保存 |
| RBAC2 与接入配置 | `ConstraintRules` 计算配置闭包和首条冲突，`OnboardingDecision` 组合草稿校验，`OrganizationHierarchy` 判断父子类型 | 事务外壳读取本次配置、写入 MySQL、运行接入诊断或写审计。规则冲突使当前事务回滚 |

真实示例使用 `PUT /api/roles/{id}/parents`。共享 `RoleHierarchyController.replaceParents` 做 HTTP 适配，调用 `FunctionalRoleHierarchyService.replaceParents`。服务在 `READ_COMMITTED` 写事务里取根锁并重新鉴权，确认父角色存在。随后 `FunctionalRoleGraph.configured` 从共享 JPA 适配器的 `RoleJpaRepository.parentLinks` 读取实际父边，转为不可变 `RoleInheritance`。纯函数 `wouldCycle` 返回判定。有环返回 `409 ROLE_INHERITANCE_CYCLE`。无环才更新关系、复核最后维护者及 RBAC2 约束，校验失败整体回滚。继承结果在下一次外部操作检查中由 `ApplicationPermissions.allowsOperation` 使用当前投影判断。 [继承 HTTP 用例](../backend/src/test/java/com/municipal/rbaccore/r41/R41RoleHierarchyHttpTest.java) · [外部继承访问](../backend/src/test/java/com/municipal/rbaccore/r41/R41InheritedExternalIdentityHttpTest.java) · [约束事务用例](../backend/src/test/java/com/municipal/rbaccore/r42/R42RoleConstraintHttpTest.java)

### 3.3 FullPower 的聚合与领域协作

`APP_BACKEND_STRATEGY=fullpower` 在产品 HTTP、数据导入及首次授权三个入口选择满血实现。use case 的事务和根锁位于 `service.fullpower.application`。其领域对象掌握类型、身份、关联及变更规则，通过窄接口取得业务所需的实时事实。人员可授角色通过查询网关先过滤再分页，实际写入仍由人员聚合复核。MySQL 读写由 `infrastructure.persistence.fullpower` 实现，使用公共 JPA 技术模型。

参考老师课程实现的 `TeachingClass.replaceTeachers`。教学班实例通过 `TeachingClassDependencies` 读取任职与里程碑事实，校验操作者和已完成活动，再更新自己的教师集合；由领域仓储端口保存。RBAC 采用相同的对象职责，其申请入口保留共同根锁和锁后重鉴权，写回执行在应用事务内。 [老师课程参考提交](https://gitee.com/mingqcn/course-project-mgt/commit/abbdf3544e549c81d1ccfb4e6c93b3192d87f402)

| 领域对象 | 在真实用例中的职责 |
| --- | --- |
| `Role` | 拥有父角色编号、权限集合和挂载状态；判断可委派性及完整权限子集；通过 `RoleCatalog` 取得候选父角色和当前父边后执行防环并更新自身父集合 |
| `User` | 比较客户端快照和当前角色、核对实际授撤资格、原子修改角色集合；校验人员权限等级与本人保护后执行调动或停用 |
| `Permission`、`Department` | 校验同应用 API 映射、权限树落点；维护部门父子类型、名称及退役条件 |
| `ApplicationOnboarding`、`ConstraintRule` | 前者通过当前配置判断实际角色变更并改变应用状态；后者用锁内新读到的配置闭包判定合规，冲突使整笔写入回滚 |

在同一 `PUT /api/roles/{id}/parents` 中，DDD 应用服务读取父图和候选角色，向独立的继承图提交变更。FullPower 应用服务锁后加载带直接父边的 `Role`，调用该实例的 `inheritFrom`，传入锁内可信根事实。角色实例核对操作者直属可信根且具备有效五级，再从 `RoleCatalog` 查询本次候选和全图，检查父角色存在性、自指和间接环；全部通过后修改自身父集合。应用服务保存实例的 `parentChange`，继续执行全局 RBAC2 约束、最后维护者保护及事务提交。 [FullPower 聚合测试](../backend/src/test/java/com/municipal/rbaccore/r41/R41FullPowerRoleAggregateTest.java) · [共享继承 HTTP 测试](../backend/src/test/java/com/municipal/rbaccore/r41/R41RoleHierarchyHttpTest.java)

[查看角色继承的四套类图与防环顺序图](#整体替换父角色并防环role-hierarchy-write)

### 3.4 FullPower 高频身份读取

Task 15 的工作流在 44 次 RBAC 成功读取中调用 `GET /auth/me` 25 次、`GET /api/me` 8 次。FullPower 将这两个 GET 交给 Spring WebFlux 函数式路由，其余 FullPower HTTP、启动与离线入口继续用原 MVC/JPA。Structured、DDD、Functional 继续各自的运行路径。外部入口仍由 `APP_IDENTITY_ENABLED` 控制，两个 GET 均沿用原 URL 和响应模型。 [选路证据](https://github.com/minxuanbo/ooad-course-project/blob/5734a49abd37d2c4e5aff021749ccdf01629c4af/docs/cache-policy.md#%E4%B8%9A%E5%8A%A1%E8%B0%83%E7%94%A8%E9%87%8F%E6%8A%BD%E6%A0%B7)

```mermaid
flowchart LR
    HTTP["同一 Tomcat 端口"] --> Route{"FullPower 的两个 GET"}
    Route -->|是| Flux["WebFlux 函数式路由"]
    Flux --> Service["满血身份应用用例"]
    Service --> DB["R2DBC 专用连接池 · 关系事实"]
    Service --> Redis["响应式 Redis · 加密投影"]
    DB --> MySQL["同一 MySQL 业务库"]
    Route -->|其余| MVC["原 MVC 入口"]
    MVC --> JPA["JPA 业务事务"]
    JPA --> MySQL
```

- 两个入口共用原进程的 JWT 会话索引。R2DBC 按完整成员关系校验人员、直接角色集及角色直接权限集的签名，恢复满血领域对象，再执行继承、有效映射及应用准入。动态 CORS 来源的 GET 查询也使用 R2DBC，OPTIONS 沿用现有预检。
- 身份读取由 `TransactionalOperator` 在一个 R2DBC 连接的 `REPEATABLE_READ` 快照中串行发出 SQL。当前账号、权限事实、版本及缓存未命中后的 MySQL 投影均使用该快照。事务完成后才产生 HTTP 结果，错误或取消由事务管理器释放连接。
- Redis GET/SET 使用响应式客户端，沿用 AES-GCM、TTL、现有版本及人员与应用键。命中前依当前数据鉴权。缓存连接、超时和解码失败回退当前快照。MongoDB 写审计使用现有同步适配器，拒绝事件转至有界弹性线程并异步等待结果。
- 专用池与 JPA 池分别计量。身份数据读取超时取消仍在执行的事务并返回现行 `500 INTERNAL_ERROR` 响应。开关、超时和连接配置见后端运行说明，实测见验收记录。 [运行说明](../backend/README.md) · [R45 验收](https://github.com/minxuanbo/ooad-course-project/blob/5734a49abd37d2c4e5aff021749ccdf01629c4af/docs/testing-acceptance.md#task18-reactive)

## 4. 共享用例契约

Command/Query/Result与HTTP DTO/VO分离，Controller及预检/AOP注入service.port接口，不注入具体实现。

| 用例/支撑 | 实际接口 | Structured 与 DDD 示例/共用适配 |
| --- | --- | --- |
| 登录、本人 | AuthenticationUseCase | StructuredAuthenticationService / DddAuthenticationService |
| 范围树、人员列表 | UserQueryUseCase | StructuredUserQueryService / DddUserQueryService |
| 人员角色/停用/调动 | UserManagementUseCase | StructuredUserManagementService / DddUserManagementService |
| 角色定义、选权 | RoleUseCase | StructuredRoleService / DddRoleService |
| 资源与API映射 | ResourceUseCase | StructuredResourceService / DddResourceService |
| 部门维护 / 公司总览 | DepartmentUseCase / OverviewUseCase | StructuredDepartmentService / DddDepartmentService / StructuredOverviewService / DddOverviewService |
| 最小日志查询 | AuditLogUseCase | StructuredAuditLogService / DddAuditLogService |
| 全局范围与操作预检 | ManagementAccessUseCase | StructuredGlobalManagementAccess / DddManagementAccess |
| 新项目账号导入 / 首次五角色 | ImportUseCase / AuthorizationBootstrapUseCase | StructuredImportService / DddImportService / StructuredInitialAuthorizationService / DddInitialAuthorizationService |
| 最新API集合 / 根锁及K | ManagementAuthorization / MaintenanceProtection | StructuredEffectivePermissionService / DddAuthorizationService / StructuredMaintenanceGuard / DddMaintenanceGuard |
| 口令 / 身份索引 | PasswordHashing / IdentityTokenStore | BCryptPasswordHashing / JwtIdentityStore |
| 请求操作与追踪 / 事件记录 | RequestContext / AuditWriter | HttpRequestContext / MongoAuditWriter |
| 原始资料读取 | SourceWorkbookReader | WorkbookImportPlanner（复用ExcelXmlReader） |

### 4.1 用例输入输出与约束

| 用例端口组 | 输入/输出 | 关键约束 |
| --- | --- | --- |
| 认证与本人 | account/password或可信身份→身份及有效权限 | 双入口唯一、有效LOGIN准入、退出幂等 |
| 组织人员查询 | 可选部门/q/状态/page/size→可见树/分页 | 范围先于筛选与计数，不返回范围外父节点 |
| 人员管理 | userId及roleIds/停用/目标部门→最新结果 | 子集、本人/管理员限制、调动双范围、根锁/K |
| 角色与选权 | 角色查询/空权限新建/部分更新/整体选权 | 实际读取API可查全组织角色；定义/选权写要求共同根与实际API、编码唯一 |
| 资源与映射 | 目录读取/允许字段更新/完整apiIds | 同系统、树规则、映射OR、根锁/K |
| 最小日志 | 筛选/UTC范围/cursor/limit→快照分页 | 日志API+共同根、每批重验、脱敏 |
| 初始化 | 原件、秘密、来源、预检清单→来源/回执 | 新项目、只读预览、重复不重置 |

日志存储、身份索引、Excel读取等由小型端口隔离；有真实外部HTTP需求才引入@HttpExchange客户端，业务层不得拼HTTP请求。当前不预建未确认外部系统客户端。

## 5. 关键模块与用例

人员和部门负责组织归属与写入范围，角色与权限负责直接关联和继承，应用负责准入及资源归属。读取本人信息、配置变更和审计查询有各自独立的权限边界。

### 5.1 个人工作台

`AuthenticationUseCase.workbench` 先核验管理端身份。Structured、Functional 从有效角色来源读取授权编号。DDD、FullPower 通过领域仓储获得当前授权事实，由 `AuthorizationFacts.workbenchPermissionIds()` 沿有效继承关系去重。工作台不使用全组织查询或全局审计权限。

`WorkbenchGateway` 负责只读投影。`WorkbenchReadAdapter` 批量匹配应用登记的登录编码、启用状态与同应用有效映射。MySQL 先过滤再分页，批量读取当前页和最近入口的地址。MongoDB 只按本人查询成功登录，最近使用按当前有效应用去重并限五项。历史读取失败保留应用页。各策略复用同一投影，没有额外的差异顺序图。

### 5.2 首次导入与授权

不共享整个StructuredImportService/StructuredInitialAuthorizationService。ExcelXmlReader/WorkbookImportPlanner作为来源技术读取与预检可共用，ImportPlan由DDD应用转换为领域ImportManifest；组织合并、账号创建和批量授角色由领域factory/policy表达，再由仓储保存。哈希端口共用，每账号独立盐；公共BootstrapCredentials及明文配置止于应用层和哈希端口，领域只接收含已编码账号种子的AccountInitialization值，不直接依赖公共credentials类型。ImportBatch的种子按稳定来源部门code引用，适配器在同一事务先保存组织，再用新ID映射解析FK，不负责领导合并、状态或角色分类决策。来源摘要/稳定键/原父ID及墓碑核对保持。已有回执不重置后续状态、口令、角色、改名或新删节点。

DddImportService负责一次整批导入事务；DddInitialAuthorizationService预览只读，initialize在根锁下整批发布五角色、关联与回执，失败全回滚。ImportManifest/BootstrapPlan为领域模型，既有ImportReport/RoleBootstrapPlan/BootstrapReport仅在应用边界装配。全部员工启用不等于管理准入，首次人数和分类沿原确认，不把原型演示系统导入正式数据。

原件转换、110部门/10001账号、五角色人数与恢复规则统一见[首次初始化设计](initialization.md)，命令统一见[后端说明](../backend/README.md)。

### 5.3 RBAC 审计存储与故障行为

认证、鉴权和受管业务事件保留请求标识、HTTP 状态与授权判定。MySQL 业务提交或回滚后，管理切面记录事件。登录、未认证及外部权限查询由请求过滤器记录。MongoDB 写入使用独立事务，序号和事件同时提交，使后分配的序号无法越过未提交的旧序号。列表以已提交序号为快照上界，以标识倒序翻页。详情通过独立的 `rbac.logs.detail.read` 权限及可信根范围读取。

MongoDB 不可用时，写入失败经统一日志切面记录异常类型，请求授权判定和 MySQL 事务结果照常返回。已获授权的列表或详情返回 `503 AUDIT_STORAGE_UNAVAILABLE`。连接恢复后可回读旧记录，新事件继续写入。断连期间失败的事件没有自动补写。事件只保存白名单字段，路径去掉查询串和片段。

新建 MySQL 库不创建 RBAC 日志表。旧 MySQL 日志原表及备份保留，产品页面读取本次 MongoDB 记录。旧记录无自动导入、删除或回填。MongoDB 当前不设 TTL，产品没有日志删除或归档 API。课程业务日志继续使用独立的课程审计存储。 [MongoDB 文档及索引](database-design.md#12-authorization_logs最小鉴权日志)

### 5.4 缓存与授权版本

- MySQL 首次建库创建单行 `authorization_cache_state`，授权相关表和接入元数据的触发器在原写事务更新版本 UUID。事务提交后版本与授权同时可见，回滚时两者同时撤回。RBAC2 规则、角色继承、部门、可信根导入来源及账号变更也走该版本。授权日志不更新版本。
- 授权投影读取使用 `REPEATABLE_READ`。版本和授权数据来自同一个 MySQL 快照，在途请求只会访问或写回该快照对应的键，撤权提交后开始的请求读取新键。
- 每次请求实时校验令牌和账号状态。管理端核对当前登录资格。外部端核对应用状态，并在 Redis 查询前重新确认本应用当前的有效授权和已配置的登录资格。成功后才读取或装配权限投影。
- Redis 键为 `<前缀>:cache:<命名空间>:protected:<MySQL 版本>:u<人员 ID>`，外部投影另含 `:s<应用短码>`。默认前缀 `rbac` 可用 `APP_CACHE_NAMESPACE` 区分，Redis 中仅存对应投影。当前版本及作用域下的键存在且可成功解码时才命中。重新建库的初始 UUID 也隔离旧库键。
- Redis 连接或解码失败时跳过缓存结果，按当前 MySQL 快照装配。故障恢复后仍按 MySQL 当前版本查键。TTL 默认 60 秒，由 `APP_CACHE_TTL_SECONDS` 配置，用于回收缓存键。
- 默认 Redis 连接和读取超时为 500 ms，可通过 `REDIS_CONNECT_TIMEOUT` 和 `REDIS_TIMEOUT` 修改。独立指标 `rbac.cache.requests{cache,result}` 计数命中、未命中、读取错误。Redis 不纳入服务存活检查。

[工作负载、复跑命令与当次基线](https://github.com/minxuanbo/ooad-course-project/blob/5734a49abd37d2c4e5aff021749ccdf01629c4af/docs/cache-policy.md)。缓存性能须在同一版本、相同数据和请求量下独立复测。

## 6. MySQL物理设计约定

### 6.1 基础规则

沿Java21/JPA/MySQL8.4基线，显式rbac_core、utf8mb4_0900_bin、JPA validate、sql.init.mode=never。仅提供全新库首次SQL，不提供旧库升级；类型、空值及索引以[物理模型](database-design.md#physical-model)为准。

### 6.2 唯一与关联规则

工号唯一，非空手机号唯一；跨工号/手机号冲突由导入与认证业务额外保证。角色编码、API方法/模板、有效同级部门名及关系去重由数据库约束兜底，树无环、人员范围、角色子集及K由业务事务保证。部门删除保留来源墓碑，重复导入不复原维护结果。

### 6.3 表分组

四套实现共用 19 张 MySQL 表。九张核心表表达六个实体及三组多对多关系。十张支撑表中，三张记录约束及成员，其余七张分别记录部门可用角色、继承边、导入来源、首次授权回执、应用配置、操作目录及缓存版本。RBAC 鉴权日志和序号单独保存在 MongoDB。课程业务对象留在课程库。概念联系及表映射见[数据库设计](database-design.md)。

## 7. 事务与一致性

### 7.1 事务边界

产品和离线导入在 Hikari 配置中明确使用 `TRANSACTION_READ_COMMITTED`，六个回归专库的配置也相同。表中隔离级别适用于从对应入口新建的事务。普通 `@Transactional` 入口使用数据源默认隔离。应用配置的 `save` 和兼容入口 `complete` 明确使用 `READ_COMMITTED`，覆盖同类查询的 `REPEATABLE_READ`。其他管理写和首次导入、授权沿用池默认隔离。

四套实现的阻塞式事务按下表核对。Functional 在外壳管理事务，纯函数不取得连接。DDD 和 FullPower 在应用服务的事务内调用领域仓储。FullPower 的两个响应式身份查询另见[响应式读取](#34-fullpower-高频身份读取)，不使用 Hikari 连接。

| 场景与事务入口 | 新建事务 | 一致性要求 |
| --- | --- | --- |
| `UserQueryService.list/tree`、`UserManagementService.assignableRoles`、`RoleService.list`、`ResourceService.searchSystems/apis` | `REQUIRED`，`REPEATABLE_READ` | 同一次查询中的范围、筛选、总数、条目及已装配的角色信息使用同一快照。 |
| `DepartmentService.list`、`OverviewService.overview` | `REQUIRED`，`REPEATABLE_READ` | 范围、部门树和参与聚合的人数来自同一快照。 |
| `ApplicationIdentityService` 的登录、本人、权限与操作鉴权、用户查询和目录 | `REQUIRED`，`REPEATABLE_READ` | 应用状态、账号、角色、权限及操作目录共同参与判定，使用同一请求的数据库快照。目录计数与条目保持一致。退出只撤销进程内会话。 |
| `OnboardingService` 的快照、导入预览与诊断 | `REQUIRED`，`REPEATABLE_READ` | 配置、引用和指纹读取保持一致。可选探测调用独立的 HTTP 身份入口，由该入口重新读取授权。 |
| `InitialAuthorizationService.preview` | `REQUIRED`，`REPEATABLE_READ` | 核对来源、目录和回执；预检路径只生成清单。随后单独调用的 `initialAdminUsername` 使用池默认隔离。 |
| 管理登录与 MVC 入口预检 | `REQUIRED`，`REPEATABLE_READ` | 同一快照校验人员资料、成员和签名；写事务仍在根锁后重新鉴权。 |
| 常规详情、权限与范围守卫、日志查询 | `REQUIRED`，`READ_COMMITTED` | 加入现有事务时沿用该边界。审计分页由 MongoDB 提交序号确定，应用筛选目录读 MySQL。 |
| 人员、角色、部门、资源及应用管理写，首次角色发布 | `REQUIRED`，`READ_COMMITTED` | 取共同根锁后重读身份、API、范围和目标，写后在原事务中检查 K。根锁与维护者保护的 `MANDATORY` 加入该事务。 |
| 首次资料导入 | `REQUIRED`，`READ_COMMITTED` | 来源、组织与账号在同一个导入事务中保存。 |
| `MongoAuditWriter.record` | 独立 MongoDB 会话事务，多数派写入 | 序号和事件一起提交，故障按异常类型报告。 |

Spring 事务通过代理应用。方法注解覆盖类注解，`REQUIRED` 加入既有事务时继承其连接与隔离，内部声明的隔离仅在该入口新建事务时生效。同实例调用沿用外层事务，例如 Structured 的 `removeSystem → patchSystem` 和 `rename → list` 均在已开启的写事务中执行。锁后调用的各身份、范围和权限 Bean 加入同一写事务。外部身份的 `allowed → current` 使用外部入口已经建立的快照。每次新请求重新建立自己的事务。

#### 显式只读标记的处理

本项目的生产源码去除了显式 `readOnly = true`。原有事务边界按上表保留，查询路径继续执行查询和结果组装。Spring Data 自带的仓储事务默认值仍由框架管理。

根据本地依赖的字节码，Spring ORM 6.2.11 的 `HibernateJpaDialect` 在只读事务中可将 Hibernate 6.6.29.Final 的 flush 模式设为 `MANUAL`。本地事务创建自己的 EntityManager 时，还会设置 Session 默认只读，减少该 Session 中加载实体的脏检查。方言允许准备连接、且连接释放模式满足条件时，Spring 可通过 JDBC 设置连接只读和事务隔离。Connector/J 9.4.0 在 MySQL 5.6.5 及以上并启用 `readOnlyPropagatesToServer` 时，可发送 `SET SESSION TRANSACTION READ ONLY`。驱动在 `useLocalSessionState=false` 时发送，启用本地会话状态优化后只在只读状态变化时发送。驱动默认启用传播、关闭本地会话状态优化。

移除显式标记后，应用层不再请求上述只读优化。业务写入仍由保存入口、授权、锁及事务回滚控制。连接归还时由 Spring 和连接池恢复相应连接状态。JDBC 往返、逐入口 MySQL 会话隔离和性能影响仍待专项测量。 [本次回归范围](backend-test-cases.md#验证记录)

日志追加和查询使用 MongoDB。MySQL 的系统目录行不参与审计取号。 [审计存储与故障行为](#53-rbac-审计存储与故障行为)

### 7.2 根锁、即时生效与完整维护者

四套实现在同一 `READ_COMMITTED` 写事务中锁定同一可信根。锁前需要读取根 ID。若整个写入口改用 `REPEATABLE_READ`，锁前一致性读可能已经建立快照，等待根锁结束后普通查询仍可能沿用旧权限视图。现行隔离使锁后的普通查询读取在等待期间已提交的撤权和调动。现有悲观锁固定锁根行，扩大到范围锁定读会增加锁竞争和死锁风险。

写步骤：开始应用事务→DDD由DddMaintenanceGuard通过领域仓储、structured由StructuredMaintenanceGuard通过JPA仓储，锁定同一来源证据核实的根→重新读取身份/启用状态、当前实际API、范围和必要级别→加载目标及所需领域事实→调用模型/策略→适配器保存→按修改后的状态重算K→提交。发生拒绝、唯一/FK冲突、死锁或保存故障，全事务回滚。取锁前的MVC预检不替代锁后检查。

应用配置保存用 `StructuredGlobalManagementAccess.writeAsActor` 或 `DddWrite.globalAsActor` 在根锁后核验当前会话、实际操作及可信根，再把已核验的操作人传给用例。用例核实有效五级和目标应用，读取一份保存前配置校验指纹，按实际角色选权差集决定是否检查额外的 PUT 权限。原实现又在同一锁内调用 `checkTarget` 检查同一个实际 API 与根，还构造本人身份视图并重复选择目标。DDD 提前预检和导入预览只查目标应用，保存成功后的聚合回读仍用于构造真实响应。根锁、写事务隔离与写后完整 K 检查均保留。

应用启用、部门角色定义和部门可用关系均使用锁后操作人，直接读取有效五级。应用启用校验已保存配置，已挂载的自定义角色与历史部门角色共用定义维护门槛，节点配置复核目标部门与持有关系。Structured 总览读取全组织目录并在同一快照聚合全公司启用人数。DDD 从可信公司根构造组织视图并复用领域统计。部分快捷操作标记仍按操作者的写入范围计算。查询仍使用既有事务隔离。

K校验必须看见本事务的待提交变更。适配器保存时同步完整关联；只有确实需要在写边界捕获约束或让后续K查询看见写入，才使用saveAndFlush，不额外裸flush。不能在未同步的JPA旧实体图上或独立事务中检查K。检索候选维护者可按页批量取事实，一人完整成立即可；不缓存“曾经有管理员”。最后保留者必须启用、直属可信根、有效基础级别5，且其一个人的有效API覆盖原17项K。

读/写不把授权存入Bearer；R43只缓存准入后的只读投影，读取同一数据库快照中的授权版本以隔离已提交变更；撤权提交后的新请求用最新事实，已有另一有效链则按OR保留。等待根锁的旧写在锁后失权必须拒绝。在途已执行操作不追溯取消。日志独立提交到 MongoDB，并执行脱敏和去重，业务日志写失败不能改变授权结论。

可信根由来源映射及真实组织覆盖核实，不能按名称或任意null父节点挑选。四套实现跨所有相关写入口使用同一个锁点，防止两个事务各将对方视为最后维护者。

## 8. API、安全与错误

OpenAPI 定义 56 项操作（47 项管理操作，含4项RBAC2约束操作，另有9项可选通用应用身份操作）；[业务约束](api-contract.md)解释实际API OR、同系统、范围、可授予子集和17项K。API门禁按服务端方法/模板，不依据固定权限code、角色名或客户端admin标识。本人查询每次仍须有效LOGIN；退出沿独立幂等契约。

账号唯一性和口令校验后还需管理端准入。Bearer索引保留在进程内，重启失效；每次管理请求重读最新状态/授权/部门，不把token内旧权限当真。用户停用后已有身份不能管理。统一{code,message,data,requestId}，401/403/404/409各按规范，500不泄露栈、SQL或输入。

最小鉴权日志记录允许/拒绝，技术日志统一AOP只记方法、耗时和异常类型。不得输出口令、token、Authorization、原始手机号登录输入、DTO/VO或完整响应。存储失败只记安全运维事件，禁止把原异常和敏感参数带出。

### 8.1 认证与错误翻译

认证技术共用IdentityTokenStore、PasswordHashing、RequestContext，业务链独立：UserRepository按同一输入精确匹配工号/手机号→AuthenticationPolicy要求唯一、启用、口令符合→AuthorizationPolicy计算当前有效路由，DddAuthorizationService要求覆盖POST /api/auth/login→发令牌。未知/歧义/停用/错口令仍401 LOGIN_FAILED，正确口令但无管理准入仍403；不新增会话实体，也不依赖另一个统一身份提供方。

领域异常DomainViolation只包含领域原因和可公开提示，不携HTTP、SQL或JPA对象；application.support的DddFailureTranslator翻译为既有BusinessException及现行HTTP错误；通用应用准入错误为APPLICATION_ACCESS_DENIED，API Advice保持共用。基础设施在保存发生处把数据库冲突翻译为既有错误，不在全局Advice按表名判断。框架路由404/405仍沿共用Advice；离线初始化错误保持既有CLI语义。

### 8.2 请求入口、业务复核与审计

管理接口以 Spring 已匹配的 HandlerMethod、HTTP 方法和路由模板为准。42 个 `@Managed` 操作在 MVC 参数解析前检查当前管理身份、登录资格和对应实际 API。提前校验的目标从路由变量或特定目录查询参数读取，业务对象与请求体引用由用例继续核对。`ManagedAspect` 复用同一请求中相同方法和模板的预检结论，缺少匹配结论时执行现场鉴权，按实际处理结果写审计。预检只作用于当次 HTTP 入口，写事务在共同根锁后重新读库。下面的接口路径以 `/api` 为前缀。

| 管理路由 | 目标、范围及事务内检查 |
| --- | --- |
| `GET /users`、`GET /departments/tree` | 用实际读取 API 获准后查全组织。部门筛选和统计标记在查询快照中装配。 |
| `GET /overview` | 用例从可信公司根聚合全组织，管理写入标记沿用操作者的范围。 |
| `GET /authorization-logs`、`GET /authorization-logs/{id}` | 列表和详情分别检查实际 API 权限，用例均核实可信根资格。列表按筛选和游标规则读取，详情按日志 ID 查找。 |
| `GET /users/{id}/roles`、`GET /users/{id}/assignable-roles`、`PUT /users/{id}/roles`、`PATCH /users/{id}/status`、`PUT /users/{id}/department` | 角色详情按全组织读取。候选和写入预检目标管理范围与人员保护。写入在根锁后核对当前源部门、目标及实际增删，最后检查维护者。 |
| `GET/POST /departments`、`PATCH/DELETE /departments/{id}` | 读取全树。写入预检部门维护资格及已知目标，根锁后重查父子关系、范围、重复和删除条件。 |
| `GET/POST /roles`、`GET/PUT /roles/{id}/permissions`、`PATCH /roles/{id}` | 目录与选权读取按实际 API，定义与选权写需共同根资格。锁后校验当前目标、选权子集及维护者。 |
| `GET /systems`、`GET /systems/page`、`POST /systems`、`PATCH/DELETE /systems/{id}` | 共同根门禁。已知目录目标提前核实，锁后重查应用、启停的附加条件及维护者。 |
| `GET /permissions/tree`、`GET /api-resources`、`GET/PUT /permissions/{id}/apis`、`PATCH /permissions/{id}`、`PATCH /api-resources/{id}` | 共同根门禁及对应目标应用边界。锁后重新取权限、API 和关联事实，验证树、映射及维护者。 |
| `GET /systems/{id}/onboarding`、同路径的 `POST /import`、`POST /check`、`POST /complete` | 共同根有效五级及目标应用预检。保存流程在根锁后核实当前身份、该操作、应用、角色选权写权限、指纹及维护者。 |
| `POST /auth/login`、`POST /auth/logout`、`GET /me`、`GET /me/permissions` | 管理身份由认证用例处理。登录验证凭据及有效 LOGIN，退出保留原会话语义，本人查询复核当前有效 LOGIN。 |

外部应用走独立 `/auth` 协议。登录核对应用启用与接入状态、凭据和当前应用授权。退出仅撤该令牌。本人与权限短码查询重读有效授权。`GET /auth/users/{userId}`、`GET /auth/departments`、`GET /auth/departments/{departmentId}/users` 先按固定的真实 GET 路由检查本应用的有效 API，再读目标或目录。`GET /auth/api-permissions/{operationId}` 优先使用全局权限码，其他名称从本应用登记的操作解析方法与模板，再按角色条件和对应映射决定放行。课程对象权限仍由课程系统判断。外部鉴权/目录用例在原 `REPEATABLE_READ` 事务中读取同一次授权投影，复用其中的同应用有效路由，全新的请求重新读取。

匿名 401 由过滤器记录。可识别的入口拒绝由预检记录，进入用例的最终授权结果由切面记录。已记录的请求使用同一请求标识跳过过滤器回填，避免同次拒绝写两条。已获准但在 MVC 层校验失败的 400 无拒绝鉴权事件。外部身份和目录使用过滤器记录，权限码和操作检查记录独立的权限核验结果。外部目录通过路由门禁后，若最终范围校验返回 403，审计以最终拒绝及稳定错误码为准。 [认证与会话用例](backend-test-cases.md) · [外部应用用例](backend-test-cases.md) · [验收记录](backend-test-cases.md#验证记录)

### 8.3 接入应用与课程系统

统一令牌标识主体与目标应用。应用目录依据当前登记数据构建，允许新增其他系统。课程教师和学生档案只存在于课程库。授予课程登录资格后，由课程系统根据用户选择的入口及本地档案判断是否进入工作区。见[课程接入与恢复](course-integration.md)和[协议约束](api-contract.md)。

## 9. 四套实现的设计与差异

### 9.1 包图

总体图说明运行时调用方向，包图只画实际编译依赖。四套使用同一组 Controller 和用例接口，DDD、FullPower 各自定义仓储，Functional 的核心不读取 JPA。

#### Structured 包依赖

应用服务直接操作 JPA 仓储和托管实体。

[![Structured 包图](design/package-structured-current.png)](design/package-structured-current.svg)

#### DDD 包依赖

应用服务依赖领域仓储，持久化适配器实现领域接口。

[![DDD 包图](design/package-ddd-design.png)](design/package-ddd-design.svg)

#### FullPower 包依赖

人员通过 RoleCatalog 选择角色并读取继承关系，仓储接口继承该查询接口。图中按人员写路径选取代表类的依赖。RoleCatalog 的返回值还引用同一领域内的 Role，模型包和协作包存在双向类型依赖。

[![FullPower 包图](design/package-fullpower.png)](design/package-fullpower.svg)

#### Functional 包依赖

事务外壳读取实体并调用纯函数。核心接收值并返回计划，不依赖持久化包。

[![Functional 包图](design/package-functional.png)](design/package-functional.svg)

### 9.2 领域模型

#### 9.2.1 概念模型图

从左上角的员工开始，沿角色、权限和 API 可以追溯一次授权。角色与权限均可共享，撤回关联不能删除另一名员工仍在使用的对象。右下角的继承图与约束检查针对同一组配置事实，运行准入另查当前状态。

[![人员、组织、授权、应用及约束的领域概念模型](design/domain-concepts.png)](design/domain-concepts.svg)

图中的灰框引用同一个概念。比如第一组的 Role 与第二组的 Role 表示同一种共享角色。右下角的 ConstraintMemberships 是为校验规则构造的读模型。图中省略持久化签名、历史异常关联和反向导航。

#### 9.2.2 聚合边界

| 类型 | 自身状态与行为 | 跨聚合所需事实 |
| --- | --- | --- |
| User | 内部ID、工号/手机号、哈希、姓名、只读职位、Department快照、启用、Set<Role>；replaceRoles/disable/transfer | 操作者/目标级别与范围、角色有效权限、K |
| Role | code稳定、name、enabled、managementLevel、type、ownerDepartment（历史）、application、departmentRules、Set<Permission>；applicable/revise/replacePermissions/changeDepartmentAvailability | 权限存在/启用/已登记应用、编码唯一、K |
| Permission | ApplicationSystem、parentId、type、enabled、Set<ApiResource>；reviseNode/changeAvailability/replaceApis | 同系统树无环、BUTTON无子、映射同系统、K |
| ApiResource | 系统、方法/模板只读、enabled；changeAvailability | 系统状态和K |
| Department | 稳定code、parentId、type、name、deleted；由 DepartmentMaintenance 根据操作者及组织事实创建、改名和删除 | 可信根与范围、同父名称、人员/下级存在性 |
| ApplicationSystem | 稳定code、名称、启用与接入事实；revise返回新值 | 目录登记、逻辑移除/恢复、有效授权链同系统边界及维护者保护 |

领域record保存只读领域快照：User含Department与Set<Role>，Role含Set<Permission>，Permission含ApplicationSystem与Set<ApiResource>，不嵌入JPA对象。关系集合保存为不可变快照，不通过公开setter任意修改权限关系。来源导入通过受控reconstitute或factory建立完整快照，不调用运行时HTTP补造数据。User只包含自身已分配角色快照，不包含全公司员工；Role不持有所有用户。关联事实由仓储批量装配，跨对象不变量仍由策略和应用用例协调。

#### 9.2.3 DDD 领域模型

应用服务备齐人员、角色、组织和授权事实。委派对象判断实际增删是否合法，人员对象产生新状态，领域仓储负责保存。

[![DDD 人员授权领域模型](design/domain-ddd.png)](design/domain-ddd.svg)

#### 9.2.4 FullPower 领域模型

人员持有当前角色，通过受限的角色目录主动取得所需事实。角色自行判断能否委派，全部校验通过后人员才替换关联。

[![FullPower 人员授权领域模型](design/domain-fullpower.png)](design/domain-fullpower.svg)

外部应用以启用标记和字符串状态共同表达接入状态，保存、启用和停用的合法迁移见[状态转换表](#接入状态与实际迁移)。

#### 9.2.5 约束和委派

规则约束员工已有角色集或角色已有权限集。直接与继承配置按 ID 去重，启停与部门当前适用性属于运行授权，规则校验包含保留的静态配置。基数、互斥、共现处理器可独立注册，新增处理器不需要在现有处理器或调用方中增加类型分支。DDD 通过 `ConstraintRule`、`ConstraintMemberships` 和领域仓储建模，跨主体读取通过事实网关取得。Structured 通过事务脚本读取相同的配置事实并执行独立的规则处理器。 [约束契约](api-contract.md#rbac2-授权约束)

五个系统内置角色带固定管理级别 5/4/3/2/1，按级别、人员范围及权限子集授予。其余角色统一作为自定义角色，包括课程接入创建的教师、学生和课程管理员角色。可信根有效五级管理员可集中授撤自定义角色，也可在部门节点开放分配资格。部门管理者依据目标任职节点、人员保护和权限子集授撤。

数据库来源字段记录初始化来源；角色目录统一呈现业务名称。旧部门类型如有历史归属，继续由其既有适用规则解释。

初始受管目录为RBAC及课程，未来通过应用管理登记并配置第三个系统。外部应用停用时为enabled=false、PENDING，启用校验通过后为enabled=true、CONNECTED。运行仍同时核对两项技术事实及用户资格。角色可跨应用选权，Permission—API必须同应用。人员授撤锁后只检查实际差集，自定义角色保持持有人的管理级别和账号状态。

#### 接入状态与实际迁移

[ConnectionStatus](../backend/src/main/java/com/municipal/rbaccore/service/port/resource/ConnectionStatus.java) 的两个名称由 [ApplicationSystemEntity](../backend/src/main/java/com/municipal/rbaccore/infrastructure/persistence/entity/ApplicationSystemEntity.java) 按字符串保存。领域 Connection 也按名称转换。人员和角色启停、部门软删除用布尔字段，管理级别 1 至 5 表示授权级别。上述对象没有符合整数常量规则的生命周期状态，故不画带虚构编号的状态机。外部应用可反复启停，没有终止状态。

| 外部应用操作 | 前置事实 | 提交后 |
| --- | --- | --- |
| createSystem 登记 | 新编码、写权限及输入合法 | PENDING，停用 |
| save 仅保存 | 计划校验通过，activate=false | 原状态，原启停值 |
| patchSystem 启用或 save 同时启用 | 操作者有权，独立登录项有效，已启用的受控操作映射完整，其他配置检查通过 | CONNECTED，启用。无需预先授给角色 |
| patchSystem 停用 | 已获相应写权限且保护检查通过 | PENDING，停用，保留配置 |
| 任一校验失败 | 如保留项丢失、越权或最后维护者不足 | 事务回滚，不产生状态迁移 |

[目录写入](../backend/src/main/java/com/municipal/rbaccore/service/structured/resource/StructuredResourceService.java) · [配置校验与保存](../backend/src/main/java/com/municipal/rbaccore/service/structured/onboarding/StructuredOnboardingService.java) · [应用用例](backend-test-cases.md)。RBAC 自身走专用分支，不套用外部接入表。课程登录另需本地档案及用户的有效准入资格。

### 9.3 同一 API 的四种实现

以下只画改变决策位置、对象协作、控制流或写回方式的片段。HTTP 绑定、JWT、根锁、锁后鉴权、日志和事务提交在四套实现中的共同步骤见第 7、8 章。图中编号从片段入口重新开始。

#### 人员角色整体替换（personnel）

入口为 [UserController.replaceRoles](../backend/src/main/java/com/municipal/rbaccore/api/user/UserController.java)，对应 `PUT /api/users/{id}/roles`。例如目标原有角色 7、9，操作者只能撤销 9，可以授予 12。提交 `{"expectedIds":[7,9],"ids":[7,12]}` 时，7 原样保留，9 和 12 分别检查撤回与授予资格。若漏掉 7 且无权撤销，整次拒绝。这里的数字是示例编号。

入口按真实方法与路径鉴权。服务在 MySQL 的 READ_COMMITTED 写事务取得可信组织根锁后，重新校验身份与当前操作权限，再读取目标、范围及现有角色。人员保护优先于角色选择。传入的 expectedIds 已过期时返回 409 USER_ROLES_CHANGED，未传时没有这层乐观检查。新增要核对启用、所在部门可用、管理级别与含父链的权限子集。既有项撤回按当前事实判断。

##### Structured 的人员授权

[Structured](../backend/src/main/java/com/municipal/rbaccore/service/structured/user/StructuredUserManagementService.java) 在 `replaceRoles` 的写事务中获取根锁并重新鉴权。服务先用 `authority.canManage` 判断能否管理目标人员。新增角色还须启用且适用于目标部门。实际新增和撤回都调用 `canRemove` 核对委派资格与权限子集。校验通过后，服务对受管 `UserEntity` 调用 `removeRole`、`assignRole`，最后调用 `saveAndFlush`。条件直观，规则分散在流程与协作服务中。

[![Structured 人员授权类图](design/class-structured-personnel.png)](design/class-structured-personnel.svg)

[![Structured 人员授权差异顺序图](design/sequence-personnel-structured.png)](design/sequence-personnel-structured.svg)

##### DDD 的人员授权

[DDD](../backend/src/main/java/com/municipal/rbaccore/service/ddd/application/user/DddUserManagementService.java) 通过 `DddWrite.scoped` 进入写事务，读取组织、双方授权事实、候选角色和父图。UserRoleAssignment.requireCurrentRoles 与 replaceWith 执行领域判定。User.replaceRoles 返回新 User，应用服务接收返回值并由 UserRepository.save 保存。领域不查库，应用层必须备齐事实。

[![DDD 人员授权类图](design/class-ddd-personnel.png)](design/class-ddd-personnel.svg)

[![DDD 人员授权差异顺序图](design/sequence-personnel-ddd.png)](design/sequence-personnel-ddd.svg)

##### FullPower 的人员授权

[FullPower](../backend/src/main/java/com/municipal/rbaccore/service/fullpower/application/user/FullPowerUserManagementService.java) 通过 `FullPowerWrite.scoped` 进入写事务，把 RoleChange、委派上下文和 RoleCatalog 交给 [User.changeRoles](../backend/src/main/java/com/municipal/rbaccore/service/fullpower/domain/model/User.java)。人员主动调用 `select` 和 `hierarchyFor`，Role.permitsDelegation 核对角色规则。委派须绑定同一目标实例。全部通过后 User 在原实例替换 roles，应用服务保存 person。对象可主动获取事实，调用方要控制查询次数与事务寿命。

[![FullPower 人员授权类图](design/class-fullpower-personnel.png)](design/class-fullpower-personnel.svg)

[![FullPower 人员授权差异顺序图](design/sequence-personnel-fullpower.png)](design/sequence-personnel-fullpower.svg)

##### Functional 的人员授权

[FunctionalUserManagementService](../backend/src/main/java/com/municipal/rbaccore/service/functional/user/FunctionalUserManagementService.java) 在 write 内完成锁、鉴权、人员保护和事实读取。外壳把部门、级别、既有与候选编号、每项可授撤资格转成值。[RoleAssignments](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/RoleAssignments.java) 的 stale、difference 和 plan 不访问数据库。上述请求得到 added={12}、removed={9}，只有 ACCEPTED 才由外壳应用到实体并保存。未知角色会先在外壳因候选缺失被拒绝。纯计划便于穷举，外壳仍需集成测试证明资格事实取得正确。

[![Functional 人员授权类图](design/class-functional-personnel.png)](design/class-functional-personnel.svg)

[![Functional 人员授权差异顺序图](design/sequence-personnel-functional.png)](design/sequence-personnel-functional.svg)

##### 授权提交与回滚

写回后 retainOne 要求同一位启用的可信根直属用户同时具备有效五级、登录和完整 K17，并执行 constraints.validateCurrent。保存或 flush 尚未提交。最后维护者或 RBAC2 约束失败均回滚人员关联。审计记录拒绝不表示业务已提交。提交后原令牌在下一请求依当前授权判断，JWT 不携带权限快照。人员分配不建立课程档案。

核对 [R15 授撤与子集、R16 根锁保护](backend-test-cases.md)、[HTTP](../backend/src/test/java/com/municipal/rbaccore/r15/R15PersonnelRoleGrantHttpTest.java)、[满血聚合](../backend/src/test/java/com/municipal/rbaccore/r15/R15FullPowerUserAggregateTest.java)、[纯计划](../backend/src/test/java/com/municipal/rbaccore/r15/R15FunctionalRoleAssignmentsTest.java)和 [R42 约束](../backend/src/test/java/com/municipal/rbaccore/r42/R42RoleConstraintHttpTest.java)。实现沿革见 [Functional #107](https://github.com/minxuanbo/ooad-course-project/pull/107)、[FullPower #108](https://github.com/minxuanbo/ooad-course-project/pull/108)，实测边界见[四套回归与新版课程记录](backend-test-cases.md#验证记录)。

#### 整体替换父角色并防环（role-hierarchy-write）

对 [角色继承入口](../backend/src/main/java/com/municipal/rbaccore/api/role/RoleHierarchyController.java) 提交 `PUT /api/roles/{id}/parents`。假设 B 已继承 A，给 A 设置父角色 B 会产生环。四套实现都应返回 `409 ROLE_INHERITANCE_CYCLE` 并保留原父边。下面按各自判断环的位置阅读，成功路径才会写入。

Structured 直接从 JPA 管理的角色集合读取配置。DDD 将关系和角色事实还原为不可变 RoleHierarchy，应用服务负责取数、锁后复核与提交。运行授权先读取父边 ID，再批量装配已授角色能到达的角色。候选分页前用反向边一次传播超出计划权限子集的编号，保持数据库总数和页内结果一致。

##### Structured 的角色继承

[StructuredRoleHierarchyService](../backend/src/main/java/com/municipal/rbaccore/service/structured/role/StructuredRoleHierarchyService.java) 遍历选中的每个父角色，调用 StructuredRoleGraph.reachable 检查是否能回到子角色。全部通过后替换托管实体的父角色。

[![Structured 角色继承类图](design/class-structured-role-hierarchy.png)](design/class-structured-role-hierarchy.svg)

[![Structured 角色继承差异顺序图](design/sequence-role-hierarchy-write-structured.png)](design/sequence-role-hierarchy-write-structured.svg)

##### DDD 的角色继承

[DddRoleHierarchyService](../backend/src/main/java/com/municipal/rbaccore/service/ddd/application/role/DddRoleHierarchyService.java) 把子角色、请求编号与候选角色交给 RoleHierarchy.replaceParents。继承图校验后产生变更，仓储保存父边。

[![DDD 角色继承类图](design/class-ddd-role-hierarchy.png)](design/class-ddd-role-hierarchy.svg)

[![DDD 角色继承差异顺序图](design/sequence-role-hierarchy-write-ddd.png)](design/sequence-role-hierarchy-write-ddd.svg)

##### FullPower 的角色继承

[FullPowerRoleHierarchyService](../backend/src/main/java/com/municipal/rbaccore/service/fullpower/application/role/FullPowerRoleHierarchyService.java) 调用角色实例的 inheritFrom。角色通过 RoleCatalog 取得候选和当前父图，检查资格与环，修改自身父集合。应用层保存 parentChange。

[![FullPower 角色继承类图](design/class-fullpower-role-hierarchy.png)](design/class-fullpower-role-hierarchy.svg)

[![FullPower 角色继承差异顺序图](design/sequence-role-hierarchy-write-fullpower.png)](design/sequence-role-hierarchy-write-fullpower.svg)

##### Functional 的角色继承

[FunctionalRoleHierarchyService](../backend/src/main/java/com/municipal/rbaccore/service/functional/role/FunctionalRoleHierarchyService.java) 通过外壳装载父边，纯函数 RoleInheritance.wouldCycle 只依据编号图和候选集合判断。拒绝时外壳停止写入。

[![Functional 角色继承类图](design/class-functional-role-hierarchy.png)](design/class-functional-role-hierarchy.svg)

[![Functional 角色继承差异顺序图](design/sequence-role-hierarchy-write-functional.png)](design/sequence-role-hierarchy-write-functional.svg)

核对 [R41 继承 HTTP 用例](../backend/src/test/java/com/municipal/rbaccore/r41/R41RoleHierarchyHttpTest.java)与 [R42 约束回归](../backend/src/test/java/com/municipal/rbaccore/r42/R42RoleConstraintHttpTest.java)。父边变更还需满足授权约束与最后维护者保护。

### 9.4 七项设计原则

| 原则 | 可检查的决定 | 收益与局限 |
| --- | --- | --- |
| 单一职责 | UserController 转换请求，UserRoleAssignment 判委派，JpaUserRepositoryAdapter 保存 | HTTP 字段调整不触及授予规则。Structured 的人员服务仍集中多个流程 |
| 开闭 | RuntimeStrategySelector 选择 UserManagementUseCase 实现 | Vue 与 Controller 不随策略变动。增加策略仍需登记选择器并补同契约回归 |
| 里氏替换 | 四个 replaceRoles 接受同一命令并遵守相同拒绝、回滚和结果约定 | 可用 R15、R16 替换验证。仅接口签名相同无法证明锁后行为相同 |
| 依赖倒置 | DDD 依赖 UserRepository，FullPowerJpaUserRepositoryAdapter 实现满血版自己的端口 | 持久化可独立替换。每套映射都要保护字段和关联完整性 |
| 接口隔离 | FullPower 的 User 只接收 RoleCatalog，RoleRepository 扩展该接口 | 聚合拿不到保存父边的操作。目录仍可能发生 I/O |
| 迪米特 | User.changeRoles 委派给 canAssign、canRemove，角色自己判断 permitsDelegation | 调用者无需遍历角色内部结构。跨对象事实仍要在同一事务取得 |
| 合成复用 | Functional 外壳组合 RoleAssignments 的值计算，满血服务组合 FullPowerWrite | 避免用共同业务基类耦合四套实现。同一规则修改后仍需逐套核对 |

### 9.5 其他模块的类图与差异

图中仅比较会改变决策次序、遍历方式或失败位置的调用。相同先后顺序的认证、读取、保存与返回不分别作图。下方按需打开类图，模块命名不同本身不构成时序差异。

| 模块 | Structured 类图 | DDD 类图 |
| --- | --- | --- |
| 身份与准入 | [SVG](design/class-structured-identity.svg) · [PNG](design/class-structured-identity.png) | [SVG](design/class-ddd-identity.svg) · [PNG](design/class-ddd-identity.png) |
| 人员与部门读取 | [SVG](design/class-structured-query.svg) · [PNG](design/class-structured-query.png) | [SVG](design/class-ddd-query.svg) · [PNG](design/class-ddd-query.png) |
| 共享角色及直接权限 | [SVG](design/class-structured-role.svg) · [PNG](design/class-structured-role.png) | [SVG](design/class-ddd-role.svg) · [PNG](design/class-ddd-role.png) |
| 权限树及API映射 | [SVG](design/class-structured-resource.svg) · [PNG](design/class-structured-resource.png) | [SVG](design/class-ddd-resource.svg) · [PNG](design/class-ddd-resource.png) |
| 部门维护 | [SVG](design/class-structured-department.svg) · [PNG](design/class-structured-department.png) | [SVG](design/class-ddd-department.svg) · [PNG](design/class-ddd-department.png) |
| 部门可用角色配置 | [SVG](design/class-structured-department-role-policy.svg) · [PNG](design/class-structured-department-role-policy.png) | [SVG](design/class-ddd-department-role-policy.svg) · [PNG](design/class-ddd-department-role-policy.png) |
| 公司总览 | [SVG](design/class-structured-overview.svg) · [PNG](design/class-structured-overview.png) | [SVG](design/class-ddd-overview.svg) · [PNG](design/class-ddd-overview.png) |
| 最小鉴权日志查询 | [SVG](design/class-structured-audit.svg) · [PNG](design/class-structured-audit.png) | [SVG](design/class-ddd-audit.svg) · [PNG](design/class-ddd-audit.png) |
| 新项目组织账号导入 | [SVG](design/class-structured-importing.svg) · [PNG](design/class-structured-importing.png) | [SVG](design/class-ddd-importing.svg) · [PNG](design/class-ddd-importing.png) |
| 首次批量授权 | [SVG](design/class-structured-bootstrap.svg) · [PNG](design/class-structured-bootstrap.png) | [SVG](design/class-ddd-bootstrap.svg) · [PNG](design/class-ddd-bootstrap.png) |
| 完整维护者保护 | [SVG](design/class-structured-maintenance.svg) · [PNG](design/class-structured-maintenance.png) | [SVG](design/class-ddd-maintenance.svg) · [PNG](design/class-ddd-maintenance.png) |
| API资源启停 | [SVG](design/class-structured-api-resource.svg) · [PNG](design/class-structured-api-resource.png) | [SVG](design/class-ddd-api-resource.svg) · [PNG](design/class-ddd-api-resource.png) |
| 应用目录与生命周期 | [SVG](design/class-structured-systems.svg) · [PNG](design/class-structured-systems.png) | [SVG](design/class-ddd-systems.svg) · [PNG](design/class-ddd-systems.png) |
| 逐请求有效授权 | [SVG](design/class-structured-authorization.svg) · [PNG](design/class-structured-authorization.png) | [SVG](design/class-ddd-authorization.svg) · [PNG](design/class-ddd-authorization.png) |
| 实际API与共同根门禁 | [SVG](design/class-structured-management-access.svg) · [PNG](design/class-structured-management-access.png) | [SVG](design/class-ddd-management-access.svg) · [PNG](design/class-ddd-management-access.png) |
| 应用配置 | [SVG](design/class-structured-onboarding.svg) · [PNG](design/class-structured-onboarding.png) | [SVG](design/class-ddd-onboarding.svg) · [PNG](design/class-ddd-onboarding.png) |
| RBAC2 授权约束 | [SVG](design/class-structured-role-constraints.svg) · [PNG](design/class-structured-role-constraints.png) | [SVG](design/class-ddd-role-constraints.svg) · [PNG](design/class-ddd-role-constraints.png) |
| 外部应用身份 | [SVG](design/class-structured-application-identity.svg) · [PNG](design/class-structured-application-identity.png) | [SVG](design/class-ddd-application-identity.svg) · [PNG](design/class-ddd-application-identity.png) |

##### 人员调动的双范围与归属（user-transfer）

[StructuredUserManagementService.move](../backend/src/main/java/com/municipal/rbaccore/service/structured/user/StructuredUserManagementService.java) 逐个核对角色在调动前后的适用性并移除失效关联。

[![Structured 人员调动的双范围与归属差异顺序图](design/sequence-user-transfer-structured.png)](design/sequence-user-transfer-structured.svg)

[DddUserManagementService.move](../backend/src/main/java/com/municipal/rbaccore/service/ddd/application/user/DddUserManagementService.java) 人员一次产生新部门及保留角色集合。

[![DDD 人员调动的双范围与归属差异顺序图](design/sequence-user-transfer-ddd.png)](design/sequence-user-transfer-ddd.svg)

##### 校验当前授权约束（role-constraints-validation）

入口为角色页搜索栏上方的[授权约束](frontend-design.md#授权约束)。规则修改与关系修改都可能触发校验。四套实现都会检查规则是否为空，存在规则时都要读取父边。图中省略这些共同步骤。下面用两张图比较成员关系的构造时机和主体遍历的位置。

[FullPower](../backend/src/main/java/com/municipal/rbaccore/service/fullpower/application/role/FullPowerConstraintValidator.java) 与 DDD 同样提前构造成员关系，随后由规则实例执行 `requireSatisfiedBy`。这段取数流程共用文字说明。[Functional](../backend/src/main/java/com/municipal/rbaccore/service/functional/constraint/FunctionalConstraintValidator.java) 在外壳读取关系并绑定判定函数，再把规则、父图和两类成员映射交给 [ConstraintRules.firstViolation](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/ConstraintRules.java)。核心返回首个冲突，外壳翻译为业务错误。

[StructuredConstraintValidator.validateCurrent](../backend/src/main/java/com/municipal/rbaccore/service/structured/constraint/StructuredConstraintValidator.java) 首次遇到一种关系时建立成员表，服务逐个主体调用规则处理器。

[![Structured 校验当前授权约束差异顺序图](design/sequence-role-constraints-validation-structured.png)](design/sequence-role-constraints-validation-structured.svg)

[DddConstraintValidator.validateCurrent](../backend/src/main/java/com/municipal/rbaccore/service/ddd/application/role/DddConstraintValidator.java) 在规则循环前一次构造所需闭包，成员对象返回首个违规主体。

[![DDD 校验当前授权约束差异顺序图](design/sequence-role-constraints-validation-ddd.png)](design/sequence-role-constraints-validation-ddd.svg)

### 9.6 接口索引

以下按 56 项 HTTP 操作列出用例方法。人员授权和角色继承对照四种实现，人员调动和约束检查仅画 Structured 与 DDD 中可以直接比较的算法差异。其他入口写出检查重点或省略原因。

<!-- GENERATED: backend-coverage -->
| HTTP操作 | 用例方法 | 差异图或省略理由 | 核对结论 |
| --- | --- | --- | --- |
| `POST /api/auth/login` | `AuthenticationUseCase.login` | 凭据验证流程相同 / 按有效路由鉴权 / 核验可信根 | 各实现独立校验账号和管理准入；JWT签发共用。 |
| `POST /api/auth/logout` | `AuthenticationUseCase.logout` | 共同流程，不画 | 两套均调用IdentityTokenStore.revoke；幂等管理退出完全相同。 |
| `GET /api/me` | `AuthenticationUseCase.me` | 凭据验证流程相同 / 按有效路由鉴权 / 核验可信根 | 账号读取和有效能力按相同计算复用；DTO/Result装配相同，不再画。 |
| `GET /api/me/workbench` | `AuthenticationUseCase.workbench` | 身份与准入类图 / 按有效路由鉴权 | 沿当前有效角色来源取权限编号，按本人查询登录入口与最近记录。两策略共享批量读取投影。 |
| `GET /api/me/permissions` | `AuthenticationUseCase.myPermissions` | 按来源合并权限 | 检查当前本人登录资格，随后按应用组织直接有效权限、关联应用与已授角色。 |
| `GET /api/departments/tree` | `UserQueryUseCase.tree` | 组织投影见查询类图 | 两策略按可信组织根投影完整目录；标记依当前操作者管理范围和实际API。 |
| `GET /api/users` | `UserQueryUseCase.list` | 范围计算见组织规则 / 分页读仅查询边界不同 | 按所选部门筛选全组织目录；UserJpaRepository.count/findAll 对 UserRepository.search(Users)。管理子树用于计算writable；初始化来源管理员在数据库分页前置顶。 |
| `POST /api/users` | `UserManagementUseCase.create` | 范围计算见组织规则 / 新增见人员类图 | 锁后校验实际写权限、部门范围与标识唯一性，口令仅哈希；两策略分别构造实体与领域用户。 |
| `GET /api/users/{id}/roles` | `UserManagementUseCase.roles` | 人员类图与委派说明 | 获准读取全组织人员当前角色；lockedRoleIds保留各自的目标保护和授予资格判断。 |
| `GET /api/users/{id}/permissions` | `UserQueryUseCase.effectivePermissions` | 按来源合并权限 | 具独立详情读取能力时可查询全组织员工，按应用返回并集与独立状态。 |
| `PUT /api/users/{id}/roles` | `UserManagementUseCase.replaceRoles` | [人员角色整体替换](#人员角色整体替换personnel) | 只检查新增/删除角色，保留无权改变的现有项。 |
| `GET /api/users/{id}/assignable-roles` | `UserManagementUseCase.assignableRoles` | 范围计算见组织规则 / 候选过滤见人员类图 | 完整权限子集、有效级别、自定义资格及范围均在分页前过滤。 |
| `PATCH /api/users/{id}/status` | `UserManagementUseCase.disable` | 停用见人员类图 | 目标保护后实体修改与领域行为不同，原JWT停用即时拒绝相同。 |
| `PUT /api/users/{id}/department` | `UserManagementUseCase.move` | [人员调动的双范围与归属](#人员调动的双范围与归属user-transfer) | 原部门和目标部门的双范围及不可变归属修改。 |
| `GET /api/roles` | `RoleUseCase.list` | 分页读仅查询边界不同 | 全组织角色可按目标部门的可用与未配置关系分别筛选，在数据库计数。 |
| `POST /api/roles` | `RoleUseCase.create` | 构造方式见角色类图 | 空权限角色构造及唯一约束翻译边界。 |
| `PATCH /api/roles/{id}` | `RoleUseCase.patch` | 字段更新见角色类图 | 字段原地拷贝对领域Role.revise。 |
| `GET /api/roles/{id}/permissions` | `RoleUseCase.selected` | 共同集合读取，不画 | 实际API读取权核实后查询指定角色的已选完整集合。仓储差异见角色类图。 |
| `PUT /api/roles/{id}/permissions` | `RoleUseCase.replacePermissions` | 相同的选权与替换顺序 | 直接权限完整集合替换，不按API子集误判。 |
| `GET /api/roles/{id}/parents` | `RoleHierarchyUseCase.parents` | 父链读取见继承类图 | 独立实际读取权，返回直接父角色和去重的配置祖先，保留停用项。 |
| `PUT /api/roles/{id}/parents` | `RoleHierarchyUseCase.replaceParents` | [整体替换父角色并防环](#整体替换父角色并防环role-hierarchy-write) | 可信根有效五级在锁后读图并拒绝环。失败保留原边与最后维护者。 |
| `GET /api/systems` | `ResourceUseCase.systems` | 共同目录读取，不画 | 均按已登记应用及状态读取；ApplicationSystemJpaRepository对领域ApplicationSystemRepository，静态边界见systems类图。 |
| `GET /api/permissions/tree` | `ResourceUseCase.tree` | 共同只读投影，不画 | 按系统读取并转换权限树；PermissionJpaRepository对领域PermissionRepository，静态边界见resource类图。 |
| `GET /api/api-resources` | `ResourceUseCase.apis` | 分页读仅查询边界不同 | ApiResourceJpaRepository.count/findAll 对 ApiResourceRepository.search(Apis)；同一范围先筛后分页模式。 |
| `PATCH /api/permissions/{id}` | `ResourceUseCase.patchPermission` | 校验父级与可用性 | 父级显式null、类型及循环/同系统不变量。 |
| `PATCH /api/api-resources/{id}` | `ResourceUseCase.patchApi` | 启停见 API 资源类图 | API启停的实体状态对不可变领域值。 |
| `GET /api/permissions/{id}/apis` | `ResourceUseCase.mapping` | 共同集合读取，不画 | 读取完整映射、包含停用项并排序；不重复画与getRolePermissions相同的关联读取模式。 |
| `PUT /api/permissions/{id}/apis` | `ResourceUseCase.replaceMapping` | 校验同应用后整体替换 | 差集关联对完整同系统映射领域策略。 |
| `GET /api/authorization-logs` | `AuditLogUseCase.list` | 核验可信根 / 按有效路由鉴权 | 日志准入复用；两套都调用同一AuditQueryGateway，游标/快照/脱敏流程相同，不画双份。 |
| `GET /api/authorization-logs/{id}` | `AuditLogUseCase.detail` | 最小鉴权日志查询类图 | 独立操作授权和可信根检查；MongoDB 详情适配由各策略共用。 |
| `GET /api/departments` | `DepartmentUseCase.list` | 组织投影见查询类图 | 与人员部门树采用相同全组织投影，管理操作标记继续单独计算。 |
| `POST /api/departments` | `DepartmentUseCase.create` | 校验下级类型和重名 | 合法父子类型、同父重名及构造。 |
| `PATCH /api/departments/{id}` | `DepartmentUseCase.rename` | 改名校验见部门类图 / 部门可用角色配置类图 | 同一路由按补丁字段分派改名或配置，配置由两套 DepartmentRoleUseCase 实现。 |
| `DELETE /api/departments/{id}` | `DepartmentUseCase.delete` | 检查引用后删除空节点 | 可信根和空节点保护后软删除。 |
| `GET /api/overview` | `OverviewUseCase.overview` | 统计装配见总览类图 / 组织投影见查询类图 | 同一全组织快照聚合人数和直接下级分布；两策略投影边界不同。 |
| `POST /auth/login` | `ApplicationIdentityUseCase.login` | 凭据验证流程相同 / 导出当前应用短码 | 账号准入与 JWT 签发相同，只画应用授权投影。 |
| `GET /auth/me` | `ApplicationIdentityUseCase.current` | 导出当前应用短码 | 逐请求重算本应用角色/短码/API事实。 |
| `GET /auth/permissions/{permission}` | `ApplicationIdentityUseCase.allowed` | 导出当前应用短码 | current后contains(code)完全相同，不增加重复顺序图。 |
| `GET /auth/users/{userId}` | `ApplicationIdentityUseCase.user` | 导出当前应用短码 | 实际查人API映射门禁复用投影；按ID读取与最小3字段响应相同，JPA/领域仓储边界见类图。 |
| `POST /auth/logout` | `ApplicationIdentityUseCase.logout` | 共同流程，不画 | 受众核对及当前会话撤销完全相同，不绘制两张JWT退出图。 |
| `GET /auth/departments` | `ApplicationIdentityUseCase.departments` | 导出当前应用短码 | 实际API门禁复用身份投影；可信组织根读取依赖见身份类图，目录投影和计数分页共用IdentityDirectoryGateway。 |
| `GET /auth/departments/{departmentId}/users` | `ApplicationIdentityUseCase.departmentUsers` | 导出当前应用短码 | 实际API门禁复用身份投影；指定有效部门的直属人员查询与五字段投影共用IdentityDirectoryGateway。 |
| `GET /auth/api-permissions` | `ApplicationIdentityUseCase.apiPermissions` | 导出当前应用短码 | 复用当前受众的有效投影。Structured 筛选短码，DDD 由 ApplicationAuthorities 取交集。 |
| `GET /auth/api-permissions/{operationId}` | `ApplicationIdentityUseCase.apiAllowed` | 导出当前应用短码 | 先判断登记短码，其他操作由当前应用目录按角色条件和实际映射判断。 |
| `POST /api/systems` | `ResourceUseCase.createSystem` | 应用目录类图 | 登记时默认停用。启停顺序图仅用于修改应用。 |
| `PATCH /api/systems/{id}` | `ResourceUseCase.patchSystem` | 核验启用条件 | Structured以事务脚本校验保存的配置后更新实体；DDD以配置聚合生成启用态并保存领域值。 |
| `DELETE /api/systems/{id}` | `ResourceUseCase.removeSystem` | 应用目录类图 | 移除前核查现有引用，不能套用启停顺序图。 |
| `GET /api/systems/page` | `ResourceUseCase.searchSystems` | 分页读仅查询边界不同 | 同快照筛选分页的技术/领域边界，复用分页模式。 |
| `GET /api/systems/{id}/onboarding` | `OnboardingUseCase.snapshot` | 应用配置类图 | Structured从JPA读取配置，DDD从领域仓储读取聚合。指纹算法共用。 |
| `POST /api/systems/{id}/onboarding/import` | `OnboardingUseCase.preview` | 应用配置类图与共用解析 | 两策略各自读取应用事实，OpenAPI解析为共用技术。 |
| `POST /api/systems/{id}/onboarding/check` | `OnboardingUseCase.check` | 应用配置类图 | 仅校验及可选诊断，不执行发布写回。 |
| `POST /api/systems/{id}/onboarding/complete` | `OnboardingUseCase.save` | 校验并保存配置 | Structured校验后差量写入JPA。DDD经configure产生新领域值并交领域仓储保存。兼容的complete进入同一写流程。 |
| `GET /api/role-constraints` | `RoleConstraintUseCase.list` | 共同分页读取 | 分页、输入、授权及类型目录相同，规则模型差异见类图 |
| `POST /api/role-constraints` | `RoleConstraintUseCase.save` | [校验当前授权约束](#校验当前授权约束role-constraints-validation) | 共同锁内保存，结构化投影和领域规则差异 |
| `PUT /api/role-constraints/{id}` | `RoleConstraintUseCase.save` | [校验当前授权约束](#校验当前授权约束role-constraints-validation) | 同一规则替换后校验完整配置 |
| `DELETE /api/role-constraints/{id}` | `RoleConstraintUseCase.remove` | [校验当前授权约束](#校验当前授权约束role-constraints-validation) | 移除后复用保护，保留实际关联 |
<!-- END: backend-coverage -->

离线导入与首次授权都要先检查来源及回执，再决定是否写入。导入用例 `ImportUseCase.importDirectory` 和授权用例 `AuthorizationBootstrapUseCase.preview/initialize` 的流程相同，见[初始化与重跑](initialization.md)。

### 9.7 图件维护

`docs/design` 保存正文引用的 SVG 和 PNG。四套实现共用一张概念图。类图聚焦服务和依赖。顺序图的自调用短执行条覆盖父条的一半，未捕获异常直接回复调用方。修改图件时先核对实际 Java 方法和分支，更新[模块与接口数据](design/ddd-diagrams.json)，安装 Node 与 sharp 后执行以下命令。若 sharp 不在默认目录，设置 `UML_SHARP_MODULE` 指向它的安装目录。

```sh
node scripts/build-architecture-design.mjs
node scripts/build-concept-design.mjs
node scripts/build-ddd-design.mjs
node scripts/build-structured-design.mjs
node scripts/build-functional-design.mjs
node scripts/build-fullpower-design.mjs
node scripts/build-authorization-design.mjs
```

生成后打开 PNG 核对文字、箭头和控制片段。若两侧仅命名或参数不同，同时删除该组的定义、两种格式和正文引用。
