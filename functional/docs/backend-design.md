# 独立函数式后端 · 设计方案

[需求与验收](requirements.md) · [构建与运行](../README.md) · [总体结构](#2-总体结构) · [人员授角模型](#92-决策模型) · [五组 API](#93-五组-api-设计) · [主工程对照](../../docs/backend-design.md#93-三种模型差异最大的-api-设计)

## 1. 设计目标

同一名员工原来持有角色 7、9，管理者希望调整为 7、12。数据库负责提供当前事实，业务函数要回答三个问题。哪些角色需要增加？哪些需要撤回？如果管理者无权撤回 9，能否只增加 12？

在本工程中，`RoleAssignments.decide` 接收当前集合、目标集合和授撤资格。允许变更时返回新增 12、撤回 9 的计划。缺少任一资格时返回拒绝和两个空集合。事务服务负责在锁内读取事实、解释结果、执行计划并检查写后状态。这样可以用普通 Java 值单独检验规则，也可以通过 HTTP 验证整个请求是否回滚。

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

客户端使用[同一份 OpenAPI](../../api/openapi.yaml)。52 项管理操作和 9 项可选外部身份操作均由共享 Controller 调用端口。两个离线入口也沿用相同输入和回执。完整清单见[接口索引](../../docs/backend-design.md#95-接口索引)。

| 端口 | 输入与输出 | 函数式实现的检查重点 |
| --- | --- | --- |
| `AuthenticationUseCase` | 登录凭据或令牌 → 身份、个人工作台、有效权限 | 账号唯一、登录资格、角色来源、授权版本 |
| `UserManagementUseCase` | 人员 ID、原角色和目标角色 → 保存后的人员及角色 | 锁后核对原集合，只判断实际增删 |
| `RoleHierarchyUseCase`、`RoleUseCase` | 角色 ID、父角色或权限集合 → 最新配置 | 防环、应用归属、整组合法性 |
| `OnboardingUseCase` | 配置草稿 → 保存后的快照 | 指纹、接口映射及授权变化 |
| `RoleConstraintUseCase` | 关系类型、成员与规则参数 → 已保存规则 | 参数合法，配置闭包内没有违规主体 |

## 5. 关键模块与用例

| 场景 | 纯计算 | 事务服务负责 |
| --- | --- | --- |
| 角色继承 | [RoleInheritance](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/RoleInheritance.java)对父边快照做去重遍历。配置闭包保留停用关系，生效闭包在不适用节点截断 | 锁后取边、拒绝环、写回父关系 |
| 授权约束 | [ConstraintRules](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/ConstraintRules.java)接收规则判定函数，按规则和主体顺序返回首个冲突。共现 A → B 允许只有 B | [注册规则](../backend/src/main/java/com/municipal/rbaccore/service/functional/constraint/FunctionalConstraintTypes.java)，加载用户角色和角色权限关系，翻译为 409 |
| 应用配置 | [OnboardingDecision](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/OnboardingDecision.java)按草稿标识索引并校验映射和授权。 | 服务从已登记应用读取事实，在事务内保存配置，启停仅通过应用管理修改 |
| 身份与权限 | [RoleAccess](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/RoleAccess.java)按直接角色分别计算可贡献的父链，权限取并集且保留来源 | 校验 JWT、账号和应用准入，按授权版本读取同快照投影，缓存不可用回退 MySQL |
| 修改密码 | [PasswordChange](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/PasswordChange.java)只消费旧密码匹配及新旧相同两个布尔值 | BCrypt 校验与编码、保存和提交后撤销本进程会话 |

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

#### 同一上级下的部门重名（R14）

部门软删除后还要保留导入来源。表里用 `deleted` 区分历史行，在数据库中计算用于查重的名字。下列定义摘自 `departments`。

```sql
active_name VARCHAR(191) GENERATED ALWAYS AS (IF(deleted=0,TRIM(name),NULL)) STORED,
CONSTRAINT uk_department_sibling_name UNIQUE (parent_id, active_name)
```

假设部门 10 下已存在“项目一部”。在同一上级下再建“ 项目一部 ”会命中相同的索引键，换到部门 20 下则允许。原节点合法删除后，历史行的 `active_name` 为 `NULL`，可以在原上级下使用新编码重新建立同名部门。旧编码仍受 `uk_department_code` 约束。根节点的上级为空，另由服务校验可信根。

#### 登录标识与受保护资料（R01、R15、R17、R46）

| 操作 | 访问路径 | 为什么这样存 |
| --- | --- | --- |
| 以工号登录 | 按 `uk_user_username` 精确匹配 | 字符串保留前导零，避免把工号 `0017` 当成 `17` |
| 以手机号登录 | 用同一规则计算检索值，按 `uk_user_phone` 查 `phone_lookup` | 手机号密文带随机性，不能依靠密文相等判断重复。未登记手机号时检索列允许为空 |
| 修改手机号 | 锁后检查其他员工的工号和手机号，再更新 `phone`、`phone_lookup` 与 `info_signature` | 两个独立唯一索引无法发现甲的工号等于乙的手机号。冲突时原资料与签名一起保留 |

#### 授权、继承与共现（R29–R34）

从员工查权限，先用 `user_roles(user_id, role_id)` 找到直接角色，沿 `role_inheritance(role_id, parent_role_id)` 取得父链，再由 `role_permissions` 和 `permission_apis` 找到可访问的接口。联合主键的首列支持沿这条路径查找。反向查某个父角色影响哪些子角色时，使用单列索引 `ix_role_inheritance_parent(parent_role_id)`。不同来源可以授予同一项权限，最终按权限去重并保留可解释的来源。

以“持有 A 时必须同时持有 B”为例，`role_constraints` 保存关系类型与 `COREQUISITE`。若 A、B 是角色，成员写入 `role_constraint_roles`。若它们是权限，成员写入 `role_constraint_permissions`。两种关系均把 A 标为触发项（`required_member=0`），B 标为必需项（`required_member=1`）。

| 去重后的配置集合 | 执行共现校验 | 运行时仍需判断 |
| --- | --- | --- |
| 空集或只有 B | 通过，没有触发 A | B 本身是否启用和适用 |
| 有 A，缺 B | 拒绝并回滚 | 继续使用提交前的配置 |
| 有 A，父链提供 B | 通过，父链贡献计入一次 | 停用配置也计入约束，实际通行时仍需有效的授权路径 |

基数的上下限由 `ck_role_constraint_bounds` 检查，非空下限为 0–64，非空上限为 1–64，同时指定时下限不能高于上限。规则处理器再核对成员数量和特定规则的参数组合。互斥要求同一主体在组内最多持有一项。

### 6.5 撤权、事务与缓存版本（R48、R49）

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

`FunctionalEmployeeImportService` 读取部门范围和现有登录标识，`EmployeeImportDecision` 根据表格行与占用集合计算预检结果。确认时重新获取事实，全部通过后才逐人生成口令哈希并写入同一事务。应用和角色删除按当前引用事实判断，拒绝受保护或仍被使用的对象。删除应用与默认登录资格、入口资料同事务提交，随后撤销对应受众的会话。

### 7.1 普通写操作

[写入服务](../backend/src/main/java/com/municipal/rbaccore/service/functional/security/FunctionalWriteService.java)以 `MANDATORY` 加入外层写事务。它接收延迟鉴权的 `Supplier` 和执行变更的 `Function`。调用顺序如下。

1. [维护者保护服务](../backend/src/main/java/com/municipal/rbaccore/service/functional/security/FunctionalMaintenanceGuard.java)锁定可信根。常规授权写入使用 `READ_COMMITTED`，等待期间提交的撤权能被锁后查询读到。
2. 锁后调用鉴权函数。变更函数使用刚核实的身份，检查目标、装配输入并写回通过的结果。
3. 复核仍有同一名启用的根直属员工同时具备有效五级、RBAC 登录资格和完整的 17 项维护能力。随后校验授权约束。任一检查失败即回滚。
4. 业务写入与授权版本同时提交。本人信息等读取使用 `REPEATABLE_READ`，基于同一快照查版本和权限。Redis 失联时改读数据库。

### 7.2 数据库错误

计划通过后，数据库仍可能拒绝写入。以父角色替换为例，完整性或并发冲突返回 `409 DATA_CONFLICT`，其他数据访问失败返回 `500 INTERNAL_ERROR`。应在新事务中复查原关系和版本。过期的人员角色快照在执行计划前就返回 `409 USER_ROLES_CHANGED`。

### 7.3 审计日志

管理切面或请求过滤器记录最终判定。MongoDB 在独立事务中提交序号和事件。审计失败不改变 MySQL 结果，授权后的日志查询在存储不可用时返回 503。口令、令牌及原始登录输入不写入日志。

## 8. API、安全与错误

| 检查点 | 处理方式 |
| --- | --- |
| 登录与认证 | 使用 BCrypt 校验口令。Bearer JWT 标识账号与目标应用，每次请求核验会话、账号、应用和登录资格。 |
| 全局 API | 根据 HTTP 方法和路由模板核对当前授权。菜单提供相应查看能力，写操作单独鉴权。 |
| 对象权限 | 获权可读全公司目录。写入检查部门、级别、人员保护和委派范围。课程对象权限由课程系统决定。 |
| 资料保护 | 姓名和手机号用 AES 保护。用户资料、用户角色及角色权限关系用 HMAC 校验。 |
| [运行配置](../backend/src/main/resources/application-core-runtime.yml) | `APP_IDENTITY_ENABLED` 和 `APP_CACHE_ENABLED` 默认关闭。明确设置 `APP_BACKEND_STRATEGY` 时只接受 `functional`。签名、加密和数据库密钥由运行环境提供。 |
| [错误映射](../../docs/api-contract.md) | 输入非法 400，凭据或会话无效 401，权限不足 403，资源不存在 404，状态冲突 409。未知故障隐藏内部细节，保留请求标识。 |

## 9. 函数式模型与设计差异

### 9.1 包图

[![三个业务入口的编译依赖与人员授角决策](design/package-functional.png)](design/package-functional.svg)

图中列出应用接入、角色选权和人员授角的编译依赖。事务服务实现共享用例接口，直接读写 JPA 仓储。人员服务把角色编号与资格值传给 `RoleAssignments`，实体写回仍由服务执行。

### 9.2 决策模型

跨应用、组织和授权的业务概念见[全局概念模型](../../docs/backend-design.md#9221-全局概念模型)。下图展示独立工程如何用 [RoleAssignments](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/RoleAssignments.java) 表达一次变更。

[![授角提案、资格与不可变计划](design/assignment-model.png)](design/assignment-model.svg)

`Proposal` 对当前角色、目标角色和资格映射做防御性复制。`Eligibility` 分别记录能否授予、能否撤回。`decide` 先检查输入是否齐全，再对两个差集组合 `Predicate`。`Plan` 冻结结果，保留项不会被重新授权。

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

`PUT /api/users/{id}/roles` · R32、R33 · [FunctionalUserManagementService](../backend/src/main/java/com/municipal/rbaccore/service/functional/user/FunctionalUserManagementService.java) · [主工程三种实现](../../docs/backend-design.md#931-人员角色整体替换)

对照第 9.2 节的例子，服务先检查提交的原集合，再把授权范围和父链资格转成值。未知角色在仓储查询后返回 400。已有角色被其他人修改时返回 409。资格不足返回 403，只有通过的计划才会触发实体增删。

##### 类图

[![人员角色整体替换类图](design/class-personnel.png)](design/class-personnel.svg)

##### 顺序图

[![人员角色整体替换顺序图](design/sequence-personnel.png)](design/sequence-personnel.svg)

#### 9.3.2 整体替换父角色并防环

`PUT /api/roles/{id}/parents` · R30 · [FunctionalRoleHierarchyService](../backend/src/main/java/com/municipal/rbaccore/service/functional/role/FunctionalRoleHierarchyService.java) · [主工程三种实现](../../docs/backend-design.md#932-整体替换父角色并防环)

父角色必须存在。服务将父边读成快照，计算候选父角色能到达的所有上级。若 A 已继承 B，再让 B 继承 A，闭包会包含 B，返回 409。防环检查使用全部配置边，停用角色也参与。

##### 类图

[![整体替换父角色并防环类图](design/class-inheritance.png)](design/class-inheritance.svg)

##### 顺序图

[![整体替换父角色并防环顺序图](design/sequence-inheritance.png)](design/sequence-inheritance.svg)

#### 9.3.3 角色权限整体替换

`PUT /api/roles/{id}/permissions` · R27、R29 · [FunctionalRoleService](../backend/src/main/java/com/municipal/rbaccore/service/functional/role/FunctionalRoleService.java) · [主工程三种实现](../../docs/backend-design.md#933-角色权限整体替换)

先检查原授权所属应用，再把候选权限投影成编号、应用和启用事实。只要选中一项已停用权限，整组替换就返回 400。该操作只修改直接选权，父角色仍由上一接口维护。

##### 类图

[![角色权限整体替换类图](design/class-permissions.png)](design/class-permissions.svg)

##### 顺序图

[![角色权限整体替换顺序图](design/sequence-permissions.png)](design/sequence-permissions.svg)

#### 9.3.4 应用接入配置

`POST /api/systems/{id}/onboarding/complete` · R23 · [FunctionalOnboardingService](../backend/src/main/java/com/municipal/rbaccore/service/functional/onboarding/FunctionalOnboardingService.java) · [主工程三种实现](../../docs/backend-design.md#934-应用接入配置)

`save` 接收配置计划并核对当前指纹。`problems` 返回配置问题，`changesGrants` 判断是否修改角色授权。变更角色授权时追加选权权限检查，无权则返回 403。地址和登录资格由应用登记信息决定，不能通过草稿改动。保存不改变应用启停。

##### 类图

[![应用接入配置类图](design/class-onboarding.png)](design/class-onboarding.svg)

##### 顺序图

[![应用接入配置顺序图](design/sequence-onboarding.png)](design/sequence-onboarding.svg)

#### 9.3.5 RBAC2 授权约束

`POST /api/role-constraints` · R31 · [FunctionalConstraintValidator](../backend/src/main/java/com/municipal/rbaccore/service/functional/constraint/FunctionalConstraintValidator.java) · [主工程三种实现](../../docs/backend-design.md#935-rbac2-授权约束)

新增和修改规则都先验证定义及成员。修改走 `PUT /api/role-constraints/{id}`。图中从维护者保护调用 `validateCurrent` 开始。每条规则绑定自己的判定函数，只有涉及的关系才会被查询。对去重父链中的配置检查基数、互斥和共现。若约定 A 要求 B，只持有 A 时冲突，只持有 B 时合法。首个违规主体触发 409，本次写入整体回滚。

判定函数返回违规主体及成员来源。事务服务补齐成员名称并抛出 `ConstraintConflict`。共享接口层从失败时的事实生成中文原因、调整建议和应高亮的编号，详见[授权约束的响应](../../docs/api-contract.md#rbac2-授权约束)。

##### 类图

[![RBAC2 授权约束类图](design/class-constraints.png)](design/class-constraints.svg)

##### 顺序图

[![RBAC2 授权约束顺序图](design/sequence-constraints.png)](design/sequence-constraints.svg)

### 9.4 七项设计原则

| 原则 | 在本工程中的体现与限制 |
| --- | --- |
| 单一职责 | `RoleAssignments` 计算差量，服务负责鉴权与持久化。资格值的装配仍需单独验证。 |
| 开闭 | 新约束可注册规则类型、参数判定和成员判定函数。若需要新的主体关系，还须扩展事实查询和契约。 |
| 里氏替换 | 用例实现应向共享 Controller 提供相同响应与错误。公共 HTTP 套件验证这一点，专属响应式传输单独验收。 |
| 依赖倒置 | Controller 依赖用例接口，核心函数接收值。事务服务直接依赖 JPA，持久化替换成本集中在这一层。 |
| 接口隔离 | 登录、角色继承、约束和接入分别定义端口。计算函数只获取所需字段。 |
| 迪米特法则 | `PermissionAssignments` 读取权限事实，避免在函数内遍历持久化关联或触发延迟加载。 |
| 合成复用 | 授予和撤回使用两个谓词组合，约束用判定函数组合。新增规则无需继承事务服务。 |

### 9.5 复核与图件维护

[R47 依赖边界](../backend/src/test/java/com/municipal/rbaccore/r47/R47FunctionalBoundaryTest.java)检查核心依赖，[路由测试](../backend/src/test/java/com/municipal/rbaccore/r47/R47FunctionalRoutesTest.java)核对共享契约。[独立套件](../README.md#独立验证)另行运行和统计覆盖率。

在仓库根目录准备 Node.js 和 `sharp`，执行 `node scripts/build-functional-design.mjs`。可用 `UML_SHARP_MODULE` 指定本地依赖位置，用 `UML_OUTPUT_DIR` 指定临时输出目录。默认生成 13 组 SVG 和 PNG。修改决策时先核对 Java 字段、调用点与异常抛出位置，再检查类图连线和顺序图执行条。
