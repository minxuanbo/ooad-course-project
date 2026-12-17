# 市政公司统一权限管理系统 · 后端设计方案

业务依据为[需求说明](requirements.md)，领域语义见[领域模型](domain-model.md)，存储见[数据库设计](database-design.md)，HTTP契约见[OpenAPI](../api/openapi.yaml)。本文按模块职责、依赖方向、业务不变量和交互差异说明现行后端设计。

同一后端工程提供 Structured、DDD、Functional 和 FullPower 四套实现，共用 HTTP 契约、Vue 和 MySQL。实际验证范围见[测试与验收](testing-acceptance.md)。

## 1. 设计目标

单仓库、单后端应用，共用 HTTP、数据库契约、前端和初始化来源。各策略应在身份、授权、范围、错误、持久化状态、回滚和并发下保持一致。技术基线为Java21、Boot3.5.6、JPA、MySQL8.4、AOP及真实CloneFactory0.0.2。

本RBAC自己保存口令并认证，不照搬课程项目的外部统一身份。课程按通用身份协议显式接入；授权投影可选使用 Redis，默认关闭。课程示例的语音与文件存储不属于 RBAC。

默认首次授权管理RBAC自身权限，通用应用目录按登记事实读取，课程独立配置接入，共用Vue、46 项管理 HTTP 操作与9项可选通用应用身份操作、稳定 HTTP 错误、MySQL 首次 SQL 和独立 MongoDB 审计集合、固定五级角色及17项完整维护能力集合K。初始只配置RBAC及课程；新增第三个系统无需修改后端，实际登录、短码及 API 仍要求应用启用。课程身份适配职责见[课程接入](course-integration.md)，各策略独立计算权限，不将业务实现放入共享port。

共享用例端口隔离HTTP与业务实现，领域仓储隔离领域与持久化，配置互斥装配所选策略。RBAC负责本地账号认证与通用应用授权；课程业务及Teacher/Student绑定属于独立课程系统。

## 2. 总体结构

### 2.1 分层职责

| 实际模块                                             | 当前责任                                                                                    |
| ---------------------------------------------------- | ------------------------------------------------------------------------------------------- |
| api.auth/user/department/role/resource/audit及shared | 共享HTTP、DTO/VO、输入校验、CloneFactory映射及响应/错误适配                                 |
| service.port                                         | 独立用例接口、Command/Query/Result与支撑抽象，无Entity/MVC/Spring依赖                       |
| service.structured                                   | 事务脚本、范围/有效授权/可授予/根锁/K及初始化；直接使用JPA仓储                              |
| infrastructure.persistence.entity/repository         | Entity/JpaRepository，保留表结构、关系与查询，不作为DDD聚合                                 |
| infrastructure.security/web/logging/excel            | BCrypt与身份索引、MVC预检/过滤器、最小日志、游标与来源读取                                  |
| config / bootstrap                                   | 扫描/数据源守卫/秘密装配，以及RbacApplication、ImportCommand、BootstrapAuthorizationCommand |

API与Vue只依赖共享用例/HTTP契约，业务实现相互独立；持久化模型和技术支撑可以复用，业务判断不放入公共技术类。所有策略使用同一套数据库结构。

原始来源列由`infrastructure.excel.SourceCellsJson`统一编码和解码，沿用独立JSON设置，编码故障返回稳定来源错误，坏JSON交给后续一致性核验拒绝。它只承担技术转换；组织依赖排序、来源认领、首次授权及回执判断仍由各策略独立实现。

## 3. 包结构

### 3.1 包职责说明

```text
com.municipal.rbaccore
├── api                         现有Controller、DTO/VO、输入校验与HTTP适配
├── service.port                现有用例、Command/Query/Result及技术支撑抽象
├── service.structured          保留事务脚本与直接JPA访问
├── service.functional          纯决策 core 与执行事务及 IO 的用例外壳
├── service.fullpower           独立应用服务、可变聚合和领域仓储
├── service.ddd                 独立领域实现
│   ├── application
│   │   ├── auth/user/role/resource/department/audit
│   │   ├── importing/bootstrap/security
│   │   └── support             结果装配、领域异常到既有业务错误的翻译
│   └── domain
│       ├── model               聚合、值、事实、查询条件、DomainPage、领域异常
│       │   └── policy          不依赖框架的跨聚合判断
│       └── repository          仅领域模型输入输出的仓储接口
├── infrastructure
│   ├── persistence/{entity,repository}  现有技术模型和JPA仓储
│   ├── persistence/fullpower           FullPower 领域仓储与事实查询适配器
│   ├── persistence/ddd                 领域仓储适配器及JpaDomainMapper
│   └── security/web/logging/excel      共用技术支撑，通过port调用所选业务实现
└── config/bootstrap            唯一装配根与产品/导入/授权三个启动入口
```

后端为backend下的单一Maven工程，frontend为生产Vue，prototype为离线交互参考，docs维护设计；不复制两套后端工程。api.department提供部门/总览HTTP适配，service.port.department定义共享用例，service.structured.department承担结构化实现。

### 3.2 依赖方向

application→domain.model/domain.repository/service.port；domain仅依赖领域模型及JDK；基础设施适配器→领域仓储/模型和JPA；API→service.port。application内部的结果Mapper、异常翻译器属于同层协作，不装入公共包，不承载授权策略；Spring事务/组件注解可用于application，领域不引Spring/JPA。禁止application→infrastructure、JpaRepository、Entity、Servlet或structured，也禁止infrastructure→DDD application。策略规则放domain.model.policy，避免应用服务引用不在新版skill允许模型树内的旁支包。

### 3.3 一个请求的包路径

管理业务请求经请求标识过滤器和 MVC 入口门禁后，解析 DTO 并调用 Controller。切面关联入口授权与最终审计，选定的用例在事务内通过仓储读写 MySQL。请求追踪沿 `RequestContext` 传递，认证技术由 `IdentityTokenStore` 和 `PasswordHashing` 封装。写入在共同根锁内独立重验。 [入口与审计](#102-请求入口业务复核与审计)

<a id="4-双实现选择方式"></a>

## 4. 策略选择方式

配置 `app.backend-strategy=structured|ddd|functional|fullpower` 选择业务实现，亦可使用环境变量 `APP_BACKEND_STRATEGY`。默认 structured，未知值在创建数据源前失败。RuntimeStrategySelector 负责产品和首次授权，ImportStrategySelector 负责离线导入。两者共用 BackendStrategy 解析规则。运行时同时切换所有用例与 ManagementAuthorization、ManagementAccessUseCase、MaintenanceProtection；命令进程只装配当前入口需要的业务。

### 4.1 Structured 与 DDD 的边界

| 区域                                | 当前内容                                                                     | DDD边界                                                                                                                                   |
| ----------------------------------- | ---------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------- |
| api、frontend、OpenAPI              | HTTP DTO/VO、校验、错误/信封、Vue 和 55 项操作契约（46 管理、9 通用身份）                                | 复用同一接口/页面，Controller只调service.port，不写实现分支                                                                                   |
| service.port                        | 用例/支撑接口、Command/Query/Result、协议枚举、错误码、固定角色/方法路径目录 | 不导入Entity、Spring、Servlet、结构化或DDD类型；目录是协议/首次数据元信息，不执行动态权限、范围或组织层级策略                                 |
| infrastructure.security/web/logging | BCrypt、Bearer承载的JWT、请求/游标/技术日志、MVC预检及门禁                             | 通过AuthenticationUseCase、ManagementAuthorization、ManagementAccessUseCase等端口调用当次装配实现，不能直接调用StructuredService或DDD应用服务 |
| infrastructure.excel                | Excel解析、原件/源字段校验、LoginIdentifiers离线标识碰撞检查                 | 复用来源读取端口与技术预检；不依赖结构化服务，DDD业务仍独立保证身份不变量                                                                     |
| infrastructure.persistence          | JPA Entity/Repository及技术查询                                              | 结构化服务可直接使用；DDD需独立适配器实现领域仓储，映射领域模型，不让DDD应用直接使用JPA实体/仓储                                              |
| service.structured                  | 有效授权、人员范围/级别、部门类型规则、根锁/K、事务脚本和当前初始化编排      | 当前全部为结构化代码；DDD领域策略/行为独立实现同一规则，不继承/转调这些服务或把其搬入common                                                   |
| config/bootstrap                    | 当前扫描、数据源守卫、生产/导入/首次授权启动                                 | 显式选择策略，互斥注册对应业务和领域适配器                                                                   |

DepartmentType只声明HEADQUARTERS/COMPANY/DEPARTMENT/PROJECT；结构化层级判断位于StructuredDepartmentService。源数据标识校验归infrastructure.excel，不再出现共享WorkbookImportPlanner导入service.structured的反向依赖。实体中的局部持久化保护不代表DDD领域对象，不能直接改名充当领域实现。

当前 RbacCatalog 保存方法、路径、初始权限映射和固定 K 目录，各策略遵守同一契约；有效授权计算、人员保护及完整维护者计算不在目录类中。CurrentIdentity与请求能力快照不跨请求缓存授权；R43仅缓存准入后的只读身份和权限投影，授权写入和缓存版本在 MySQL 同事务提交，Redis 不可用时回退读库。DDD仍须锁后读取最新事实。

各策略分别使用隔离数据库运行同一组契约。启动命令及专库条件见[后端说明](../backend/README.md)。

### 4.2 Functional 的核心与副作用边界

`APP_BACKEND_STRATEGY=functional` 互斥装配独立用例和权限门禁，覆盖产品 HTTP、原始数据导入及首次批量授权。同一标准 Maven 产物包含四套策略。Structured 与 DDD 继续从各自的应用服务执行。技术层共享 MySQL/JPA、JWT、BCrypt、OpenAPI 和审计适配器。

| 路径 | 输入和函数结果 | 边界副作用 |
| --- | --- | --- |
| 管理 API | `ManagementAuthority.effectiveRoutes` 从当前原始路由事实判定同应用且完整启用的来源链 | 仓储读取账号、角色、权限、路由和应用状态，门禁在写锁后重新调用 |
| 角色父关系及外部身份 | `RoleInheritance` 接收不可变编号图，`RoleAccess.sources` 给出每个直接角色的有效来源，`ApplicationPermissions` 判断实际登录资格及操作路由 | 只读事务装载账号、角色父边和已登记映射，检查通过后缓存协议投影，写入时统一使用根锁 |
| 人员授撤与角色选权 | `RoleAssignments` 返回实际增删或拒绝，`PermissionAssignments` 比较权限集合与登记范围，`ManagementAuthority` 独立判断管理级别和完整维护资格 | 根锁后重鉴权，应用层读取部门可用及角色级别事实，随后按函数的增删计划保存 |
| RBAC2 与接入配置 | `ConstraintRules` 计算配置闭包和首条冲突，`OnboardingDecision` 组合草稿校验，`OrganizationHierarchy` 判断父子类型 | 事务外壳读取本次配置、写入 MySQL、运行接入诊断或写审计。规则冲突使当前事务回滚 |

真实示例使用 `PUT /api/roles/{id}/parents`。共享 `RoleHierarchyController.replaceParents` 做 HTTP 适配，调用 `FunctionalRoleHierarchyService.replaceParents`。服务在 `READ_COMMITTED` 写事务里取根锁并重新鉴权，确认父角色存在。随后 `FunctionalRoleGraph.configured` 从共享 JPA 适配器的 `RoleJpaRepository.parentLinks` 读取实际父边，转为不可变 `RoleInheritance`。纯函数 `wouldCycle` 返回判定。有环返回 `409 ROLE_INHERITANCE_CYCLE`。无环才更新关系、复核最后维护者及 RBAC2 约束，校验失败整体回滚。继承结果在下一次外部操作检查中由 `ApplicationPermissions.allowsOperation` 使用当前投影判断。 [继承 HTTP 用例](../backend/src/test/java/com/municipal/rbaccore/r41/R41RoleHierarchyHttpTest.java) · [外部继承访问](../backend/src/test/java/com/municipal/rbaccore/r41/R41InheritedExternalIdentityHttpTest.java) · [约束事务用例](../backend/src/test/java/com/municipal/rbaccore/r42/R42RoleConstraintHttpTest.java)

![函数式角色继承类图](design/class-functional-role-hierarchy.svg)

![函数式角色继承写入差异](design/sequence-role-hierarchy-write-functional.svg)

参考了老师课程仓库远端 `abbdf35` 的策略装配与事务边界。该版本公开的是 `fullpower` 满血实现，课程联调改为原版 `64ef8e8`。四套设计对照见第 21 章。 [老师课程参考提交](https://gitee.com/mingqcn/course-project-mgt/commit/abbdf3544e549c81d1ccfb4e6c93b3192d87f402)

### 4.3 FullPower 的聚合与领域协作

`APP_BACKEND_STRATEGY=fullpower` 在产品 HTTP、数据导入及首次授权三个入口选择满血实现。use case 的事务和根锁位于 `service.fullpower.application`。其领域对象掌握类型、身份、关联及变更规则，通过窄接口取得业务所需的实时事实。人员可授角色通过查询网关先过滤再分页，实际写入仍由人员聚合复核。MySQL 读写由 `infrastructure.persistence.fullpower` 实现，使用公共 JPA 技术模型。

参考老师课程实现的 `TeachingClass.replaceTeachers`。教学班实例通过 `TeachingClassDependencies` 读取任职与里程碑事实，校验操作者和已完成活动，再更新自己的教师集合；由领域仓储端口保存。RBAC 采用相同的对象职责，其申请入口保留共同根锁和锁后重鉴权，写回执行在应用事务内。 [老师课程参考提交](https://gitee.com/mingqcn/course-project-mgt/commit/abbdf3544e549c81d1ccfb4e6c93b3192d87f402)

| 领域对象 | 在真实用例中的职责 |
| --- | --- |
| `Role` | 拥有父角色编号、权限集合和挂载状态；判断可委派性及完整权限子集；通过 `RoleCatalog` 取得候选父角色和当前父边后执行防环并更新自身父集合 |
| `User` | 比较客户端快照和当前角色、核对实际授撤资格、原子修改角色集合；校验人员权限等级与本人保护后执行调动或停用 |
| `Permission`、`Department` | 校验同应用 API 映射、权限树落点；维护部门父子类型、名称及退役条件 |
| `ApplicationOnboarding`、`ConstraintRule` | 前者通过当前配置判断实际角色变更并改变应用状态；后者用锁内新读到的配置闭包判定合规，冲突使整笔写入回滚 |

在同一 `PUT /api/roles/{id}/parents` 中，DDD 应用服务读取父图和候选角色，向独立的继承图提交变更。FullPower 应用服务锁后加载带直接父边的 `Role`，调用该实例的 `inheritFrom`，传入锁内可信根事实。角色实例核对操作者直属可信根且具备有效五级，再从 `RoleCatalog` 查询本次候选和全图，检查父角色存在性、自指和间接环；全部通过后修改自身父集合。应用服务保存实例的 `parentChange`，继续执行全局 RBAC2 约束、最后维护者保护及事务提交。 [FullPower 聚合测试](../backend/src/test/java/com/municipal/rbaccore/r41/R41FullPowerRoleAggregateTest.java) · [共享继承 HTTP 测试](../backend/src/test/java/com/municipal/rbaccore/r41/R41RoleHierarchyHttpTest.java)

![满血模型角色继承类图](design/class-fullpower-role-hierarchy.svg)

![满血模型角色继承写入差异](design/sequence-role-hierarchy-write-fullpower.svg)

### 4.4 FullPower 高频身份读取

Task 15 的工作流在 44 次 RBAC 成功读取中调用 `GET /auth/me` 25 次、`GET /api/me` 8 次。FullPower 将这两个 GET 交给 Spring WebFlux 函数式路由，其余 FullPower HTTP、启动与离线入口继续用原 MVC/JPA。Structured、DDD、Functional 继续各自的运行路径。外部入口仍由 `APP_IDENTITY_ENABLED` 控制，两个 GET 均沿用原 URL 和响应模型。 [选路证据](cache-policy.md#业务调用量抽样)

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
- 专用池与 JPA 池分别计量。身份数据读取超时取消仍在执行的事务并返回现行 `500 INTERNAL_ERROR` 响应。开关、超时和连接配置见后端运行说明，实测见验收记录。 [运行说明](../backend/README.md) · [R45 验收](testing-acceptance.md#task18-reactive)

## 5. 共享用例契约

Command/Query/Result与HTTP DTO/VO分离，Controller及预检/AOP注入service.port接口，不注入具体实现。

| 用例/支撑                   | 实际接口                                        | 当前双策略实现/共用适配                                                     |
| --------------------------- | ----------------------------------------------- | ----------------------------------------------------------------- |
| 登录、本人                  | AuthenticationUseCase                           | StructuredAuthenticationService / DddAuthenticationService                                   |
| 范围树、人员列表            | UserQueryUseCase                                | StructuredUserQueryService / DddUserQueryService                                        |
| 人员角色/停用/调动          | UserManagementUseCase                           | StructuredUserManagementService / DddUserManagementService                                   |
| 角色定义、选权              | RoleUseCase                                     | StructuredRoleService / DddRoleService                                             |
| 资源与API映射               | ResourceUseCase                                 | StructuredResourceService / DddResourceService                                         |
| 部门维护 / 公司总览         | DepartmentUseCase / OverviewUseCase             | StructuredDepartmentService / DddDepartmentService / StructuredOverviewService / DddOverviewService           |
| 最小日志查询                | AuditLogUseCase                                 | StructuredAuditLogService / DddAuditLogService                                         |
| 全局范围与操作预检          | ManagementAccessUseCase                         | StructuredGlobalManagementAccess / DddManagementAccess                                  |
| 新项目账号导入 / 首次五角色 | ImportUseCase / AuthorizationBootstrapUseCase   | StructuredImportService / DddImportService / StructuredInitialAuthorizationService / DddInitialAuthorizationService   |
| 最新API集合 / 根锁及K       | ManagementAuthorization / MaintenanceProtection | StructuredEffectivePermissionService / DddAuthorizationService / StructuredMaintenanceGuard / DddMaintenanceGuard |
| 口令 / 身份索引             | PasswordHashing / IdentityTokenStore            | BCryptPasswordHashing / JwtIdentityStore                       |
| 请求操作与追踪 / 事件记录   | RequestContext / AuditWriter                    | HttpRequestContext / MongoAuditWriter                               |
| 原始资料读取                | SourceWorkbookReader                            | WorkbookImportPlanner（复用ExcelXmlReader）                       |

### 5.1 用例输入输出与约束

| 用例端口组   | 输入/输出                                 | 关键约束                                  |
| ------------ | ----------------------------------------- | ----------------------------------------- |
| 认证与本人   | account/password或可信身份→身份及有效权限 | 双入口唯一、有效LOGIN准入、退出幂等     |
| 组织人员查询 | 可选部门/q/状态/page/size→可见树/分页     | 范围先于筛选与计数，不返回范围外父节点    |
| 人员管理     | userId及roleIds/停用/目标部门→最新结果    | 子集、本人/管理员限制、调动双范围、根锁/K |
| 角色与选权   | 角色查询/空权限新建/部分更新/整体选权     | 实际读取API可查全组织角色；定义/选权写要求共同根与实际API、编码唯一       |
| 资源与映射   | 目录读取/允许字段更新/完整apiIds          | 同系统、树规则、映射OR、根锁/K            |
| 最小日志     | 筛选/UTC范围/cursor/limit→快照分页        | 日志API+共同根、每批重验、脱敏            |
| 初始化       | 原件、秘密、来源、预检清单→来源/回执      | 新项目、只读预览、重复不重置              |

日志存储、身份索引、Excel读取等由小型端口隔离；有真实外部HTTP需求才引入@HttpExchange客户端，业务层不得拼HTTP请求。当前不预建未确认外部系统客户端。

## 6. 关键模块与用例

### 6.1 结构化业务组织

按人员、角色、资源、认证、日志、初始化划分用例服务，Service负责业务判断和事务，Repository负责明确查询/持久化。候选Permission子集、范围过滤、total和分页在数据库完成，不先全量加载再截页。纯规则可提取有明确输入的辅助对象，不把角色名硬编码成权限判断。

StructuredPersonnelAuthority集中角色级别与目标保护；StructuredDepartmentService集中组织类型、合法下级及删除规则；StructuredOverviewService按范围聚合。它们仍是结构化事务脚本及辅助规则，不属于DDD领域模型。

### 6.2 DDD应用与领域职责

下表列出当前DDD类，方法遵守第5章对应接口，不增加业务HTTP接口。领域行为与策略见[领域模型](domain-model.md#3-ddd聚合与依赖)，静态关系见第17章。

| 现有公共契约                                                            | 实现类                                                          | 领域/支撑及主要职责                                                                                   | 类图模块                                        |
| ----------------------------------------------------------------------- | ----------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------- | ----------------------------------------------- |
| AuthenticationUseCase                                                   | DddAuthenticationService                                          | User、AuthenticationPolicy、授权事实；双入口唯一定位、口令/状态、准入、身份装配；JWT签发与校验使用技术端口   | identity                                        |
| UserManagementUseCase                                                   | DddUserManagementService                                          | User、UserRoleAssignment；角色授撤、目标保护、停用和调动                                   | personnel                                       |
| UserQueryUseCase                                                        | DddUserQueryService                                               | SearchCriteria.Users、DomainPage<User>、OrganizationFacts；全组织目录按查询条件筛选计数，管理范围单独参与写入标记 | query                                           |
| RoleUseCase                                                             | DddRoleService                                                    | Role 核对完整权限选择；应用服务新建、修改和保存聚合                               | role                                            |
| ResourceUseCase                                                         | DddResourceService                                                | Permission、PermissionTree、ApiResource、ApplicationSystem；节点更新、启停及完整映射 | resource / api-resource / systems               |
| DepartmentUseCase                                                       | DddDepartmentService                                              | Department、DepartmentMaintenance；在同一组织事实中判断节点操作                            | department                                      |
| OverviewUseCase                                                         | DddOverviewService                                                | OrganizationFacts、OrganizationStatistics；同快照聚合，不依赖另一具体DDD Service                      | overview                                        |
| AuditLogUseCase                                                         | DddAuditLogService                                                | 通过ManagementAccessUseCase和AuditQueryGateway；共同根+实际API、技术游标快照、脱敏结果                | audit                                           |
| ImportUseCase                                                           | DddImportService                                                  | ImportManifest、User/Department；源数据规划转换、整批新库导入、来源/幂等                              | importing                                       |
| AuthorizationBootstrapUseCase                                           | DddInitialAuthorizationService                                    | BootstrapPlan、Receipt；预览只读、五角色完整集合、首次回执、重复不重置                                | bootstrap                                       |
| ManagementAuthorization、ManagementAccessUseCase、MaintenanceProtection | DddAuthorizationService、DddManagementAccess、DddMaintenanceGuard | 有效链、范围与完整维护者分别编排；注入公共接口，禁止跨调具体应用服务                                  | authorization / management-access / maintenance |

`DddDepartmentService` 在锁后装载操作者、组织和节点占用。由这些事实构造的 `DepartmentMaintenance` 检查节点范围、合法子类型和同父名称，删除时检查可信根和人员、下级及角色占用。维护标记通过同一领域对象计算。领域拒绝由 `DddWrite` 翻译为现有的 403、400 或 409 响应，原写事务回滚。

角色基础级别在 `Role` 中以 `public static final` 归口：`DEFAULT_LEVEL`、`PROJECT_MANAGER_LEVEL`、`DEPARTMENT_MANAGER_LEVEL`、`COMPANY_LEADER_LEVEL`、`ADMIN_LEVEL`。`FIRST_MANAGER_LEVEL` 引用项目经理级别，`InitialAuthorizationPolicy` 使用这些领域常量完成首次分类，不再单独定义级别值。

共享ClientIpResolver属于HTTP技术边界，启动时解析app.audit.trusted-proxies的CIDR，默认无可信代理；禁用容器自动转发头改写。RequestAuditFilter在链入口核实IP并绑定当前请求，过滤器、ManagedAspect和ManagementPreflight把同一值装入AuditEvent.clientIp；MongoAuditWriter 保存文档，查询时由真实 CloneFactory 映射到日志 VO。解析只接受IPv4/IPv6字面量，不查DNS、不信任多地址链。

### 6.3 领域仓储与复杂查询边界

人员目录默认从可信组织根查询，指定部门时选择该节点的直属或子树口径，再组合roleId、搜索和状态。Structured在查询Service组装JPA谓词。DDD应用把筛选节点与roleId放入SearchCriteria.Users，由UserRepository适配器构造同条件计数与分页。角色过滤匹配保存的关联，停用角色仍可查成员。两策略以任职部门子树和人员级别单独计算writable；写入各验具体权限。

部门目录从可信根投影完整树及人数，人员筛选与部门管理各校验实际API。Structured总览复用全组织目录的装配。DDD以DddDepartmentView的根参数区分完整目录和管理子树，总览从可信公司根读取，局部写入结果仍从管理子树投影。角色详情可以读取范围外目标的实际已保存角色；候选及写入沿用管理范围、完整权限子集、人员级别和根锁等限制。

领域仓储输入输出使用领域对象，容器使用 JDK 集合、Optional 或 DomainPage。仓储协议独立于 HTTP 及 JPA。

| 领域仓储 | 代表签名 | 适配器 |
| --- | --- | --- |
| UserRepository | find(User.Key)、match(User.LoginIdentity)、save(User)、search(SearchCriteria.Users): DomainPage<User>、statistics(OrganizationFacts.Scope) | JpaUserRepositoryAdapter |
| RoleRepository | find(Role.Key)、select(Role.Selection)、search(SearchCriteria.Roles)、save(Role) | JpaRoleRepositoryAdapter |
| PermissionRepository | find(Permission.Key)、select(Permission.Selection)、tree(ApplicationSystem)、save(Permission) | JpaPermissionRepositoryAdapter |
| ApiResourceRepository | find(ApiResource.Key)、select(Set<ApiResource.Key>)、search(SearchCriteria.Apis)、save(ApiResource) | JpaApiResourceRepositoryAdapter |
| ApplicationSystemRepository | findRbac(): Optional<ApplicationSystem> | JpaApplicationSystemRepositoryAdapter |
| OrganizationRepository | trustedRoot()、load(): OrganizationFacts、lock(Department.Key)、usage(Department.Key)、save(Department) | JpaOrganizationRepositoryAdapter |
| AuthorizationRepository | facts(User.Key)、candidates(AssignableRoleCriteria): DomainPage<Role>、rootAccounts(Department.Key) | JpaAuthorizationRepositoryAdapter |
| InitializationRepository | inspect(): InitializationState、save(ImportBatch): ImportBatch.Receipt、catalog()、publish(BootstrapPlan.Publication) | JpaInitializationRepositoryAdapter |

DomainPage<T>定义page、size、total、items，T必须为领域模型，应用服务转换为现有PageResult。query/count在同一快照、同一谓词；不能先分页候选后在Java过滤，导致total或合法候选错误。可授候选查询将级别/完整权限集合/污染系统条件转为NOT EXISTS等SQL，保存时重新加载完整目标和候选事实，由领域策略独立复验；不以查询SQL替代写业务规则。

AuthorizationFacts应带完整相关链及每个对象的启用/同系统事实，再由AuthorizationPolicy计算；不能只返回SQL已判好的API列表、在领域层原样转发，冒称领域授权实现。事实查询可按当前用户和相关ID缩小数据，不全量读取万人授权图；字段仅供当前请求，禁止跨请求缓存有效结论；R43登记的身份与有效权限投影是唯一例外，且只保存通过准入后的视图，与准入使用同一只读事务快照，逐请求读取授权版本。

关联装载由JPA适配层按批读取：角色权限集合每批最多32个角色、权限API集合每批最多128个权限、应用代理每批最多32项，避免千项计划权限逐项触发SQL。批处理只改变同一持久化上下文内的取数方式，仍保留空集合、停用项及外系统关联供领域判定；除R43登记的只读投影外，不增加二级缓存或跨请求授权缓存，也不省略预检查、Service门禁及写入锁后重鉴权。回归以真实MySQL统计SQL数量，并核对完整事实和撤权重读，不能仅以功能成功证明性能。

日志的技术查询由共享 `AuditQueryGateway` 和 `MongoAuditQueryGateway` 提供，封装 MongoDB 快照边界、筛选和脱敏投影。四套应用各自执行实际 API 和共同根门禁，每次查询重新授权。

Repository禁止导入service.port、infrastructure、jakarta.persistence、Spring Data Page/JpaRepository；返回Map<String,Object>、Entity或把应用Result改名为领域对象均不接受。映射和数据库异常翻译在基础设施适配器就地进行；领域决策在模型/策略，事务在application。

### 6.4 首次导入与授权

不共享整个StructuredImportService/StructuredInitialAuthorizationService。ExcelXmlReader/WorkbookImportPlanner作为来源技术读取与预检可共用，ImportPlan由DDD应用转换为领域ImportManifest；组织合并、账号创建和批量授角色由领域factory/policy表达，再由仓储保存。哈希端口共用，每账号独立盐；公共BootstrapCredentials及明文配置止于应用层和哈希端口，领域只接收含已编码账号种子的AccountInitialization值，不直接依赖公共credentials类型。ImportBatch的种子按稳定来源部门code引用，适配器在同一事务先保存组织，再用新ID映射解析FK，不负责领导合并、状态或角色分类决策。来源摘要/稳定键/原父ID及墓碑核对保持。已有回执不重置后续状态、口令、角色、改名或新删节点。

DddImportService负责一次整批导入事务；DddInitialAuthorizationService预览只读，initialize在根锁下整批发布五角色、关联与回执，失败全回滚。ImportManifest/BootstrapPlan为领域模型，既有ImportReport/RoleBootstrapPlan/BootstrapReport仅在应用边界装配。全部员工启用不等于管理准入，首次人数和分类沿原确认，不把原型演示系统导入正式数据。

原件转换、110部门/10001账号、五角色人数与恢复规则统一见[首次初始化设计](initialization.md)，命令统一见[后端说明](../backend/README.md)。

### 6.5 RBAC 审计存储与故障行为

认证、鉴权和受管业务事件保留请求标识、HTTP 状态与授权判定。MySQL 业务提交或回滚后，管理切面记录事件。登录、未认证及外部权限查询由请求过滤器记录。MongoDB 写入使用独立事务，序号和事件同时提交，使后分配的序号无法越过未提交的旧序号。列表以已提交序号为快照上界，以标识倒序翻页。详情通过独立的 `rbac.logs.detail.read` 权限及可信根范围读取。

MongoDB 不可用时，写入失败经统一日志切面记录异常类型，请求授权判定和 MySQL 事务结果照常返回。已获授权的列表或详情返回 `503 AUDIT_STORAGE_UNAVAILABLE`。连接恢复后可回读旧记录，新事件继续写入。断连期间失败的事件没有自动补写。事件只保存白名单字段，路径去掉查询串和片段。

新建 MySQL 库不创建 RBAC 日志表。旧 MySQL 日志原表及备份保留，产品页面读取本次 MongoDB 记录。旧记录无自动导入、删除或回填。MongoDB 当前不设 TTL，产品没有日志删除或归档 API。课程业务日志继续使用独立的课程审计存储。 [MongoDB 文档及索引](database-design.md#12-authorization_logs最小鉴权日志)

## 7. 端到端用例设计：人员角色分配

### 7.1 范围

选用整体替换人员角色，验证共同HTTP契约、独立业务判断、持久化关联、即时生效及完整维护者保护。

### 7.2 结构化实现

StructuredUserManagementService在事务内组织根锁、锁后重验、人员范围及级别保护，经 StructuredPersonnelAuthority.canManage 检查人员保护，再由服务的 canRemove 及权限子集检查核验实际增删，保留未改变的关联并通过 JPA 写回；写后检查K，不满足则回滚。

### 7.3 DDD实现

1. API校验目标id和不重复的 ids，转Command；操作者只来自可信身份。
2. 应用服务开启事务、取得可信根锁，重读操作者有效API、归属及目标。
3. 范围策略检查目标、自身/完整管理员限制；UserRoleAssignment 只对实际授撤核查含继承的权限子集。
4. User 行为整体替换直接角色集合，通过仓储保存，维护者策略验证同一根用户完整K仍存在。
5. 成功提交并转Result/VO；未知关联、越界、最后管理员或数据库故障均回滚。

查询候选与保存分别重验，前端旧草稿不构成授权证据。应用服务通过领域仓储取得事实，由 UserRoleAssignment 根据操作者、目标、组织和已登记应用判断锁定项及实际授撤，返回新的 User。

### 7.4 四套实现共同验收

同一请求得到一致的HTTP结果与最终数据库状态。覆盖合法替换、清空、未知角色、范围外目标、本人/同级/上级保护、越级、Permission子集、污染角色、最后维护者、锁后撤权及故障回滚；四套实现使用不同专库执行共享断言。差异片段见第17章，不重画共同链路。

## 8. MySQL物理设计约定

### 8.1 基础规则

沿Java21/JPA/MySQL8.4基线，显式rbac_core、utf8mb4_0900_bin、JPA validate、sql.init.mode=never。仅提供全新库首次SQL，不提供旧库升级；类型、空值及索引以[物理模型](database-design.md#physical-model)为准。

### 8.2 唯一与关联规则

工号唯一，非空手机号唯一；跨工号/手机号冲突由导入与认证业务额外保证。角色编码、API方法/模板、有效同级部门名及关系去重由数据库约束兜底，树无环、人员范围、角色子集及K由业务事务保证。部门删除保留来源墓碑，重复导入不复原维护结果。

### 8.3 表分组

九张核心表表达六实体及三组多对多关系，另外三张表支撑鉴权日志、来源和首次授权回执。两策略共用这些表，不新增管理员实体、DDD专属表或课程业务表。概念联系及表映射见[数据库设计](database-design.md)。

## 9. 事务与一致性

### 9.1 事务边界

产品和离线导入在 Hikari 配置中明确使用 `TRANSACTION_READ_COMMITTED`，六个回归专库的配置也相同。表中隔离级别适用于从对应入口新建的事务。普通 `@Transactional` 入口使用数据源默认隔离。应用配置的 `save` 和兼容入口 `complete` 明确使用 `READ_COMMITTED`，覆盖同类查询的 `REPEATABLE_READ`。其他管理写和首次导入、授权沿用池默认隔离。

| 场景及两策略对应入口 | 新建事务 | 一致性要求 |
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

移除显式标记后，应用层不再请求上述只读优化。业务写入仍由保存入口、授权、锁及事务回滚控制。连接归还时由 Spring 和连接池恢复相应连接状态。JDBC 往返、逐入口 MySQL 会话隔离和性能影响仍待专项测量。 [本次回归范围](testing-acceptance.md)

日志追加和查询使用 MongoDB。MySQL 的系统目录行不参与审计取号。 [审计存储与故障行为](#65-rbac-审计存储与故障行为)

### 9.2 根锁、即时生效与完整维护者

四套实现在同一 `READ_COMMITTED` 写事务中锁定同一可信根。锁前需要读取根 ID。若整个写入口改用 `REPEATABLE_READ`，锁前一致性读可能已经建立快照，等待根锁结束后普通查询仍可能沿用旧权限视图。现行隔离使锁后的普通查询读取在等待期间已提交的撤权和调动。现有悲观锁固定锁根行，扩大到范围锁定读会增加锁竞争和死锁风险。

写步骤：开始应用事务→DDD由DddMaintenanceGuard通过领域仓储、structured由StructuredMaintenanceGuard通过JPA仓储，锁定同一来源证据核实的根→重新读取身份/启用状态、当前实际API、范围和必要级别→加载目标及所需领域事实→调用模型/策略→适配器保存→按修改后的状态重算K→提交。发生拒绝、唯一/FK冲突、死锁或保存故障，全事务回滚。取锁前的MVC预检不替代锁后检查。

应用配置保存用 `StructuredGlobalManagementAccess.writeAsActor` 或 `DddWrite.globalAsActor` 在根锁后核验当前会话、实际操作及可信根，再把已核验的操作人传给用例。用例核实有效五级和目标应用，读取一份保存前配置校验指纹，按实际角色选权差集决定是否检查额外的 PUT 权限。原实现又在同一锁内调用 `checkTarget` 检查同一个实际 API 与根，还构造本人身份视图并重复选择目标。DDD 提前预检和导入预览只查目标应用，保存成功后的聚合回读仍用于构造真实响应。根锁、写事务隔离与写后完整 K 检查均保留。

应用启用、部门角色定义和部门可用关系均使用锁后操作人，直接读取有效五级。应用启用校验已保存配置，已挂载的自定义角色与历史部门角色共用定义维护门槛，节点配置复核目标部门与持有关系。Structured 总览读取全组织目录并在同一快照聚合全公司启用人数。DDD 从可信公司根构造组织视图并复用领域统计。部分快捷操作标记仍按操作者的写入范围计算。查询仍使用既有事务隔离。

K校验必须看见本事务的待提交变更。适配器保存时同步完整关联；只有确实需要在写边界捕获约束或让后续K查询看见写入，才使用saveAndFlush，不额外裸flush。不能在未同步的JPA旧实体图上或独立事务中检查K。检索候选维护者可按页批量取事实，一人完整成立即可；不缓存“曾经有管理员”。最后保留者必须启用、直属可信根、有效基础级别5，且其一个人的有效API覆盖原17项K。

读/写不把授权存入Bearer；R43只缓存准入后的只读投影，读取同一数据库快照中的授权版本以隔离已提交变更；撤权提交后的新请求用最新事实，已有另一有效链则按OR保留。等待根锁的旧写在锁后失权必须拒绝。在途已执行操作不追溯取消。日志独立提交到 MongoDB，并执行脱敏和去重，业务日志写失败不能改变授权结论。

可信根由来源映射及真实组织覆盖核实，不能按名称或任意null父节点挑选。四套实现跨所有相关写入口使用同一个锁点，防止两个事务各将对方视为最后维护者。

## 10. API、安全与错误

OpenAPI 定义 55 项操作（46 项管理操作，含4项RBAC2约束操作，另有9项可选通用应用身份操作）；[业务约束](api-contract.md)解释实际API OR、同系统、范围、可授予子集和17项K。API门禁按服务端方法/模板，不依据固定权限code、角色名或客户端admin标识。本人查询每次仍须有效LOGIN；退出沿独立幂等契约。

账号唯一性和口令校验后还需管理端准入。Bearer索引保留在进程内，重启失效；每次管理请求重读最新状态/授权/部门，不把token内旧权限当真。用户停用后已有身份不能管理。统一{code,message,data,requestId}，401/403/404/409各按规范，500不泄露栈、SQL或输入。

最小鉴权日志记录允许/拒绝，技术日志统一AOP只记方法、耗时和异常类型。不得输出口令、token、Authorization、原始手机号登录输入、DTO/VO或完整响应。存储失败只记安全运维事件，禁止把原异常和敏感参数带出。

### 10.1 认证与错误翻译

认证技术共用IdentityTokenStore、PasswordHashing、RequestContext，业务链独立：UserRepository按同一输入精确匹配工号/手机号→AuthenticationPolicy要求唯一、启用、口令符合→AuthorizationPolicy计算当前有效路由，DddAuthorizationService要求覆盖POST /api/auth/login→发令牌。未知/歧义/停用/错口令仍401 LOGIN_FAILED，正确口令但无管理准入仍403；不新增会话实体，也不依赖另一个统一身份提供方。

领域异常DomainViolation只包含领域原因和可公开提示，不携HTTP、SQL或JPA对象；application.support的DddFailureTranslator翻译为既有BusinessException及现行HTTP错误；通用应用准入错误为APPLICATION_ACCESS_DENIED，API Advice保持共用。基础设施在保存发生处把数据库冲突翻译为既有错误，不在全局Advice按表名判断。框架路由404/405仍沿共用Advice；离线初始化错误保持既有CLI语义。

### 10.2 请求入口、业务复核与审计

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

匿名 401 由过滤器记录。可识别的入口拒绝由预检记录，进入用例的最终授权结果由切面记录。已记录的请求使用同一请求标识跳过过滤器回填，避免同次拒绝写两条。已获准但在 MVC 层校验失败的 400 无拒绝鉴权事件。外部身份和目录使用过滤器记录，权限码和操作检查记录独立的权限核验结果。外部目录通过路由门禁后，若最终范围校验返回 403，审计以最终拒绝及稳定错误码为准。 [认证与会话用例](requirements/authentication-cases.md) · [外部应用用例](requirements/external-cases.md) · [验收记录](testing-acceptance.md)

## 11. 测试方案

遵循行为RED→最小实现→回归；四套实现共用用例/HTTP契约，分别真实MySQL验证状态、范围、事务回滚、根锁并发与数据库约束。领域单元测试覆盖自身规则，不能用mock数据库代替集成证据。

重点覆盖双入口/歧义、无管理准入、权限OR、外系统、子集陷阱、树循环、候选跨页、撤权/停用即时生效、共同根、K不能拼人及交叉写入口并发。DTO类型/未知字段/缺失id及每个稳定业务错误均需契约测试。各策略实际执行版本及覆盖范围见[测试与验收](testing-acceptance.md)。

### 11.1 测试命名与目录

测试源码按现行需求编号组织。例如工号或手机号登录的 Java HTTP 测试位于 `r01/R01ManagementLoginHttpTest.java`。包内可见规则的测试保留被测包，文件和类使用现行编号。使用独立的共享夹具准备专库、角色、根锁探针和来源文件。前端和脚本保留各自的单元、渲染、浏览器或脚本入口，文件名使用现行需求编号。具体源码和待交付场景见[需求](requirements.md)。

同一组 HTTP、导入、故障注入与并发测试按 Structured 和 DDD 配置分别执行。锁等待探针观察公共 MaintenanceProtection 接口。使用独立私有 MySQL 实例中的对应专库，保持数据互不干扰。架构测试使用 ArchUnit 1.4.1 检查 API、公共端口、基础设施和业务层依赖，Controller 注入类型也按实际字段校验。

本地运行验收及5项运行器单测位于backend/scripts，覆盖环境隔离和策略传递；测试辅助代码不混入生产src/main。SQL位于deploy，首次结构包含角色级别、组织类型和墓碑，不承担旧数据库升级。实际验证入口见[测试与验收](testing-acceptance.md)。

### 11.2 DDD架构及双实现验证

领域仅依赖JDK与自身模型，领域仓储签名仅模型及JDK容器；应用不依赖JPA/结构化/HTTP。策略装配测试检查同一配置入口的互斥装配和未知值，同时保留公共端口和基础设施的单向依赖检查。基础设施依赖DDD领域模型/仓储是合法适配，不得调用DDD应用服务。

导入、认证、人员、角色、资源和组织等共享契约在各策略的隔离实例分别运行。生成的 CloneFactory 和显式领域映射使用字段断言验证。后端契约、独立JAR、浏览器与部署分别验证，不以共用前端或历史成绩代替另一策略的业务通过。当前执行入口与证据见[测试与验收](testing-acceptance.md)。

## 12. 设计变更与验证原则

业务规则在各策略中分别落实；共享契约测试验证相同输入、授权、错误和持久化结果，架构测试验证依赖方向。变更先取得真实行为RED，再完成最小实现并执行受影响回归。初始化、事务及锁须使用真实MySQL；映射验证生成源码及字段往返，浏览器验证真实HTTP与可操作状态。

新增用例需同步需求、OpenAPI、端口、各策略实现和操作追溯矩阵。只改文档或部署配置时执行对应链接、配置及工具检查，不把打包或静态审核记为业务回归通过。

## 13. 关键设计决策

| 决策                                       | 依据及影响                                         |
| ------------------------------------------ | -------------------------------------------------- |
| 单应用、共享契约、独立业务实现             | 保证可比较性，避免重复Controller、前端或两套数据库 |
| 六核心对象、领域行为及事实策略             | 聚合不加载全公司对象图，跨聚合不变量不塞入单个实体 |
| 同一可信根锁与本地事务                     | 保证锁后重验、单人完整K及所有相关写失败回滚        |
| 领域仓储与复杂查询Gateway分开              | 不向领域泄漏Command/Result/JPA或技术游标           |
| 本地账号、工号/手机号同身份                | 保留本RBAC认证，技术端口可复用，业务准入各自判断   |
| 同字段映射用真实CloneFactory，包含不可变构造器映射 | 接收新对象返回值；业务工厂与跨层依赖仍单独处理 |
| 顺序图仅含差异                             | 共同门禁、锁、K与提交由正文约定，不绘制重复执行链  |

上述为本项目设计取舍；后续业务范围变化须同步需求、设计、API及验证，不以参考项目课程业务代替本系统规则。

## 14. CloneFactory对象拷贝方案

采用老师spring-fundamentals的真实CloneFactory0.0.2，固定用户提供源码提交40583ff94764d2e758bcb13be17f5c05ea4d6352；普通依赖和编译期处理器共用pom中的clonefactory.version属性。可复现安装唯一维护在[部署说明](../deploy/README.md#本机依赖安装)，不以ObjectMapper/BeanUtils替代，也不把旧构件换版本号冒充新源码。

DTO→Command、Result→VO、同名同类型toResult优先CloneFactory.copy；PATCH共同非空字段优先copyNotNull。当前Entity→Result由Entity端@CopyTo声明，使纯用例模型不反向依赖持久化类型；角色和API状态PATCH用Entity端@CopyNotNullFrom。派生字段、多来源、集合元素变化、时间类型转换及id/系统归属/授权等受保护字段必须排除并显式处理。

不能用copyNotNull表达parentId“缺省保留/显式null清父”的三态，应保留字段存在标记并显式调用业务行为；不能把Command整包复制进聚合绕过校验。修改注解后clean重编译并验证生成映射行为，不提交生成源码。

### 14.1 领域及不可变对象映射

HTTP DTO→公共Command、公共Result→VO的直接同字段转换优先使用真实CloneFactory0.0.2。五种统一身份record VO以@CopyFrom(Result)生成完整规范构造器映射，Controller接收copy的新对象返回值；只有全部参数来自source时可使用带类型的null目标种子。处理器不会原地修改final字段。领域工厂、Entity关联展开、枚举转换、派生计算、分页集合元素转换仍显式组装；不得为映射让domain依赖JPA/port或共享port依赖DDD，也不创建仅为绕过边界的镜像模型。人员查询时 DddScope 校验所选部门，再由 OrganizationPolicy 在可见组织事实内计算子树。应用层显式构造 SearchCriteria.Users，携带领域 Scope、搜索条件、状态及分页。空的部门筛选沿操作者完整范围；未知/越界仍沿现有404/403语义。不可为了映射方便开放权限关系或稳定编码setter。

JpaDomainMapper 显式构造领域记录；DddResults 等装配公开字段，关系和派生值逐项设置。改注解后clean检查真实CloneFactory.java，测试必须断言工号、姓名、部门、职位、级别及授权ID往返，不只断言对象非null。新版Java注解独立换行适用于后续新增/修改源码及测试；映射测试覆盖现有结构化链与DDD链。

### 14.2 结构化映射与边界

- Command/Query/Result/DTO/VO分别使用独立文件并以对应后缀命名。PermissionType为纯用例取值，API/端口不依赖Entity内嵌枚举。
- Entity→Result的CloneFactory声明由Entity端CopyTo维护，避免结果模型反向导入持久化类；同名字段仍用真实处理器。primitive的is前缀、关系ID、集合元素及派生值保留显式转换。
- 角色PATCH及API启停使用copyNotNull；角色编码不在PATCH输入内，parentId缺省/显式null仍显式处理，不绕过树约束。getter/setter/空构造样板交Lombok，保留只读集合和必要数据校验。
- 人员查询q先在DTO trim后验长，部门筛选ID补安全整数上限；Service保留范围及数据库筛选职责。安全整数与空值规则遵守OpenAPI。
- 鉴权日志allowed与后续400/404/409/500业务结果分开；401/403和范围拒绝仍记拒绝。统一层日志覆盖API/Service/Infrastructure，Servlet过滤器生命周期从方法AOP排除，避免代理破坏容器初始化；其安全事件仍由原过滤器采集。

## 15. HTTP DTO与VO规范

api.<业务>.dto下的类以DTO结尾，api.<业务>.vo下的类以VO结尾；请求@Valid，长度、范围、枚举、唯一数组、时间先后和JSON类型在API边界。Service负责授权、范围、状态、树及跨对象一致性，不承担请求格式清洗。

缺省与null、整数安全范围、page/size和日志cursor/limit沿OpenAPI，不照搬老师pageSize。VO只包含契约允许字段。完整电话号码仅由人员管理列表按列表读取权限返回。各 VO 均排除 Entity、口令哈希和导入原文。Controller负责映射，不承担查询/持久化；持久化约束错误在Adapter/Service写边界转稳定业务错误，Advice只统一HTTP响应。

Java新增或修改类/接口/记录及关键方法写中文Javadoc；明确局部类型，不用var；每个注解独占一行，源码使用真实换行。领域状态/属性常量定义在对应领域对象，公共协议取值经应用Mapper转换。

## 16. 运行与部署设计

产品RbacApplication、离线ImportCommand和首次BootstrapAuthorizationCommand相互分离。显式rbac_core、ddl-auto=validate、sql.init.mode=never、旧初始化关闭；错库/测试profile组合失败关闭，不在启动时恢复旧表或重授角色。口令/数据库秘密通过环境或configtree提供。

本地构建、测试及初始化见[后端说明](../backend/README.md)，服务器执行见[部署指南](../deploy/README.md)。Swarm按节点职责运行两个Nginx、两个独立选择策略的单副本后端、MySQL、课程接入支撑、Prometheus及全局node-exporter；后者采集节点CPU等宿主机指标，见[监控设计](../deploy/monitoring.md)。公网仅C的80/8088，业务、Actuator、数据库及监控均留内网。

独立课程接入支撑负责实时身份转接、配置短码核查和独立业务审计，不进入RBAC领域/应用。两个Java服务的层日志使用北京时间，存储/接口Instant及JWT继续UTC。会话索引在进程内，后端单副本、stop-first，重启须重新登录；各策略共用业务表。数据变更不能仅靠回滚镜像恢复。当前线上版本与验证限制见[验收入口](testing-acceptance.md)。

## 17. 结构化与DDD UML

两套实现按相同17个模块成对展示类图。类图展示静态依赖和各模块选取的成员，顺序图只展示实际实现差异。

### 17.1 结构化与DDD包图

![structured包图](design/package-structured-current.png)

[SVG](design/package-structured-current.svg)

![DDD包图](design/package-ddd-design.png)

[SVG](design/package-ddd-design.svg)

### 17.2 模块类图

每张以实际Service为中心，字段关联标role；Repository/Entity与领域仓储/领域模型分别展示。列出关键成员，省略无关getter/setter。两套技术存储和HTTP契约共用，并不表示业务实现只有一套。

#### 身份与准入（identity）

structured：`StructuredAuthenticationService`，直接依赖`UserJpaRepository`及`StructuredEffectivePermissionService`。

![structured 身份与准入](design/class-structured-identity.png)

[structured SVG](design/class-structured-identity.svg)

DDD：`DddAuthenticationService`，领域仓储/模型及策略边界如下。

![DDD 身份与准入](design/class-ddd-identity.png)

[DDD SVG](design/class-ddd-identity.svg)

#### 人员角色、停用与调动（personnel）

structured：`StructuredUserManagementService`，直接依赖`UserJpaRepository`及`StructuredPersonnelAuthority`。

![structured 人员角色、停用与调动](design/class-structured-personnel.png)

[structured SVG](design/class-structured-personnel.svg)

DDD：`DddUserManagementService`，领域仓储/模型及策略边界如下。

![DDD 人员角色、停用与调动](design/class-ddd-personnel.png)

[DDD SVG](design/class-ddd-personnel.svg)

#### 人员与部门读取（query）

structured：`StructuredUserQueryService`，直接依赖`UserJpaRepository`及`StructuredDepartmentScopeService`。

![structured 人员与部门读取](design/class-structured-query.png)

[structured SVG](design/class-structured-query.svg)

DDD：`DddUserQueryService`，领域仓储/模型及策略边界如下。

![DDD 人员与部门读取](design/class-ddd-query.png)

[DDD SVG](design/class-ddd-query.svg)

#### 共享角色及直接权限（role）

structured：`StructuredRoleService`，直接依赖`RoleJpaRepository`及`StructuredGlobalManagementAccess`。

![structured 共享角色及直接权限](design/class-structured-role.png)

[structured SVG](design/class-structured-role.svg)

DDD：`DddRoleService`，领域仓储/模型及策略边界如下。

![DDD 共享角色及直接权限](design/class-ddd-role.png)

[DDD SVG](design/class-ddd-role.svg)

#### 权限树及API映射（resource）

structured：`StructuredResourceService`，直接依赖`PermissionJpaRepository`及`StructuredGlobalManagementAccess`。

![structured 权限树及API映射](design/class-structured-resource.png)

[structured SVG](design/class-structured-resource.svg)

DDD：`DddResourceService`，领域仓储/模型及策略边界如下。

![DDD 权限树及API映射](design/class-ddd-resource.png)

[DDD SVG](design/class-ddd-resource.svg)

#### 部门维护（department）

structured：`StructuredDepartmentService`，直接依赖`DepartmentJpaRepository`及`StructuredDepartmentScopeService`。

![structured 部门维护](design/class-structured-department.png)

[structured SVG](design/class-structured-department.svg)

DDD：`DddDepartmentService`，领域仓储/模型及策略边界如下。

![DDD 部门维护](design/class-ddd-department.png)

[DDD SVG](design/class-ddd-department.svg)

#### 部门可用角色配置（department-role-policy）

Structured 通过 JPA 查改目标角色关系。DDD 通过 Role 计算节点规则与持有人保护条件，再经 RoleRepository 核对持有人和保存单条关系。两套 Service 都支持挂载自定义角色，并与人员授撤共用根锁。

![Structured 部门可用角色配置](design/class-structured-department-role-policy.png)

[Structured SVG](design/class-structured-department-role-policy.svg)

![DDD 部门可用角色配置](design/class-ddd-department-role-policy.png)

[DDD SVG](design/class-ddd-department-role-policy.svg)

#### 公司总览（overview）

structured：`StructuredOverviewService`，直接依赖`UserJpaRepository`及`StructuredDepartmentService`。

![structured 公司总览](design/class-structured-overview.png)

[structured SVG](design/class-structured-overview.svg)

DDD：`DddOverviewService`，领域仓储/模型及策略边界如下。

![DDD 公司总览](design/class-ddd-overview.png)

[DDD SVG](design/class-ddd-overview.svg)

#### 最小鉴权日志查询（audit）

structured：`StructuredAuditLogService`，直接依赖`AuditQueryGateway`及`StructuredDepartmentScopeService`。

![structured 最小鉴权日志查询](design/class-structured-audit.png)

[structured SVG](design/class-structured-audit.svg)

DDD：`DddAuditLogService`，领域仓储/模型及策略边界如下。

![DDD 最小鉴权日志查询](design/class-ddd-audit.png)

[DDD SVG](design/class-ddd-audit.svg)

#### 新项目组织账号导入（importing）

structured：`StructuredImportService`，直接依赖`ImportSourceJpaRepository`及`SourceWorkbookReader`。

![structured 新项目组织账号导入](design/class-structured-importing.png)

[structured SVG](design/class-structured-importing.svg)

DDD：`DddImportService`，领域仓储/模型及策略边界如下。

![DDD 新项目组织账号导入](design/class-ddd-importing.png)

[DDD SVG](design/class-ddd-importing.svg)

#### 首次批量授权（bootstrap）

structured：`StructuredInitialAuthorizationService`，直接依赖`RoleJpaRepository`及`RoleBootstrapPlanner`。

![structured 首次批量授权](design/class-structured-bootstrap.png)

[structured SVG](design/class-structured-bootstrap.svg)

DDD：`DddInitialAuthorizationService`，领域仓储/模型及策略边界如下。

![DDD 首次批量授权](design/class-ddd-bootstrap.png)

[DDD SVG](design/class-ddd-bootstrap.svg)

#### 完整维护者保护（maintenance）

structured：`StructuredMaintenanceGuard`，直接依赖`UserJpaRepository`及`StructuredEffectivePermissionService`。

![structured 完整维护者保护](design/class-structured-maintenance.png)

[structured SVG](design/class-structured-maintenance.svg)

DDD：`DddMaintenanceGuard`，领域仓储/模型及策略边界如下。

![DDD 完整维护者保护](design/class-ddd-maintenance.png)

[DDD SVG](design/class-ddd-maintenance.svg)

#### API资源启停（api-resource）

structured：`StructuredResourceService`，直接依赖`ApiResourceJpaRepository`及`StructuredGlobalManagementAccess`。

![structured API资源启停](design/class-structured-api-resource.png)

[structured SVG](design/class-structured-api-resource.svg)

DDD：`DddResourceService`，领域仓储/模型及策略边界如下。

![DDD API资源启停](design/class-ddd-api-resource.png)

[DDD SVG](design/class-ddd-api-resource.svg)

#### 应用目录与生命周期（systems）

structured：`StructuredResourceService`，直接依赖`ApplicationSystemJpaRepository`及`ManagedApplications`。

![structured 已登记应用目录](design/class-structured-systems.png)

[structured SVG](design/class-structured-systems.svg)

DDD：`DddResourceService`，领域仓储/模型及策略边界如下。

![DDD 已登记应用目录](design/class-ddd-systems.png)

[DDD SVG](design/class-ddd-systems.svg)

#### 逐请求有效授权（authorization）

structured：`StructuredEffectivePermissionService`，直接依赖`ApiResourceJpaRepository`及`ManagedApplications`。

![structured 逐请求有效授权](design/class-structured-authorization.png)

[structured SVG](design/class-structured-authorization.svg)

DDD：`DddAuthorizationService`，领域仓储/模型及策略边界如下。

![DDD 逐请求有效授权](design/class-ddd-authorization.png)

[DDD SVG](design/class-ddd-authorization.svg)

#### 实际API与共同根门禁（management-access）

structured：`StructuredGlobalManagementAccess`，直接依赖`StructuredEffectivePermissionService`及`StructuredDepartmentScopeService`。

![structured 实际API与共同根门禁](design/class-structured-management-access.png)

[structured SVG](design/class-structured-management-access.svg)

DDD：`DddManagementAccess`，领域仓储/模型及策略边界如下。

![DDD 实际API与共同根门禁](design/class-ddd-management-access.png)

[DDD SVG](design/class-ddd-management-access.svg)

#### 通用应用身份（application-identity）

![structured通用身份](design/class-structured-application-identity.png)

[structured SVG](design/class-structured-application-identity.svg)

![DDD通用身份](design/class-ddd-application-identity.png)

[DDD SVG](design/class-ddd-application-identity.svg)

两套 Service 均实现 `ApplicationIdentityUseCase`。Structured 读取器从适用角色和 JPA 仓储核对直接权限，DDD 读取器从领域仓储装配授权事实并由 `ApplicationAuthorizationPolicy` 筛选。同一读事务读取授权版本，先校验授权再使用响应投影缓存。

#### 应用配置（onboarding）

![structured接入配置](design/class-structured-onboarding.png)

[structured SVG](design/class-structured-onboarding.svg)

![DDD接入配置](design/class-ddd-onboarding.png)

[DDD SVG](design/class-ddd-onboarding.svg)

#### 角色继承（role-hierarchy）

Structured 直接从 JPA 管理的角色集合读取配置。DDD 将关系和角色事实还原为不可变 RoleHierarchy，应用服务负责取数、锁后复核与提交。运行授权先读取父边 ID，再批量装配已授角色能到达的角色。候选分页前用反向边一次传播超出计划权限子集的编号，保持数据库总数和页内结果一致。

![Structured 角色继承类图](design/class-structured-role-hierarchy.png)

[Structured SVG](design/class-structured-role-hierarchy.svg)

![DDD 角色继承类图](design/class-ddd-role-hierarchy.png)

[DDD SVG](design/class-ddd-role-hierarchy.svg)

#### RBAC2 授权约束（role-constraints）

规则维护使用共享 HTTP 入口。Structured 用 JPA 仓储保存规则，读取当前关联并执行独立处理器。DDD 通过领域仓储读取 `ConstraintRule`，从事实网关取得原始关系并构造 `ConstraintMemberships`，领域类型执行规则。已注册规则集合为空时，两套实现都跳过关系闭包读取。

![Structured 授权约束类图](design/class-structured-role-constraints.png)

[Structured SVG](design/class-structured-role-constraints.svg)

![DDD 授权约束类图](design/class-ddd-role-constraints.png)

[DDD SVG](design/class-ddd-role-constraints.svg)

### 17.3 差异顺序图

55 个 HTTP 操作、2 类离线入口和横切支撑涉及 31 组差异，Structured 和 DDD 各一张，共 62 张。新增员工和有效权限详情分别追溯到各自的数据读取与写入差异。重复使用同一实现模式的接口共用一组差异图，对应关系见17.4。

共同HTTP绑定/校验、Controller、DTO/VO映射、JWT签发/解析、AOP、技术日志、根锁取得、锁后重鉴权、最终保护调用、保存后的提交/回滚不画。普通保存本身不再作为两套差异重复展示；ImportBatch/Publication是领域批次边界，属于真实接口差异。`maintenance`组只画完整维护者资格算法，不重复最终保护/锁的共同编排。

每图从所列实际方法的差异片段切入；片段名称不是新增方法。同步调用编号，赋值消息不重复画普通回复；每次调用各有短执行条，静态类标MetaClass。循环与条件框只包含实际分支。共用拒绝码和事务失败路径在第9—10章、API契约规定，不因成功片段省略而消失。

#### 有效API计算（authorization）

structured直接查询有效API链；DDD读取AuthorizationFacts并调用AuthorizationPolicy。

源码：`service/structured/security/StructuredEffectivePermissionService.java`的`routes`；DDD：`DddAuthorizationService.routes`。

![structured 有效API计算差异](design/sequence-authorization-structured.png)

[structured SVG](design/sequence-authorization-structured.svg)

![DDD 有效API计算差异](design/sequence-authorization-ddd.png)

[DDD SVG](design/sequence-authorization-ddd.svg)

#### 人员角色整体替换（personnel）

锁后仅校验角色差集：structured在Service操作Entity关联，DDD 由 UserRoleAssignment 核验新增和撤销，只有整组变更合法才返回新 User。

源码：`service/structured/user/StructuredUserManagementService.java`的`replaceRoles`；DDD：`DddUserManagementService.replaceRoles`。

![structured 人员角色整体替换差异](design/sequence-personnel-structured.png)

[structured SVG](design/sequence-personnel-structured.svg)

![DDD 人员角色整体替换差异](design/sequence-personnel-ddd.png)

[DDD SVG](design/sequence-personnel-ddd.svg)

#### 角色权限整体替换（role-permissions）

Structured 先校验完整选择，再对托管 RoleEntity 的权限集合调用 `replacePermissions`。方法原地清空并加入已校验的权限，Hibernate 根据事务内的集合快照同步关联。DDD 由 `Role.replacePermissions` 核对实际 ID、应用登记和权限启用条件，再把新 Role 交给仓储。两套实现均在根锁后复核、在提交前执行最后维护者检查。

源码：`service/structured/role/StructuredRoleService.java`的`replacePermissions`；DDD：`DddRoleService.replacePermissions`。

![structured 角色权限整体替换差异](design/sequence-role-permissions-structured.png)

[structured SVG](design/sequence-role-permissions-structured.svg)

![DDD 角色权限整体替换差异](design/sequence-role-permissions-ddd.png)

[DDD SVG](design/sequence-role-permissions-ddd.svg)

#### 权限树修改（permission-tree）

Structured 调用实体的树操作。DDD 由 `Permission.reviseNode` 依据当前应用的 `PermissionTree` 校验类型、父节点和环后生成新权限，仅启停时调用 `changeAvailability`。

源码：`service/structured/resource/StructuredResourceService.java`的`patchPermission`；DDD：`DddResourceService.patchPermission`。

![structured 权限树修改差异](design/sequence-permission-tree-structured.png)

[structured SVG](design/sequence-permission-tree-structured.svg)

![DDD 权限树修改差异](design/sequence-permission-tree-ddd.png)

[DDD SVG](design/sequence-permission-tree-ddd.svg)

#### 新增合法下级部门（department-create）

Structured 的 Service 校验类型和同名后设置实体父节点。DDD 由 `DepartmentMaintenance.createChild` 依据当前操作者和组织事实决定能否创建下级。

源码：`service/structured/department/StructuredDepartmentService.java`的`create`；DDD：`DddDepartmentService.create`。

![structured 新增合法下级部门差异](design/sequence-department-create-structured.png)

[structured SVG](design/sequence-department-create-structured.svg)

![DDD 新增合法下级部门差异](design/sequence-department-create-ddd.png)

[DDD SVG](design/sequence-department-create-ddd.svg)

#### 人员筛选与分页（user-query）

structured直接count/findAll；DDD构造Users条件，由领域仓储返回DomainPage。角色/API分页复用此访问边界模式，类型在覆盖矩阵列明。

源码：`service/structured/user/StructuredUserQueryService.java`的`list`；DDD：`DddUserQueryService.list`。

![structured 人员筛选与分页差异](design/sequence-user-query-structured.png)

[structured SVG](design/sequence-user-query-structured.svg)

![DDD 人员筛选与分页差异](design/sequence-user-query-ddd.png)

[DDD SVG](design/sequence-user-query-ddd.svg)

#### 新增员工（user-create）

Structured 在 JPA 实体中组装员工和所属部门，调用 JPA 仓储保存。DDD 构造领域员工，通过领域仓储创建。两策略共享的输入校验和响应转换保留在 HTTP 边界。

![Structured 新增员工差异](design/sequence-user-create-structured.png)

[Structured SVG](design/sequence-user-create-structured.svg)

![DDD 新增员工差异](design/sequence-user-create-ddd.png)

[DDD SVG](design/sequence-user-create-ddd.svg)

#### 本人与人员有效权限（effective-permission-view）

Structured 直接读取 JPA 权限来源及关联应用。DDD 根据领域授权事实计算来源和有效状态。本人读取校验当前会话，人员详情按独立读取权查询全组织。

![Structured 有效权限读取差异](design/sequence-effective-permission-view-structured.png)

[Structured SVG](design/sequence-effective-permission-view-structured.svg)

![DDD 有效权限读取差异](design/sequence-effective-permission-view-ddd.png)

[DDD SVG](design/sequence-effective-permission-view-ddd.svg)

#### 凭据匹配与账号有效性（credentials）

structured的Service检查匹配数和enabled；DDD由AuthenticationPolicy筛选领域User。共同口令校验与JWT签发不画。

源码：`service/structured/auth/StructuredAuthenticationService.java`的`verify`；DDD：`DddAuthenticationService.verify`。

![structured 凭据匹配与账号有效性差异](design/sequence-credentials-structured.png)

[structured SVG](design/sequence-credentials-structured.svg)

![DDD 凭据匹配与账号有效性差异](design/sequence-credentials-ddd.png)

[DDD SVG](design/sequence-credentials-ddd.svg)

#### 组织子树范围（organization-scope）

structured由递归SQL取得管理子树；DDD用OrganizationPolicy从组织事实计算范围。人员写入标记、可授候选和实际管理写复用该规则。

源码：`service/structured/security/StructuredDepartmentScopeService.java`的`allowedIds`；DDD：`DddScope.filter`。

![structured 组织子树范围差异](design/sequence-organization-scope-structured.png)

[structured SVG](design/sequence-organization-scope-structured.svg)

![DDD 组织子树范围差异](design/sequence-organization-scope-ddd.png)

[DDD SVG](design/sequence-organization-scope-ddd.svg)

#### 可信共同根判断（global-scope）

structured比较来源根、父级及SQL覆盖数；DDD由OrganizationPolicy.global判断可信共同根。实际API门禁沿authorization复用。

源码：`service/structured/security/StructuredDepartmentScopeService.java`的`isGlobal`；DDD：`DddManagementAccess.require`。

![structured 可信共同根判断差异](design/sequence-global-scope-structured.png)

[structured SVG](design/sequence-global-scope-structured.svg)

![DDD 可信共同根判断差异](design/sequence-global-scope-ddd.png)

[DDD SVG](design/sequence-global-scope-ddd.svg)

#### 候选角色的数据库筛选（assignable-roles）

structured构造JPA Specification并分别计数/分页；DDD将完整AssignableRoleCriteria交给AuthorizationRepository。

源码：`service/structured/user/StructuredUserManagementService.java`的`assignableRoles`；DDD：`DddUserManagementService.assignableRoles`。

![structured 候选角色的数据库筛选差异](design/sequence-assignable-roles-structured.png)

[structured SVG](design/sequence-assignable-roles-structured.svg)

![DDD 候选角色的数据库筛选差异](design/sequence-assignable-roles-ddd.png)

[DDD SVG](design/sequence-assignable-roles-ddd.svg)

#### 人员停用的状态修改（user-disable）

structured修改受管Entity.enabled；DDD调用User.disable返回新领域对象。目标保护分别位于辅助Service和领域策略。

源码：`service/structured/user/StructuredUserManagementService.java`的`disable`；DDD：`DddUserManagementService.disable`。

![structured 人员停用的状态修改差异](design/sequence-user-disable-structured.png)

[structured SVG](design/sequence-user-disable-structured.svg)

![DDD 人员停用的状态修改差异](design/sequence-user-disable-ddd.png)

[DDD SVG](design/sequence-user-disable-ddd.svg)

#### 人员调动的双范围与归属（user-transfer）

Structured 校验范围后在 Service 筛掉失效角色并调用 `moveTo`。DDD 的应用服务加载双范围所需事实，`User.transfer` 一次生成保留两端适用角色的新 User。差异图省略共同写事务和提交流程。

源码：`service/structured/user/StructuredUserManagementService.java`的`move`；DDD：`DddUserManagementService.move`。

![structured 人员调动的双范围与归属差异](design/sequence-user-transfer-structured.png)

[structured SVG](design/sequence-user-transfer-structured.svg)

![DDD 人员调动的双范围与归属差异](design/sequence-user-transfer-ddd.png)

[DDD SVG](design/sequence-user-transfer-ddd.svg)

#### 空权限角色创建（role-create）

structured检查编码后创建空权限RoleEntity；DDD调用Role.custom，持久化适配器兜底编码唯一性。

源码：`service/structured/role/StructuredRoleService.java`的`create`；DDD：`DddRoleService.create`。

![structured 空权限角色创建差异](design/sequence-role-create-structured.png)

[structured SVG](design/sequence-role-create-structured.svg)

![DDD 空权限角色创建差异](design/sequence-role-create-ddd.png)

[DDD SVG](design/sequence-role-create-ddd.svg)

#### 角色名称与状态修改（role-update）

structured通过CloneFactory原地更新Entity；DDD调用Role.revise。说明框标明本地赋值，不展开共用映射器技术链。

源码：`service/structured/role/StructuredRoleService.java`的`patch`；DDD：`DddRoleService.patch`。

![structured 角色名称与状态修改差异](design/sequence-role-update-structured.png)

[structured SVG](design/sequence-role-update-structured.svg)

![DDD 角色名称与状态修改差异](design/sequence-role-update-ddd.png)

[DDD SVG](design/sequence-role-update-ddd.svg)

#### API启停的状态修改（api-availability）

structured原地更新ApiResourceEntity；DDD调用ApiResource.changeAvailability生成新值。

源码：`service/structured/resource/StructuredResourceService.java`的`patchApi`；DDD：`DddResourceService.patchApi`。

![structured API启停的状态修改差异](design/sequence-api-availability-structured.png)

[structured SVG](design/sequence-api-availability-structured.svg)

![DDD API启停的状态修改差异](design/sequence-api-availability-ddd.png)

[DDD SVG](design/sequence-api-availability-ddd.svg)

#### 权限与API的同系统映射（permission-mapping）

Structured 在事务脚本内核对 API 数量和应用归属，再逐项更新 `PermissionEntity` 的关系差集。DDD 把已装载的 API 和完整请求 ID 集合交给 `Permission.replaceApis`，由权限对象核对应用归属和选择的完整性。应用服务通过 `PermissionRepository.saveMapping` 保存新权限的关联。

源码：`service/structured/resource/StructuredResourceService.java`的`replaceMapping`；DDD：`DddResourceService.replaceMapping`。

![structured 权限与API的同系统映射差异](design/sequence-permission-mapping-structured.png)

[structured SVG](design/sequence-permission-mapping-structured.svg)

![DDD 权限与API的同系统映射差异](design/sequence-permission-mapping-ddd.png)

[DDD SVG](design/sequence-permission-mapping-ddd.svg)

#### 部门改名与唯一性（department-rename）

Structured 的 Service 判同父重名后修改实体。DDD 的 `DepartmentMaintenance.rename` 根据操作者和同父节点事实生成改名结果。

源码：`service/structured/department/StructuredDepartmentService.java`的`rename`；DDD：`DddDepartmentService.rename`。

![structured 部门改名与唯一性差异](design/sequence-department-rename-structured.png)

[structured SVG](design/sequence-department-rename-structured.svg)

![DDD 部门改名与唯一性差异](design/sequence-department-rename-ddd.png)

[DDD SVG](design/sequence-department-rename-ddd.svg)

#### 部门空节点与可信根保护（department-delete）

Structured 分别查询人员、下级和角色占用并设置墓碑。DDD 把仓储的占用事实交给 `DepartmentMaintenance.remove`，校验可信根、目标范围和占用后生成墓碑。

源码：`service/structured/department/StructuredDepartmentService.java`的`delete`；DDD：`DddDepartmentService.delete`。

![structured 部门空节点与可信根保护差异](design/sequence-department-delete-structured.png)

[structured SVG](design/sequence-department-delete-structured.svg)

![DDD 部门空节点与可信根保护差异](design/sequence-department-delete-ddd.png)

[DDD SVG](design/sequence-department-delete-ddd.svg)

#### 组织树及人数投影（department-view）

Structured 在部门 Service 计数、排序和递归组树。DDD 由 DddDepartmentView 装配投影，维护标记使用与写操作相同的 DepartmentMaintenance。

源码：`service/structured/department/StructuredDepartmentService.java`的`project`；DDD：`DddDepartmentService.list`。

![structured 组织树及人数投影差异](design/sequence-department-view-structured.png)

[structured SVG](design/sequence-department-view-structured.svg)

![DDD 组织树及人数投影差异](design/sequence-department-view-ddd.png)

[DDD SVG](design/sequence-department-view-ddd.svg)

#### 总览统计的协作边界（overview）

Structured 调用部门 list 并按全公司部门编号统计启用人数。DDD 从可信根构造全组织视图及统计。

源码：`service/structured/department/StructuredOverviewService.java`的`overview`；DDD：`DddOverviewService.overview`。

![structured 总览统计的协作边界差异](design/sequence-overview-structured.png)

[structured SVG](design/sequence-overview-structured.svg)

![DDD 总览统计的协作边界差异](design/sequence-overview-ddd.png)

[DDD SVG](design/sequence-overview-ddd.svg)

#### 完整维护者判定（maintenance）

只比较完整维护者规则的实现位置：structured遍历根用户并检查级别/K；DDD由MaintenancePolicy判断单人的授权事实。根锁及最终保护调用顺序不画。

源码：`service/structured/security/StructuredMaintenanceGuard.java`的`retainOne`；DDD：`DddMaintenanceGuard.retainOne`。

![structured 完整维护者判定差异](design/sequence-maintenance-structured.png)

[structured SVG](design/sequence-maintenance-structured.svg)

![DDD 完整维护者判定差异](design/sequence-maintenance-ddd.png)

[DDD SVG](design/sequence-maintenance-ddd.svg)

#### 来源核对与导入批次（importing）

structured核对来源、逐项创建Entity；DDD由ImportPolicy产出ImportBatch并交领域仓储。已有来源与首次导入分支明确区分。

源码：`service/structured/importing/StructuredImportService.java`的`importDirectory`；DDD：`DddImportService.importDirectory`。

![structured 来源核对与导入批次差异](design/sequence-importing-structured.png)

[structured SVG](design/sequence-importing-structured.svg)

![DDD 来源核对与导入批次差异](design/sequence-importing-ddd.png)

[DDD SVG](design/sequence-importing-ddd.svg)

#### 首次授权规划与发布（bootstrap）

structured的规划器/Service直接核来源、账号与目录；DDD由InitialAuthorizationPolicy规划/校验并发布领域Publication。重复回执和共同根锁不展开。

源码：`service/structured/bootstrap/StructuredInitialAuthorizationService.java`的`initialize`；DDD：`DddInitialAuthorizationService.initialize`。

![structured 首次授权规划与发布差异](design/sequence-bootstrap-structured.png)

[structured SVG](design/sequence-bootstrap-structured.svg)

![DDD 首次授权规划与发布差异](design/sequence-bootstrap-ddd.png)

[DDD SVG](design/sequence-bootstrap-ddd.svg)

#### 通用应用角色与短码投影（application-projection）

Structured 读取器从适用角色读取直接权限并检查可导出性，DDD 读取器由 `ApplicationAuthorizationPolicy` 计算导出集合。共同的入口鉴权、版本读取和投影缓存省略。

源码见 `StructuredApplicationViewReader.requireAccess` 和 `DddApplicationViewReader.requireAccess`。

![structured 通用应用角色与短码投影差异](design/sequence-application-projection-structured.png)

[structured SVG](design/sequence-application-projection-structured.svg)

![DDD 通用应用角色与短码投影差异](design/sequence-application-projection-ddd.png)

[DDD SVG](design/sequence-application-projection-ddd.svg)

#### 应用资料与生命周期（application-lifecycle）

structured直接维护ApplicationSystemEntity，DDD调用ApplicationSystem.revise返回新领域值。外部应用新增为enabled=false、PENDING。启用时校验已保存配置并同时写入enabled=true、CONNECTED，停用时同步写入enabled=false、PENDING。共同的HTTP校验、根锁、锁后鉴权、提交及维护者保护不重复绘图；分页复用user-query模式。

![structured 应用生命周期差异](design/sequence-application-lifecycle-structured.png)

![DDD 应用生命周期差异](design/sequence-application-lifecycle-ddd.png)

#### 应用配置校验与保存（onboarding-publication）

同一个 `POST /api/systems/{id}/onboarding/complete` 进入两套保存用例。Structured 在事务脚本中校验树、映射、角色子集和受控操作的放行条件，由 `persist` 差量保存实体关联。DDD 由 `ApplicationOnboarding.configure` 校验完整配置并返回新的配置值，经 `OnboardingRepository` 持久化。`activate=false` 保存配置并保留状态，`activate=true` 在同一事务内校验启用条件和新配置后启用应用。两条链的请求、状态及拒绝回读见[双策略 API 对照与演示](#20-双策略-api-对照与演示)。

![Structured应用配置保存差异](design/sequence-onboarding-publication-structured.png)

[structured SVG](design/sequence-onboarding-publication-structured.svg)

![DDD应用配置保存差异](design/sequence-onboarding-publication-ddd.png)

[DDD SVG](design/sequence-onboarding-publication-ddd.svg)

#### 查询直接父角色与祖先（role-hierarchy-read）

Structured 从托管实体读取直接父角色并遍历。DDD 从领域仓储取图后调用 RoleHierarchy 的直接关系和可达查询。

![Structured 查询角色继承差异](design/sequence-role-hierarchy-read-structured.png)

[Structured SVG](design/sequence-role-hierarchy-read-structured.svg)

![DDD 查询角色继承差异](design/sequence-role-hierarchy-read-ddd.png)

[DDD SVG](design/sequence-role-hierarchy-read-ddd.svg)

#### 整体替换父角色并防环（role-hierarchy-write）

Structured 在事务脚本中检查每个待加入的父角色能否回到目标，再更新托管集合。DDD 由 RoleHierarchy 决定是否产生合法的 ParentChange，随后调用领域仓储。共同的 HTTP 校验、根锁、继承写资格及最后维护者保护见第 9 章。

![Structured 替换父角色差异](design/sequence-role-hierarchy-write-structured.png)

[Structured SVG](design/sequence-role-hierarchy-write-structured.svg)

![DDD 替换父角色差异](design/sequence-role-hierarchy-write-ddd.png)

[DDD SVG](design/sequence-role-hierarchy-write-ddd.svg)

#### 校验当前授权约束（role-constraints-validation）

变更操作在共同根锁内保存当前候选状态，最后维护者检查后执行规则校验。正常结果随事务提交，冲突回滚。图中仅比较 Structured 的投影与处理器和 DDD 的聚合与领域判定。

![Structured 校验授权约束差异](design/sequence-role-constraints-validation-structured.png)

[Structured SVG](design/sequence-role-constraints-validation-structured.svg)

![DDD 校验授权约束差异](design/sequence-role-constraints-validation-ddd.png)

[DDD SVG](design/sequence-role-constraints-validation-ddd.svg)

### 17.4 覆盖与省略矩阵

每个操作均有明确结论。“共同流程”表示两套语义和协作相同；纯类型/结果装配差异由类图说明，不制造仅换类名的顺序图。

<!-- GENERATED: backend-coverage -->
| HTTP操作 | 用例方法 | 差异图或省略理由 | 核对结论 |
| --- | --- | --- | --- |
| `POST /api/auth/login` | `AuthenticationUseCase.login` | credentials / authorization / global-scope | 两类实现独立校验账号和管理准入；JWT签发共用。 |
| `POST /api/auth/logout` | `AuthenticationUseCase.logout` | 共同流程，不画 | 两套均调用IdentityTokenStore.revoke；幂等管理退出完全相同。 |
| `GET /api/me` | `AuthenticationUseCase.me` | credentials / authorization / global-scope | 账号读取和有效能力按上述差异复用；DTO/Result装配相同，不再画。 |
| `GET /api/me/permissions` | `AuthenticationUseCase.myPermissions` | effective-permission-view | 检查当前本人登录资格，随后按应用组织直接有效权限、关联应用与已授角色。 |
| `GET /api/departments/tree` | `UserQueryUseCase.tree` | department-view | 两策略按可信组织根投影完整目录；标记依当前操作者管理范围和实际API。 |
| `GET /api/users` | `UserQueryUseCase.list` | organization-scope / user-query | 按所选部门筛选全组织目录；UserJpaRepository.count/findAll 对 UserRepository.search(Users)。管理子树用于计算writable；初始化来源管理员在数据库分页前置顶。 |
| `POST /api/users` | `UserManagementUseCase.create` | organization-scope / user-create | 锁后校验实际写权限、部门范围与标识唯一性，口令仅哈希；两策略分别构造实体与领域用户。 |
| `GET /api/users/{id}/roles` | `UserManagementUseCase.roles` | personnel / assignable-roles | 获准读取全组织人员当前角色；lockedRoleIds保留各自的目标保护和授予资格判断。 |
| `GET /api/users/{id}/permissions` | `UserQueryUseCase.effectivePermissions` | effective-permission-view | 具独立详情读取能力时可查询全组织员工，按应用返回并集与独立状态。 |
| `PUT /api/users/{id}/roles` | `UserManagementUseCase.replaceRoles` | personnel | 只检查新增/删除角色，保留无权改变的现有项。 |
| `GET /api/users/{id}/assignable-roles` | `UserManagementUseCase.assignableRoles` | organization-scope / assignable-roles | 完整权限子集、有效级别、自定义资格及范围均在分页前过滤。 |
| `PATCH /api/users/{id}/status` | `UserManagementUseCase.disable` | user-disable | 目标保护后实体修改与领域行为不同，原JWT停用即时拒绝相同。 |
| `PUT /api/users/{id}/department` | `UserManagementUseCase.move` | user-transfer | 原部门和目标部门的双范围及不可变归属修改。 |
| `GET /api/roles` | `RoleUseCase.list` | user-query（分页模式复用） | 全组织角色可按目标部门的可用与未配置关系分别筛选，在数据库计数。 |
| `POST /api/roles` | `RoleUseCase.create` | role-create | 空权限角色构造及唯一约束翻译边界。 |
| `PATCH /api/roles/{id}` | `RoleUseCase.patch` | role-update | 字段原地拷贝对领域Role.revise。 |
| `GET /api/roles/{id}/permissions` | `RoleUseCase.selected` | 共同集合读取，不画 | 实际API读取权核实后查询指定角色的已选完整集合。仓储差异见角色类图。 |
| `PUT /api/roles/{id}/permissions` | `RoleUseCase.replacePermissions` | role-permissions | 直接权限完整集合替换，不按API子集误判。 |
| `GET /api/roles/{id}/parents` | `RoleHierarchyUseCase.parents` | role-hierarchy-read | 独立实际读取权，返回直接父角色和去重的配置祖先，保留停用项。 |
| `PUT /api/roles/{id}/parents` | `RoleHierarchyUseCase.replaceParents` | role-hierarchy-write | 可信根有效五级在锁后读图并拒绝环。失败保留原边与最后维护者。 |
| `GET /api/systems` | `ResourceUseCase.systems` | 共同目录读取，不画 | 均按已登记应用及状态读取；ApplicationSystemJpaRepository对领域ApplicationSystemRepository，静态边界见systems类图。 |
| `GET /api/permissions/tree` | `ResourceUseCase.tree` | 共同只读投影，不画 | 按系统读取并转换权限树；PermissionJpaRepository对领域PermissionRepository，静态边界见resource类图。 |
| `GET /api/api-resources` | `ResourceUseCase.apis` | user-query（分页模式复用） | ApiResourceJpaRepository.count/findAll 对 ApiResourceRepository.search(Apis)；同一范围先筛后分页模式。 |
| `PATCH /api/permissions/{id}` | `ResourceUseCase.patchPermission` | permission-tree | 父级显式null、类型及循环/同系统不变量。 |
| `PATCH /api/api-resources/{id}` | `ResourceUseCase.patchApi` | api-availability | API启停的实体状态对不可变领域值。 |
| `GET /api/permissions/{id}/apis` | `ResourceUseCase.mapping` | 共同集合读取，不画 | 读取完整映射、包含停用项并排序；不重复画与getRolePermissions相同的关联读取模式。 |
| `PUT /api/permissions/{id}/apis` | `ResourceUseCase.replaceMapping` | permission-mapping | 差集关联对完整同系统映射领域策略。 |
| `GET /api/authorization-logs` | `AuditLogUseCase.list` | global-scope / authorization | 日志准入复用；两套都调用同一AuditQueryGateway，游标/快照/脱敏流程相同，不画双份。 |
| `GET /api/authorization-logs/{id}` | `AuditLogUseCase.detail` | audit（类图） | 独立操作授权和可信根检查；MongoDB 详情适配由各策略共用。 |
| `GET /api/departments` | `DepartmentUseCase.list` | department-view | 与人员部门树采用相同全组织投影，管理操作标记继续单独计算。 |
| `POST /api/departments` | `DepartmentUseCase.create` | department-create | 合法父子类型、同父重名及构造。 |
| `PATCH /api/departments/{id}` | `DepartmentUseCase.rename` | department-rename / department-role-policy（类图） | 同一路由按补丁字段分派改名或配置，配置由两套 DepartmentRoleUseCase 实现。 |
| `DELETE /api/departments/{id}` | `DepartmentUseCase.delete` | department-delete | 可信根和空节点保护后软删除。 |
| `GET /api/overview` | `OverviewUseCase.overview` | overview / department-view | 同一全组织快照聚合人数和直接下级分布；两策略投影边界不同。 |
| `POST /auth/login` | `ApplicationIdentityUseCase.login` | credentials / application-projection | 登记应用检查及JWT签发相同；只画账号和有效投影差异。 |
| `GET /auth/me` | `ApplicationIdentityUseCase.current` | application-projection | 逐请求重算本应用角色/短码/API事实。 |
| `GET /auth/permissions/{permission}` | `ApplicationIdentityUseCase.allowed` | application-projection | current后contains(code)完全相同，不增加重复顺序图。 |
| `GET /auth/users/{userId}` | `ApplicationIdentityUseCase.user` | application-projection | 实际查人API映射门禁复用投影；按ID读取与最小3字段响应相同，JPA/领域仓储边界见类图。 |
| `POST /auth/logout` | `ApplicationIdentityUseCase.logout` | 共同流程，不画 | 受众核对及当前会话撤销完全相同，不绘制两张JWT退出图。 |
| `GET /auth/departments` | `ApplicationIdentityUseCase.departments` | application-projection | 实际API门禁复用身份投影；可信组织根读取依赖见身份类图，目录投影和计数分页共用IdentityDirectoryGateway。 |
| `GET /auth/departments/{departmentId}/users` | `ApplicationIdentityUseCase.departmentUsers` | application-projection | 实际API门禁复用身份投影；指定有效部门的直属人员查询与五字段投影共用IdentityDirectoryGateway。 |
| `GET /auth/api-permissions` | `ApplicationIdentityUseCase.apiPermissions` | application-projection | 复用当前受众的有效投影。Structured 筛选短码，DDD 由 ApplicationAuthorities 取交集。 |
| `GET /auth/api-permissions/{operationId}` | `ApplicationIdentityUseCase.apiAllowed` | application-projection | 先判断登记短码，其他操作由当前应用目录按角色条件和实际映射判断。 |
| `POST /api/systems` | `ResourceUseCase.createSystem` | application-lifecycle | Entity字段修改与不可变ApplicationSystem.revise；新增构造和逻辑移除使用同一生命周期边界，公共事务不重复画。 |
| `PATCH /api/systems/{id}` | `ResourceUseCase.patchSystem` | application-lifecycle | Structured以事务脚本校验保存的配置后更新实体；DDD以配置聚合生成启用态并保存领域值。 |
| `DELETE /api/systems/{id}` | `ResourceUseCase.removeSystem` | application-lifecycle | Entity字段修改与不可变ApplicationSystem.revise；新增构造和逻辑移除使用同一生命周期边界，公共事务不重复画。 |
| `GET /api/systems/page` | `ResourceUseCase.searchSystems` | user-query（分页模式复用） | 同快照筛选分页的技术/领域边界，复用分页模式。 |
| `GET /api/systems/{id}/onboarding` | `OnboardingUseCase.snapshot` | 应用配置类图 | Structured从JPA读取配置，DDD从领域仓储读取聚合。指纹算法共用。 |
| `POST /api/systems/{id}/onboarding/import` | `OnboardingUseCase.preview` | 应用配置类图与共用解析 | 两策略各自读取应用事实，OpenAPI解析为共用技术。 |
| `POST /api/systems/{id}/onboarding/check` | `OnboardingUseCase.check` | onboarding-publication（复用校验差异） | Structured由事务脚本校验开放条件，DDD由聚合problems校验。真实HTTP诊断共用。 |
| `POST /api/systems/{id}/onboarding/complete` | `OnboardingUseCase.save` | onboarding-publication | Structured校验后差量写入JPA。DDD经configure产生新领域值并交领域仓储保存。兼容的complete进入同一写流程。 |
| `GET /api/role-constraints` | `RoleConstraintUseCase.list` | 共同分页读取 | 分页、输入、授权及类型目录相同，规则模型差异见类图 |
| `POST /api/role-constraints` | `RoleConstraintUseCase.save` | role-constraints-validation | 共同锁内保存，结构化投影和领域规则差异 |
| `PUT /api/role-constraints/{id}` | `RoleConstraintUseCase.save` | role-constraints-validation | 同一规则替换后校验完整配置 |
| `DELETE /api/role-constraints/{id}` | `RoleConstraintUseCase.remove` | role-constraints-validation | 移除后复用保护，保留实际关联 |
<!-- END: backend-coverage -->

| 非HTTP入口/支撑 | 对应差异 | 共同部分 |
| --- | --- | --- |
| ImportUseCase.importDirectory | importing；来源校验与领域批次 | Excel读取、BCrypt口令编码及整批事务 |
| AuthorizationBootstrapUseCase.preview/initialize | bootstrap；规划、账号/来源核验及Publication | 只读预览、已有回执不重置、锁和K调用 |
| ManagementAccessUseCase/ManagementAuthorization | global-scope / authorization | 同一服务端实际方法/模板门禁 |
| MaintenanceProtection | maintenance（资格算法） | 根锁、锁后重鉴权、最终保护的顺序 |
| JWT、AuditQueryGateway、IdentityDirectoryGateway、ApiOperationCatalog | 共用技术实现，不画双份 | 签名、单会话撤销、快照、目录SQL与操作配置 |

生成数据、源码锚点和重绘命令见[图件说明](design/README.md)。

## 18. 通用应用身份与课程本地接入

RBAC负责通用应用、角色、权限、API资源与身份协议。`ApplicationIdentityController`适配9项外部协议；shared port不承载实现，structured直接使用JPA，DDD从领域仓储装配事实并调用ApplicationAuthorizationPolicy。第17章展示两策略的身份类图和application-projection差异。

管理端`/api/auth/login`与外部`/auth/login`统一经`JwtIdentityStore`和`JwtIdentityCodec`签发HS256 JWT，只有sub/aud/iss/iat/exp/jti，没有角色权限快照。管理aud固定rbac；外部aud为单个已登记启用应用。两种入口保持原字段token/accessToken及响应包装，均通过Authorization: Bearer携带；相同格式不能越过受众或管理准入。

JWT签名、issuer及时间由标准JOSE/Nimbus校验，编解码器继续核对主体、单受众及jti/iat/exp必填声明。框架类型转换不能将原始载荷缺失的iat补成有效身份事实，缺声明的签名令牌仍须拒绝。进程内会话索引用于单会话即时退出，重启后旧会话失效；固定签名秘密也不代表已支持多实例共享会话。IDENTITY_JWT_SECRET可配置至少256位Base64密钥，未配置每进程随机；IDENTITY_JWT_ISSUER配置issuer，两者同时用于两类JWT，APP_IDENTITY_ENABLED只控制外部9项端点，不控制管理JWT。

角色、账号启停、权限及部门范围逐请求读取。API类型短码须有实际映射且全部映射同应用启用；通用/auth/me返回subject、roles、permissions、system、permissionApis。角色可跨应用拥有权限，Permission与ApiResource映射必须同应用。

外部目录各自检查当前应用的实际API。省略parentId时从可信组织根展开，显式指定有效父节点时查询直属下级。直属人员目录按指定部门返回5个最小字段。Structured通过StructuredDepartmentScopeService读取可信根，DDD通过OrganizationRepository读取同一来源；两个目录的IdentityDirectoryGateway在同一数据库快照按page从1、pageSize默认20最多100进行筛选、计数和分页。operationId由api_operations按应用及操作编码逐请求读取，未知或已移除操作404；独立首次脚本显式导入operations.json，产品启动不覆盖数据库配置；permissionRoles决定全局门禁适用角色，课程对象权限由课程Service判断。

权限查询通过RequestContext.permissionCheck把真假结果交给共享过滤器，生成独立PERMISSION_CHECK事件；四套用例各自计算权限，日志技术不承载业务决策。日志Gateway在已获日志权限的事务内附带登记应用目录，Controller显式映射systems元素。应用筛选目录不扩大 `GET /api/systems` 的准入，事件存储与业务 MySQL 分离。此日志步骤为共享流程，双策略差异顺序图继续省略。

课程 `teacher`、`student`、`course-admin` 角色及路由保存在 `integrations/course` 配置中。独立首次脚本按总公司本部范围分配教师角色并建立本地教师档案，其余员工分配学生角色并建立学生档案。合格根直属五级 RBAC 管理员兼课程管理员。课程先提交绑定，RBAC 再在根锁事务发布通用授权和回执。匹配的历史回执保留后续授权。运行期课程先核对所选本地档案，再调用 RBAC 校验准入。 [课程统一登录](course-integration.md#课程统一登录与工作区)

课程基线为老师原版 `64ef8e8`。教师登录时调用 `GET /auth/api-permissions`，接入层校验全局码与完整路由。独立业务审计两项不在 RBAC 九项身份契约中。来源、入口和限制见[课程接入](course-integration.md)。

## 19. 应用目录和部门角色职责

ApplicationSystem保留Connection技术状态，外部应用启停写入时同步维护enabled和Connection。角色 Role 记录 Type、历史 ownerDepartment、application 和独立的 departmentRules。枚举在领域对象内部归口，传输端口使用对应协议枚举，JPA适配器显式转换。source_json只保存首次配置来源，不参与授权。

StructuredUserManagementService 读取目标任职、关系规则及当前权限，在数据库执行政策和完整子集筛选，整体保存只校验锁后差集。DDD 由 Role.applicable、RoleAssignmentPolicy 表达部门适用性与授予边界，UserRoleAssignment 使用同一份事实计算锁定项并执行实际授撤，JpaAuthorizationRepositoryAdapter 使用明确的目标部门事实筛选。调动只保留原、目标节点均适用的部门角色。空部门墓碑与关系清理一起提交。

角色列表按实际读取权查询全组织，也可分页查询指定部门的允许或待配置角色。StructuredDepartmentRoleService 和 DddDepartmentRoleService 在人员授撤共用的根锁内重验管理员及已有分配。运行期按当前任职过滤角色，按目标应用计算角色编码、权限和 API 路由。DDD 权限与角色编码使用同一份 AuthorizationFacts 的适用角色；按角色触发的 API 门禁基于该投影。

部署首次配置只登记真实课程，原Excel中其余18项系统不进入运行目录；移除其批量初始化入口。新增应用从应用管理登记，停用期间可配置方法、路径模板、operationId和角色授权，保存后可启用。目录按数据库记录读取。课程对象规则由课程系统验证。

### 19.1 应用管理与独立登录

ApplicationController适配分页、新增、PATCH和DELETE，ResourceController原GET /api/systems保持选择器数组。两策略分别实现searchSystems/createSystem/patchSystem/removeSystem。DDD仓储接收SearchCriteria.Systems并返回DomainPage<ApplicationSystem>，structured使用Spring Data Specification。两者分页均使用同一REPEATABLE_READ快照。新登记外部应用初始停用，编码稳定。PATCH启用在共同根锁内复核可信根直属有效五级及实际PATCH资格，并按当前已保存配置校验。两策略各自复用本策略的应用配置校验。停用保留资源和授权关系，接口继续执行完整维护者保护。

管理准入按有效授权链是否覆盖 `POST /api/auth/login` 判断。首次授权将 `rbac.login` 和七个业务菜单作为同级节点。业务菜单显式映射页面基础读取，按钮分别映射独立操作。只授登录的用户进入空工作台。撤回登录资格后，旧 JWT 的管理本人查询也拒绝，退出保持幂等。维护者还须具备 K17、有效五级和可信根资格。树查询在同一快照标记登录与父菜单覆盖的基础读取，角色选权只保存显式选择的 ID。课程对象权限继续由课程系统负责。

外部身份目录使用Spring Data JPA专用投影和同条件计数；JpaIdentityDirectoryGateway不再直接持有EntityManager或拼接动态JPQL。投影属于技术读模型，不把DTO或JPA类型泄漏到领域仓储。装配选择器只扫描所选策略；StructuredImportService没有组件注解，须保留显式导入，不能误认为被重复注册。

## 20. 双策略 API 对照与演示

### 20.1 保存应用配置

`POST /api/systems/{id}/onboarding/complete` 接收从配置快照编辑而来的 `plan`，对应权限短码 `rbac.systems.onboarding.complete`。应用停用时提交 `activate=false`，配置成功落库，应用仍为停用。受控操作需要对应的登记 API。请求启用时还要检查有效的 `LOGIN` 授权，以及已启用的受控 API 是否有有效权限映射，失败返回 `400 ONBOARDING_INVALID`。指纹已过期时返回 `409 ONBOARDING_STALE`，另一个管理员已保存的配置保持原值。

| 观察点 | Structured | DDD |
| --- | --- | --- |
| 当前配置 | `StructuredOnboardingService` 在事务脚本内读取应用及 JPA 资源，重算指纹。 | `DddOnboardingService` 通过 `OnboardingRepository` 装载 `ApplicationOnboarding`，应用服务比较指纹。 |
| 配置规则 | `problems` 执行树、映射和允许选择的角色检查。若请求启用，再校验登录授权及受控操作映射。 | `ApplicationOnboarding.configure` 使用 `problems` 检查同一组业务规则。只有有效配置才能产生新的聚合状态，启用决定同时反映在新 `ApplicationSystem` 中，草稿数据被保存为不可变快照。 |
| 保存结果 | `persist` 直接以实体及关联差量写库，保留原有资源 ID。 | 应用服务把新 `ApplicationOnboarding` 交给 `OnboardingRepository.save`，由 JPA 适配器计算关系差集。 |

在两套策略中执行同一 [R18 HTTP 用例](../backend/src/test/java/com/municipal/rbaccore/r18/R18OnboardingContractTest.java) 和 [R20 HTTP 用例](../backend/src/test/java/com/municipal/rbaccore/r20/R20OnboardingContractTest.java)，对照保存后的 API 记录、登录权限关联和应用状态，验证非法配置及过期指纹返回前后数据一致。界面从「应用管理」打开配置，保存请求由 `Onboarding.vue` 发送 `activate=false`。启用按钮单独调用 `PATCH /api/systems/{id}`，使用已保存的配置。带旧确认字段的兼容请求由 `OnboardingController.complete` 进入同一策略的保存流程。 [应用配置类图](#应用配置onboarding) · [应用配置差异图](#应用配置校验与保存onboarding-publication) · [页面调用](../frontend/src/pages/Onboarding.vue)

`DatabaseApiOperationCatalog` 逐请求读取 `api_operations` 和 `application_profiles`。`ConfiguredApiOperationCatalog` 只用于离线文件校验。`IdentityWebConfiguration` 为 `/auth/*` 限定固定来源及已启用应用入口的精确 Origin。`entryUrl` 用于登记浏览器来源。可选诊断复用各策略的配置校验，由 `LocalIdentityProtocolProbe` 通过 `@HttpExchange` 调用本机协议端点并清理探测会话。

### 20.2 替换权限的 API 映射

`PUT /api/permissions/{id}/apis` 用 `ids` 替换一个权限节点的整个 API 集合。写入和读取分别对应 `rbac.resources.apis.write` 和 `rbac.resources.apis.read`。测试先保留原 API 并加入同应用的另一项，随后重复提交并用 GET 读回映射。在非法场景，请求中的 API ID 不存在或包含其他应用的 API 会得到 `400 INVALID_ARGUMENT`，原关联保持。通过完整维护者保护时，提交空集合可清空映射。若旧库同时存在本应用和跨应用的关联，管理端仍可读回已登记的完整映射，外部短码保持拒绝。显式提交合法全集才会修复旧关联。 [实际权限目录](../backend/src/main/java/com/municipal/rbaccore/service/port/security/RbacCatalog.java)

| 观察点 | Structured | DDD |
| --- | --- | --- |
| 决策位置 | `StructuredResourceService.replaceMapping` 查询 JPA 实体，比较已找到数量与请求数量，并逐个核对应用归属。 | `DddResourceService.replaceMapping` 通过 `ApiResourceRepository` 取得领域值，`Permission.replaceApis` 用权限自身的应用和精确的 ID 集合校验完整替换并产生新状态。 |
| 落库位置 | 对 `PermissionEntity` 执行 `unmapApi` 和 `mapApi`，由 JPA 事务跟踪关系变化。 | 应用服务把新 `Permission` 交给 `PermissionRepository.saveMapping`，JPA 适配器同步关系。新建和替换拒绝跨应用的 API，替换还须匹配请求 ID 全集。恢复旧库时保留异常关联事实。 |

R19 检查重复保存、映射读取和空集合。R21 校验跨应用请求被拒且原关联保留，R37 校验关系写入故障时回滚及重试后保存的具体 API ID。R05 复用同一个 Bearer 验证实际权限变化，有其他映射来源时人员查询仍返回 200，撤销最后一个有效来源后返回 403。界面从「资源与API」的权限详情进入「配置映射」，独立检查读取和整体替换资格。 [R19](../backend/src/test/java/com/municipal/rbaccore/r19/R19ResourceContractTest.java) · [R21](../backend/src/test/java/com/municipal/rbaccore/r21/R21ResourceContractTest.java) · [R37](../backend/src/test/java/com/municipal/rbaccore/r37/R37ResourceContractTest.java) · [R05](../backend/src/test/java/com/municipal/rbaccore/r05/R05ResourceContractTest.java) · [权限与 API 类图](#权限树及api映射resource) · [映射差异图](#权限与api的同系统映射permission-mapping) · [页面调用](../frontend/src/pages/Resources.vue)

### 20.3 替换角色的直接权限

`PUT /api/roles/{id}/permissions` 用 `ids` 提交完整的直接权限集合。可以保留一个旧权限，同时撤去另一个旧权限并加入当前已登记应用的启用权限。保存后 GET 返回提交的集合。空集合表达清空，通过锁后授权及最后维护者检查才能提交。校验失败和数据库关联写入失败时，原集合保留。

Structured 由 `StructuredRoleService` 检查当前和目标权限，再原地更新托管集合。DDD 由 `Role.replacePermissions` 根据自身旧权限、准确的请求 ID 与已登记应用判断新集合是否合法，应用服务持久化新 Role。两个持久化路径都将已验证的完整集合交给 `RoleEntity.replacePermissions`。实体在同一托管集合中清空并加入目标项，Hibernate 据事务内的集合快照同步连接表。 [角色差异图](#角色权限整体替换role-permissions) · [R14 全集与维护者保护](../backend/src/test/java/com/municipal/rbaccore/r14/R14RoleMaintenanceHttpTest.java) · [R37 写入失败回滚](../backend/src/test/java/com/municipal/rbaccore/r37/R37RoleWriteTransactionHttpTest.java)

### 20.4 演示入口鉴权和根锁复核

1. **从页面到 HTTP。** `App.vue` 用 `canRoute` 决定侧栏入口，Vue Router 的 `beforeEach` 分别核对登录与目标路由能力。页面再按实际 GET、POST 或 PUT 能力决定是否允许保存。即使用户手工发起请求，服务器也会独立检查真实 HTTP 方法和匹配的路径模板。 [侧栏](../frontend/src/App.vue) · [路由守卫](../frontend/src/main.ts) · [能力判断](../frontend/src/api.ts)
2. **入口所用的注解。** `ManagementPreflight` 处理相应管理入口的提前检查。Controller 上的 `@Managed` 由 `ManagedAspect` 拦截。它复用同请求和匹配路径的预检决定。无预检结果时，由切面读取 Bearer 并按真实请求方法和 `BEST_MATCHING_PATTERN_ATTRIBUTE` 校验有效 API。`@RequiredArgsConstructor` 为 `final` 依赖生成构造器，Spring 在启动时注入所选策略的用例实现。两策略共用 Controller、端口及 DTO/VO。配置 DTO 的同名、同类型字段沿用真实 CloneFactory 0.0.2 的构造器映射，Controller 接收返回的新值并组装外层命令。 [提前检查](../backend/src/main/java/com/municipal/rbaccore/infrastructure/web/ManagementPreflight.java) · [入口切面](../backend/src/main/java/com/municipal/rbaccore/infrastructure/security/ManagedAspect.java) · [Controller](../backend/src/main/java/com/municipal/rbaccore/api/onboarding/OnboardingController.java) · [映射依据](#141-领域及不可变对象映射)
3. **事务内的决定。** Service 上的 `@Transactional` 使配置写入、关联变更及维护者校验进入同一事务。应用保存使用 `StructuredGlobalManagementAccess.writeAsActor` 和 `DddWrite.globalAsActor`。映射替换通过各自的 `write` 和 `global` 进入同一根锁复核边界。应用保存继续检查目标和管理员资格，实际改变角色选权时再检查该写入 API。映射写入校验应用归属。两个用例都在提交前检查最后维护者，失败时整体回滚。 [Structured 根锁写入](../backend/src/main/java/com/municipal/rbaccore/service/structured/security/StructuredGlobalManagementAccess.java) · [DDD 根锁写入](../backend/src/main/java/com/municipal/rbaccore/service/ddd/application/support/DddWrite.java)
4. **现场核对。** 先用 `R20_RejectBeforeParsing` 或 `R19_ChecksAccessBeforeInvalidInput` 展示入口拒绝顺序。再调试 `R19_PersistsNodeAndMappingChanges` 的同一个 PUT 请求，依次观察 `ManagedAspect.authorize`、目标策略的 `replaceMapping`、`StructuredGlobalManagementAccess.write` 或 `DddWrite.global`，以及锁后的实际权限校验。继续执行后用 GET 读取映射。R16 另外使用 `PATCH /api/permissions/{id}` 演示共享全局写边界在等待根锁期间发生撤权时的拒绝结果。差异顺序图展示各实现自己的决策与持久化调用，共用入口、事务、根锁及回读按本节和覆盖表讲解。 [R16 资源并发用例](../backend/src/test/java/com/municipal/rbaccore/r16/R16ResourceContractTest.java)

按[隔离 MySQL 配置](../backend/README.md#2-本地回归与隔离)准备专库和测试凭据。用 `APP_BACKEND_STRATEGY=structured` 与 `APP_BACKEND_STRATEGY=ddd` 各执行一次，分别使用新测试库。HTTP 用例向真实 Controller 发请求，并通过响应、重读及落库断言核对结果。聚合单元测试直接调用 `Permission.replaceApis` 核对领域约束。

```powershell
mvn -B -f backend/pom.xml '-Djacoco.skip=true' '-DfailIfNoTests=true' '-Dtest=R05ResourceContractTest,R14RoleMaintenanceHttpTest,R16ResourceContractTest,R18OnboardingContractTest,R19OnboardingContractTest,R19ResourceContractTest,R19PermissionMappingAggregateTest,R20OnboardingContractTest,R21ResourceContractTest,R22ExternalIdentityContractTest,R37ResourceContractTest,R37RoleWriteTransactionHttpTest' test
```

入口覆盖、锁前重复读库与三处原生查询的前置整改见 [Issue #84](https://github.com/minxuanbo/ooad-course-project/issues/84)。

## 21. 同一项人员授权的四种实现

对应老师课程工程 `64ef8e8` 的后端设计第 9 章。先看包与依赖，再看聚合，最后固定一个请求，追踪谁作决定、谁改状态。课程的 `FullPowerCourseService` 取得课程后调用 `Course.delete()`。这里用同样的职责划分解释人员授权。该参考版未提供独立 Functional 策略，第四种对照取自本项目的纯函数与事务外壳。

### 21.1 系统与依赖

```mermaid
flowchart LR
    V[RBAC Vue] --> MVC[管理 MVC]
    C[原版课程 Vue] --> T[课程后端 · 本地档案与对象规则]
    T --> G[接入网关]
    G --> I[外部身份 MVC]
    G --> A[(课程独立业务审计)]
    MVC --> P[service.port]
    I --> P
    P -. 启动时只装配一套 .-> S[Structured / DDD / FullPower / Functional]
    S --> J[JPA 与适配器]
    J --> M[(MySQL)]
    V --> F[FullPower 两个身份 GET]
    G --> F
    F --> Q[WebFlux · ReactiveIdentityUseCase]
    Q --> R[R2DBC]
    R --> M
    Q --> K[(Redis 可选授权投影)]
    S --> K
    MVC --> L[请求与审计基础设施]
    I --> L
    F -->|符合 denialEvent 的拒绝，由弹性线程写入| L
    L --> D[(MongoDB 审计)]
```

箭头表示运行调用或数据流。编译依赖见[包图](#171-结构化与ddd包图)和第 4 章。四套实现依赖公共端口，端口不反向导入实现。Structured 和 Functional 的外壳直接使用 JPA。DDD 和 FullPower 的应用服务使用各自的领域仓储，由基础设施实现接口。FullPower 还让领域对象通过窄接口读取业务事实。两条响应式读取见 21.5，普通写入仍走 MVC。课程两项独立审计不计入 RBAC 的 55 项操作。

按[初始化](initialization.md)准备独立库、密钥和 MongoDB 副本集。在仓库根目录执行 `mvn -f backend/pom.xml -DskipTests clean package`，随后在 PowerShell 设置 `$env:APP_BACKEND_STRATEGY='fullpower'`，用 `java -jar backend/target/rbac0-0.1.0.jar` 启动。切换时停止原进程，改用 `structured`、`ddd` 或 `functional` 重启同一包并重新登录。课程独立选策略。联调需启用 `APP_IDENTITY_ENABLED`。构建跳过测试，不能作为回归证据。

### 21.2 同一输入，三种设计

入口为 [UserController.replaceRoles](../backend/src/main/java/com/municipal/rbaccore/api/user/UserController.java)，对应 `PUT /api/users/{id}/roles`。例如目标原有角色 7、9，操作者只能撤销 9，可以授予 12。提交 `{"expectedIds":[7,9],"ids":[7,12]}` 时，7 原样保留，9 和 12 分别检查撤回与授予资格。若漏掉 7 且无权撤销，整次拒绝。这里的数字是示例编号。

入口按真实方法与路径鉴权。服务在 MySQL 的 READ_COMMITTED 写事务取得可信组织根锁后，重新校验身份与当前操作权限，再读取目标、范围及现有角色。人员保护优先于角色选择。传入的 expectedIds 已过期时返回 409 USER_ROLES_CHANGED，未传时没有这层乐观检查。新增要核对启用、所在部门可用、管理级别与含父链的权限子集。既有项撤回按当前事实判断。

| 设计 | 谁读取、谁决定 | 状态与持久化 | 图件 |
| --- | --- | --- | --- |
| [Structured](../backend/src/main/java/com/municipal/rbaccore/service/structured/user/StructuredUserManagementService.java) | replaceRoles 的 write 外壳锁后重验。Service 读 JPA、调用 authority.canManage，在流程内检查实际增删 | 对受管 UserEntity 调用 removeRole、assignRole，随后 saveAndFlush。条件直观，规则分散在流程与协作服务中 | [类图](design/class-structured-personnel.svg) · [差异](design/sequence-personnel-structured.svg) |
| [DDD](../backend/src/main/java/com/municipal/rbaccore/service/ddd/application/user/DddUserManagementService.java) | DddWrite.scoped 后应用服务取组织、双方授权事实、候选及父图。UserRoleAssignment.requireCurrentRoles 与 replaceWith 执行领域判定 | User.replaceRoles 返回新 User，应用服务接收返回值并由 UserRepository.save 保存。领域不查库，应用层必须备齐事实 | [类图](design/class-ddd-personnel.svg) · [差异](design/sequence-personnel-ddd.svg) |
| [FullPower](../backend/src/main/java/com/municipal/rbaccore/service/fullpower/application/user/FullPowerUserManagementService.java) | FullPowerWrite.scoped 后把 RoleChange、委派上下文和 RoleCatalog 交给 [User.changeRoles](../backend/src/main/java/com/municipal/rbaccore/service/fullpower/domain/model/User.java)。人员主动 select、hierarchyFor，Role.permitsDelegation 核对角色规则 | 委派须绑定同一目标实例。全部通过后 User 在原实例替换 roles，应用服务保存 person。对象可主动获取事实，调用方要控制查询次数与事务寿命 | [类图](design/class-fullpower-personnel.svg) · [差异](design/sequence-personnel-fullpower.svg) |

### 21.3 第四套 Functional

[FunctionalUserManagementService](../backend/src/main/java/com/municipal/rbaccore/service/functional/user/FunctionalUserManagementService.java) 在 write 内完成锁、鉴权、人员保护和事实读取。外壳把部门、级别、既有与候选编号、每项可授撤资格转成值。[RoleAssignments](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/RoleAssignments.java) 的 stale、difference 和 plan 不访问数据库。上述请求得到 added={12}、removed={9}，只有 ACCEPTED 才由外壳应用到实体并保存。未知角色会先在外壳因候选缺失被拒绝。纯计划便于穷举，外壳仍需集成测试证明资格事实取得正确。[类图](design/class-functional-personnel.svg) · [差异](design/sequence-personnel-functional.svg)

### 21.4 四套共同的提交条件

写回后 retainOne 要求同一位启用的可信根直属用户同时具备有效五级、登录和完整 K17，并执行 constraints.validateCurrent。保存或 flush 尚未提交。最后维护者或 RBAC2 约束失败均回滚人员关联。审计记录拒绝不表示业务已提交。提交后原令牌在下一请求依当前授权判断，JWT 不携带权限快照。人员分配不建立课程档案。

核对 [R15 授撤与子集、R16 根锁保护](requirements/roles-cases.md)、[HTTP](../backend/src/test/java/com/municipal/rbaccore/r15/R15PersonnelRoleGrantHttpTest.java)、[满血聚合](../backend/src/test/java/com/municipal/rbaccore/r15/R15FullPowerUserAggregateTest.java)、[纯计划](../backend/src/test/java/com/municipal/rbaccore/r15/R15FunctionalRoleAssignmentsTest.java)和 [R42 约束](../backend/src/test/java/com/municipal/rbaccore/r42/R42RoleConstraintHttpTest.java)。实现沿革见 [Functional #107](https://github.com/minxuanbo/ooad-course-project/pull/107)、[FullPower #108](https://github.com/minxuanbo/ooad-course-project/pull/108)，实测边界见[四套回归与新版课程记录](testing-acceptance.md)。

### 21.5 满血模型的高频读

[响应式配置](../backend/src/main/java/com/municipal/rbaccore/config/FullPowerReactiveConfiguration.java) 在 FullPower 且 reactive 开关开启时注册同端口路由。GET /api/me 进入 [FullPowerReactiveIdentity.management](../backend/src/main/java/com/municipal/rbaccore/service/fullpower/application/auth/FullPowerReactiveIdentity.java)，外部身份开关打开时 GET /auth/me 进入 external。两者以 R2DBC 快照读取关系事实，响应式 Redis 按配置复用投影。写入根锁不会搬到这条读路径。其余三套对应查询仍用阻塞式 MVC。详见第 4 章、[PR #112](https://github.com/minxuanbo/ooad-course-project/pull/112) 和 [R45](../backend/src/test/java/com/municipal/rbaccore/r45/R45ReactiveIdentityHttpTest.java)。

### 21.6 七项原则如何核对

| 原则 | 可检查的决定 | 收益与局限 |
| --- | --- | --- |
| 单一职责 | UserController 转换请求，UserRoleAssignment 判委派，JpaUserRepositoryAdapter 保存 | HTTP 字段调整不触及授予规则。Structured 的人员服务仍集中多个流程 |
| 开闭 | RuntimeStrategySelector 选择 UserManagementUseCase 实现 | Vue 与 Controller 不随策略变动。增加策略仍需登记选择器并补同契约回归 |
| 里氏替换 | 四个 replaceRoles 接受同一命令并遵守相同拒绝、回滚和结果约定 | 可用 R15、R16 替换验证。仅接口签名相同无法证明锁后行为相同 |
| 依赖倒置 | DDD 依赖 UserRepository，FullPowerJpaUserRepositoryAdapter 实现满血版自己的端口 | 持久化可独立替换。每套映射都要保护字段和关联完整性 |
| 接口隔离 | FullPower 的 User 只接收 RoleCatalog，RoleRepository 扩展该接口 | 聚合拿不到保存父边的操作。目录仍可能发生 I/O |
| 迪米特 | User.changeRoles 委派给 canAssign、canRemove，角色自己判断 permitsDelegation | 调用者无需遍历角色内部结构。跨对象事实仍要在同一事务取得 |
| 合成复用 | Functional 外壳组合 RoleAssignments 的值计算，满血服务组合 FullPowerWrite | 避免用共同业务基类耦合四套实现。同一规则修改后仍需逐套核对 |
