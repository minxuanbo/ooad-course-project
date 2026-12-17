# 领域模型与业务规则

本文说明 RBAC 的业务概念及 DDD 和 FullPower 的领域边界。Structured、DDD、FullPower 和 Functional 在同一工程内独立实现业务规则；装配、仓储及用例切片见[后端设计](backend-design.md)。领域仓储仅使用领域模型输入输出，不复用公共Command/Result。需求依据为[需求说明](requirements.md)，既有Chen ER见[数据库设计](database-design.md)。

## 1. 统一业务模型

本RBAC构成一个有界上下文。身份、组织、人员、授权目录与初始化是内部模块，不据此新增微服务或将每张表视为独立子域；日志、来源及回执为运行支撑。

| 业务概念                  | 责任、行为与不变量                                                                                                    |
| ------------------------- | --------------------------------------------------------------------------------------------------------------------- |
| 用户User                  | 单一内部身份、一个所属部门、零到多个角色；分配角色、停用、调动保持同一id。工号/手机号定位同一账号，不按姓名唯一定位。 |
| 角色Role                  | 全局共享的权限集合；部门可用资格为独立节点关系，应用预置保留来源应用；可改名/启停/整体替换权限，编码稳定。停用不删除关联，恢复后按当前资源状态重算。                    |
| 权限Permission            | 同一系统的菜单、按钮或通用API权限；维护父级、类型、有效状态及显式API映射。父菜单组织展示，可显式映射自己的读取API，不隐含子按钮写权限。                           |
| API资源ApiResource        | 单一系统的方法+路径模板，表达后端操作入口。多个权限可覆盖同一API，以有效链OR判定。                                    |
| 应用系统ApplicationSystem | 权限与API的归属和有效性边界；目录从数据库已登记应用及状态读取；默认初始化只登记rbac，课程等应用独立配置。                                         |
| 部门Department            | 总公司/分公司/部门/项目的层级节点；表达员工任职和管理子树，维护可用角色资格。员工授权来自独立的角色分配。                                       |

系统管理员的人员保护例外及部门本级维护资格取决于有效基础级别5和可信根范围，操作仍须对应实际API权限；“完整维护者”另要求同一启用User覆盖全部K，是写后保底业务谓词。二者不单列实体或管理员字段，也不按角色名称判断。首次admin只是初始化来源；其他用户可通过合法授权取得相同资格，资格失效后按最新事实处理。单次操作不要求该操作者本人覆盖完整K，但相关写后必须至少保留一名完整维护者。

## 2. 核心业务判定

有效API集合由用户所持启用且部门适用的角色获得，用户、权限、API和所属系统均须启用，应用处于CONNECTED。人员角色候选的计划授权集合包含已登记停用外部应用的启用权限，以便启用前分配角色时也能核对完整子集。具体操作先检查实际API，再检查人员范围或共同根范围。候选以权限ID全集作子集比较，覆盖外部应用。

人员归属决定可管理子树：总公司领导归根后覆盖所有分公司，分公司领导仅覆盖该分公司及后代。组织位置只约束范围；领导/经理称谓不授予操作权限。

全局维护保护是跨对象不变量：相关写提交后至少存在一个启用、直属可信根、有效基础级别为5的用户，具有有效RBAC登录资格并独自覆盖完整17项K。角色、权限、映射、API、人员角色、人员状态和调动都可能影响此结论，因此不能把检查局限在单个Role实体内。

## 3. DDD聚合与依赖

| 类型              | 自身状态与行为                                                                                                   | 跨聚合所需事实                          |
| ----------------- | ---------------------------------------------------------------------------------------------------------------- | --------------------------------------- |
| User              | 内部ID、工号/手机号、哈希、姓名、只读职位、Department快照、启用、Set<Role>；replaceRoles/disable/transfer              | 操作者/目标级别与范围、角色有效权限、K  |
| Role              | code稳定、name、enabled、managementLevel、type、ownerDepartment（历史）、application、departmentRules、Set<Permission>；applicable/revise/replacePermissions/changeDepartmentAvailability | 权限存在/启用/已登记应用、编码唯一、K       |
| Permission        | ApplicationSystem、parentId、type、enabled、Set<ApiResource>；reviseNode/changeAvailability/replaceApis                       | 同系统树无环、BUTTON无子、映射同系统、K |
| ApiResource       | 系统、方法/模板只读、enabled；changeAvailability                                                                      | 系统状态和K                             |
| Department        | 稳定code、parentId、type、name、deleted；由 DepartmentMaintenance 根据操作者及组织事实创建、改名和删除       | 可信根与范围、同父名称、人员/下级存在性 |
| ApplicationSystem | 稳定code、名称、启用与接入事实；revise返回新值                                                                                     | 目录登记、逻辑移除/恢复、有效授权链同系统边界及维护者保护    |

领域record保存只读领域快照：User含Department与Set<Role>，Role含Set<Permission>，Permission含ApplicationSystem与Set<ApiResource>，不嵌入JPA对象。关系集合保存为不可变快照，不通过公开setter任意修改权限关系。来源导入通过受控reconstitute或factory建立完整快照，不调用运行时HTTP补造数据。User只包含自身已分配角色快照，不包含全公司员工；Role不持有所有用户。关联事实由仓储批量装配，跨对象不变量仍由策略和应用用例协调。

`Permission.replaceApis` 对照实际 API 的完整 ID 与请求集合，校验每个 API 和当前权限同属一个应用，然后产生新的权限快照。领域构造也执行同应用校验。装载旧库时，Permission 把历史跨应用关联单独保存为异常事实。外部短码拒绝包含这一异常的整个权限，管理端仍可读回完整关联。普通按 API 授权继续匹配有效的同应用路由。只有显式映射替换同步关联，启停和改树保留原映射行。

`Role.replacePermissions` 核对旧关联的应用是否仍在目录内、实际选权是否等于请求和各权限能否选用。空集合表达清空。历史部门归属和显式节点规则由 Role 共同决定；`User.transfer` 同时更新人员任职并保留源和目标部门都适用的角色。最后维护者的全局校验仍在同一写事务内执行。

领域状态/属性常量由对应对象以public static final声明：Role归口DEFAULT_LEVEL、PROJECT_MANAGER_LEVEL、DEPARTMENT_MANAGER_LEVEL、COMPANY_LEADER_LEVEL、ADMIN_LEVEL五基础级别，FIRST_MANAGER_LEVEL引用PROJECT_MANAGER_LEVEL；自定义角色的managementLevel为空。InitialAuthorizationPolicy引用Role的级别常量进行首次分类。Department归口四种类型，Permission归口MENU/BUTTON/API，ApplicationSystem归口RBAC系统编码。应用/领域不引用公共协议枚举作为自身状态，也不按角色名称猜级别；应用Mapper在领域取值与现有DepartmentType等协议值间显式转换。布尔启用状态保持其既有语义，不虚构额外生命周期。

UserKey、RoleKey、PermissionKey、ApiKey、DepartmentKey等不可变标识只用于领域/仓储边界的类型安全；HTTP仍为正安全整数，工号仍为字符串。PageWindow、DepartmentScope、ApiOperation、UserCriteria、RoleCriteria、AuthorizationFacts、OrganizationFacts、DepartmentUsage、MaintenanceFacts等值/事实都归domain.model；直接同字段不可变转换可使用0.0.2构造器映射并接收新值；领域业务工厂及跨层关联装配显式处理，不写final字段。

跨聚合策略在model.policy：AuthorizationPolicy逐链计算有效Permission/API及OR，按显式映射计算，不把父菜单当继承；RoleAssignmentPolicy 检查目标保护、授予上限及完整有效 Permission 子集。UserRoleAssignment 根据同一组事实计算锁定项，校验实际增删后返回新的 User 状态，现有不可改角色可锁定保留，自定义角色不冻结人员；OrganizationPolicy核实来源根并计算有效子树/合法父子，以requireNonRoot保护可信根、requireEmpty拒绝存在人员、下级或所属角色的删除、requireUnique保证同父有效部门名称唯一；MaintenancePolicy判断一个启用、可信根、级别5的用户独自覆盖K，不把多人权限拼接。策略接受明确事实，不访问仓储、HTTP、Spring或全局缓存。

DDD仓储位于service.ddd.domain.repository，Infrastructure实现适配与装配；应用只依赖领域模型/仓储及公共用例抽象。事务、端口签名及复杂读模型见后端设计第4、6、9章。

## 4. 运行支撑的边界

首次接入的本部教师、分公司学生和双系统同一管理员是独立接入初始化的数据分配，不新增RBAC领域实体或职位推权。Teacher/Student及其user_id绑定只在课程系统建立；应用角色保持配置数据。后续组织调动或手动授撤角色不因重复初始化被自动恢复。

账号口令与Bearer索引是现有认证支撑，不新增核心凭证实体；当前RBAC自身需要账号登录，不照搬示例课程项目的“外部统一身份、不保存本地口令”。最小日志、导入来源、首次授权回执同样是运行支撑，不进入六实体核心ER。

认证支撑、日志端口、Excel读取可共用；RBAC有效授权、范围与完整K仍是本项目核心业务规则，两套实现必须保持同一语义。领域模型、Chen ER和物理表结构分别回答业务行为、概念联系和存储约束，三者不互相代替。

## 5. 统一语言与规则表达

| 术语               | 精确定义                                                                                                |
| ------------------ | ------------------------------------------------------------------------------------------------------- |
| 账号               | 一个User及其口令/状态，工号和手机号两个入口共享，不按登录方式复制User                                   |
| 组织目录           | 具各入口实际读取权时可查全组织有效节点，保留真实父子关系。 |
| 管理范围           | 当前任职部门及其有效后代，约束可授候选与相应管理写入。 |
| 计划授权集合 | 启用用户经启用且适用的角色获得的启用权限，包含已登记停用外部应用的规划权限。角色引用未登记应用时拒绝授予。 |
| 有效API集合        | 上述权限显式映射的同系统启用API，以方法+服务端模板去重后OR判定                                          |
| 可授予角色         | 启用角色满足固定授予级别上限，全部计划授权Permission ID属于操作者计划授权集合。目标人员另受严格级别保护。 |
| 完整维护者         | 启用、直属已核实共同根、有效基础级别5且一个人覆盖完整K的User，不由名称或初始来源推断                    |

记D(u)为u部门的有效子树，P(u)为u经启用且适用角色取得的计划授权Permission ID集合（含无API映射菜单），A(u)为本RBAC同系统实际API集合。目标人员v的管理先具具体操作API，再检查department(v)∈D(u)。候选角色同时满足固定授予级别及P(r)⊆P(u)，已登记停用外部应用的权限也纳入子集。

角色定义、节点可用关系、员工任职和操作者管理范围分别记录。统一新建的自定义角色可由多个部门分别配置，子节点独立配置。默认类型的挂载控制部门管理者的授撤资格。历史部门角色的 ownerDepartment 兼容历史子树，显式节点配置优先。员工调动时仅保留在原节点与目标节点均适用的历史部门角色，其余历史部门角色关联同事务撤回，避免已有失效关联在调动后自行生效。空节点软删除清理该节点配置，保留共享定义。

后续角色继承可参与有效权限计算。管理范围继续取当前任职节点及下级，候选和实际授撤仍需分别校验目标范围和有效权限子集。

人员与部门保护规则：非系统管理员还须满足目标级别严格低于本人，本人、同级、上级只读；系统管理员例外仍受实际API、范围及完整维护者保护。自定义角色不提升操作者级别。可信根有效五级管理员集中授撤自定义角色，包括课程接入生成的角色。部门管理者按目标任职节点的可用配置、管理范围和完整权限子集授撤自定义角色。较低级持有人仍可按原人员范围维护，锁定原样保留项不算重新授予。部门新增父级∈D(u)，局部改名/删除须为严格下级；删除仅空且非根，类型固定，无层级调整。删除保留来源墓碑，不参与有效子树。两套实现均使用当前事务的角色与部门事实执行上述规则。

部门可用关系的增加和移除由可信根有效五级管理员在共同根锁内执行。若变更会改变当前适用性且节点内仍有员工持有此角色，拒绝变更并要求先显式撤权。停用员工与停用角色的关联也计入检查，以免日后恢复时改变现有资格。保护父级及同级的员工规则不因节点配置而改变。

RBAC1 角色继承使用显式关系：角色 A 选择 B 为父角色后，A 可取得 B 的权限。支持多个父角色和多层路径。环包含停用节点也必须拒绝。实际计算从人员已授、启用且适用的角色出发，只有连续满足启用和部门可用条件的分支才贡献权限。角色停用保留配置。重新启用后按当时的数据重算。五级来自直接持有的启用基础角色，继承权限不改变管理级别、任职和人员管理范围。

RoleHierarchy 负责图的可达性和替换防环。每项有效权限保留「直接持有角色 + 实际配置该权限的来源角色」，同一组合的多条路径合并。授权按目标应用和权限 ID 去重。可授候选和写入比较直接角色及启用父链的完整计划权限子集。即使该父角色在目标部门目前不适用，也把其权限计入子集，避免部门开关变动后间接扩大操作者的授予权限。继承经过的部门角色仍须在运行时核对当前任职节点。允许或撤销部门可用关系时检查节点内人员持有的直接角色及全部配置上的继承下游，避免替已有员工隐式改变资格。

初始只配置RBAC与课程，不导入其他业务矩阵。后续新应用PENDING阶段登录、短码和API通行失败关闭。课程系统按 R22–R26 显式接入老师已有身份协议和真实API，不自行设计课程业务接口；沿用同一六实体模型，课程数据仍只在老师数据库。

## 6. 命令、行为与一致性

| 用例命令（目标语义名）                                 | 领域行为                                   | 应用服务额外协调                                             |
| ------------------------------------------------------ | ------------------------------------------ | ------------------------------------------------------------ |
| ReplaceUserRoles                                       | 替换明确roleIds集合                        | 人员范围、逐角色有效Permission子集、自身/管理员限制、根锁和K |
| DisableUser / TransferUser                             | 停用；改变departmentId、保持身份并撤下不适用部门角色     | 原/目标双范围，最新操作者资格及K                             |
| CreateRole / UpdateRole                                | 创建空角色、改名、启停                     | 编码唯一、共同根、实际API、共享影响与K                       |
| CreateDepartment / RenameDepartment / DeleteDepartment | 新增合法下级、仅改名、删除空节点并保留墓碑 | 父/目标范围、类型、重名、无人无下级、根保护及共同锁          |
| ReplaceRolePermissions                                 | 独立替换完整已登记应用permissionIds             | 已登记应用/启用/存在性、共同根、根锁与K；候选页不截断完整集合    |
| UpdatePermission / UpdateApi                           | 改允许字段或启停                           | 跨节点同系统、无环、按钮无子及K                              |
| ReplacePermissionApis                                  | 替换明确apiIds集合                         | 同系统、可保留停用项，根锁与K                                |

以上命名用于解释目标职责，不宣称已有这些Command类。领域对象只处理掌握的状态与规则；需要多个对象的事实由领域策略接受明确输入，不让实体隐式访问仓储或HTTP。权限校验与锁后事实读取由应用用例组合，持久化适配器不得替代业务判断。

相关写在同一个本地数据库事务完成，稳定根行作为共同锁点。取锁后重读身份/授权/范围，执行领域行为，持久化并检查K；任何拒绝或故障回滚状态和关联。查询只读；日志记录可独立事务，不用于补偿业务成功或失败。

## 7. 生命周期与事件取舍

| 对象                     | 状态变化                           | 保留与即时效果                                          |
| ------------------------ | ---------------------------------- | ------------------------------------------------------- |
| User                     | 初始启用→停用；部门/角色可独立变化 | 停用保留关系、使旧管理身份失效；不提供恢复/删除接口 |
| Role                     | 启用↔停用                         | 保留权限和用户关联；下次管理请求重算                    |
| Permission / ApiResource | 启用↔停用                         | 保留映射；父节点状态不代替子节点直接授权判断            |
| Department               | 首次导入→新增下级/改名/删除空节点  | 类型固定，不调整层级；删除保留来源墓碑且不再参与范围    |
| ApplicationSystem        | 新增停用、修改资料、校验并启用、停用        | 默认万人初始化仅RBAC，独立首次配置登记启用的CONNECTED课程。新外部应用停用期间可维护配置。 |

没有必须异步完成的业务流程，不引入事件总线、Outbox或分布式最终一致性。最小鉴权日志是运行记录，不冒充完整领域事件或变更审计。后续确有跨系统事件需求时另行评审。

## 8. 模型到设计的追溯

R01–R05 对应认证和有效授权，R06–R12 对应组织与人员，R13–R16 对应角色定义、范围和维护者保护。R17–R21 对应应用与资源，R22–R26 对应外部身份和课程接入。R27–R29 对应审计，R34–R35 对应来源导入和首次授权。关系和字段见数据库文档，用例及事务装配见后端设计。

授权事实按当前用户读取，人员页批量读取当页角色。域仓储和锁后回归证据见测试与验收说明。

应用身份只投影当前受众下的有效角色编码和权限，不增加课程实体。Permission.type的API项要求非空有效映射；MENU/BUTTON保留展示和资格控制用途。自定义角色不冻结User，角色差集校验及锁定项规则见 R15。

<a id="access-extension-plan"></a>

## RBAC2 约束规则

规则约束员工已有角色集或角色已有权限集。直接与继承配置按 ID 去重，启停与部门当前适用性属于运行授权，规则校验包含保留的静态配置。基数、互斥、共现处理器可独立注册，新增处理器不需要在现有处理器或调用方中增加类型分支。DDD 通过 `ConstraintRule`、`ConstraintMemberships` 和领域仓储建模，跨主体读取通过事实网关取得。Structured 通过事务脚本读取相同的配置事实并执行独立的规则处理器。 [约束契约](api-contract.md#rbac2-授权约束)

## 角色级别与部门委派

五个系统内置角色带固定管理级别 5/4/3/2/1，按级别、人员范围及权限子集授予。其余角色统一作为自定义角色，包括课程接入创建的教师、学生和课程管理员角色。可信根有效五级管理员可集中授撤自定义角色，也可在部门节点开放分配资格。部门管理者依据目标任职节点、人员保护和权限子集授撤。

数据库来源字段记录初始化来源；角色目录统一呈现业务名称。旧部门类型如有历史归属，继续由其既有适用规则解释。

初始受管目录为RBAC及课程，未来通过应用管理登记并配置第三个系统。外部应用停用时为enabled=false、PENDING，启用校验通过后为enabled=true、CONNECTED。运行仍同时核对两项技术事实及用户资格。角色可跨应用选权，Permission—API必须同应用。人员授撤锁后只检查实际差集，自定义角色保持持有人的管理级别和账号状态。

## 接入配置聚合

ApplicationOnboarding是外部应用接入用例的领域配置快照，组合ApplicationSystem、API、权限、操作元数据及角色定义。`problems(desired, activating)`校验本应用树、映射、目录保留、角色子集与独立登录配置。启用时校验有效独立登录项及启用受控操作的有效映射。角色可在启用后获授。`configure(desired, activate)`通过校验后返回新配置值，普通保存保持应用状态，兼容启用请求同时写入enabled=true、CONNECTED。跨对象身份资格、实际API、锁和维护者保护由应用用例编排。领域仓储接收领域Key和聚合，技术JSON、OpenAPI及真实HTTP探测通过共享端口。

## 人员授权的两个领域模型

图中每个 Aggregate Root 有自己的身份和写入入口。人员只维护所属部门引用和直接持有的角色集合。部门、角色、权限、应用和 API 资源各自独立变更，移除人员角色关系不会删除角色。每个用户属于一个部门，可持有零到多个角色。同一角色可被多人引用。角色与权限、权限与 API 均可多对多。每个权限和 API 各属一个应用，允许建立的映射要求两端同应用。图仅标出当前读取方向及目标端数量。

### DDD

![DDD 人员授权领域模型](design/domain-ddd.png)

[矢量图](design/domain-ddd.svg) · [委派判断](../backend/src/main/java/com/municipal/rbaccore/service/ddd/domain/model/UserRoleAssignment.java)。AuthorizationFacts 是一次读取组合出的授权事实。RoleHierarchy 是按值使用的不可变图。UserRoleAssignment 保存本次委派上下文并判断差集，成功才返回新的人员对象。

### FullPower

![FullPower 人员授权领域模型](design/domain-fullpower.png)

[矢量图](design/domain-fullpower.svg) · [人员聚合](../backend/src/main/java/com/municipal/rbaccore/service/fullpower/domain/model/User.java)。人员依赖本次委派判断，通过 RoleCatalog 获取候选和父图，成功才改变本实例。领域图保留相同业务角色，目录接口与仓储的关系见[用例类图](design/class-fullpower-personnel.svg)。两图都省略无关字段、反向导航和历史异常映射。该用例没有单独发布的领域事件。

## 接入状态与实际迁移

[ConnectionStatus](../backend/src/main/java/com/municipal/rbaccore/service/port/resource/ConnectionStatus.java) 的两个名称由 [ApplicationSystemEntity](../backend/src/main/java/com/municipal/rbaccore/infrastructure/persistence/entity/ApplicationSystemEntity.java) 按字符串保存。领域 Connection 也按名称转换。人员和角色启停、部门软删除用布尔字段，管理级别 1 至 5 表示授权级别。上述对象没有符合整数常量规则的生命周期状态，故不画带虚构编号的状态机。外部应用可反复启停，没有终止状态。

| 外部应用操作 | 前置事实 | 提交后 |
| --- | --- | --- |
| createSystem 登记 | 新编码、写权限及输入合法 | PENDING，停用 |
| save 仅保存 | 计划校验通过，activate=false | 原状态，原启停值 |
| patchSystem 启用或 save 同时启用 | 操作者有权，独立登录项有效，已启用的受控操作映射完整，其他配置检查通过 | CONNECTED，启用。无需预先授给角色 |
| patchSystem 停用 | 已获相应写权限且保护检查通过 | PENDING，停用，保留配置 |
| 任一校验失败 | 如保留项丢失、越权或最后维护者不足 | 事务回滚，不产生状态迁移 |

[目录写入](../backend/src/main/java/com/municipal/rbaccore/service/structured/resource/StructuredResourceService.java) · [配置校验与保存](../backend/src/main/java/com/municipal/rbaccore/service/structured/onboarding/StructuredOnboardingService.java) · [应用用例](requirements/applications-cases.md)。RBAC 自身走专用分支，不套用外部接入表。课程登录另需本地档案及用户的有效准入资格。
