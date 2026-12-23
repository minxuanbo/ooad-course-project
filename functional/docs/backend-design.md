# 独立函数式后端 · 设计方案

[需求与验收](requirements.md) · [构建与运行](../README.md) · [总体结构](#2-总体结构) · [共享用例契约](#4-共享用例契约) · [关键模块与用例](#5-关键模块与用例) · [人员授角模型](#92-决策模型) · [五组 API](#93-五组-api-设计) · [主工程对照](../../docs/backend-design.md#93-三种模型差异最大的-api-设计)

## 1. 设计目标

同一名员工原来持有角色 7、9，管理者希望调整为 7、12。数据库负责提供当前事实，业务函数要回答三个问题。哪些角色需要增加？哪些需要撤回？如果管理者无权撤回 9，能否只增加 12？

在本工程中，`RoleAssignments.decide` 接收目标员工的当前与期望角色集合、管理者级别和范围、部门挂载、角色及权限事实。允许变更时返回新增 12、撤回 9 的计划。缺少任一资格时返回拒绝和两个空集合。事务服务负责在锁内读取事实、解释结果、执行计划并检查写后状态。这样可以用普通 Java 值单独检验规则，也可以通过 HTTP 验证整个请求是否回滚。

## 2. 总体结构

[![独立函数式后端的入口、共享契约、业务和基础设施](design/overall-architecture.png)](design/overall-architecture.svg)

以人员授角为例，事务服务负责读写与编排，业务计算只操作传入的值。右侧列出会话和审计端口的具体实现。外部身份接口和离线命令沿用共享契约，在第 4 节说明。

### 2.1 分层职责

| 层次 | 代码位置 | 负责什么 |
| --- | --- | --- |
| HTTP 与离线入口 | 共享 `api`、`bootstrap` | 解析输入、调用用例、生成响应，或执行导入与首次授权命令 |
| 用例契约 | 共享 `service.port` | 定义命令、查询、结果、身份和技术接口 |
| 事务服务 | [service.functional](../backend/src/main/java/com/municipal/rbaccore/service/functional) 各业务包 | 鉴权、取锁、读取 JPA 实体、构造决策输入、执行变更和转换错误 |
| 业务计算 | [service.functional.core](../backend/src/main/java/com/municipal/rbaccore/service/functional/core) | 只使用传入的值、函数和协议类型。返回集合、变更计划、布尔判定或冲突信息 |
| 存储与技术服务 | 共享 `infrastructure` | MySQL 事务、身份令牌、数据保护、Redis 投影、MongoDB 审计及工作簿读取 |

静态方法本身不能保证计算可重复。`FunctionalRoleGraph.configured` 会查仓储，属于读取数据的步骤。它构造的 `RoleInheritance` 只持有父边快照，对同一组输入反复调用 `wouldCycle` 无需连接数据库。

### 2.2 五组写操作的职责变化

| 需求 | 原先在哪里作判断 | 现在由核心决定 | 事务服务保留的工作 |
| --- | --- | --- | --- |
| R26 员工授撤 | 服务先算出每项能否授予或撤回 | 根据角色级别、部门适用性、委派范围和完整权限上限算出实际增删及拒绝原因 | 锁后保护目标，按需读取关联，执行通过的差量 |
| R24 父角色 | 服务核对候选数量，图计算防环 | 核对编号，分别计算配置闭包、授权计划和生效路径 | 分阶段读父边，保存子角色 |
| R22 角色选权、R18 接口映射 | 服务组合登记检查、数量和关联判断 | 核对请求与实际编号，区分合法清空和非法替换，限制接口归属 | 按编号查实体，一次替换通过校验的关联 |
| R19 应用配置 | 服务分别比对指纹、问题列表和授权变化 | 按顺序返回过期、无效或可执行的配置与角色差量 | 读取并复用同一批实体，有授权差量才追加鉴权，保存后回读 |
| R25 授权约束 | 配置类判断参数，服务拼装成员，核心检查关系 | 校验三类规则的参数，区分触发端和必需端，冻结首个冲突及来源 | 注册规则，查询成员、写后配置和冲突名称，失败时抛错回滚 |

其余用例沿用现有边界。登录要核对当前会话、账号与口令，服务负责取这些事实。有效权限由 `RoleAccess.sources` 逐个直接角色计算。人员保护、调动与停用要核实锁后部门路径和双方级别，手机号冲突交给 `ProfileChanges` 判断。单人新增和表格导入都要在写入前核对标识占用，导入预检冻结行、部门索引和计数。受限删除用 `DeletionDecision` 检查引用，权限树和接口映射还要在同一事务查询目标与上级。最后维护者检查必须看到本次事务写入的实际关系。

## 3. 构建与实现选择

[独立 POM](../backend/pom.xml)将本工程源码和选定的公共源码收集到独立的 `target` 目录，由 javac 与 CloneFactory 0.0.2 一次编译。[FunctionalApplication](../backend/src/main/java/com/municipal/rbaccore/bootstrap/FunctionalApplication.java)启动运行配置。导入命令只装配导入所需服务。

| 比较项 | 独立函数式工程 | 主工程 |
| --- | --- | --- |
| 选择时机 | 构建独立 JAR，运行时固定 `functional` | 同一 JAR 启动时选择 `structured`、`ddd` 或 `fullpower` |
| 默认入口 | MVC，端口 8082 | 默认 MVC，端口 8081。FullPower 对两个本人查询使用 WebFlux 和 R2DBC |
| 发布边界 | [Dockerfile](../Dockerfile) 和 [Stack](../deploy/stack.yml) 单独维护 | 沿用主工程构建和部署入口 |
| 契约验证 | 独立测试与选定的共享测试在独立进程运行 | 三套实现分别运行公共套件及适用的专项验证 |

### 3.1 实现边界

两个工程在各自编译范围提供同名装配类。主包不包含函数式实现，独立包排除主工程三套业务、专用持久化适配器和响应式入口。两份 JAR 分进程使用。共用业务库时切换入口后须重新登录，进程内会话索引无法跨进程同步撤销。详见[双包与 Stack 验证](../tests)。

## 4. 共享用例契约

独立工程从[共享源码](../../backend/src/main/java/com/municipal/rbaccore/service/port)编译以下 16 个接口，分别由 [service.functional](../backend/src/main/java/com/municipal/rbaccore/service/functional) 中的服务实现。HTTP 和离线入口可以沿用同一套输入和结果定义。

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

- **请求与响应**。MVC 控制器校验 DTO，将输入交给用例，再把结果转成 VO。52 项管理操作和 9 项可选外部操作遵循[同一份 OpenAPI](../../api/openapi.yaml)，具体方法见[接口索引](../../docs/backend-design.md#95-接口索引)。
- **决策输入**。事务服务读取当前账号、部门、角色和授权关系，只把本次判断所需的值交给业务函数。函数不接收 HTTP 请求、JPA 仓储或数据库连接。
- **决策结果**。业务函数返回判定、冲突原因或变更计划。事务服务负责执行计划、转换错误和回滚。例如人员授角失败时，`RoleAssignments.decide` 返回空的新增、撤回集合，服务不会部分写入。
- **授权与写入**。`ManagementAccessUseCase` 负责入口预检。写入时服务在根锁内重新取数，按最新事实执行判断。端口的输入不能替代当前授权。
- **导入与初始化**。`EmployeeImportUseCase` 处理在线批量新增员工。`ImportUseCase` 和 `AuthorizationBootstrapUseCase` 仅用于离线初始化，沿用主工程的输入与回执。
- **本人查询**。`GET /api/me` 和 `GET /auth/me` 分别使用认证和外部身份用例，由 MVC 与 JPA 处理。独立包不装配 FullPower 专用的响应式接口。

## 5. 关键模块与用例

| 模块 | 主要用例 | 规则重点 |
| --- | --- | --- |
| 登录与会话（[R01–R05](requirements.md#r01-使用工号或手机号登录)） | 登录、退出、改密、撤权后访问 | 服务只对唯一且启用的账号核验口令，再按当前授权检查入口。签发会话沿用已核验的身份。[PasswordChange](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/PasswordChange.java) 根据旧密码是否匹配、新旧密码是否相同决定能否修改，服务在提交后撤销本人会话。 |
| 工作台与有效权限（[R06–R08](requirements.md#r06-查看个人工作台并进入应用)） | 查看可进入的应用、菜单和权限来源 | [RoleAccess](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/RoleAccess.java) 按直接角色列出贡献权限的父角色。[MenuMapping](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/MenuMapping.java) 只折叠启用菜单已完整覆盖的基础 GET 读取。服务合并重复权限并保留来源，查看他人权限另行鉴权。 |
| 组织查询（[R09–R10](requirements.md#r09-查询部门和员工)） | 查询部门树、筛选员工、分页查看 | 服务按读取权限查询目录和各部门直属人数。[DepartmentTree](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/DepartmentTree.java) 按父节点建索引，按编号依次展开子树，累计人数并标出空叶子。分页总数和内容共用筛选条件。可授角色另按目标部门筛选。 |
| 部门管理（[R11–R12](requirements.md#r11-按管理范围和人员级别限制写入)） | 新增、改名、删除部门 | 服务取得目标和父节点，[OrganizationHierarchy](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/OrganizationHierarchy.java) 校验父子类型，按任职节点、范围、路由、角色归属和空节点标记计算可用操作。写入时复用任职节点保护规则，并重查占用和重名。 |
| 新增员工（[R13](requirements.md#r13-新增员工)） | 单人录入、Excel 批量导入 | 单人录入先由 `ProfileChanges.identifiers` 给出不重复的登录标识，按工号、手机号依次查重。[EmployeeImportDecision](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/EmployeeImportDecision.java) 根据表格行和目录快照判断整批数据，确认时服务重新读取目录并执行整批写入。 |
| 员工维护（[R14–R15](requirements.md#r14-编辑员工资料)） | 编辑资料、调动、停用 | [ProfileChanges](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/ProfileChanges.java) 根据匹配账号判断手机号能否使用。服务在锁内核实管理资格。`RoleAccess.withdrawals` 只撤销在原部门或目标部门不适用的直接角色，角色停用本身不会撤销分配。 |
| 应用管理（[R16](requirements.md#r16-管理应用登记)） | 登记、改名、配置地址、启停、删除 | [ApplicationConfigurationDecision](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/ApplicationConfigurationDecision.java) 提供初始登录资格并校验地址。新应用默认启用。[ApplicationUpdate](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/ApplicationUpdate.java) 区分地址省略与清空，并决定何时复核级别与存量配置。删除前由 [DeletionDecision](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/DeletionDecision.java) 核对保护条件和引用。 |
| 资源与应用配置（[R17–R19](requirements.md#r17-登记应用接口)） | 登记 API、维护权限树、预览和保存配置 | [ApplicationConfigurationDecision](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/ApplicationConfigurationDecision.java) 先比配置指纹，再校验映射并识别授权变更。单独调整权限树时，[PermissionTree](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/PermissionTree.java) 按应用、类型和父链逐项校验，拒绝后不修改节点。服务核实应用，变更授权时另查选权权限。 |
| 应用隔离（[R20](requirements.md#r20-隔离不同应用的授权和浏览器来源)） | 校验令牌受众、访问来源和资源归属 | 服务校验令牌受众和浏览器来源，[ApplicationPermissions](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/ApplicationPermissions.java) 只根据目标应用的有效映射计算权限。 |
| 角色与部门可用范围（[R21](requirements.md#r21-维护角色及部门可用范围)） | 维护角色、设置部门可用角色、删除空角色 | `RoleAccess.availability` 决定是否核对员工占用，以及写入允许、显式排除或移除挂载。设置可用关系不授角，删除角色前由 [DeletionDecision](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/DeletionDecision.java) 检查引用。 |
| 角色选权（[R22–R23](requirements.md#r22-为角色分配应用权限)） | 替换角色权限、合并多角色授权 | [PermissionAssignments](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/PermissionAssignments.java) 检查候选权限及可授子集。服务保存整组选择，读取时合并多条授权路径。 |
| 角色继承（[R24](requirements.md#r24-通过父角色继承权限)） | 替换父角色、计算继承权限 | [RoleInheritance](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/RoleInheritance.java) 对父边快照去重遍历并检查环。配置关系保留停用角色，计算有效权限时在不适用的节点停止。 |
| 授权约束（[R25](requirements.md#r25-设置角色和权限的组合约束)） | 查询、新建、修改和删除约束 | 服务[注册规则](../backend/src/main/java/com/municipal/rbaccore/service/functional/constraint/FunctionalConstraintTypes.java)并按规则涉及的关系读取配置。[ConstraintRules](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/ConstraintRules.java) 检查基数、互斥和共现，返回首个冲突，服务将其转为 409。 |
| 员工授权与维护者保护（[R26–R27](requirements.md#r26-为员工分配或撤销角色)） | 分配、撤销角色，复核维护资格 | [RoleAssignments](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/RoleAssignments.java) 计算实际增删，任一项无权操作就拒绝整组变更。服务再核实至少一名根直属员工仍具备完整维护资格。 |
| 外部身份与目录（[R28–R30](requirements.md#r28-查询当前应用中的本人身份)） | 查询本人、核验操作权限、查询员工与部门 | [ApplicationPermissions](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/ApplicationPermissions.java) 生成本人身份和有效短码，区分操作未登记、已登记未获授和已获授。服务验证当前应用及目录路由，缓存失效时从同一数据库快照读取。 |
| 课程接入（[R31–R32](requirements.md#r31-首次建立课程身份)） | 首次建立档案、进入教师端或学生端 | 独立工程只提供统一身份协议。首次接入脚本建立档案，课程端自行检查教师或学生身份及业务对象权限。 |
| 鉴权日志（[R33–R34](requirements.md#r33-记录并保护鉴权日志)） | 记录判定、筛选日志、翻页、查看详情 | 过滤器和切面记录最终判定。日志菜单包含详情，服务逐次复核访问资格，MongoDB 按首次查询的快照上界翻页。 |
| 离线初始化（[R35–R36](requirements.md#r35-安全初始化组织和员工)） | 导入组织和账号、首次授权、核对回执 | [DirectoryImport](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/DirectoryImport.java) 先排好父子顺序，父级缺失或出现环就拒绝整批。[InitialGrants](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/InitialGrants.java) 对首次授权补齐菜单并去重。服务读取回执，在事务中执行计划。已有成功回执时保留后续修改。 |
| 资料与关系保护（[R37](requirements.md#r37-保护员工资料和授权关系)） | 保存和校验账号资料、员工角色及角色权限 | 技术适配器负责 BCrypt、AES 和 HMAC。服务使用通过完整性校验的数据，资料、授权关系及其签名在同一事务中更新。 |

### 5.1 工程与运行边界

- **R38 独立构建。** 函数式工程共用 HTTP 契约和持久化适配器，独立编译、测试和打包。核心只能依赖允许的 Java 值类型、协议和核心内部类型。
- **R39 写入一致性。** 事务服务先取共同根锁，再重新鉴权，按需加载本次事实。核心不持有仓储或事务。写入后仍须从事务内读取最新关系，核对授权约束和最后一名维护者。
- **R40 本人查询。** 先验证本次请求的会话、应用和准入，再按授权版本读取缓存。缓存未命中或 Redis 不可用时回到同一数据库快照，不能用缓存代替入口校验。
- **R41 响应式查询。** 仅主工程 FullPower 提供 WebFlux 和 R2DBC 路径。独立工程走 MVC，只检验共享日志切面不会提前订阅。

## 6. MySQL 物理设计约定

函数式服务将锁内读取的实体转为不可变输入，纯函数给出变更计划，服务再将结果写入共享的 `rbac_core`。独立镜像沿用相同的表、索引与触发器，不额外创建计划表或副本。完整字段、长度与外键见[物理字典](../../docs/database-design.md#physical-model)。

### 6.1 基础规则

- MySQL 8.4 使用 InnoDB，表和列采用 `snake_case`。18 张表统一使用 `utf8mb4` 与 `utf8mb4_0900_bin`，登录标识按字符串精确匹配，保留前导零。
- 六个核心实体使用 `BIGINT AUTO_INCREMENT` 主键。多对多关系以双方 ID 构成联合主键，应用配置沿用应用 ID，缓存版本表只允许 `id = 1`。
- 员工密码保存 BCrypt 摘要，姓名、手机号保存 AES 密文。手机号精确检索使用 `phone_lookup`。用户资料、用户角色和角色权限分别用 `info_signature`、`roles_signature` 和 `permissions_signature` 校验。
- 新库依次执行[核心与授权 SQL](../../deploy/rbac-core-schema.sql)和[运行支撑 SQL](../../deploy/rbac-core-runtime.sql)，共 16 张和 2 张表。启动配置为 `sql.init.mode=never`、`hibernate.ddl-auto=validate`，不会自动建表或重做首次授权。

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
| 每个外部应用至多一份接入配置 | `application_profiles.system_id` 既是主键又引用应用 | 同一应用的登录资格必须启用，且不能映射业务接口 |

例如同时提交两个员工资料变更，两个计算结果都可能满足各自的输入条件。服务必须在锁后复查当前事实，最终由唯一索引阻止重复写入。计划中的 `ACCEPTED` 只表示通过本次计算，在事务提交前仍可能因唯一键、维护者保护或授权约束而回滚。

### 6.3 表分组

| 用途 | 表名 | 数量 |
| --- | --- | ---: |
| 核心实体 | `departments`、`users`、`roles`、`systems`、`permissions`、`api_resources` | 6 |
| 核心授权关系 | `user_roles`、`role_permissions`、`permission_apis` | 3 |
| 部门可用角色与继承 | `role_department_rules`、`role_inheritance` | 2 |
| RBAC2 规则及成员 | `role_constraints`、`role_constraint_roles`、`role_constraint_permissions` | 3 |
| 导入与授权回执 | `import_sources`、`bootstrap_receipts` | 2 |
| 应用接入 | `application_profiles` | 1 |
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

1. 函数式服务在根锁内复查授权，按不可变计划删除对应 `user_roles` 行并更新用户的关系签名。触发器在同一个事务中修改版本。多行写入可能产生多次版本更新。
2. 若会失去最后一名有效维护者或违反授权约束，整个事务回滚。原关系、签名和版本同时保留。
3. 提交成功后，新请求在同一快照中读取版本和授权事实，旧缓存键无法命中新版本。若另一个角色仍提供相同权限，员工仍可访问对应接口。

单行版本表让多实例共享撤权结果，代价是不同授权写入会竞争同一行。批量导入也会触发逐行更新。该设计优先保证撤权一致性，不能据此推断高并发写入的吞吐量。

## 7. 事务与一致性

### 7.1 普通写操作

[写入服务](../backend/src/main/java/com/municipal/rbaccore/service/functional/security/FunctionalWriteService.java)以 `MANDATORY` 加入外层写事务。它接收延迟鉴权的 `Supplier` 和执行变更的 `Function`。调用顺序如下。

1. [维护者保护服务](../backend/src/main/java/com/municipal/rbaccore/service/functional/security/FunctionalMaintenanceGuard.java)锁定可信根。常规授权写入使用 `READ_COMMITTED`，等待期间提交的撤权能被锁后查询读到。
2. 锁后调用鉴权函数。变更函数使用刚核实的身份，检查目标、装配输入并写回通过的结果。
3. 复核仍有同一名启用的根直属员工同时具备有效五级、RBAC 登录资格和完整的 17 项维护能力。随后校验授权约束。任一检查失败即回滚。
4. 业务写入与授权版本同时提交。本人信息等读取使用 `REPEATABLE_READ`，基于同一快照查版本和权限。Redis 失联时改读数据库。

`FunctionalEmployeeImportService` 读取部门范围和现有登录标识，`EmployeeImportDecision` 根据表格行与占用集合计算预检结果。确认时重新获取事实，全部通过后才逐人生成口令哈希并写入同一事务。应用和角色删除按当前引用事实判断，拒绝受保护或仍被使用的对象。删除应用与默认登录资格、入口资料同事务提交，随后撤销对应受众的会话。

### 7.2 数据库错误

计划通过后，数据库仍可能拒绝写入。以父角色替换为例，完整性或并发冲突返回 `409 DATA_CONFLICT`，其他数据访问失败返回 `500 INTERNAL_ERROR`。应在新事务中复查原关系和版本。过期的人员角色快照在执行计划前就返回 `409 USER_ROLES_CHANGED`。

### 7.3 审计日志

管理切面或请求过滤器记录最终判定。MongoDB 在独立事务中提交序号和事件。审计失败不改变 MySQL 结果，授权后的日志查询在存储不可用时返回 503。口令、令牌及原始登录输入不写入日志。

## 8. API、安全与错误

### 8.1 登录与认证

服务用 BCrypt 核对密码。Bearer JWT 标识账号与目标应用，每次请求均核验会话、账号、应用和登录资格。姓名和手机号使用 AES 加密，员工资料和两类授权关系使用 HMAC 校验。

### 8.2 全局 API 权限

管理端根据 HTTP 方法和路由模板核对当前授权。菜单包含对应的查看能力，写操作单独鉴权。例如鉴权日志菜单包含列表和详情，实际请求仍要核对各自的 API 映射。

### 8.3 对象级权限

取得目录读取权限后可查询全公司。写入服务在锁内读取部门、人员级别和委派范围，将这些值传给业务函数。课程端自行校验档案和课程对象权限。

### 8.4 配置项

[运行配置](../backend/src/main/resources/application-core-runtime.yml)默认关闭外部身份协议和缓存，分别由 `APP_IDENTITY_ENABLED` 和 `APP_CACHE_ENABLED` 控制。显式设置 `APP_BACKEND_STRATEGY` 时只接受 `functional`。签名、加密和数据库密钥由运行环境提供。

### 8.5 错误映射

[共享契约](../../docs/api-contract.md)将输入非法、凭据失效、权限不足、资源不存在和状态冲突分别映射为 400、401、403、404 和 409。未知故障返回 500，隐藏内部细节并保留请求标识。获权后审计存储暂时不可读时返回 503。

## 9. 函数式模型与设计差异

### 9.1 包图

[![三个业务入口的编译依赖与人员授角决策](design/package-functional.png)](design/package-functional.svg)

图中列出应用接入、角色选权和人员授角的编译依赖。事务服务实现共享用例接口，直接读写 JPA 仓储。人员服务把角色、部门、应用目录和权限事实传给 `RoleAssignments`，实体写回仍由服务执行。

### 9.2 决策模型

跨应用、组织和授权的业务概念见[全局概念模型](../../docs/backend-design.md#9221-全局概念模型)。下图展示独立工程如何用 [RoleAssignments](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/RoleAssignments.java) 表达一次变更。

[![授角事实、委派范围与不可变计划](design/assignment-model.png)](design/assignment-model.svg)

`Proposal` 冻结当前和目标角色、委派上下文、角色明细、操作者权限及登记应用。`Delegation` 保存管理者级别、管理资格、目标部门、可管理范围、目标祖先链、可委派权限及应用目录。每个 `Role` 提供级别、类别、启停、部门规则和计划权限。角色 7 原样保留，核心无需它的授撤依据。

[纯函数测试](../backend/src/test/java/com/municipal/rbaccore/r26/R26FunctionalGrantPlanTest.java)给出一名三级管理者，能管理部门 10，持有权限 51。角色 9 和 12 均向部门 10 开放，所需权限在管理者的权限范围内。角色 7 为二级，但包含管理者没有的权限 52，因此不能撤回。修改调用方的集合后，再次计算仍得到相同结果。另一组输入中，管理者不再持有权限 51，只有角色 9 需要它。结果为 `Rejection(9, REVOKE, PERMISSION_LIMIT)`，即使新增项单独合法也不执行。

[HTTP 测试](../backend/src/test/java/com/municipal/rbaccore/r26/R26FunctionalPersonnelRolesTest.java)使用专库生成的实际编号。先尝试撤掉受保护项并新增角色，收到 403 后查询原有两条关系。再保留受保护项并替换另一项，收到 200 后核对新集合。重放旧快照得到 409，数据库仍是成功后的集合。另一个请求在等待根锁时被撤销写权限，锁后返回 403 和 `PERMISSION_DENIED`，目标员工的角色保持原样。

| 当前 → 目标 | 资格与前提 | 可观察结果 |
| --- | --- | --- |
| {7, 9} → {7, 12} | 7 不可改，9 可撤，12 可授 | 只撤 9、加 12 |
| {7, 9} → {7, 12} | 9 不可撤 | 拒绝，增删集合均为空，人员保持原状 |
| {7, 9} → {7, 12} | 客户端提交的原集合为 {7} | 检测到旧快照，返回 409，跳过计划计算 |

#### 应用状态与边界

应用可用性用 `enabled` 表示。`Plan.status` 仅表示一次计算的结果，不写入应用目录。应用操作和授权边界如下。

| 操作 | 条件 | 结果 |
| --- | --- | --- |
| 登记 | 编码未占用，创建者为可信根直属有效五级且有新增及修改权限 | 默认启用，创建固定 `LOGIN`，不授予角色 |
| 保存配置 | 指纹有效，草稿合法，角色选权有变更时另验授权 | 更新接口、权限和所选角色授权，应用启停不变 |
| 启用 | 具备修改应用的权限和可信根直属有效五级资格，登录项有效 | 应用启用，无需预先配置业务 API 或授予角色 |
| 停用 | 通过操作权限与维护者保护检查 | 拒绝新登录和下一次访问，已有配置与授权保留 |
| 校验失败 | 如越权、指纹过期、违反约束或失去最后一名维护者 | 事务回滚，原状态和配置保留 |

### 9.3 五组 API 设计

下列顺序图从用例入口或提交前复核开始，省略第 7 节共用的事务步骤。红色异常路径终止本次调用，后面的写入只在成功路径发生。相同的登录、分页和基础读写流程不再重复绘图。

#### 9.3.1 人员角色整体替换

`PUT /api/users/{id}/roles` · R26 · [FunctionalUserManagementService](../backend/src/main/java/com/municipal/rbaccore/service/functional/user/FunctionalUserManagementService.java) · [主工程三种实现](../../docs/backend-design.md#931-人员角色整体替换)

`replaceRoles` 先复核目标保护，再调 `RoleAssignments.stale`。旧快照优先返回 409，之后才查询目标角色，缺失返回 400。对实际变化项，`needsScope` 和 `delegationFailure` 决定是否需要读取部门挂载与父链。越权证据足以拒绝时停止读取后续权限，允许时须覆盖完整计划权限。`decide` 独立复核这些事实。无权增授或撤回均返回 403。通过后才调用 `removeRole`、`assignRole` 和 `users.save`。

##### 类图

[![人员角色整体替换类图](design/class-personnel.png)](design/class-personnel.svg)

##### 顺序图

[![人员角色整体替换顺序图](design/sequence-personnel.png)](design/sequence-personnel.svg)

#### 9.3.2 整体替换父角色并防环

`PUT /api/roles/{id}/parents` · R24 · [FunctionalRoleHierarchyService](../backend/src/main/java/com/municipal/rbaccore/service/functional/role/FunctionalRoleHierarchyService.java) · [主工程三种实现](../../docs/backend-design.md#932-整体替换父角色并防环)

`replaceParents` 先用 [RoleInheritance.resolve](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/RoleInheritance.java) 核对父编号，缺失返回 404。再读取配置边，用 `wouldCycle` 防环。若 A 已继承 B，再让 B 继承 A，配置闭包会包含 B，即使 A 停用也返回 409。通过才调用 `replaceParents` 和 `saveAndFlush`。

`configured` 含停用边，供防环和约束检查。`planned` 保留可撤回的停用直接角色及启用父链，避免授权时遗漏将来可能生效的权限。`effective` 仅沿启用且适用的路径取权。每条直接来源单独追溯，菱形继承去重，级别和部门范围不随继承提高。

##### 类图

[![整体替换父角色并防环类图](design/class-inheritance.png)](design/class-inheritance.svg)

##### 顺序图

[![整体替换父角色并防环顺序图](design/sequence-inheritance.png)](design/sequence-inheritance.svg)

#### 9.3.3 角色权限整体替换

`PUT /api/roles/{id}/permissions` · R22、R23 · [FunctionalRoleService](../backend/src/main/java/com/municipal/rbaccore/service/functional/role/FunctionalRoleService.java) · [主工程三种实现](../../docs/backend-design.md#933-角色权限整体替换)

`replacePermissions` 先调用 [PermissionAssignments.registered](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/PermissionAssignments.java) 核实原授权，再查候选权限。`replacement` 校验具体编号、应用登记和启停。可跨应用选权，允许为停用的外部应用预配置。选中已停用权限返回 400。只有合法结果才执行 `role.replacePermissions` 和 `saveAndFlush`，其中空集合表示清空直接权限。另在 R18 中，`mapping` 要求每个接口与权限属于同一应用，跨应用映射整组拒绝。

##### 类图

[![角色权限整体替换类图](design/class-permissions.png)](design/class-permissions.svg)

##### 顺序图

[![角色权限整体替换顺序图](design/sequence-permissions.png)](design/sequence-permissions.svg)

#### 9.3.4 应用配置

`POST /api/systems/{id}/configuration/save` · R19 · [FunctionalApplicationConfigurationService](../backend/src/main/java/com/municipal/rbaccore/service/functional/configuration/FunctionalApplicationConfigurationService.java) · [主工程三种实现](../../docs/backend-design.md#934-应用配置)

`save` 通过 `load` 和 `project` 从同一批托管实体生成当前值。[配置草稿](../../backend/src/main/java/com/municipal/rbaccore/service/port/configuration/ApplicationConfigurationPlan.java)在构造时复制接口、权限和授权集合，也复制每项的映射键与权限码。调用方随后清空原列表，不会改变校验输入或重算结果。[ApplicationConfigurationDecision.decide](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/ApplicationConfigurationDecision.java) 先比指纹，过期返回 `Stale`（409），再校验权限树、接口映射和角色，错误返回 `Invalid`（400）。即使过期草稿同时有错误，仍先报告过期。

`Changes` 包含本应用的接口、权限和实际变化的角色授权。只有授权发生变化时才检查选权写权限，缺权返回 403。省略的角色保持原样。`persist` 复用已读实体，保存定义、父边、映射与本应用角色授权，刷新后由 `current` 回读。应用状态、入口地址、固定登录资格和其他应用授权不变。

##### 类图

[![应用配置类图](design/class-configuration.png)](design/class-configuration.svg)

##### 顺序图

[![应用配置顺序图](design/sequence-configuration.png)](design/sequence-configuration.svg)

#### 9.3.5 RBAC2 授权约束

`POST /api/role-constraints` · R25 · [FunctionalConstraintValidator](../backend/src/main/java/com/municipal/rbaccore/service/functional/constraint/FunctionalConstraintValidator.java) · [主工程三种实现](../../docs/backend-design.md#935-rbac2-授权约束)

[FunctionalConstraintService.save](../backend/src/main/java/com/municipal/rbaccore/service/functional/constraint/FunctionalConstraintService.java) 先校验规则定义，再按 [ConstraintRules.members](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/ConstraintRules.java) 的成员表核对对应目录。确认成员存在才执行 `row.replace` 和 `rules.save`。修改走 `PUT /api/role-constraints/{id}`。图中从维护者保护调用 `validateCurrent` 开始。每条规则绑定自己的判定函数，只有涉及的关系才会被查询。对去重父链中的配置检查基数、互斥和共现。若约定 A 要求 B，只持有 A 时冲突，只持有 B 时合法。首个违规主体触发 409，本次写入整体回滚。

`firstViolation` 按规则顺序和主体编号返回第一个冲突，冻结违规主体和每组直接、继承来源。事务服务补齐成员名称并抛出 `ConstraintConflict`。共享接口层从失败时的事实生成中文原因、调整建议和应高亮的编号，详见[授权约束的响应](../../docs/api-contract.md#rbac2-授权约束)。

##### 类图

[![RBAC2 授权约束类图](design/class-constraints.png)](design/class-constraints.svg)

##### 顺序图

[![RBAC2 授权约束顺序图](design/sequence-constraints.png)](design/sequence-constraints.svg)

### 9.4 七项设计原则

| 原则 | 在本工程中的体现与限制 |
| --- | --- |
| 单一职责 | `RoleAssignments` 从事实判断资格并生成差量。服务负责实时鉴权和持久化。 |
| 开闭 | 新约束可注册规则类型、参数判定和成员判定函数。若需要新的主体关系，还须扩展事实查询和契约。 |
| 里氏替换 | 用例实现应向共享 Controller 提供相同响应与错误。公共 HTTP 套件验证这一点，专属响应式传输单独验收。 |
| 依赖倒置 | Controller 依赖用例接口，核心函数接收值。事务服务直接依赖 JPA，持久化替换成本集中在这一层。 |
| 接口隔离 | 登录、角色继承、约束和接入分别定义端口。计算函数只获取所需字段。 |
| 迪米特法则 | `PermissionAssignments` 读取权限事实，避免在函数内遍历持久化关联或触发延迟加载。 |
| 合成复用 | 授予和撤回复用委派及权限子集判断，约束复用配置闭包。新增规则无需继承事务服务。 |

### 9.5 如何验证函数式边界

**讲解示例**　用员工换角色演示。先在普通 Java 测试里给出部门、级别、权限和两组角色，直接运行 `decide`。能撤 9 且能授 12 时返回两项差量。只要无权撤 9，两个差量都为空。接着用 HTTP 提交相同场景，查看数据库中的角色关系。这个过程分别验证决策和执行。

- **为什么还需要 Service？** 当前账号是否有权、父边是否已变、其他管理员是否仍有完整维护能力，都依赖数据库中的最新状态。服务在一个事务里读取、执行并复核这些事实。
- **怎样证明决策可以独立运行？** 用同一份不可变提案重复调用，修改外部集合、改变单项事实，分别断言结果稳定和拒绝原因。依赖检查只能限制可见类型。规则注册时还要审查传入函数，当前三种规则绑定到 `ConstraintRules` 的纯方法，取锁和延迟鉴权的回调只在事务层执行。
- **保存后才发现冲突怎么办？** 写入仍在事务中。维护者或约束校验失败会抛出业务异常，人员关系与授权版本一起回滚。成功时下一次请求读取新版本。
- **还有哪些限制？** 核心不验证数据库快照是否真实，也无法单独验证并发与缓存一致性。候选分页过滤、入口准入、目标保护和跨表维护者检查仍与读取时机紧密相关，需用集成测试验证。覆盖率不能替代这些断言。

### 9.6 复核与图件维护

[R38 依赖边界](../backend/src/test/java/com/municipal/rbaccore/r38/R38FunctionalBoundaryTest.java)检查核心依赖，[路由测试](../backend/src/test/java/com/municipal/rbaccore/r38/R38FunctionalRoutesTest.java)核对共享契约。[独立套件](../README.md#独立验证)另行运行和统计覆盖率。

在仓库根目录准备 Node.js 和 `sharp`，执行 `node scripts/build-functional-design.mjs`。可用 `UML_SHARP_MODULE` 指定本地依赖位置，用 `UML_OUTPUT_DIR` 指定临时输出目录。默认生成 13 组 SVG 和 PNG。修改决策时先核对 Java 字段、调用点与异常抛出位置，再检查类图连线和顺序图执行条。
