# 市政公司统一权限管理系统 · 后端设计方案

业务依据为[需求说明](requirements.md)，领域语义见[领域模型](#92-领域模型)，存储见[数据库设计](database-design.md)，HTTP契约见[OpenAPI](../api/openapi.yaml)。本文按模块职责、依赖方向、业务不变量和交互差异说明现行后端设计。

主工程提供 Structured、DDD 和 FullPower 三套实现，共用 HTTP 契约、Vue 和 MySQL。[函数式工程](../functional/docs/backend-design.md)独立构建和启动，使用相同的五个业务场景说明设计差异。实际验证范围见[测试与验收](backend-test-cases.md#验证记录)。

[实现选择](#3-三种实现选择方式) · [共享用例契约](#4-共享用例契约) · [关键模块与用例](#5-关键模块与用例) · [三套包图](#91-包图) · [全局概念模型](#9221-全局概念模型) · [满血模型七个聚合与应用配置](#9233-聚合根领域类图) · [同一接口对照](#93-三种模型差异最大的-api-设计) · [七项设计原则](#94-七项设计原则) · [接口索引](#95-接口索引)

## 1. 设计目标

- **结果一致**。同一份请求和数据交给 Structured、DDD 或 FullPower，应得到相同的身份、授权、错误和保存结果。写入冲突时均须完整回滚。
- **业务独立**。共享 HTTP 与用例契约。Structured 使用 JPA 仓储，DDD 和 FullPower 各自通过领域仓储隔离领域模型与持久化实体。
- **统一身份**。RBAC 认证账号并判断目标应用的访问资格。首次授权仅配置 RBAC，其他应用独立登记。[课程系统](course-integration.md)管理教师、学生档案和课程对象权限。
- **持续可维护**。授权变更后，至少保留一名具备完整维护资格的管理员。三套实现独立计算资格，共用 17 项维护能力的定义（下文简称 K）。

主工程使用 Java 21、Spring Boot 3.5.6、JPA、MySQL 8.4、Spring AOP 和 CloneFactory 0.0.2。MongoDB 保存鉴权日志，Redis 缓存默认关闭。

## 2. 总体结构

[![RBAC 四层总体结构与三套业务实现](design/overall-architecture.png)](design/overall-architecture.svg)

图中展示管理端 MVC 主路径。Vue 经 HTTP 调用 Controller，Controller 委托共享用例接口。三套服务实现相同的契约，启动时只装配一套。Structured 直接读写 JPA，DDD 与 FullPower 通过各自的仓储接口和适配器读写。右侧单列共享会话与审计端口。FullPower 的两条响应式本人查询另见下文分流图，包依赖见[第 9.1 节](#91-包图)。

### 2.1 分层职责

| 层 | 统一职责 | 禁止事项 |
| --- | --- | --- |
| HTTP 入口 `api` | 校验 DTO、调用用例、映射 VO 和错误响应 | 不按实现类型分支，不通过仓储读写业务数据 |
| 用例契约 `service.port` | 定义命令、查询、结果及技术接口 | 不依赖 MVC、JPA 或具体实现，不替业务层决定授权 |
| 结构化服务 `service.structured` | 在事务中读取 JPA 实体、判断规则并保存 | 不调用另外两套业务服务 |
| 领域驱动服务 `service.ddd` | 应用服务准备事实，领域对象计算新状态，领域仓储保存 | 应用层和领域层不直接访问 JPA 实体及仓储 |
| 满血模型 `service.fullpower` | 应用服务管理事务，聚合通过领域接口获取所需事实并改变自身 | 聚合不持有 Spring 组件或持久化实体 |
| 基础设施 `infrastructure` | 实现两套领域仓储适配器，提供持久化、安全、日志、缓存及表格读写能力 | 不在技术适配器中决定角色授撤或部门管理范围 |
| 装配与命令 `config`、`bootstrap` | 选择业务实现、检查数据源、启动 HTTP 或离线命令 | 同一进程不混用不同策略的业务实现 |

### 2.2 依赖方向

Controller 只依赖用例端口。Structured 在事务服务中调用 JPA。DDD 与 FullPower 各自的应用服务依赖用例端口、领域模型和领域仓储，基础设施适配器实现仓储并访问 JPA。FullPower 的领域对象还可依赖同一领域内的协作接口，不持有 Spring 组件或持久化实体。

结果转换和异常翻译留在各自应用层。共有端口不执行组织、授权或约束决策。三套实现之间不互调。

### 2.3 一个请求的包路径

管理业务请求经请求标识过滤器和 MVC 入口门禁后，解析 DTO 并调用 Controller。切面关联入口授权与最终审计，选定的用例在事务内通过仓储读写 MySQL。请求追踪沿 `RequestContext` 传递，认证技术由 `IdentityTokenStore` 和 `PasswordHashing` 封装。写入在共同根锁内独立重验。 [入口与审计](#82-请求入口业务复核与审计)

## 3. 三种实现选择方式

在启动前选择一套实现。以下配置与环境变量 `APP_BACKEND_STRATEGY=structured` 等价。更改后重启进程，前端请求、部署的接口定义和数据结构不变。

```yaml
app:
  backend-strategy: structured
```

可选值为 `structured`（默认）、`ddd` 和 `fullpower`。`BackendStrategy` 在创建数据源之前拒绝未知值。`RuntimeStrategySelector` 负责 HTTP 服务与首次授权，`ImportStrategySelector` 负责离线导入。命令行进程只装配当前入口所需的服务。

以员工管理为例，控制器依赖同一个接口，启动时只装配下列实现中的一个。

```text
UserManagementUseCase
├── StructuredUserManagementService
├── DddUserManagementService
└── FullPowerUserManagementService
```

[`BackendStrategy`](../backend/src/main/java/com/municipal/rbaccore/config/BackendStrategy.java) · [`RuntimeStrategySelector`](../backend/src/main/java/com/municipal/rbaccore/config/RuntimeStrategySelector.java) · [`ImportStrategySelector`](../backend/src/main/java/com/municipal/rbaccore/config/ImportStrategySelector.java)

### 3.1 三种实现的边界

| 比较项 | Structured | DDD | FullPower |
| --- | --- | --- | --- |
| 配置值 | `structured` | `ddd` | `fullpower` |
| 服务职责 | 在事务脚本内查询、分支、修改实体 | 在应用层准备授权事实和聚合，调用领域行为后保存 | 在事务中装载对象并提供受限协作入口，保存变更后的对象 |
| 读取方式 | 直接调用 JPA 仓储 | 经领域仓储及读模型网关，由适配器访问 JPA | 通过独立领域仓储和目录，聚合按需查询。两条本人路径另用 R2DBC |
| 人员授撤 | 服务核对实际增删，调用实体增删方法 | `UserRoleAssignment` 验证选择并产生新的人员快照 | `User.changeRoles` 调用角色目录，验证后改变自身 |
| 继承防环 | 服务从候选父角色遍历可达节点 | 继承图检查请求并返回父边变更 | 角色通过目录取得相关关系，决定是否改变父边 |
| 失败时观察什么 | 事务回滚后重读实体 | 旧对象不变，未提交新快照 | 校验失败对象不留下部分变更，写后冲突由事务回滚 |
| 设计代价 | 跨用例规则易散落在服务中 | 需要维护领域快照与持久化映射 | 对象协作可能触发额外查询，需约束目录查询范围 |

[`StructuredUserManagementService`](../backend/src/main/java/com/municipal/rbaccore/service/structured/user/StructuredUserManagementService.java) · [`DddUserManagementService`](../backend/src/main/java/com/municipal/rbaccore/service/ddd/application/user/DddUserManagementService.java) · [`FullPowerUserManagementService`](../backend/src/main/java/com/municipal/rbaccore/service/fullpower/application/user/FullPowerUserManagementService.java)

例如员工当前持有角色 7 和 9，提交 7 和 12。三套都要保留 7、检查能否撤回 9 和新增 12。只要其中一项不允许，回读仍为 7 和 9。对照[人员授权](#931-人员角色整体替换)可看出，三套实现获取候选、校验授予条件及改变状态的位置各不相同。

### 3.2 FullPower 的聚合与领域协作

`APP_BACKEND_STRATEGY=fullpower` 在产品 HTTP、数据导入及首次授权三个入口选择满血实现。use case 的事务和根锁位于 `service.fullpower.application`。其领域对象掌握类型、身份、关联及变更规则，通过窄接口取得业务所需的实时事实。人员可授角色通过查询网关先过滤再分页，实际写入仍由人员聚合复核。MySQL 读写由 `infrastructure.persistence.fullpower` 实现，使用公共 JPA 技术模型。

参考老师课程实现的 `TeachingClass.replaceTeachers`。教学班实例通过 `TeachingClassDependencies` 读取任职与里程碑事实，校验操作者和已完成活动，再更新自己的教师集合；由领域仓储端口保存。RBAC 采用相同的对象职责，其申请入口保留共同根锁和锁后重鉴权，写回执行在应用事务内。 [老师课程参考提交](https://gitee.com/mingqcn/course-project-mgt/commit/abbdf3544e549c81d1ccfb4e6c93b3192d87f402)

| 领域对象 | 在真实用例中的职责 |
| --- | --- |
| `Role` | 拥有父角色编号、权限集合和挂载状态；判断可委派性及完整权限子集；通过 `RoleCatalog` 取得候选父角色和当前父边后执行防环并更新自身父集合 |
| `User` | 比较客户端快照和当前角色、核对实际授撤资格、原子修改角色集合；校验人员权限等级与本人保护后执行调动或停用 |
| `Permission`、`Department` | 校验同应用 API 映射、权限树落点；维护部门父子类型、名称及退役条件 |
| `ApplicationConfiguration`、`ConstraintRule` | 前者通过当前配置判断实际角色授权变化并校验草稿；后者用锁内新读到的配置闭包判定合规，冲突使整笔写入回滚 |

在同一 `PUT /api/roles/{id}/parents` 中，DDD 应用服务读取父图和候选角色，向独立的继承图提交变更。FullPower 应用服务锁后加载带直接父边的 `Role`，调用该实例的 `inheritFrom`，传入锁内可信根事实。角色实例核对操作者直属可信根且具备有效五级，再从 `RoleCatalog` 查询本次候选和全图，检查父角色存在性、自指和间接环；全部通过后修改自身父集合。应用服务保存实例的 `parentChange`，继续执行全局 RBAC2 约束、最后维护者保护及事务提交。 [FullPower 聚合测试](../backend/src/test/java/com/municipal/rbaccore/r24/R24FullPowerRoleAggregateTest.java) · [共享继承 HTTP 测试](../backend/src/test/java/com/municipal/rbaccore/r24/R24RoleHierarchyHttpTest.java)

[查看角色继承的三套类图与防环顺序图](#932-整体替换父角色并防环)

### 3.3 FullPower 高频身份读取

选路时的工作流抽样在 44 次 RBAC 成功读取中调用 `GET /auth/me` 25 次、`GET /api/me` 8 次。FullPower 将这两个 GET 交给 Spring WebFlux 路由，其余 FullPower HTTP、启动与离线入口继续用原 MVC/JPA。Structured、DDD 继续各自的运行路径。外部入口仍由 `APP_IDENTITY_ENABLED` 控制，两个 GET 均沿用原 URL 和响应模型。 [选路证据](https://github.com/minxuanbo/ooad-course-project/blob/5734a49abd37d2c4e5aff021749ccdf01629c4af/docs/cache-policy.md#%E4%B8%9A%E5%8A%A1%E8%B0%83%E7%94%A8%E9%87%8F%E6%8A%BD%E6%A0%B7)

[![FullPower 身份读取、缓存与两条数据库路径](design/fullpower-routing.png)](design/fullpower-routing.svg)

- 两个入口共用原进程的 JWT 会话索引。R2DBC 按完整成员关系校验人员、直接角色集及角色直接权限集的签名，恢复满血领域对象，再执行继承、有效映射及应用准入。动态 CORS 来源的 GET 查询也使用 R2DBC，OPTIONS 沿用现有预检。
- 身份读取由 `TransactionalOperator` 在一个 R2DBC 连接的 `REPEATABLE_READ` 快照中串行发出 SQL。当前账号、权限事实、版本及缓存未命中后的 MySQL 投影均使用该快照。事务完成后才产生 HTTP 结果，错误或取消由事务管理器释放连接。
- Redis GET/SET 使用响应式客户端，沿用 AES-GCM、TTL、现有版本及人员与应用键。命中前依当前数据鉴权。缓存连接、超时和解码失败回退当前快照。MongoDB 写审计使用现有同步适配器，拒绝事件转至有界弹性线程并异步等待结果。
- 专用池与 JPA 池分别计量。身份数据读取超时取消仍在执行的事务并返回现行 `500 INTERNAL_ERROR` 响应。开关、超时和连接配置见后端运行说明。 [运行说明](../backend/README.md)

## 4. 共享用例契约

控制器和离线命令依赖 [service.port](../backend/src/main/java/com/municipal/rbaccore/service/port) 中的用例接口。三套实现共用以下 16 个接口，启动时按[第 3 章](#3-三种实现选择方式)选择实现。

```text
AuthenticationUseCase
ManagementAccessUseCase
UserQueryUseCase
UserManagementUseCase
EmployeeImportUseCase
DepartmentUseCase
DepartmentRoleUseCase
ResourceUseCase
ApplicationConfigurationUseCase
RoleUseCase
RoleHierarchyUseCase
RoleConstraintUseCase
ApplicationIdentityUseCase
AuditLogUseCase
ImportUseCase
AuthorizationBootstrapUseCase
```

- **输入和输出**。控制器校验请求格式，将 DTO 转成命令或查询，再把用例结果转成 VO。命令、查询和结果定义在 `service.port` 中，不返回 JPA 实体。
- **返回格式**。管理端通常返回 `{code,message,data,requestId}`。业务异常由共享错误处理器翻译。无内容响应、模板下载和外部身份协议按各自的 [OpenAPI 定义](../api/openapi.yaml)返回。
- **查询参数**。管理列表用 `page/size`，页码从 0 开始。外部目录用 `page/pageSize`，页码从 1 开始。鉴权日志用 `cursor/limit` 延续同一次查询。
- **授权检查**。`ManagementAccessUseCase` 负责管理入口预检。写入用例取得根锁后重新核对操作者、权限和目标。`ManagementAuthorization` 与 `MaintenanceProtection` 分别提供有效权限判断和维护者保护。
- **按输入选择用例**。`PATCH /api/departments/{id}` 按请求字段调用 `DepartmentUseCase.rename` 或 `DepartmentRoleUseCase.setAvailability`，改名返回部门信息，设置可用角色成功后返回 204。
- **在线与离线入口**。`EmployeeImportUseCase` 提供新增员工的模板、预检和确认。`ImportUseCase` 与 `AuthorizationBootstrapUseCase` 分别供首次导入和首次授权命令调用。
- **技术适配**。密码校验、会话管理、请求追踪、审计写入和原始工作簿读取分别通过 `PasswordHashing`、`IdentityTokenStore`、`RequestContext`、`AuditWriter` 和 `SourceWorkbookReader` 完成。
- **响应式读取**。仅 FullPower 通过 `ReactiveIdentityUseCase` 处理 `GET /api/me` 和 `GET /auth/me`。两条路径保持原有输入、输出和错误语义，调用过程见[第 3.3 节](#33-fullpower-高频身份读取)。

## 5. 关键模块与用例

| 模块 | 主要用例 | 规则重点 |
| --- | --- | --- |
| 登录与会话（[R01–R05](requirements.md#r01-使用工号或手机号登录)） | 登录、退出、改密、撤权后访问 | 工号或手机号须唯一匹配启用账号。登录还需目标应用的登录资格，后续请求重新检查当前授权。改密提交后撤销本人会话。 |
| 工作台与有效权限（[R06–R08](requirements.md#r06-查看个人工作台并进入应用)） | 查看可进入的应用、菜单和权限来源 | 工作台只列本人可进入的应用。菜单按有效授权显示，查看其他员工的权限集合须单独授权。 |
| 组织查询（[R09–R10](requirements.md#r09-查询部门和员工)） | 查询部门树、筛选员工、分页查看 | 取得相应读取权限后可查全公司。先筛选再统计和分页，可授角色候选另受管理范围限制。 |
| 部门管理（[R11–R12](requirements.md#r11-按管理范围和人员级别限制写入)） | 新增、改名、删除部门 | 写入须在管理范围内，并检查父子类型、同级重名和删除条件。 |
| 新增员工（[R13](requirements.md#r13-新增员工)） | 单人录入、Excel 批量导入 | 两种方式分别授权，新账号均无角色。批量预检不写库，确认时复查部门和登录标识，任一行失败则整批回滚。 |
| 员工维护（[R14–R15](requirements.md#r14-编辑员工资料)） | 编辑资料、调动、停用 | 工号不可改，手机号不能与其他账号的登录标识冲突。调动须同时检查原部门和目标部门，并执行人员保护规则。 |
| 应用管理（[R16](requirements.md#r16-管理应用登记)） | 登记、改名、配置地址、启停、删除 | 新应用默认启用并生成登录资格，不自动授权。停用保留配置，只有未使用且未受保护的外部应用才能删除。 |
| 资源与应用配置（[R17–R19](requirements.md#r17-登记应用接口)） | 登记 API、维护权限树、预览和保存配置 | 菜单和按钮可以不绑定 API。启用接口型权限时必须关联本应用的有效 API。保存前核对配置指纹，改变角色授权时另查选权权限。 |
| 应用隔离（[R20](requirements.md#r20-隔离不同应用的授权和浏览器来源)） | 校验令牌受众、访问来源和资源归属 | 令牌只适用于目标应用。浏览器来源按应用配置检查，权限与映射的 API 必须属于同一应用。 |
| 角色与部门可用范围（[R21](requirements.md#r21-维护角色及部门可用范围)） | 维护角色、设置部门可用角色、删除空角色 | 各部门引用同一角色定义。设置可用范围不会给员工授角，也不自动向下级开放。仅可删除无引用的自定义角色。 |
| 角色选权（[R22–R23](requirements.md#r22-为角色分配应用权限)） | 替换角色权限、合并多角色授权 | 按完整目标集合检查可授权限。多条授权路径取并集，撤销一条路径后仍保留其他路径贡献的权限。 |
| 角色继承（[R24](requirements.md#r24-通过父角色继承权限)） | 替换父角色、计算继承权限 | 拒绝自指和间接环。只有启用且适用的父链贡献权限，继承不提高基础管理级别。 |
| 授权约束（[R25](requirements.md#r25-设置角色和权限的组合约束)） | 查询、新建、修改和删除约束 | 员工与角色、角色与权限均支持基数、互斥和共现。检查直接配置和去重后的父链，停用关系仍计入。共现 A → B 允许单独持有 B。 |
| 员工授权与维护者保护（[R26–R27](requirements.md#r26-为员工分配或撤销角色)） | 分配、撤销角色，复核维护资格 | 核对原角色快照和实际增删。变更后至少一名启用的根直属员工须同时具备有效五级、RBAC 登录资格和全部 17 项维护能力。 |
| 外部身份与目录（[R28–R30](requirements.md#r28-查询当前应用中的本人身份)） | 查询本人、核验操作权限、查询员工与部门 | 登录资格只允许进入应用。操作短码和目录 API 各按当前应用的有效授权判断，不得跨应用取权。 |
| 课程接入（[R31–R32](requirements.md#r31-首次建立课程身份)） | 首次建立档案、进入教师端或学生端 | 接入脚本按组织归属建立课程档案。RBAC 校验凭据和课程登录资格，课程系统按所选入口和本地档案决定能否进入。 |
| 鉴权日志（[R33–R34](requirements.md#r33-记录并保护鉴权日志)） | 记录判定、筛选日志、翻页、查看详情 | 鉴权日志菜单包含列表和详情。两条路由分别复核实际授权及可信根范围，后续页沿用首页的快照上界。 |
| 离线初始化（[R35–R36](requirements.md#r35-安全初始化组织和员工)） | 导入组织和账号、首次授权、核对回执 | 预检不写库。首次授权同时保存五个内置角色、授予关系和回执。同来源重跑保留后续人工变更。 |
| 资料与关系保护（[R37](requirements.md#r37-保护员工资料和授权关系)） | 保存和校验账号资料、员工角色及角色权限 | 密码存为 BCrypt 摘要，姓名和手机号用 AES 加密。员工资料和两类授权关系用 HMAC 校验，修改与签名同时提交。 |

## 6. MySQL 物理设计约定

三套实现共用 `rbac_core`。Structured 通过 JPA 仓储直接维护关系，DDD 和 FullPower 由各自的适配器写入同一组表。FullPower 的 R2DBC 本人查询也读取这些表。完整字段、长度与外键见[物理字典](database-design.md#physical-model)。

### 6.1 基础规则

- MySQL 8.4 使用 InnoDB，表和列采用 `snake_case`。18 张表统一使用 `utf8mb4` 与 `utf8mb4_0900_bin`，登录标识按字符串精确匹配，保留前导零。
- 六个核心实体使用 `BIGINT AUTO_INCREMENT` 主键。多对多关系以双方 ID 构成联合主键，应用配置沿用应用 ID，缓存版本表只允许 `id = 1`。
- 员工密码保存 BCrypt 摘要，姓名、手机号保存 AES 密文。手机号精确检索使用 `phone_lookup`。用户资料、用户角色和角色权限分别用 `info_signature`、`roles_signature` 和 `permissions_signature` 校验。
- 新库依次执行[核心与授权 SQL](../deploy/rbac-core-schema.sql)和[运行支撑 SQL](../deploy/rbac-core-runtime.sql)，共 16 张和 2 张表。启动配置为 `sql.init.mode=never`、`hibernate.ddl-auto=validate`，不会自动建表或重做首次授权。

### 6.2 MySQL 唯一规则与完整性

| 业务规则 | MySQL 实现 | 服务仍需检查 |
| --- | --- | --- |
| 同一上级下在用部门不重名 | `UNIQUE(parent_id, active_name)`。存储生成列在未删除时取 `TRIM(name)`，删除后取 `NULL` | 根节点的 `parent_id` 为空，唯一索引无法保证可信根唯一，须核对导入来源 |
| 工号及已登记手机号分别唯一 | `users.username` 和 `users.phone_lookup` 各有唯一索引，允许多人未填手机号 | 一人的工号与另一人的手机号也不能冲突 |
| 部门、角色、应用编码唯一 | `departments`、`roles`、`systems` 分别对 `code` 建唯一索引 | 角色管理级别、委派资格和应用准入独立判断 |
| 权限码及 API 路由按应用区分 | `permissions(system_id, code)`、`api_resources(system_id, http_method, path_template)` 各自唯一 | 校验权限树、同应用映射和资格有效性 |
| 直接关系不重复 | `user_roles`、`role_permissions`、`permission_apis` 和 `role_department_rules` 以两端 ID 作联合主键 | 验证实际增删、目标部门和权限子集 |
| 同一父边只存一次 | `role_inheritance(role_id, parent_role_id)` 联合主键，`CHECK` 禁止自身为父 | 拒绝多级环，沿可用父链合并有效权限 |
| 约束成员不重复 | 两张成员表分别按规则 ID 与成员 ID 组成主键，`required_member` 标明必需项，删除规则时级联删除成员 | 区分关系类型，按含停用配置的父链复核基数、互斥和共现 |
| 同一来源与首次授权回执不重复 | `import_sources(source_type, source_key)` 唯一，`user_id` 另设唯一索引。`bootstrap_receipts.seed_key` 为主键 | 核对来源摘要，重跑时保留人工维护结果 |
| 每个外部应用至多一份应用配置 | `application_profiles.system_id` 既是主键又引用应用 | 同一应用的登录资格必须启用，且不能映射业务接口 |

例如新增部门时，服务检查父子类型和管理范围，数据库拦截同一父节点下的重名。设置角色继承时，`CHECK` 拦截 A 继承 A，A → B → A 这样的间接环由业务逻辑在根锁内检查。授予权限时还要核实权限与 API 同属一个应用，单列外键只能证明两者各自存在。

### 6.3 表分组

| 用途 | 表名 | 数量 |
| --- | --- | ---: |
| 核心实体 | `departments`、`users`、`roles`、`systems`、`permissions`、`api_resources` | 6 |
| 核心授权关系 | `user_roles`、`role_permissions`、`permission_apis` | 3 |
| 部门可用角色与继承 | `role_department_rules`、`role_inheritance` | 2 |
| RBAC2 规则及成员 | `role_constraints`、`role_constraint_roles`、`role_constraint_permissions` | 3 |
| 导入与授权回执 | `import_sources`、`bootstrap_receipts` | 2 |
| 应用配置 | `application_profiles` | 1 |
| 授权版本 | `authorization_cache_state` | 1 |

前两组是九张核心表，后五组是九张支撑表。RBAC 审计事件及序号保存在 MongoDB，课程档案和课程业务审计使用各自的 MySQL 库。

### 6.4 从业务操作到表和索引

#### 同一上级下的部门重名（R12）

部门软删除后还要保留导入来源。表里用 `deleted` 区分历史行，在数据库中计算用于查重的名字。下列定义摘自 `departments`。

```sql
active_name VARCHAR(191) GENERATED ALWAYS AS (IF(deleted=0,TRIM(name),NULL)) STORED,
CONSTRAINT uk_department_sibling_name UNIQUE (parent_id, active_name)
```

假设部门 10 下已存在“项目一部”。在同一上级下再建“ 项目一部 ”会命中相同的索引键，换到部门 20 下则允许。原节点合法删除后，历史行的 `active_name` 为 `NULL`，可以在原上级下使用新编码重新建立同名部门。旧编码仍受 `uk_department_code` 约束。根节点的上级为空，另由服务校验可信根。

#### 登录标识与受保护资料（R01、R13、R14、R37）

| 操作 | 访问路径 | 为什么这样存 |
| --- | --- | --- |
| 以工号登录 | 按 `uk_user_username` 精确匹配 | 字符串保留前导零，避免把工号 `0017` 当成 `17` |
| 以手机号登录 | 用同一规则计算检索值，按 `uk_user_phone` 查 `phone_lookup` | 手机号密文带随机性，不能依靠密文相等判断重复。未登记手机号时检索列允许为空 |
| 修改手机号 | 锁后检查其他员工的工号和手机号，再更新 `phone`、`phone_lookup` 与 `info_signature` | 两个独立唯一索引无法发现甲的工号等于乙的手机号。冲突时原资料与签名一起保留 |

#### 授权、继承与共现（R23–R27）

从员工查权限，先用 `user_roles(user_id, role_id)` 找到直接角色，沿 `role_inheritance(role_id, parent_role_id)` 取得父链，再由 `role_permissions` 和 `permission_apis` 找到可访问的接口。联合主键的首列支持沿这条路径查找。反向查某个父角色影响哪些子角色时，使用单列索引 `ix_role_inheritance_parent(parent_role_id)`。不同来源可以授予同一项权限，最终按权限去重并保留可解释的来源。

以“持有 A 时必须同时持有 B”为例，`role_constraints` 保存关系类型与 `COREQUISITE`。若 A、B 是角色，成员写入 `role_constraint_roles`。若它们是权限，成员写入 `role_constraint_permissions`。两种关系均把 A 标为触发项（`required_member=0`），B 标为必需项（`required_member=1`）。

| 去重后的配置集合 | 执行共现校验 | 运行时仍需判断 |
| --- | --- | --- |
| 空集或只有 B | 通过，没有触发 A | B 本身是否启用和适用 |
| 有 A，缺 B | 拒绝并回滚 | 继续使用提交前的配置 |
| 有 A，父链提供 B | 通过，父链贡献计入一次 | 停用配置也计入约束，实际通行时仍需有效的授权路径 |

基数的上下限由 `ck_role_constraint_bounds` 检查，非空下限为 0–64，非空上限为 1–64，同时指定时下限不能高于上限。规则处理器再核对成员数量和特定规则的参数组合。互斥要求同一主体在组内最多持有一项。

### 6.5 撤权、事务与缓存版本（R39、R40）

18 张表中，`bootstrap_receipts` 只记录首次授权结果，`authorization_cache_state` 保存当前版本。其余 16 张表各自定义 `AFTER INSERT`、`AFTER UPDATE` 和 `AFTER DELETE` 三类行级触发器，共 48 个。版本是 UUID，不代表变更次数。以下以撤销直接角色为例。

```sql
CREATE TRIGGER IF NOT EXISTS cache_user_roles_delete
 AFTER DELETE ON user_roles FOR EACH ROW
 UPDATE authorization_cache_state SET version=UUID() WHERE id=1;
```

1. Structured 直接更新实体，DDD 和 FullPower 由适配器保存领域变更。三套实现都在根锁内复查授权，删除对应 `user_roles` 行并更新用户的关系签名。触发器在同一个事务中修改版本。多行写入可能产生多次版本更新。
2. 若会失去最后一名有效维护者或违反授权约束，整个事务回滚。原关系、签名和版本同时保留。
3. 提交成功后，新请求在同一快照中读取版本和授权事实，旧缓存键无法命中新版本。若另一个角色仍提供相同权限，员工仍可访问对应接口。

单行版本表让多实例共享撤权结果，代价是不同授权写入会竞争同一行。批量导入也会触发逐行更新。该设计优先保证撤权一致性，不能据此推断高并发写入的吞吐量。

## 7. 事务与一致性

### 7.1 事务边界

产品和离线导入在 Hikari 配置中明确使用 `TRANSACTION_READ_COMMITTED`，六个回归专库的配置也相同。表中隔离级别适用于从对应入口新建的事务。普通 `@Transactional` 入口使用数据源默认隔离。应用配置的 `save` 明确使用 `READ_COMMITTED`，覆盖同类查询的 `REPEATABLE_READ`。其他管理写和首次导入、授权沿用池默认隔离。

管理端和外部应用在读取登录凭据前，通过 `IdentityTokenStore.beginLogin` 记录当前版本。改密事务提交后，进程内的令牌索引更新该账号的密码版本并撤销已有令牌。签发前在同一把锁内比较该账号的版本并登记令牌，防止旧密码通过校验后跨过改密提交继续签发。其他账号不受影响，回滚不更新版本。该机制与会话索引同属单进程，不提供多副本同步。

三套实现的阻塞式事务按下表核对。DDD 和 FullPower 在应用服务的事务内调用领域仓储。FullPower 的两个响应式身份查询另见[响应式读取](#33-fullpower-高频身份读取)，不使用 Hikari 连接。

| 场景与事务入口 | 新建事务 | 一致性要求 |
| --- | --- | --- |
| `UserQueryService.list/tree`、`UserManagementService.assignableRoles`、`RoleService.list`、`ResourceService.searchSystems/apis` | `REQUIRED`，`REPEATABLE_READ` | 同一次查询中的范围、筛选、总数、条目及已装配的角色信息使用同一快照。 |
| `DepartmentService.list` | `REQUIRED`，`REPEATABLE_READ` | 组织范围、部门树和人数来自同一快照。 |
| `AuthenticationUseCase.changePassword` | `REQUIRED`，`READ_COMMITTED` | 检查管理令牌，取得共同根锁后重验本人、账号状态和有效登录资格。核验旧密码后更新 BCrypt 哈希和资料签名，提交后撤销本人各受众的会话。 |
| `ApplicationIdentityService` 的登录、本人、权限与操作鉴权、用户查询和目录 | `REQUIRED`，`REPEATABLE_READ` | 应用状态、账号、角色、权限及其接口映射共同参与判定，使用同一请求的数据库快照。目录计数与条目保持一致。退出只撤销进程内会话。 |
| `ApplicationConfigurationService` 的快照与导入预览 | `REQUIRED`，`REPEATABLE_READ` | 配置、引用和指纹读取保持一致，导入预览不写库。 |
| `InitialAuthorizationService.preview` | `REQUIRED`，`REPEATABLE_READ` | 核对来源、目录和回执；预检路径只生成清单。随后单独调用的 `initialAdminUsername` 使用池默认隔离。 |
| 管理登录与 MVC 入口预检 | `REQUIRED`，`REPEATABLE_READ` | 同一快照校验人员资料、成员和签名；写事务仍在根锁后重新鉴权。 |
| 常规详情、权限与范围守卫、日志查询 | `REQUIRED`，`READ_COMMITTED` | 加入现有事务时沿用该边界。审计分页由 MongoDB 提交序号确定，应用筛选目录读 MySQL。 |
| 人员、角色、部门、资源及应用管理写，首次角色发布 | `REQUIRED`，`READ_COMMITTED` | 取共同根锁后重读身份、API、范围和目标，写后在原事务中检查 K。根锁与维护者保护的 `MANDATORY` 加入该事务。 |
| 首次资料导入 | `REQUIRED`，`READ_COMMITTED` | 来源、组织与账号在同一个导入事务中保存。 |
| `MongoAuditWriter.record` | 独立 MongoDB 会话事务，多数派写入 | 序号和事件一起提交，故障按异常类型报告。 |

Spring 事务通过代理应用。方法注解覆盖类注解，`REQUIRED` 加入既有事务时继承其连接与隔离，内部声明的隔离仅在该入口新建事务时生效。同实例调用沿用外层事务，例如 Structured 的 `removeSystem → patchSystem` 和 `rename → list` 均在已开启的写事务中执行。锁后调用的各身份、范围和权限 Bean 加入同一写事务。外部身份的 `allowed → current` 使用外部入口已经建立的快照。每次新请求重新建立自己的事务。

#### 批量新增员工和删除误建的应用或角色

下载和预检均不创建账号。共享表格适配器使用 Apache POI 生成部门下拉框，按行读取文本并拒绝公式、宏、超限或格式错误的工作簿。结构化服务直接查库判断每行能否创建。DDD 通过领域仓储读取部门与登录标识，满血模型在领域对象中完成创建判断。三种实现均在确认时重新验证权限、部门和整批标识，失败时回滚整批，不为新账号自动分配角色。

删除应用和角色先取得根锁，再复核实际操作权限和引用关系。受保护或仍被引用的对象不会进入删除阶段。应用的入口资料、自动登录资格和应用登记在同一事务中删除，提交后撤销该受众的会话。原有授权记录和业务对象不会被级联清除。

#### 首次导入与授权

三套实现共用 `ExcelXmlReader` 和 `WorkbookImportPlanner` 读取、预检原件，各自执行导入和首次授权。以 DDD 为例，`DddImportService` 将 `ImportPlan` 转成领域模型 `ImportManifest`。领域层决定组织合并和账号归属。应用层为每个账号单独加盐并编码密码，领域层只接收含密码摘要的 `AccountInitialization`。适配器在一个事务中先保存组织，再按稳定的来源部门编码查找新 ID，写入员工所属部门。

`DddInitialAuthorizationService` 预览时只生成清单。执行时先取得根锁，再按 `BootstrapPlan` 一次提交五个角色、授予关系与回执，任何一步失败都会回滚。重跑时核对来源摘要、稳定键、原父节点和删除标记，保留已修改的部门、账号状态、密码及角色。原件转换和恢复规则见[首次初始化设计](initialization.md)，运行命令见[后端说明](../backend/README.md)。

#### 显式只读标记的处理

本项目的生产源码去除了显式 `readOnly = true`。原有事务边界按上表保留，查询路径继续执行查询和结果组装。Spring Data 自带的仓储事务默认值仍由框架管理。

根据本地依赖的字节码，Spring ORM 6.2.11 的 `HibernateJpaDialect` 在只读事务中可将 Hibernate 6.6.29.Final 的 flush 模式设为 `MANUAL`。本地事务创建自己的 EntityManager 时，还会设置 Session 默认只读，减少该 Session 中加载实体的脏检查。方言允许准备连接、且连接释放模式满足条件时，Spring 可通过 JDBC 设置连接只读和事务隔离。Connector/J 9.4.0 在 MySQL 5.6.5 及以上并启用 `readOnlyPropagatesToServer` 时，可发送 `SET SESSION TRANSACTION READ ONLY`。驱动在 `useLocalSessionState=false` 时发送，启用本地会话状态优化后只在只读状态变化时发送。驱动默认启用传播、关闭本地会话状态优化。

移除显式标记后，应用层不再请求上述只读优化。业务写入仍由保存入口、授权、锁及事务回滚控制。连接归还时由 Spring 和连接池恢复相应连接状态。JDBC 往返、逐入口 MySQL 会话隔离和性能影响仍待专项测量。 [本次回归范围](backend-test-cases.md#验证记录)

### 7.2 根锁、即时生效与完整维护者

三套实现在同一 `READ_COMMITTED` 写事务中锁定同一可信根。锁前需要读取根 ID。若整个写入口改用 `REPEATABLE_READ`，锁前一致性读可能已经建立快照，等待根锁结束后普通查询仍可能沿用旧权限视图。现行隔离使锁后的普通查询读取在等待期间已提交的撤权和调动。现有悲观锁固定锁根行，扩大到范围锁定读会增加锁竞争和死锁风险。

写事务先通过 `StructuredMaintenanceGuard`、`DddMaintenanceGuard` 或 `FullPowerMaintenanceGuard` 锁定同一个可信根。Structured 直接使用 JPA，另两套通过各自领域仓储取锁。锁后重读身份、实际 API、管理范围和目标，执行变更并重新计算维护能力与授权约束。锁前的 MVC 预检只对当次请求入口有效。

应用配置分别通过 `StructuredGlobalManagementAccess.writeAsActor`、`DddWrite.globalAsActor` 和 `FullPowerWrite.globalAsActor` 把锁后确认的操作人交给用例。用例检查有效五级、目标应用和当前配置指纹。只有角色授权发生变化，才追加角色选权写权限检查。

应用创建、地址维护、启用、自定义角色和部门可用关系均使用锁后确认的操作人。创建应用时一并检查新增和修改权限，在同一事务中写入应用、固定登录资格及配置。修改外部应用地址会改变受信任的浏览器来源，只允许可信根直属有效五级管理员操作。启用应用须核实登录资格，无需事先登记业务 API 或授予角色。角色定义与节点配置分别校验有效级别、目标部门和持有关系。部门查询面向全组织，写入仍受操作者管理范围约束。

K校验必须看见本事务的待提交变更。适配器保存时同步完整关联；只有确实需要在写边界捕获约束或让后续K查询看见写入，才使用saveAndFlush，不额外裸flush。不能在未同步的JPA旧实体图上或独立事务中检查K。检索候选维护者可按页批量取事实，一人完整成立即可；不缓存“曾经有管理员”。最后保留者必须启用、直属可信根、有效基础级别5，且其一个人的有效API覆盖原17项K。

读/写不把授权存入Bearer；R40只缓存准入后的只读投影，读取同一数据库快照中的授权版本以隔离已提交变更；撤权提交后的新请求用最新事实，已有另一有效链则按OR保留。等待根锁的旧写在锁后失权必须拒绝。在途已执行操作不追溯取消。日志独立提交到 MongoDB，并执行脱敏和去重，业务日志写失败不能改变授权结论。

可信根由来源映射及真实组织覆盖核实，不能按名称或任意null父节点挑选。三套实现跨所有相关写入口使用同一个锁点，防止两个事务各将对方视为最后维护者。

### 7.3 数据库错误与回滚

授权冲突、唯一键冲突、外键冲突、死锁或保存失败都会中断写事务。应用服务或适配器在能识别冲突的边界转换错误。不能把未知存储故障一律报成参数错误。验收时在新事务中同时回读业务对象、关系签名及授权版本，确认没有部分写入。参见 [R39](requirements.md#r39-保证写入前后数据一致)。

### 7.4 审计日志

认证、鉴权和受管业务事件保留请求标识、HTTP 状态与授权判定。MySQL 业务提交或回滚后，管理切面记录事件。登录、未认证及外部权限查询由请求过滤器记录。MongoDB 写入使用独立事务，序号和事件同时提交，使后分配的序号无法越过未提交的旧序号。列表以已提交序号为快照上界，以标识倒序翻页。鉴权日志菜单同时授权列表和详情。每次请求仍须核对对应 API 的实际映射和可信根范围。

MongoDB 不可用时，写入失败经统一日志切面记录异常类型，请求授权判定和 MySQL 事务结果照常返回。已获授权的列表或详情返回 `503 AUDIT_STORAGE_UNAVAILABLE`。连接恢复后可回读旧记录，新事件继续写入。断连期间失败的事件没有自动补写。事件只保存白名单字段，路径去掉查询串和片段。

新建 MySQL 库不创建 RBAC 日志表。旧 MySQL 日志原表及备份保留，产品页面读取本次 MongoDB 记录。旧记录无自动导入、删除或回填。MongoDB 当前不设 TTL，产品没有日志删除或归档 API。课程业务日志继续使用独立的课程审计存储。 [MongoDB 文档及索引](database-design.md#12-authorization_logs最小鉴权日志)

### 7.5 缓存与授权版本

- [第 6.5 节](#65-撤权事务与缓存版本r39r40)说明授权版本如何随业务变更提交或回滚。审计写入不改变版本。
- 授权投影读取使用 `REPEATABLE_READ`。版本和授权数据来自同一个 MySQL 快照，在途请求只会访问或写回该快照对应的键，撤权提交后开始的请求读取新键。
- 每次请求实时校验令牌和账号状态。管理端核对当前登录资格。外部端核对应用状态，并在 Redis 查询前重新确认本应用当前的有效授权和已配置的登录资格。成功后才读取或装配权限投影。
- Redis 键为 `<前缀>:cache:<命名空间>:protected:<MySQL 版本>:u<人员 ID>`，外部投影另含 `:s<应用短码>`。默认前缀 `rbac` 可用 `APP_CACHE_NAMESPACE` 区分，Redis 中仅存对应投影。当前版本及作用域下的键存在且可成功解码时才命中。重新建库的初始 UUID 也隔离旧库键。
- Redis 连接或解码失败时跳过缓存结果，按当前 MySQL 快照装配。故障恢复后仍按 MySQL 当前版本查键。TTL 默认 60 秒，由 `APP_CACHE_TTL_SECONDS` 配置，用于回收缓存键。
- 默认 Redis 连接和读取超时为 500 ms，可通过 `REDIS_CONNECT_TIMEOUT` 和 `REDIS_TIMEOUT` 修改。独立指标 `rbac.cache.requests{cache,result}` 计数命中、未命中、读取错误。Redis 不纳入服务存活检查。

缓存性能须在同一版本、相同数据和请求量下独立复测，见[工作流脚本](../frontend/e2e/r40-cache-workload.spec.mjs)。

## 8. API、安全与错误

[OpenAPI](../api/openapi.yaml) 定义 52 项管理操作和 9 项可选外部身份操作。[接口索引](#95-接口索引)列出每条路由对应的用例，[业务约束](api-contract.md)说明授权条件及错误语义。

### 8.1 认证与错误翻译

三套实现共用 `IdentityTokenStore`、`PasswordHashing` 和 `RequestContext`。先按工号或手机号精确定位账号，核对唯一性、启用状态和密码，再核对当前应用的登录资格。以 DDD 为例，`AuthenticationPolicy` 检查凭据，`AuthorizationPolicy` 计算有效路由，`DddAuthorizationService` 核对管理端登录权限后才签发令牌。

Bearer JWT 标识账号和目标应用，不保存权限快照。令牌索引保存在进程内，重启后失效。本人查询每次复核会话、账号状态和登录资格。退出只撤销当前令牌，重复退出遵循幂等契约。

DDD 的 `DomainViolation` 只包含领域原因和可公开提示。`DddFailureTranslator` 将其转成 `BusinessException`，再由共享异常处理器生成响应。应用准入失败使用 `APPLICATION_ACCESS_DENIED`。数据库冲突在保存处识别，离线命令沿用自身的退出语义。

### 8.2 请求入口、业务复核与审计

1. **匹配操作**。Spring 确定控制器方法和路由模板。46 个带 `@Managed` 的操作在 MVC 解析参数前，按 HTTP 方法和模板检查当前操作权限。其余 6 个管理操作由认证用例处理。
2. **检查目标**。预检可以读取路径变量和部分查询参数。用例继续检查请求体引用的业务对象。单人新增与批量导入分别授权，应用停用与删除登记也分别授权。
3. **重新鉴权**。`ManagedAspect` 只复用同一请求内方法和模板均匹配的预检结果，缺少结果时重新鉴权。写入取得根锁后仍须重读身份、目标和授权，具体过程见[第 7.2 节](#72-根锁即时生效与完整维护者)。
4. **记录结果**。切面或过滤器按最终判定写入[鉴权日志](#74-审计日志)。技术日志只记方法、耗时和异常类型，不输出口令、令牌、原始登录输入、请求对象或完整响应。

外部应用走独立 `/auth` 协议。登录核对应用是否启用、凭据和当前应用授权。退出仅撤该令牌。本人与权限短码查询重读有效授权。`GET /auth/users/{userId}`、`GET /auth/departments`、`GET /auth/departments/{departmentId}/users` 先按固定的真实 GET 路由检查本应用的有效 API，再读目标或目录。`GET /auth/api-permissions/{operationId}` 沿用课程协议的参数名称，只接受当前应用登记的 API 权限短码。授权集合包含该短码时才返回允许，未知短码返回 404。课程对象权限仍由课程系统判断。外部鉴权/目录用例在原 `REPEATABLE_READ` 事务中读取同一次授权投影，复用其中的同应用有效路由，全新的请求重新读取。

匿名 401 由过滤器记录。可识别的入口拒绝由预检记录，进入用例的最终授权结果由切面记录。已记录的请求使用同一请求标识跳过过滤器回填，避免同次拒绝写两条。已获准但在 MVC 层校验失败的 400 无拒绝鉴权事件。外部身份和目录使用过滤器记录，权限码和操作检查记录独立的权限核验结果。外部目录通过路由门禁后，若最终范围校验返回 403，审计以最终拒绝及稳定错误码为准。 [认证与外部应用用例](backend-test-cases.md) · [验收记录](backend-test-cases.md#验证记录)

### 8.3 对象级权限与课程接入

**管理目录**。管理端获授菜单读取权后可查询相应的全公司目录。员工有效权限详情单独授权，个人工作台只读本人。分配角色时，用例还需核对目标部门、同级上级保护、可委派权限和实际增删。仅有接口访问权不能越过这些检查。

**个人工作台**。`AuthenticationUseCase.workbench` 先核验管理端身份。Structured 从有效角色来源读取授权编号。DDD、FullPower 通过领域仓储获得当前授权事实，由 `AuthorizationFacts.workbenchPermissionIds()` 沿有效继承关系去重。工作台不使用全组织查询或全局审计权限。

`WorkbenchGateway` 负责只读投影。`WorkbenchReadAdapter` 批量匹配应用登记的登录编码、启用状态与同应用有效映射。MySQL 先过滤再分页，批量读取当前页和最近入口的地址。MongoDB 只按本人查询成功登录，最近使用按当前有效应用去重并限五项。历史读取失败保留应用页。各策略复用同一投影，没有额外的差异顺序图。

**课程接入**。统一令牌标识主体与目标应用。应用目录依据当前登记数据构建，允许新增其他系统。课程教师和学生档案只存在于课程库。授予课程登录资格后，由课程系统根据用户选择的入口及本地档案判断是否进入工作区。见[课程接入与恢复](course-integration.md)和[协议约束](api-contract.md)。

### 8.4 配置项

| [运行配置](../backend/src/main/resources/application-core-runtime.yml) | 用途与默认值 |
| --- | --- |
| `APP_BACKEND_STRATEGY` | 默认 `structured`，可选 `ddd` 或 `fullpower`。 |
| `APP_IDENTITY_ENABLED`、`IDENTITY_ALLOWED_ORIGINS` | 外部协议默认关闭，启用时核对允许的浏览器来源。 |
| `IDENTITY_JWT_ISSUER`、`IDENTITY_JWT_SECRET` | 标识签发入口并验证签名，密钥由运行环境提供。 |
| `APP_CACHE_ENABLED`、`APP_CACHE_NAMESPACE`、`APP_CACHE_TTL_SECONDS` | 默认关闭缓存，命名空间 `rbac`，过期时间 60 秒。撤权通过授权版本生效。 |

### 8.5 错误映射

| 请求结果 | 典型触发条件 | 调用方处理 |
| --- | --- | --- |
| 400 | 输入非法、接入计划未通过 | 修正字段后重新提交 |
| 401 | 凭据错误或令牌失效 | 重新认证，不暴露账号是否存在 |
| 403 | 已确认身份但缺少登录资格、操作权限或管理范围 | 核对当前授权和目标 |
| 404 | 请求的资源不存在 | 重新读取目录 |
| 409 | 授权快照过期、继承环、约束或并发冲突 | 刷新现状并重新确认变更 |
| 500 / 503 | 未知内部故障 / 审计存储暂时不可读 | 保留请求标识，按[契约](api-contract.md)排查 |

## 9. 三套实现的设计与差异

### 9.1 包图

每张图按列划分代码层，按行选择应用配置、角色选权和人员授角的代表类型。开放箭头表示直接依赖，空心三角表示代表类实现接口。DDD 与 FullPower 的持久化适配器指向各自的领域仓储接口。运行时的调用次序见[五组 API 设计](#93-三种模型差异最大的-api-设计)。

#### Structured 包依赖

应用服务直接操作 JPA 仓储和托管实体。

[![Structured 包图](design/package-structured-current.png)](design/package-structured-current.svg)

#### DDD 包依赖

应用服务依赖领域仓储，持久化适配器实现领域接口。

[![DDD 包图](design/package-ddd-design.png)](design/package-ddd-design.svg)

#### FullPower 包依赖

人员通过 RoleCatalog 选择角色并读取继承关系，仓储接口继承该查询接口。RoleCatalog 的返回值还引用同一领域内的 Role，模型包和协作包存在双向类型依赖。

[![FullPower 包图](design/package-fullpower.png)](design/package-fullpower.svg)

### 9.2 领域模型

#### 9.2.1 共同建模前提

员工通过直接角色和继承关系取得权限，权限映射到同一应用的 API。部门决定任职位置和管理范围。角色、权限、路由可被复用，撤销一条关联不会删除另一方。课程中的教师和学生档案由课程系统管理。

DDD 和 FullPower 使用相同的聚合边界。蓝色 `«Aggregate Root»` 表示对变更负责的入口，绿色 `«Value Object»` 表示按值使用的对象，灰色 `«Read Model»` 表示读取快照。紫色 `«Domain Service»` 负责跨对象协作，黄色 `«Domain Policy»` 表示可独立说明的判定规则。图中省略了与所述行为无关的字段。

#### 9.2.2 DDD 领域模型

##### 9.2.2.1 全局概念模型

[![人员、角色、权限、应用与配置规则](design/domain-concepts.png)](design/domain-concepts.svg)

上两行描述运行授权所需的关联。底部规则校验的是按编号整理的配置集合，员工和角色无需持有规则实例。一个角色可横跨应用选权，单条权限与其映射的路由必须属于同一应用。

##### 9.2.2.2 聚合根与一致性边界

| 聚合 | 负责的状态和行为 | 写入前还需核对 |
| --- | --- | --- |
| User | 维护员工身份、任职部门、启停状态和直接角色 | 本人及级别保护、管理范围、角色委派和最后维护者 |
| Role | 保持角色编码稳定，调整权限、部门可用性及父角色 | 应用登记、有效授权子集、继承环和约束 |
| Permission | 维护资源的类型、父节点及 API 映射 | 父项为菜单、树无环、资源与路由同属一个应用 |
| ApiResource | 保持应用、方法和路径不变，只改变启用状态 | 受影响的有效路由与维护资格 |
| Department | 维护名称、类型、上级与删除状态 | 父子类型、不重名、可信根保护及已有人员或下级引用 |
| ApplicationSystem | 维护名称、状态和应用准入 | 固定登录资格、启停与维护资格 |
| ConstraintRule | 定义员工持有角色或角色持有权限的限制 | 规则类型、成员范围及已有配置是否满足规则 |

六个核心对象和约束规则共七个聚合根。应用配置是跨对象的编辑用例，使用 `ApplicationSystem.Key` 装载同一应用的接口、权限树及角色授权。草稿用编码和路由引用尚未分配数据库编号的新项目。配置值对象校验整批关联，权限类型负责映射要求，应用自身维护启停。`ApplicationConfiguration.Entry` 在登记或编辑应用时去除地址首尾空白，空地址表示不提供工作台跳转。保存配置不改应用地址、启停或员工持有的角色。

##### 9.2.2.3 人员委派与角色来源

[![DDD 人员委派与角色来源](design/domain-ddd-delegation.png)](design/domain-ddd-delegation.svg)

`AuthorizationFacts` 合并人员、祖先部门和继承关系。`UserRoleAssignment` 使用操作者与目标的事实，先判断能否编辑，再核实要增加或撤销的角色。`RoleHierarchy` 计算可达角色，继承权限不复制到员工的直接角色集。

##### 9.2.2.4 资源目录和应用配置

[![DDD 权限目录与路由值](design/domain-ddd-resources.png)](design/domain-ddd-resources.svg)

`PermissionTree` 提供整个目录的节点快照，便于校验父项与环路。`ApiResource.Route` 用方法和路径模板识别路由。配置中的 API、权限、操作和授权项按值传递，保存时才解析到目标应用。

##### 9.2.2.5 组织维护与静态约束

[![DDD 部门维护与约束规则](design/domain-ddd-governance.png)](design/domain-ddd-governance.svg)

`DepartmentMaintenance` 根据组织事实校验可管理范围和节点占用。`ConstraintRuleType` 是规则策略接口，负责解释基数、互斥、共现。`ConstraintMemberships` 按主体提供去重后的直接与继承配置，保留停用配置。运行时仍要核对启用状态与部门适用性。详见[授权约束](api-contract.md#rbac2-授权约束)。 列表按名称、约束对象和规则类型筛选，返回可直接阅读的规则说明。冲突提示给出违反规则的选择、继承来源及调整建议，前端无需依赖规则名称猜测原因。

##### 9.2.2.6 命令、并发与状态

命令描述本次请求，值对象描述参与判断的事实或变更结果。例如 `ReplaceUserRolesCommand` 携带预期和目标集合，`RoleHierarchy.ParentChange` 只携带子角色及新的直接父编号。应用服务装配快照，领域对象作出决定，领域仓储写回。共同根锁、锁后复核和事务回滚见[第 7 章](#7-事务与一致性)。这五组写入同步完成判定，未通过领域事件异步授予权限。

##### 应用启停与配置边界

[ApplicationSystemEntity](../backend/src/main/java/com/municipal/rbaccore/infrastructure/persistence/entity/ApplicationSystemEntity.java) 用 `enabled` 表示应用是否启用。应用配置保存和应用启停是不同的写入操作。人员、角色启停和部门软删除也使用布尔字段。

| 外部应用操作 | 前置事实 | 提交后 |
| --- | --- | --- |
| 登记 | 编码未占用，创建者为可信根直属有效五级且有新增及修改权限 | 默认启用，创建固定 `LOGIN`，不授予角色 |
| 保存配置 | 指纹有效，草稿合法，角色选权有变更时另验授权 | 更新接口、权限和所选角色授权，应用启停不变 |
| 启用 | 具备修改应用的权限和可信根直属有效五级资格，登录项有效 | 应用启用，无需预先配置业务 API 或授予角色 |
| 停用 | 通过操作权限与维护者保护检查 | 拒绝新登录和下一次访问，已有配置与授权保留 |
| 校验失败 | 如越权、指纹过期、违反约束或失去最后一名维护者 | 事务回滚，原状态和配置保留 |

[目录写入](../backend/src/main/java/com/municipal/rbaccore/service/structured/resource/StructuredResourceService.java) · [配置校验与保存](../backend/src/main/java/com/municipal/rbaccore/service/structured/configuration/StructuredApplicationConfigurationService.java) · [应用用例](backend-test-cases.md)。RBAC 自身走专用分支，不套用外部接入表。课程登录另需本地档案及用户的有效准入资格。

#### 9.2.3 FullPower 领域模型

##### 9.2.3.1 职责与协作

服务确定事务与操作者，把变更意图送给目标实例。`User` 与 `Role` 通过 `RoleCatalog` 查询角色和父边。该接口没有保存方法，持久化仍由应用服务发起。其余对象可只依赖传入的上下文。

##### 9.2.3.2 一致性与对象生命周期

主动查询发生在当前写事务内。加载后到写回前依赖同一根锁保护。应用服务负责保存与最终维护资格检查，聚合不持有 JPA 实体或事务管理器。

##### 9.2.3.3 聚合根领域类图

###### 9.2.3.3.1 聚合根划分

下列八图展示七个聚合根及应用配置对象。旁边再次出现的蓝色类表示对其他聚合的引用。人员、角色、部门和权限可修改已加载的实例。应用与 API 等记录类型仍返回新值，调用者必须接收返回结果。

###### 9.2.3.3.2 User 聚合

[User](../backend/src/main/java/com/municipal/rbaccore/service/fullpower/domain/model/User.java) · 人员先核对委派对象绑定的目标和原有角色。新增项按目标任职节点检查，撤回项按原授权事实判断。任一项失败时不替换集合。

[![FullPower User 聚合根及直接协作对象](design/aggregate-user.png)](design/aggregate-user.svg)

###### 9.2.3.3.3 Role 聚合

[Role](../backend/src/main/java/com/municipal/rbaccore/service/fullpower/domain/model/Role.java) · 角色核实委派所需的级别、可用部门和权限子集。五个内置角色提供固定管理级别，其余自定义角色不提升持有人的管理级别。设置父边还要检查可信根和环路。

[![FullPower Role 聚合根及直接协作对象](design/aggregate-role.png)](design/aggregate-role.svg)

###### 9.2.3.3.4 Department 聚合

[Department](../backend/src/main/java/com/municipal/rbaccore/service/fullpower/domain/model/Department.java) · 新增下级、改名、删除分别由节点发起。删除前需要确认没有人员、下级或角色占用，并保护可信组织根。

[![FullPower Department 聚合根及直接协作对象](design/aggregate-department.png)](design/aggregate-department.svg)

###### 9.2.3.3.5 Permission 聚合

[Permission](../backend/src/main/java/com/municipal/rbaccore/service/fullpower/domain/model/Permission.java) · 权限节点校验树位置，替换路由前检查完整选择和所属应用。停用节点保留配置。

[![FullPower Permission 聚合根及直接协作对象](design/aggregate-permission.png)](design/aggregate-permission.svg)

###### 9.2.3.3.6 ApiResource 聚合

[ApiResource](../backend/src/main/java/com/municipal/rbaccore/service/fullpower/domain/model/ApiResource.java) · 方法和模板组成路由值。启停返回新记录，路由身份和所属应用保持不变。

[![FullPower ApiResource 聚合根及直接协作对象](design/aggregate-apiresource.png)](design/aggregate-apiresource.svg)

###### 9.2.3.3.7 ApplicationSystem 聚合

[ApplicationSystem](../backend/src/main/java/com/municipal/rbaccore/service/fullpower/domain/model/ApplicationSystem.java) · 应用目录维护名称和准入状态。启用后，员工仍须从有效角色取得该应用登录资格。

[![FullPower ApplicationSystem 聚合根及直接协作对象](design/aggregate-applicationsystem.png)](design/aggregate-applicationsystem.svg)

###### 9.2.3.3.8 ApplicationConfiguration 配置对象

[ApplicationConfiguration](../backend/src/main/java/com/municipal/rbaccore/service/fullpower/domain/model/ApplicationConfiguration.java) · 应用配置对象校验 API、权限树与角色授权。地址和固定登录项来自应用目录，不能通过配置草稿替换。即使无业务 API 也允许登录，后续访问仍需实际授权。

[![FullPower ApplicationConfiguration 与配置值](design/application-configuration.png)](design/application-configuration.svg)

###### 9.2.3.3.9 ConstraintRule 聚合

[ConstraintRule](../backend/src/main/java/com/municipal/rbaccore/service/fullpower/domain/model/constraint/ConstraintRule.java) · 规则将具体判断交给规则类型，再核对配置快照。已有配置冲突时拒绝变更，不能先提交再补救。

[![FullPower ConstraintRule 聚合根及直接协作对象](design/aggregate-constraintrule.png)](design/aggregate-constraintrule.svg)

### 9.3 三种模型差异最大的 API 设计

五组接口各自回答一个问题。人员授权关注谁能授撤，继承关注谁检查成环，角色选权关注修改哪个对象，应用配置关注何时追加鉴权，授权约束关注谁发现配置冲突。

| 接口 | Structured | DDD | FullPower |
| --- | --- | --- | --- |
| [替换人员角色](#931-人员角色整体替换) | 服务逐项授撤 | 委派对象判定，人员产生新实例 | 人员查目录后改变自身 |
| [替换父角色](#932-整体替换父角色并防环) | 逐个遍历父实体 | 图快照返回父边变更值 | 子角色查询全图并更新父编号 |
| [角色选权](#933-角色权限整体替换) | 直接检查实体 | 新角色保留原身份 | 原角色替换权限集合 |
| [应用配置](#934-应用配置) | 服务判断授权变化 | 新配置通过附加鉴权后保存 | 配置对象按需调用鉴权函数 |
| [授权约束](#935-rbac2-授权约束) | 双层循环逐项检查 | 成员快照返回违规编号 | 规则主动拒绝违规配置 |

类图以服务为中心，摘录相关成员。顺序图聚焦决策和写回，省略共同的 HTTP 绑定、根锁与锁后鉴权、结果转换和提交。`apply(actor)` 表示执行服务传入的回调。类图的实线空心三角表示接口继承，虚线空心三角表示类实现接口。红色异常路径终止本次操作，后续消息只属于成功路径。点击图片可打开矢量图。

#### 9.3.1 人员角色整体替换

入口为 [UserController.replaceRoles](../backend/src/main/java/com/municipal/rbaccore/api/user/UserController.java)，对应 `PUT /api/users/{id}/roles`。例如目标原有角色 7、9，操作者只能撤销 9，可以授予 12。提交 `{"expectedIds":[7,9],"ids":[7,12]}` 时，7 原样保留，9 和 12 分别检查撤回与授予资格。若漏掉 7 且无权撤销，整次拒绝。这里的数字是示例编号。

入口按真实方法与路径鉴权。服务在 MySQL 的 READ_COMMITTED 写事务取得可信组织根锁后，重新校验身份与当前操作权限，再读取目标、范围及现有角色。人员保护优先于角色选择。传入的 expectedIds 已过期时返回 409 USER_ROLES_CHANGED，未传时没有这层乐观检查。新增要核对启用、所在部门可用、管理级别与含父链的权限子集。既有项撤回按当前事实判断。

##### 9.3.1.1 Structured

###### 9.3.1.1.1 类图

[StructuredUserManagementService](../backend/src/main/java/com/municipal/rbaccore/service/structured/user/StructuredUserManagementService.java) · 服务持有人员、角色仓储和管理资格组件，直接更新 JPA 实体。

[![Structured 人员授权类图](design/class-structured-personnel.png)](design/class-structured-personnel.svg)

###### 9.3.1.1.2 顺序图

服务检查新增和撤回，移除不再保留的角色，再对所有选中项调用 `assignRole`。原有角色由集合去重。

[![Structured 人员授权顺序图](design/sequence-personnel-structured.png)](design/sequence-personnel-structured.svg)

##### 9.3.1.2 DDD

###### 9.3.1.2.1 类图

[DddUserManagementService](../backend/src/main/java/com/municipal/rbaccore/service/ddd/application/user/DddUserManagementService.java) · 服务持有领域仓储。`UserRoleAssignment` 持有目标授权事实，通过策略核对授撤资格。适配器负责把新状态写入实体。

[![DDD 人员授权类图](design/class-ddd-personnel.png)](design/class-ddd-personnel.svg)

###### 9.3.1.2.2 顺序图

服务先加载候选和继承关系。`replaceWith` 校验实际变化，再调用 `User.replaceRoles` 返回新对象。预期集合过期时由 `DddWrite` 将领域异常转换为 409。

[![DDD 人员授权顺序图](design/sequence-personnel-ddd.png)](design/sequence-personnel-ddd.svg)

##### 9.3.1.3 FullPower

###### 9.3.1.3.1 类图

[FullPowerUserManagementService](../backend/src/main/java/com/municipal/rbaccore/service/fullpower/application/user/FullPowerUserManagementService.java) · `User` 通过 `RoleCatalog` 查询所选角色与继承图。服务持有的 `RoleRepository` 扩展该接口，保存人员另用 `UserRepository`。

[![FullPower 人员授权类图](design/class-fullpower-personnel.png)](design/class-fullpower-personnel.svg)

###### 9.3.1.3.2 顺序图

`changeRoles` 先确认委派目标和预期版本，再向目录取数。授撤校验全部通过后，服务保存原来的 `person` 实例。

[![FullPower 人员授权顺序图](design/sequence-personnel-fullpower.png)](design/sequence-personnel-fullpower.svg)

##### 授权提交与回滚

写回后 retainOne 要求同一位启用的可信根直属用户同时具备有效五级、登录和完整 K17，并执行 constraints.validateCurrent。保存或 flush 尚未提交。最后维护者或 RBAC2 约束失败均回滚人员关联。审计记录拒绝不表示业务已提交。提交后原令牌在下一请求依当前授权判断，JWT 不携带权限快照。人员分配不建立课程档案。

核对 [R26 授撤与子集、R27 根锁保护](backend-test-cases.md)、[HTTP](../backend/src/test/java/com/municipal/rbaccore/r26/R26PersonnelRoleGrantHttpTest.java)、[满血聚合](../backend/src/test/java/com/municipal/rbaccore/r26/R26FullPowerUserAggregateTest.java)和 [R25 约束](../backend/src/test/java/com/municipal/rbaccore/r25/R25RoleConstraintHttpTest.java)。

#### 9.3.2 整体替换父角色并防环

对 [角色继承入口](../backend/src/main/java/com/municipal/rbaccore/api/role/RoleHierarchyController.java) 提交 `PUT /api/roles/{id}/parents`。假设 B 已继承 A，给 A 设置父角色 B 会产生环。三套实现都应返回 `409 ROLE_INHERITANCE_CYCLE` 并保留原父边。下面按各自判断环的位置阅读，成功路径才会写入。

##### 9.3.2.1 Structured

###### 9.3.2.1.1 类图

[StructuredRoleHierarchyService](../backend/src/main/java/com/municipal/rbaccore/service/structured/role/StructuredRoleHierarchyService.java) · 服务持有全局写入组件和 JPA 仓储，静态方法 `StructuredRoleGraph.reachable` 直接遍历托管实体。

[![Structured 角色继承类图](design/class-structured-role-hierarchy.png)](design/class-structured-role-hierarchy.svg)

###### 9.3.2.1.2 顺序图

服务对每个候选父角色向上查找，若能回到子角色则立即抛出 409。全部通过才替换实体的直接父集合。

[![Structured 角色继承顺序图](design/sequence-role-hierarchy-write-structured.png)](design/sequence-role-hierarchy-write-structured.svg)

##### 9.3.2.2 DDD

###### 9.3.2.2.1 类图

[DddRoleHierarchyService](../backend/src/main/java/com/municipal/rbaccore/service/ddd/application/role/DddRoleHierarchyService.java) · `RoleHierarchy` 持有角色与父边快照。`RoleRepository` 接收 `ParentChange`，适配器负责转换成持久化关联。

[![DDD 角色继承类图](design/class-ddd-role-hierarchy.png)](design/class-ddd-role-hierarchy.svg)

###### 9.3.2.2.2 顺序图

服务准备快照和候选。`RoleHierarchy.replaceParents` 逐项检查可达性，成功后返回变更值。服务保存并重读继承关系。

[![DDD 角色继承顺序图](design/sequence-role-hierarchy-write-ddd.png)](design/sequence-role-hierarchy-write-ddd.svg)

##### 9.3.2.3 FullPower

###### 9.3.2.3.1 类图

[FullPowerRoleHierarchyService](../backend/src/main/java/com/municipal/rbaccore/service/fullpower/application/role/FullPowerRoleHierarchyService.java) · `Role` 接收操作者、可信根和窄接口 `RoleCatalog`。`findForInheritance` 加载可修改父边的子角色实例。

[![FullPower 角色继承类图](design/class-fullpower-role-hierarchy.png)](design/class-fullpower-role-hierarchy.svg)

###### 9.3.2.3.2 顺序图

子角色在 `inheritFrom` 内核对可信根、加载候选和当前图。逐个调用 `reaches`，没有环才替换自身父编号。服务取得 `parentChange()` 并保存。

[![FullPower 角色继承顺序图](design/sequence-role-hierarchy-write-fullpower.png)](design/sequence-role-hierarchy-write-fullpower.svg)

核对 [R24 继承 HTTP 用例](../backend/src/test/java/com/municipal/rbaccore/r24/R24RoleHierarchyHttpTest.java)与 [R25 约束回归](../backend/src/test/java/com/municipal/rbaccore/r25/R25RoleConstraintHttpTest.java)。父边变更还需满足授权约束与最后维护者保护。

#### 9.3.3 角色权限整体替换

`PUT /api/roles/{id}/permissions` 替换角色的直接权限。假设所选权限中有一项已停用，整个请求应返回 400，原有关系保持不变。选权不改变继承边。

##### 9.3.3.1 Structured

###### 9.3.3.1.1 类图

[StructuredRoleService](../backend/src/main/java/com/municipal/rbaccore/service/structured/role/StructuredRoleService.java) · 服务同时持有角色和权限的 JPA 仓储。

[![Structured 角色权限整体替换类图](design/class-structured-permissions.png)](design/class-structured-permissions.svg)

###### 9.3.3.1.2 顺序图

服务先查已有授权的应用归属，再检查候选数量、启用状态和应用范围。全部通过后修改托管实体。

[![Structured 角色权限整体替换顺序图](design/sequence-permissions-structured.png)](design/sequence-permissions-structured.svg)

##### 9.3.3.2 DDD

###### 9.3.3.2.1 类图

[DddRoleService](../backend/src/main/java/com/municipal/rbaccore/service/ddd/application/role/DddRoleService.java) · 领域仓储按选择值 `Permission.Selection requested` 加载权限，角色负责判定完整性与可选性。

[![DDD 角色权限整体替换类图](design/class-ddd-permissions.png)](design/class-ddd-permissions.svg)

###### 9.3.3.2.2 顺序图

角色逐项调用 `selectableIn`。成功时用原身份和新权限构造另一个角色实例，应用服务保存返回值。

[![DDD 角色权限整体替换顺序图](design/sequence-permissions-ddd.png)](design/sequence-permissions-ddd.svg)

##### 9.3.3.3 FullPower

###### 9.3.3.3.1 类图

[FullPowerRoleService](../backend/src/main/java/com/municipal/rbaccore/service/fullpower/application/role/FullPowerRoleService.java) · 角色持有直接权限，服务负责仓储调用。

[![FullPower 角色权限整体替换类图](design/class-fullpower-permissions.png)](design/class-fullpower-permissions.svg)

###### 9.3.3.3.2 顺序图

候选校验与 DDD 相同。区别发生在成功路径，角色用 `Set.copyOf` 更新自身并返回 `this`，原实例交回仓储。

[![FullPower 角色权限整体替换顺序图](design/sequence-permissions-fullpower.png)](design/sequence-permissions-fullpower.svg)

#### 9.3.4 应用配置

`POST /api/systems/{id}/configuration/save` 只接收 `{plan}`，调用 `ApplicationConfigurationUseCase.save` 保存配置。更新资源、权限树时只需配置写权限。实际改变角色授权时另需角色选权权限，缺少时返回 403，整次保存回滚。三套实现的差异在于谁判断角色授权发生变化、何时追加鉴权。保存不改变应用启停。

##### 9.3.4.1 Structured

###### 9.3.4.1.1 类图

[StructuredApplicationConfigurationService](../backend/src/main/java/com/municipal/rbaccore/service/structured/configuration/StructuredApplicationConfigurationService.java) · 服务引用应用、资源、权限和角色仓储，并依赖管理鉴权接口。

[![Structured 应用配置类图](design/class-structured-configuration.png)](design/class-structured-configuration.svg)

###### 9.3.4.1.2 顺序图

服务比较当前配置和请求，授权有变化时检查角色选权权限，再由 `persist` 写回。接口、权限和角色关联在同一事务中提交。

[![Structured 应用配置顺序图](design/sequence-configuration-structured.png)](design/sequence-configuration-structured.svg)

##### 9.3.4.2 DDD

###### 9.3.4.2.1 类图

[DddApplicationConfigurationService](../backend/src/main/java/com/municipal/rbaccore/service/ddd/application/configuration/DddApplicationConfigurationService.java) · 仓储装配当前应用配置对象，服务将请求转换为配置值。

[![DDD 应用配置类图](design/class-ddd-configuration.png)](design/class-ddd-configuration.svg)

###### 9.3.4.2.2 顺序图

`configure` 产生校验后的新配置。原配置通过 `changesGrants` 比较角色授权，服务按需追加鉴权，通过后才保存新对象。

[![DDD 应用配置顺序图](design/sequence-configuration-ddd.png)](design/sequence-configuration-ddd.svg)

##### 9.3.4.3 FullPower

###### 9.3.4.3.1 类图

[FullPowerApplicationConfigurationService](../backend/src/main/java/com/municipal/rbaccore/service/fullpower/application/configuration/FullPowerApplicationConfigurationService.java) · 服务将附加鉴权封装成 `BooleanSupplier` 传入应用配置对象。

[![FullPower 应用配置类图](design/class-fullpower-configuration.png)](design/class-fullpower-configuration.svg)

###### 9.3.4.3.2 顺序图

配置值对象先校验请求，发现角色授权变化才调用传入的鉴权函数。通过后返回新的配置值，由应用服务保存，原快照不变。

[![FullPower 应用配置顺序图](design/sequence-configuration-fullpower.png)](design/sequence-configuration-fullpower.svg)

#### 9.3.5 RBAC2 授权约束

`POST /api/role-constraints` 与 `PUT /api/role-constraints/{id}` 均进入 `RoleConstraintUseCase.save`。服务校验定义与成员后先写入规则。以下顺序图从 `retainOne` 调用 `validateCurrent` 开始，展示提交前的实际差异。若某员工经继承同时持有两个互斥角色，返回 `409 RBAC_CONSTRAINT_VIOLATION`，本次写入回滚。

发现冲突后，校验器在写事务中取得冲突成员、直接授予角色和继承来源。异常 [ConstraintConflict](../backend/src/main/java/com/municipal/rbaccore/service/port/error/ConstraintConflict.java) 保留这些事实，避免回滚后再查得到不同的结果。共享接口层的 [ConstraintText](../backend/src/main/java/com/municipal/rbaccore/api/role/ConstraintText.java) 负责生成中文说明和高亮编号。列表也通过该类展示规则条件及成员名称。授权判定保留在各自的业务实现中。

##### 9.3.5.1 Structured

###### 9.3.5.1.1 类图

[StructuredConstraintService](../backend/src/main/java/com/municipal/rbaccore/service/structured/constraint/StructuredConstraintService.java) · 校验器使用规则实体、关系查询和按类型注册的处理器。

[![Structured RBAC2 授权约束类图](design/class-structured-constraints.png)](design/class-structured-constraints.svg)

###### 9.3.5.1.2 顺序图

首次遇到一种关系时装配成员集合。外层遍历规则，内层逐主体调用 `permits`，首个冲突终止检查。

[![Structured RBAC2 授权约束顺序图](design/sequence-constraints-structured.png)](design/sequence-constraints-structured.svg)

##### 9.3.5.2 DDD

###### 9.3.5.2.1 类图

[DddConstraintService](../backend/src/main/java/com/municipal/rbaccore/service/ddd/application/role/DddConstraintService.java) · 领域仓储提供规则，查询网关提供关系，成员快照负责求出违规主体。

[![DDD RBAC2 授权约束类图](design/class-ddd-constraints.png)](design/class-ddd-constraints.svg)

###### 9.3.5.2.2 顺序图

`violation` 遍历主体，逐个调用规则的 `rejects`。校验器用返回的编号构造业务异常。

[![DDD RBAC2 授权约束顺序图](design/sequence-constraints-ddd.png)](design/sequence-constraints-ddd.svg)

##### 9.3.5.3 FullPower

###### 9.3.5.3.1 类图

[FullPowerConstraintService](../backend/src/main/java/com/municipal/rbaccore/service/fullpower/application/role/FullPowerConstraintService.java) · 规则、成员快照和类型策略共同决定已有配置是否合法。

[![FullPower RBAC2 授权约束类图](design/class-fullpower-constraints.png)](design/class-fullpower-constraints.svg)

###### 9.3.5.3.2 顺序图

校验器逐条调用 `requireSatisfiedBy`。规则向成员快照查询冲突并抛出领域异常，校验器负责翻译。

[![FullPower RBAC2 授权约束顺序图](design/sequence-constraints-fullpower.png)](design/sequence-constraints-fullpower.svg)

### 9.4 七项设计原则

| 原则 | 可检查的决定 | 收益与局限 |
| --- | --- | --- |
| 单一职责 | UserController 转换请求，UserRoleAssignment 判委派，JpaUserRepositoryAdapter 保存 | HTTP 字段调整不触及授予规则。Structured 的人员服务仍集中多个流程 |
| 开闭 | 三套校验器注入各自的规则类型列表，按类型代码查找；页面按类型元数据展示上下限或必需成员 | 在既有参数范围内，新增规则只需实现并注册类型。TC-R25-G 用奇数组合验证。需要全新参数时，须扩展契约和表单 |
| 里氏替换 | 三个 replaceRoles 接受同一命令并遵守相同拒绝、回滚和结果约定 | 可用 R26、R27 替换验证。仅接口签名相同无法证明锁后行为相同 |
| 依赖倒置 | DDD 依赖 UserRepository，FullPowerJpaUserRepositoryAdapter 实现满血版自己的端口 | 持久化可独立替换。每套映射都要保护字段和关联完整性 |
| 接口隔离 | FullPower 的 User 只接收 RoleCatalog，RoleRepository 扩展该接口 | 聚合拿不到保存父边的操作。目录仍可能发生 I/O |
| 迪米特 | User.changeRoles 委派给 canAssign、canRemove，角色自己判断 permitsDelegation | 调用者无需遍历角色内部结构。跨对象事实仍要在同一事务取得 |
| 合成复用 | DDD 组合角色指派与资格判定对象，满血服务组合 FullPowerWrite | 避免用共同业务基类耦合三套实现。同一规则修改后仍需逐套核对 |

### 9.5 接口索引

<details>
<summary>展开 61 个 HTTP 操作的用例方法与选图依据</summary>

| HTTP 操作 | 用例方法 | 差异图或省略原因 |
| --- | --- | --- |
| `POST /api/auth/login` | `AuthenticationUseCase.login` | 凭据验证、登录资格校验和签发顺序相同 |
| `POST /api/auth/logout` | `AuthenticationUseCase.logout` | 共同撤销当前令牌 |
| `PUT /api/me/password` | `AuthenticationUseCase.changePassword` | 共同的锁后认证与提交后撤销。Structured 改实体，DDD 返回新人员，FullPower 由人员核验并更新自身 |
| `GET /api/me` | `AuthenticationUseCase.me` 或 `ReactiveIdentityUseCase.management` | FullPower 使用[响应式读取](#33-fullpower-高频身份读取) |
| `GET /api/me/workbench` | `AuthenticationUseCase.workbench` | 共用工作台投影和历史查询 |
| `GET /api/me/permissions` | `AuthenticationUseCase.myPermissions` | 共用按应用分组和来源去重的查询流程 |
| `GET /api/departments/tree` | `UserQueryUseCase.tree` | 共用根节点与子树投影顺序 |
| `GET /api/users` | `UserQueryUseCase.list` | 复用筛选、计数及分页 |
| `POST /api/users` | `UserManagementUseCase.create` | 相同校验与保存次序，仅构造对象不同 |
| `GET /api/users/import/template` | `EmployeeImportUseCase.template` | 共同按当前管理范围构造 Excel 选项 |
| `POST /api/users/import/preview` | `EmployeeImportUseCase.preview` | 校验工作簿并返回问题行 |
| `POST /api/users/import/confirm` | `EmployeeImportUseCase.confirm` | 在锁内重新确认范围及标识，整批提交 |
| `GET /api/users/{id}/roles` | `UserManagementUseCase.roles` | 仅角色读取和锁定标记投影 |
| `GET /api/users/{id}/permissions` | `UserQueryUseCase.effectivePermissions` | 复用本人权限投影，增加目标读取鉴权 |
| `PUT /api/users/{id}/roles` | `UserManagementUseCase.replaceRoles` | [人员角色整体替换](#931-人员角色整体替换) |
| `GET /api/users/{id}/assignable-roles` | `UserManagementUseCase.assignableRoles` | 均先过滤再分页 |
| `PATCH /api/users/{id}/status` | `UserManagementUseCase.disable` | 相同保护和停用顺序 |
| `PUT /api/users/{id}/profile` | `UserManagementUseCase.updateProfile` | 复用人员写入的锁和目标保护，仅写回三项资料。各策略的决策位置见下文 |
| `PUT /api/users/{id}/department` | `UserManagementUseCase.move` | 调动核查两个部门范围，人员状态写回已在 9.3.1 对照 |
| `GET /api/roles` | `RoleUseCase.list` | 共用筛选、计数及分页 |
| `POST /api/roles` | `RoleUseCase.create` | 差异仅在对象构造 |
| `PATCH /api/roles/{id}` | `RoleUseCase.patch` | 差异仅在对象更新方式 |
| `DELETE /api/roles/{id}` | `RoleUseCase.deleteRole` | 仅移除无引用的自定义角色 |
| `GET /api/roles/{id}/permissions` | `RoleUseCase.selected` | 共同集合读取，不画 |
| `PUT /api/roles/{id}/permissions` | `RoleUseCase.replacePermissions` | [角色权限整体替换](#933-角色权限整体替换) |
| `GET /api/roles/{id}/parents` | `RoleHierarchyUseCase.parents` | 读取直接父边与祖先，不执行防环写入 |
| `PUT /api/roles/{id}/parents` | `RoleHierarchyUseCase.replaceParents` | [整体替换父角色并防环](#932-整体替换父角色并防环) |
| `GET /api/systems` | `ResourceUseCase.systems` | 共同目录读取，不画 |
| `GET /api/permissions/tree` | `ResourceUseCase.tree` | 共同只读投影，不画 |
| `GET /api/api-resources` | `ResourceUseCase.apis` | 分页读仅查询边界不同 |
| `PATCH /api/permissions/{id}` | `ResourceUseCase.patchPermission` | 父级校验和保存次序一致 |
| `PATCH /api/api-resources/{id}` | `ResourceUseCase.patchApi` | 仅切换状态，写入对象不同 |
| `GET /api/permissions/{id}/apis` | `ResourceUseCase.mapping` | 共同集合读取，不画 |
| `PUT /api/permissions/{id}/apis` | `ResourceUseCase.replaceMapping` | 同应用校验及完整替换顺序一致 |
| `GET /api/authorization-logs` | `AuditLogUseCase.list` | 复用审计查询网关和游标分页 |
| `GET /api/authorization-logs/{id}` | `AuditLogUseCase.detail` | 共用审计详情查询网关 |
| `GET /api/departments` | `DepartmentUseCase.list` | 复用组织树投影 |
| `POST /api/departments` | `DepartmentUseCase.create` | 父子类型、重名校验和保存顺序一致 |
| `PATCH /api/departments/{id}` | `DepartmentUseCase.rename` 或 `DepartmentRoleUseCase.setAvailability` | 按字段执行部门改名或设置角色可用范围 |
| `DELETE /api/departments/{id}` | `DepartmentUseCase.delete` | 先查引用再逻辑删除，仅查询边界不同 |
| `POST /auth/login` | `ApplicationIdentityUseCase.login` | 凭据、应用准入及签发顺序相同 |
| `GET /auth/me` | `ApplicationIdentityUseCase.current` 或 `ReactiveIdentityUseCase.external` | FullPower 使用[响应式读取](#33-fullpower-高频身份读取) |
| `GET /auth/permissions/{permission}` | `ApplicationIdentityUseCase.allowed` | 复用短码集合后判断成员资格 |
| `GET /auth/users/{userId}` | `ApplicationIdentityUseCase.user` | 共用准入与最小人员投影 |
| `POST /auth/logout` | `ApplicationIdentityUseCase.logout` | 共用应用令牌撤销流程 |
| `GET /auth/departments` | `ApplicationIdentityUseCase.departments` | 共用部门投影与计数 |
| `GET /auth/departments/{departmentId}/users` | `ApplicationIdentityUseCase.departmentUsers` | 共用直属人员分页网关 |
| `GET /auth/api-permissions` | `ApplicationIdentityUseCase.apiPermissions` | 复用当前应用投影，仅筛选位置不同 |
| `GET /auth/api-permissions/{operationId}` | `ApplicationIdentityUseCase.apiAllowed` | 按当前受众的权限目录判定短码 |
| `POST /api/systems` | `ResourceUseCase.createSystem` | 登记并启用应用，创建登录资格，不授予角色 |
| `PATCH /api/systems/{id}` | `ResourceUseCase.patchSystem` | 维护名称、启用状态及可选的入口地址 |
| `DELETE /api/systems/{id}` | `ResourceUseCase.removeSystem` | 停用应用，保留原配置和授权 |
| `DELETE /api/systems/{id}/registration` | `ResourceUseCase.deleteRegistration` | 清理误建登记及默认登录资格 |
| `GET /api/systems/page` | `ResourceUseCase.searchSystems` | 分页读仅查询边界不同 |
| `GET /api/systems/{id}/configuration` | `ApplicationConfigurationUseCase.snapshot` | 共用指纹算法，仅装载方式不同 |
| `POST /api/systems/{id}/configuration/import` | `ApplicationConfigurationUseCase.preview` | 共用 OpenAPI 解析器 |
| `POST /api/systems/{id}/configuration/save` | `ApplicationConfigurationUseCase.save` | [应用配置](#934-应用配置) |
| `GET /api/role-constraints` | `RoleConstraintUseCase.list` | 按名称、关系与类型筛选，返回分页结果、类型目录与规则说明 |
| `POST /api/role-constraints` | `RoleConstraintUseCase.save` | [RBAC2 授权约束](#935-rbac2-授权约束) |
| `PUT /api/role-constraints/{id}` | `RoleConstraintUseCase.save` | [RBAC2 授权约束](#935-rbac2-授权约束) |
| `DELETE /api/role-constraints/{id}` | `RoleConstraintUseCase.remove` | 删除规则不执行新增或替换时的约束重验 |

</details>

编辑员工时，Structured 在事务内逐个核对手机号匹配的账号。DDD 由 `User.withProfile` 检查匹配结果并生成新快照。FullPower 的 `User.reviseProfile` 按需取得匹配事实并更新自身。三套实现都在根锁后重新鉴权，持久化时使用同一资料签名和手机号索引规则。该入口沿用人员写入顺序，不单独增加一组顺序图。

离线导入与首次授权都要先检查来源及回执，再决定是否写入。导入用例 `ImportUseCase.importDirectory` 和授权用例 `AuthorizationBootstrapUseCase.preview/initialize` 的流程相同，见[初始化与重跑](initialization.md)。

### 9.6 图件维护

在仓库根目录用 Node.js 执行以下命令。生成器使用 `sharp`，可通过 `UML_SHARP_MODULE` 指定本地安装位置。`docs/design` 只保留正文引用的同源 SVG 和 PNG。

```sh
node scripts/build-architecture-design.mjs
node scripts/build-concept-design.mjs
node scripts/build-authorization-design.mjs
node scripts/build-sequence-design.mjs
```

先按源码核实参与者、调用顺序和异常边界。生成后打开 PNG 检查框线、关联端、执行条和控制片段。自调用短条覆盖父条的一半。若一组图只剩名称和参数差异，删除该组定义、产物和正文引用，更新接口索引。
