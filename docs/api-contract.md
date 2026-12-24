# API业务约束与接口阅读说明

同一接口在四套实现中的字段和错误保持一致。由[接口索引](backend-design.md#95-接口索引)进入差异图或省略理由。授权约束使用独立菜单，列表按 `GET /api/role-constraints` 的读取条件加载，新增、修改和删除分别鉴权。

接口字段、方法、路径、必填、分页和响应模型以 OpenAPI 为准。共有 52 项 RBAC 操作和 9 项通用应用身份操作。核心首次授权配置 RBAC，课程由独立首次配置接入，初始共两应用。本文说明授权、范围、原子性和交互语义。 [OpenAPI YAML](../api/openapi.yaml) · [同源 JSON](../api/openapi.json)

管理协议包含授予级别、人员目标保护、部门增删改名、员工资料维护和角色摘要。GET /me增加最新实际routes、managementLevel、globalScope和departmentName，前端按路由能力与范围显示入口，不额外查询日志来探测权限。

## 1. 共用HTTP约定

RBAC 管理端的响应包含 `code`、`message`、`data` 和 `requestId`。成功时 `code=OK`。失败时 `data` 通常为空，授权约束冲突时包含关系和需高亮的成员编号。各操作的成功状态见 OpenAPI。204 响应无响应体，管理端退出返回 200/data=null。操作者身份、权限与管理范围均由服务端读取，不接受客户端声明的管理资格。授权约束的 `scope` 只指定规则检查的对象。请求JSON类型严格，未知字段拒绝；DTO与VO分开，人员列表返回电话号码与职位，编辑使用独立写接口。响应保护口令哈希、JPA 关系和原始导入资料。人员姓名按授权范围解密匹配，角色筛选在已验签的关联上计算；这两种查询在业务校验后分页，数据库内没有明文姓名索引。

不存在的端点返回404 ENDPOINT_NOT_FOUND；路径存在但HTTP方法不支持返回405 METHOD_NOT_ALLOWED，与业务对象不存在的404 RESOURCE_NOT_FOUND区分。部门父子类型错误为400 DEPARTMENT_TYPE_INVALID；删除根、删除非空节点及同级重名分别为409 DEPARTMENT_ROOT_REQUIRED、DEPARTMENT_NOT_EMPTY、DEPARTMENT_NAME_CONFLICT。以上均属于OpenAPI的Error.code枚举并保留requestId；离线导入/首次授权命令的错误不冒充HTTP接口契约。

人员、角色、应用管理列表、API候选及可分配角色使用items/total/page/size；第0页、默认20、最多100，id升序，数据库先按查询条件及适用的授予限制过滤，再执行同条件计数与分页。日志单独使用cursor/limit快照，不改成offset。有限系统目录、部门树及完整已选集合按规范返回，不受当前候选页截断。

列表q先去首尾空白，处理后最多100字符；按各接口指定字段作不区分大小写的包含搜索。人员查姓名/工号，角色及可分配角色查name/code，API资源查method/path；不把登录标识的精确匹配或角色code唯一性规则混同为搜索规则。

新建角色的code/name及PATCH提供的name先去首尾空白，再校验非空及1—100字符；code创建后不可改。上述q/code/name的长度约束作用于归一化后的值，Schema静态长度不能代替服务端先归一化的处理顺序。

IDs为正安全整数，保留内部主键/工号职责差异；工号不转数值。ids必须是唯一、非null、存在且符合状态/系统/授权的集合；[]表示清空。三类PUT整体替换，任何失败全回滚，不能静默去重/过滤/部分成功。PATCH缺省保留；parentId显式null清父，其余支持字段不能null；空请求/未知字段拒绝。

## 2. 有效授权与范围

### 2.1 登录与身份

account/password是一个入口，工号或手机号定位唯一用户，共用口令/状态/授权；同用户两字段同值算一人，跨用户歧义不选择第一条。未知/错口令/停用/歧义统一401 LOGIN_FAILED；账号口令正确但无显式映射POST /api/auth/login的有效RBAC登录权限为403 MANAGEMENT_ACCESS_DENIED。只授登录可进入个人工作台；业务菜单、按钮分别依显式读取/操作API授权。普通员工初始化无此资格，课程角色不自动取得RBAC登录资格。不新增刷新令牌、注册或找回流程。

受保护人员或直接授权数据校验失败时返回 HTTP 500 和 `PERSONNEL_DATA_INVALID`。拒绝按本次请求标识审计。工号、手机号和姓名查询的请求字段保持现有契约。 [R37 用例及数据边界](backend-test-cases.md)

管理登录与外部应用登录统一签发HS256身份JWT，通过Authorization: Bearer携带。仅含sub/aud/iss/iat/exp/jti，无角色权限快照；管理aud为rbac，外部aud为单个登记应用。两类登录沿原token/accessToken字段及响应包装，受众不能混用。签名、issuer、严格到期及当前会话索引均须通过，所有业务授权继续逐请求读库。进程内会话支持单令牌退出，重启后旧JWT失效；共享签名秘密不等于多实例共享会话。

本人改密使用 `PUT /api/me/password`，只接受具备当前登录资格的管理端 Bearer。无需人员管理权限，不接收目标员工 ID。三个字段均为只写字符串，保留首尾空白。旧密码 `oldPassword` 为 1 至 200 个字符。新密码 `newPassword` 不得全为空白，最多 72 个 UTF-8 字节，须与 `confirmPassword` 完全相同。旧密码错误返回 400 `OLD_PASSWORD_INCORRECT`，复用原密码返回 400 `PASSWORD_UNCHANGED`，缺字段、两次不一致或超限返回 400。无效令牌或外部受众返回 401，撤回管理登录资格返回 403。

成功返回 200，`data` 为空。事务提交后撤销本账号在 RBAC 和外部应用的既有身份令牌。回滚保留原令牌，其他账号不受影响。外部应用自行维护的会话由该应用处理。

本人及本人权限每次还检查有效RBAC登录资格；撤回登录权限后旧JWT的管理请求、本人查询及再次登录均403 MANAGEMENT_ACCESS_DENIED，幂等退出仍允许。只撤业务API但保留登录资格，仍可读取本人并进入个人工作台。退出沿现有幂等行为，缺失/未知/重复/非Bearer头成功空操作，携带有效Bearer则撤销；不创建新身份。

实时鉴权以授权变更事务提交为边界：提交后的新受控请求使用原身份即须按最新授权/范围判断，无需重新登录或等待令牌过期。仅撤销一条链而其他有效链仍覆盖该API时继续按OR判定；无剩余授权时拒绝。已进入执行阶段的在途操作不追溯取消，等待根锁的管理写仍按2.3执行锁后重验；完整需求见[认证与会话用例](backend-test-cases.md)。

**个人工作台**

`GET /api/me/workbench` 仅使用管理端 Bearer 身份，不接受目标用户。返回本人岗位、应用页、最近使用和上次管理登录摘要。姓名、工号和部门沿用 `GET /api/me`。工作台和「我的权限」均无需额外菜单。

- `q` 最多 100 字符。名称和编码按字面匹配，先取可见集合，再过滤、计数和分页。页码从 0 开始，`size` 默认 6，允许 1 至 100。匹配时当前系统在前，其余按应用 ID 排序。
- RBAC 当前系统已通过管理准入。外部应用须启用，且有效角色直接或继承持有该应用登记的登录资格，失效映射不能作为入口。普通链接只使用登记地址，目标系统仍自行登录并校验业务身份。
- `recent` 与当前搜索页独立，仅返回本人仍可访问的最近五个不同应用。上次管理登录取本人最近两次成功管理登录中的前一次，地址脱敏。无记录时为空。审计读取失败返回 `historyAvailable=false`，保留可用应用，不通过全局日志接口兜底。

### 2.2 实际API与部门树

GET /api/users在取得该实际API权限后查询全组织。departmentId、roleId、q和enabled采用AND组合。departmentScope默认SUBTREE；DIRECT必须同时指定departmentId且仅查该节点直属人员。指定未知或已删除部门返回404。roleId按保存的人员—角色关系过滤，停用角色仍保留成员，未知角色返回200空页。常规目录由数据库按同一条件计数、分页。姓名搜索与角色筛选在授权范围内解密或验签后使用同一结果计数和分页，人员不重复。

默认列表按初始化来源（import_sources 的 BOOTSTRAP 记录）识别独立管理员，不按自定义工号判断，在数据库分页前把该管理员置于首位，其余人员维持 id 稳定升序。管理员在当前筛选结果内才置顶，筛选排除时不插回，翻页不重复。

`PUT /api/users/{id}/profile` 按实际 API 授权，初始映射为 `rbac.users.profile.write`，不属于 K17。提交 `name`、`phone`、`position` 三个键，姓名必填，后两项传 null 或空白表示清除。缺键、未知字段、类型或长度不合法返回 400。根锁后重验实际授权、管理范围及本人和同级上级保护。不得与他人工号或电话重复，冲突返回 409 `DATA_CONFLICT`。成功返回 204，无响应体。课程身份仍按工号关联。

POST /api/users新增员工：工号、姓名、所属部门（必填）、初始口令（最多 72 个 UTF-8 字节），手机号与岗位可选。锁后校验实际新增权限、目标部门在本人管理子树且未删除、工号与手机号跨用户唯一；口令只保存 BCrypt 哈希，响应与日志不返回口令或手机号；标识冲突或校验失败整体回滚，不产生部分记录。新增初始角色为空。管理界面可在创建成功后进入可选分配步骤，仍使用 `GET /api/users/{id}/roles`、`GET /api/users/{id}/assignable-roles` 和 `PUT /api/users/{id}/roles` 的原有权限、范围与角色校验。新增与分配分别提交。跳过或分配失败时保留已创建的员工，本次分配不改动已保存角色。初始分配提交读到的完整角色 ID 作为 `expectedIds`，锁后核对有差异返回 409 `USER_ROLES_CHANGED`。界面可重新读取最新角色后再选择。初始分配仍校验 RBAC2 授权约束，违规时返回 409 `RBAC_CONSTRAINT_VIOLATION`。课程档案独立维护。

沿启用用户→启用角色→启用权限→同系统启用API/系统，按服务端方法和路径模板判定。多角色/多权限OR，同一API可由多个权限覆盖；初始权限编码仅用于追溯，不是强制的授权入口。七个菜单显式映射各自读取API；父菜单或为导航补祖先不授予子按钮写API；父停用不级联撤销直接授予子项。

`GET /api/permissions/tree` 的 `login` 标记所选应用登记的准入节点，RBAC 取 `rbac.login`，外部应用取已保存的登录资格编码。停用节点保留原状态，尚未登记登录资格的应用可以没有标记。响应的 `parentId` 与 `children` 表达已保存关系，RBAC 首次目录的登录资格与七个业务菜单同级。课程首次接入时 LOGIN 与业务菜单同级。所有应用的旧登录子项在前端均按顶层展示，接口继续返回已保存的关系。保存仍提交明确勾选的权限 ID。根、祖先、展开和筛选没有自动授权含义。

`includedInMenu` 标记完全由启用父菜单实际映射覆盖的 RBAC 基础读取项。角色选权通过菜单添加这些读取，已有显式授权仍可查看和移除。权限树响应保留全部节点。资源页将菜单已覆盖的读取列在菜单详情中，打开后仍按读取项自身的 ID 请求映射。改动菜单或读取项的实际映射后，树按当前关系重新标记。

RBAC 首次授权为七个菜单保存以下 13 条读取映射。菜单提供相应的读取权限，授权约束仍须核验可信根直属及有效五级资格。

| 菜单 | 实际读取映射 |
| --- | --- |
| 人员管理 | `GET /api/users`、`GET /api/departments/tree` |
| 部门管理 | `GET /api/departments` |
| 角色与权限 | `GET /api/roles`、`GET /api/roles/{id}/permissions` |
| 授权约束 | `GET /api/role-constraints` |
| 应用管理 | `GET /api/systems`、`GET /api/systems/page` |
| 资源与 API | `GET /api/permissions/tree`、`GET /api/api-resources`、`GET /api/permissions/{id}/apis` |
| 鉴权日志 | `GET /api/authorization-logs`、`GET /api/authorization-logs/{id}` |

部门节点的员工列表和部门角色操作各按实际能力显示。查看角色权限、查看可授角色以及新增、改名、停用、调动、授撤等交互按各自 API 校验。既有细粒度只读角色仍按其实际覆盖的 API 通行。已初始化的库在重复执行时保留已保存映射，缺少部门树映射的人员菜单可由有权维护者显式补齐。 [首次授权和兼容说明](initialization.md#7-权限中文展示名称)

部门树返回全组织有效节点以及真实父子关系。本人部门及后代作为管理范围，用于可授候选和相应写入。共同根必须来自核实的来源映射和完整组织覆盖，不根据名称或任意null父节点认定。

资源维护、角色定义写入及日志要求共同根和具体API；部门角色定义/选权另限有效五级管理员。拥有相应读取API的主体可查询全组织角色列表或指定角色的已选权限。角色类型、启停、搜索及部门可用政策条件在数据库分页前应用。单操作不要求整组权限或完整K。即使误授日志API，非共同根仍拒绝。

部门节点通过 GET /api/roles 的 availableToDepartmentId 查看当前节点可用角色，也可用 policyAllowed=false 查看待配置角色。角色页通过 POST /api/roles 创建共享定义，创建请求禁止携带 ownerDepartmentId。PATCH /api/departments/{id} 接受 name，或互斥地接受 roleId 与 roleAllowed。角色配置要求可信根直属有效五级和部门 PATCH 权限。移除节点可用关系时，若当前节点员工直接持有该角色或任何依赖它的下游角色，返回 409 ROLE_AVAILABILITY_IN_USE。历史部门角色新增关系会改变原运行适用性时，同样保留持有者保护。停用人员和已配置的停用角色同样计入。改名、启停、跨应用选权和人员授撤沿用原角色 ID 与各自接口。

### 2.3 精确目录与管理员保护 K

RBAC 首次目录包含 47 个 API 资源和 52 项权限。权限分为 1 项登录资格、44 项操作权限及 7 个业务菜单。角色继承读写使用独立 API。原 17 项 K 仍为维护恢复集合；独立登录、应用新增/分页/维护/停用、日志、停用人员、调动、部门四项操作及新增员工/查看人员有效权限不在K。K不是登录或每个操作的准入条件。精确方法/路径以OpenAPI的x-maintenance-member标记核对。

每名计入的用户必须启用、直属可信共同根、有效基础管理级别为5、有有效RBAC登录权限，并独自覆盖全部K；本人多角色可汇总，不同用户不能拼接成一名完整维护者。改名/角色名/admin用户名均不能替代此判断。至少保留一人是系统不变量，完整K不是每位操作者登录/执行单操作或查询日志的前置。

资源、映射、角色权限、角色继承、人员角色/状态/部门等相关写共用同一稳定根锁；取锁后重新核对身份、具体API和范围，再写并重算K，在同一事务提交。等待锁期间撤权/调出范围的旧请求必须拒绝。并发不得各自把另一人当保底管理员而同时提交；失败恢复原状态及关联。

### 2.4 本人及人员有效权限

`GET /api/me/permissions` 返回本人跨已登记应用的有效权限明细；`GET /api/users/{id}/permissions` 要求独立的详情读取 API，获准后可查看全组织员工。有效权限沿「启用账号 → 已授且启用适用的角色 → 启用适用的父链 → 启用权限 → 已启用应用」计算，包含登录、菜单、按钮和接口权限。权限明细允许保留没有映射的权限项。同一应用内按权限取去重并集，不同应用的同名权限按各自系统分别展示（以系统+权限为键）。

`data.permissions` 按稳定权限 ID 去重，`login` 标记登记的登录资格，每项 `sources` 保留实际来源角色 `roleId`、直接持有角色 `assignedRoleId` 及 `inherited` 标记。同一组合的多条路径合并。`navigationMenu` 只在旧 RBAC 基础读取的实际映射和目标账号页面范围均匹配时提供。页面按此标记汇总重复菜单入口，独立辅助读取保留自己的来源。该标记用于显示，实际请求继续按服务端权限判断。已授角色与关联应用及状态分别返回在 `data.roles` 和 `data.applications`。撤销某个来源角色后，只要仍有其他有效来源覆盖该权限即继续有效，全部来源撤销即失效；角色或应用停用、部门可用角色关系变更、调动等情况在提交后的下一请求按最新事实重算，无需重新登录。缺读取权返回 403。获准查询后，未知人员返回 404。无有效权限时 `permissions` 为空，关联停用应用仍显示状态。

### 2.5 角色继承

`GET /api/roles/{id}/parents` 按实际读取权返回指定角色的 `parents` 及 `ancestors`。前者为直接父角色，后者为去重后的可达父角色，包含直接父角色。两者都返回启停状态。`PUT` 接收完整 `ids`，只允许有实际 API 权限的可信根直属有效五级账号。空数组清空，重复 ID 返回 400，未知角色返回 404，自继承和成环返回 409 `ROLE_INHERITANCE_CYCLE`。锁后校验失败回滚。

子角色继承的是可达父角色的权限。实际路径上的每个角色都须启用且在员工当前部门适用。角色启停不移除已持有关系、父边或直接权限。人员角色的增删和候选按直接角色维持管理级别及部门政策，并核对包括启用父链在内的完整计划权限子集。外部身份只导出为该应用贡献有效权限的直接持有角色编码，父角色中的权限仍可继承。按 API 权限短码查询时，父角色授予的其他应用权限不计入结果。课程端按统一主体在课程库查找师生档案。

## 3. 各操作组的业务边界

### 批量导入员工

`rbac.users.import` 同时映射下载、预检和确认。各请求分别按实际路由鉴权。模板以二进制文件返回，预检和确认使用 `multipart/form-data`，每次上传同一份 `file`，最大 2 MiB。工作表第一行为工号、姓名、所属部门、手机号码、岗位，数据填写在第 2 至 501 行。手机号码和岗位可留空。部门下拉框是下载时的快照，填表时须保留选项中的路径和编号。

预检返回 `total`、`valid` 和 `errors`，每个错误标明原始行号、工号和原因。确认时另传 `initialPassword`，按 UTF-8 计不超过 72 字节。服务端不保存上传文件作为授权凭证。部门改名、权限撤销、人员变化等均以确认时的数据为准。失败时没有部分成功记录。账号各自生成 BCrypt 哈希，初始角色为空。

### 删除未使用的登记

应用和角色删除分别需要 `rbac.systems.delete` 和 `rbac.roles.delete` 对应的实际接口，以及可信根直属有效五级资格。无需先停用。系统保护和引用冲突返回 409，界面显示阻止删除的原因。删除应用时清理自动创建的登录资格与入口资料，撤销该应用的会话。停用接口仍保留资料与授权，恢复后可以继续使用。人员管理仍只支持停用。

| 操作组 | 必须保持的语义 |
| --- | --- |
| 人员查询 | 部门/角色/q/状态AND组合，q查姓名/工号；部门筛选按所选节点的直属或子树人员计算；同谓词total，越末页空items但保留total。writable取当前管理范围及人员保护结果，具体写入另验对应操作权限 |
| 人员角色 | 详情读取按实际API返回完整已保存角色，含停用或不可再授项。候选要求目标在管理范围且可维护，只列启用角色，比较授予级别和所有已登记应用的完整有效Permission ID子集（含无API菜单）。保存在根锁后按新增/删除差集重验，不可改项可原样保留 |
| 人员保护 | 非系统管理员不能改本人、同级、上级；自定义角色不冻结持有人；可信根有效五级管理员可集中授撤自定义角色。课程接入角色按同一规则开放节点委派，委派受目标部门、操作者范围和权限子集约束；系统管理员仍受实际API、范围与完整K限制。停用保留部门/角色，旧请求401，再登录LOGIN_FAILED；调动双范围，保持同一用户并同事务撤下不再适用的历史部门角色，其他角色保留 |
| 角色定义 | 新建启用的空权限自定义角色，省略 type 使用 GLOBAL_CUSTOM，兼容已有调用显式指定 DEPARTMENT_CUSTOM。无固定管理级别的角色均可配置节点可用关系，包括课程接入时创建的角色。新建请求携带 ownerDepartmentId 返回 400。既有历史归属仍可读取及筛选。角色目录返回的 departmentAvailabilityConfigured 标记存在显式节点配置，页面据此对齐定义维护资格。五个内置角色由 RBAC 初始化创建。课程接入独立创建自定义角色。编码稳定，改名和停用保留权限关联 |
| 角色继承 | 读取直接及可达父角色。可信根直属有效五级可原子替换父集合，根锁内检查环与最后维护者。 |
| 角色选权 | 直接ids独立选择，不自动补祖先/后代；可组合所有已登记应用的启用权限，空集撤销，未知/重复/停用权限拒绝；Permission—API映射跨系统仍拒绝 |
| 资源树 | 父子同系统、无环，仅MENU可有子；仅parentId/type/enabled，系统/code/name只读 |
| API与映射 | method/path/system只读，只启停；映射完整读/整体替换，同系统可保留停用API但不贡献有效能力；影响全部引用 |
| 最小日志 | 同时日志API+共同根；每批重新校验，username为工号，不复制手机号输入或查询串；无归档/导出/完整变更历史 |

### 应用目录维护

`GET /api/systems` 返回选择器使用的应用数组。`GET /api/systems/page` 按编码、名称和 `enabled` 筛选，使用同一快照计数和分页。`POST /api/systems` 接受 `code`、`name` 和可选的 `entryUrl`。编码以小写字母或数字开头，只能包含小写字母、数字、下划线和连字符，最多 100 字符，创建后不可修改。名称非空，最多 191 字符。创建者须为可信根直属有效五级管理员，且同时具备新增和修改应用的权限。应用、固定的顶层 `LOGIN` 权限与应用配置在同一事务中创建，返回 201。新应用默认启用，不自动授予角色。

`PATCH /api/systems/{id}` 至少提供 `name`、`enabled`、`entryUrl` 中的一项。省略的字段保持原值，地址传空字符串表示清空，不接受显式 `null`。仅可信根直属有效五级管理员可以维护外部应用地址，RBAC 本身不接受入口地址。应用使用 `enabled` 维护单一启停状态。`enabled=false` 或 `DELETE /api/systems/{id}` 停用应用，保留编号、资源、授权和历史日志。重新启用外部应用时，在根锁内复核修改权限、可信根直属有效五级资格和固定登录项。无业务接口或尚未给角色授权均不妨碍启用。

目录未知ID沿既有范围边界返回403 MANAGEMENT_SCOPE_DENIED，重复code返回409 APPLICATION_CODE_CONFLICT，并发或存储冲突返回409 DATA_CONFLICT。所有写同根锁后复核当前身份、实际API及可信根，并检查同一启用根用户仍有五级、LOGIN及完整K。停用RBAC破坏该资格时返回409 LAST_ADMIN_REQUIRED并回滚。

停用期间可继续维护外部应用API、权限和角色子集。启用后依据员工的当前登录资格与实际API权限判定每次请求。停用后，新登录及原令牌的下一次受控请求均拒绝。业务对象规则由接入应用执行。

### 日志快照

日志记录的信息类别、隐私及查询统计要求见[日志需求](requirements.md#7-审计日志)；LogEntryVO沿OpenAPI返回事件时间、用户ID/工号、系统/权限、允许结果/原因、requestId、事件类型、HTTP方法/安全路径/状态。未知主体及未定位权限允许相应字段为空，鉴权允许与后续业务成功分别理解，不增加汇总统计接口。

LogPageVO.systems提供日志筛选所需全部已登记应用（id/code/name/enabled），包含停用项；目录不随本次日志筛选缩小，读取沿日志API及可信根资格，不要求资源目录API。页面使用名称下拉并提交稳定appCode，旧日志仍可按编码定位。

LOGIN_SUCCESS/LOGIN_FAILED表示RBAC凭据及应用准入结果。课程系统按统一身份主体读取本地Teacher/Student档案并决定工作区。实际调用的权限与 API 短码查询以PERMISSION_CHECK留痕，每个查询一次，allowed为真实真假结果；false仍可HTTP200，reason=PERMISSION_NOT_GRANTED，不是一次课程业务HTTP403。AUTHORIZATION继续表示RBAC实际执行的门禁。课程使用/auth/me取权限后自行执行的对象判定和业务结果留在课程日志，RBAC不伪造自己未收到的功能执行记录。

未携带或无法核实令牌的真实身份请求保留UNAUTHENTICATED记录，主体可空。运维健康检查使用内网Actuator，不使用匿名身份请求；已有探测噪声作为原始历史保留，不能通过批量删除日志或屏蔽全部401解决。

首次snapshotId为当前最大日志ID，选id≤snapshotId，后续按id<上页末条降序；total为同一快照筛选总数，不随翻页缩小或读取产生的新技术记录增长。筛选/limit绑定游标，改变后清cursor；损坏/伪造/不一致400 INVALID_CURSOR。from含、to不含，必须UTC Z格式且from<to；到底nextCursor=null、hasMore=false。

页面显示和筛选输入按北京时间处理，前端转换后仍提交上述UTC边界；接口occurredAt继续返回UTC ISO-8601，不因展示时区修改数据库时间、Instant时钟或JWT时效。

最大 ID 表示已提交日志的稳定前缀。生产写入统一经 `MongoAuditWriter`。MongoDB 事务更新提交序号并插入事件，防止较大 ID 抢先提交。若历史日志存在但序号不可用，返回存储故障，保留既有记录。

clientIp沿过滤器→最小安全事件→持久化→Result/VO完整传递；登录、匿名拒绝、预检拒绝和管理AOP均记录同一经核实来源。仅接受IP字面量，单值X-Forwarded-For仅在连接方属于显式可信CIDR时采用；默认只记连接对端。Nginx必须覆盖客户端转发头，接入服务按请求上下文传递，避免并发串用。历史/后台无来源为null；服务端业务调用若没有可信最终客户端信息，只记服务来源，不推断用户公网地址。日志权限、事件语义和游标条件不变。

## 4. 错误与检查顺序

| HTTP/code | 语义 |
| --- | --- |
| 400 INVALID_ARGUMENT / INVALID_CURSOR | 格式/字段/关联/树约束或游标错误，无部分更新 |
| 401 LOGIN_FAILED | 未知/停用/错口令/登录歧义统一响应 |
| 401 AUTHENTICATION_REQUIRED / SESSION_INVALID | 缺失可信身份或已有身份失效 |
| 403 MANAGEMENT_ACCESS_DENIED | 登录身份校验后仍无有效管理准入 |
| 403 PERMISSION_DENIED | 缺当前方法/模板的实际API权，不靠角色名称判断 |
| 403 MANAGEMENT_SCOPE_DENIED | 部门/根/系统范围、人员自身保护或可授予子集不满足 |
| 404 RESOURCE_NOT_FOUND | 获准读取的人员、角色或部门目标不存在；有范围要求的候选或写入继续按各入口的目标检查顺序处理 |
| 404 IDENTITY_USER_NOT_FOUND / IDENTITY_DEPARTMENT_NOT_FOUND / API_OPERATION_NOT_FOUND | 外部身份用户、有效部门或当前应用 API 权限码不存在 |
| 409 RBAC_CONSTRAINT_VIOLATION | 范围内的员工或角色违反规则，撤销整个事务 |
| 409 ROLE_IN_USE | 角色仍被引用，包括列为规则成员、指定角色或排除角色 |
| 409 CONSTRAINT_SCOPE_IN_USE | 试图删除被规则直接选为适用范围的部门，写后复核失败，整次操作回滚 |
| 409 DATA_CONFLICT / LAST_ADMIN_REQUIRED | 唯一性/并发冲突或写后无完整维护者，全回滚 |
| 500 INTERNAL_ERROR | 安全内部错误，带requestId，不泄露SQL/栈/请求体/秘密 |

管理业务 API 先检查身份、当前登录资格、实际方法与路径，再核对路由目标范围，随后解析输入。缺身份返回 401，缺实际 API 或已知目标越界返回 403，获准后的格式不合规返回 400。依赖请求体的引用和业务约束在用例中校验，写入在根锁后重验资格并保护完整 K。直接外系统目标或目录返回 403，已获本系统目标但提交跨系统关联返回 400，未知关联 ID 返回 400，已获范围直接目标未知返回 404。可信根有效五级可集中授撤无固定级别的角色，包括课程接入角色。局部领导须在管理范围内按目标员工的任职部门可用配置和人员保护规则授撤自定义角色。历史子树兼容项仍要求可管理旧所属节点。全部分类检查完整计划权限子集，已登记停用外部应用的启用权限也纳入检查。 [入口与事务位置](backend-design.md#82-请求入口业务复核与审计)

## 5. 评审及变更

契约变更先确认需求、Schema、范围与错误语义，再同步用例、实现和测试；前端只依赖已评审接口。OpenAPI字段与业务说明分别维护职责，Apifox只在明确授权的范围同步并回读核对。

OpenAPI不能单独证明事务、范围、K、脱敏或并发成立；验证方法见[测试说明](backend-test-cases.md#验证记录)。各记录只证明对应版本及执行范围，不跨版本或策略继承成绩。

## 6. 部门管理规则

GET /api/departments 返回全组织目录、真实父子关系及人数和操作标记。GET /api/departments/tree 用同一组织和人数口径提供人员筛选。新建接收 parentId、name、type。部门 PATCH 接收 name 或成对的 roleId、roleAllowed，字段须非空且两种请求互斥。删除只处理空且非根节点，软删除时在同一事务清理该节点的可用关系。所有写与人员调动共用根锁，锁后重验。

新增仅支持总公司→分公司/部门/项目，分公司→部门/项目，部门→项目，项目叶子。总公司身份依可信来源，不按名称或任意parentId=null推断。局部可在本人/下级下新增，只能改删严格下级。删除保留内部墓碑及来源外键，查询、范围、统计不含墓碑；含停用人员的部门也不能删除。若部门已被直接选为授权约束的适用范围，删除时返回 409 CONSTRAINT_SCOPE_IN_USE。错误包括DEPARTMENT_TYPE_INVALID(400)、DEPARTMENT_NAME_CONFLICT、DEPARTMENT_ROOT_REQUIRED、DEPARTMENT_NOT_EMPTY(409)。

部门操作独立授权。完整维护者必须具备有效基础级别五级和原 17 项维护能力，不能仅靠自定义角色汇总权限取得管理员资格。

## 通用应用身份协议（R28–R30）

九项可选端点为POST /auth/login、POST /auth/logout、GET /auth/me、GET /auth/permissions/{permission}、GET /auth/departments、GET /auth/departments/{departmentId}/users、GET /auth/api-permissions、GET /auth/api-permissions/{operationId}及GET /auth/users/{userId}。以APP_IDENTITY_ENABLED开启，成功响应不包装data，错误保持稳定code/message/requestId。账号本地工号/手机号规则沿用，systems只接收一个已登记外部应用；RBAC管理端仍使用原入口及准入。system响应字段为服务端受众，应用停用、账号停用或授权撤回均在下一请求生效。

`GET /auth/api-permissions` 返回 `{"operationIds":["CR","CV"]}`。按本次受众取 API 类型的有效短码，排除显式登录项、菜单和按钮。多来源去重，升序返回。仅有 LOGIN 时返回空数组。`GET /auth/api-permissions/{operationId}` 的路径参数只接受当前应用的 API 权限编码。响应回显原码和布尔值 allowed，停用或撤销后为 false。未知短码返回 404。课程网关再按上游的 17 个 AuthorityCodes 和必需路由收窄集合，不把 IDR、IDU 发给课程登录上下文。缺字段或依赖断连时拒绝，详见[课程接入](course-integration.md)。

角色代码全局唯一，权限可跨应用。历史 DEPARTMENT_CUSTOM 优先使用任职部门显式配置，缺少显式记录时兼容既有有效历史归属子树。默认 GLOBAL_CUSTOM 的节点配置控制部门管理者的授撤资格，已授权限仍按角色和应用实际状态判断。目录包含停用应用供维护。外部登录、短码查询及 API 授权逐请求检查应用是否启用。API类型权限须非空映射且所有路由同系统启用才导出短码。菜单、按钮可以不映射API，独立控制展示和登录资格。不同应用同名短码分别计算，受众隔离。RBAC完整维护者K仍覆盖原17项管理路由。

GET /api/users/{id}/roles 的 lockedRoleIds 表示按当前范围、人员保护及撤销资格锁定的已授项。整体替换在根锁后按实际差集校验，原样保留无需重新授予。自定义角色包括课程接入角色，可由可信根有效五级管理员集中授撤，也可由获委派的部门管理者按范围授撤。调动保留在原节点和目标节点均适用的历史部门角色，其余历史部门角色关联同事务撤下。调回或调往允许节点后，需要另行授予已经撤下的角色。

上游课程业务端点及外部业务审计协议不属于RBAC业务OpenAPI；完整本地接入与外部依赖另见[接入说明](course-integration.md)。


审计列表沿用 ID 倒序、快照游标和固定 total。鉴权日志菜单同时包含列表和详情。请求任一路由时都要核对该 API 的实际授权和可信根身份。未知事件 ID 返回 `404 AUDIT_LOG_NOT_FOUND`。已获授权的列表或详情遇到审计存储故障时返回 `503 AUDIT_STORAGE_UNAVAILABLE`，两者使用相同字段白名单。

权限展示名称采用完整中文（如“查看授权约束”“分配人员角色”“查询鉴权日志”），稳定编码仍保留供关联、排错和接口使用，不按中文名称鉴权。各策略的首次授权与本地夹具读取同一RBAC中文目录；课程显示名称也来自独立接入配置，不在Vue按英文编码硬翻译。

通用/auth/me还返回permissionApis，即每个有效权限当前实际映射的方法/模板事实。RBAC不内置接入系统的预期路由；本地课程适配器依据catalog.json核实上游同一粗粒度短码的全部必要路由，缺少一条即保守关闭整个短码，菜单检查也采用相同投影。这样删除多路由权限的部分映射不能借另一条映射继续调用已撤路由，映射变更仍即时生效。

通用身份查人是实际受控操作，其API映射判定由用例登记到请求上下文，再由统一过滤器记录一次AUTHORIZATION事件；通过门禁后的目标404仍是鉴权允许，HTTP状态独立记录。普通/auth/me和/permissions元数据查询不冒充课程业务执行或把allowed=false的数据值写为查询HTTP被拒。查人路径使用字符串标识；本RBAC签发正安全整数字符串，超界数字400，其他不存在字符串在鉴权后返回404 IDENTITY_USER_NOT_FOUND。


外部身份使用HS256 JWT，只有sub、aud、iss、iat、exp、jti，权限仍逐请求重算。退出204只撤当前外部令牌，撤权后也允许本人退出；管理端退出协议保持原有200。目录接口使用page从1开始/pageSize默认20最大100，各自校验当前应用的实际API映射。部门目录省略父节点时返回可信组织根，指定有效父节点时查直接下级；直属人员目录按指定有效部门查询五个最小字段。未知或已删除的部门对获准调用者返回404。单项查询逐请求核对同应用 API 短码及授权；全局门禁通过后，课程对象仍由课程系统鉴权。统一身份审计另设两项独立端点。 [完整身份契约](backend-design.md#83-对象级权限与课程接入)

<a id="api-map"></a>

## 页面与API对照

> 接口字段与响应的唯一机器规范为[OpenAPI](../api/openapi.yaml)，JSON为同源派生；本文解释鉴权、范围与原子性。以下两表按页面索引 52 项管理操作和 9 项外部身份操作。

| 页面/操作组 | 操作 | 用途 | 请求模型 | 成功data |
| --- | --- | --- | --- | --- |
| 认证与本人 | `POST /api/auth/login` | 工号或手机号登录 | LoginDTO | LoginVO |
| 认证与本人 | `POST /api/auth/logout` | 退出当前身份 | 路径/query/无body，见规范 | null |
| 认证与本人 | `PUT /api/me/password` | 修改本人密码 | ChangePasswordDTO | null |
| 认证与本人 | `GET /api/me` | 本人身份 | 路径/query/无body，见规范 | MeVO |
| 工作台 | `GET /api/me/workbench` | 本人应用与登录摘要 | q、page、size | WorkbenchVO |
| 我的权限 | `GET /api/me/permissions` | 本人跨应用有效权限及状态 | 路径/query/无body，见规范 | 有效权限明细 |
| 部门管理 | `GET /api/departments` | 完整范围层级及人数 | 无body | DepartmentVO数组 |
| 部门管理 | `POST /api/departments` | 新增合法下级 | DepartmentCreateDTO | DepartmentVO |
| 部门管理 | `PATCH /api/departments/{id}` | 修改部门名称或设置本节点的可用角色 | DepartmentRenameDTO | 改名返回 DepartmentVO，设置可用角色返回 204 |
| 部门管理 | `DELETE /api/departments/{id}` | 删除空且非根节点 | 无body | null |
| 人员管理 | `GET /api/departments/tree` | 全组织部门树 | 路径/query/无body，见规范 | 数组 |
| 人员管理、部门员工/角色成员弹窗 | `GET /api/users` | departmentScope直属/子树、roleId关联与搜索状态组合分页；初始化来源管理员在数据库分页前置顶 | 路径/query/无body，见规范 | UserPageVO |
| 人员管理 | `POST /api/users` | 新增员工，锁后校验写资格、部门范围与标识唯一性 | UserCreateDTO | UserWithRolesVO（201） |
| 人员管理 | `GET /api/users/import/template` | 按管理范围下载员工模板 | 无 | XLSX 文件 |
| 人员管理 | `POST /api/users/import/preview` | 逐行校验，不创建账号 | multipart 文件 file | EmployeeImportPreviewResponse |
| 人员管理 | `POST /api/users/import/confirm` | 重新校验整批，全部通过才创建 | file、initialPassword | EmployeeImportResultResponse（201） |
| 人员授权 | `GET /api/users/{id}/permissions` | 按独立授权查看全组织人员有效权限及来源角色 | 路径/query/无body，见规范 | 有效权限明细 |
| 人员授权 | `GET /api/users/{id}/roles` | 当前完整角色 | 路径/query/无body，见规范 | UserRolesVO |
| 人员授权 | `GET /api/users/{id}/assignable-roles` | 受限候选角色分页 | 路径/query/无body，见规范 | AssignableRolePageVO |
| 人员授权 | `PUT /api/users/{id}/roles` | 整体替换人员角色，可附已读集合防止覆盖 | UserRolesDTO | UserWithRolesVO |
| 人员授权 | `PATCH /api/users/{id}/status` | 停用人员 | UserDisableDTO | UserWithRolesVO |
| 人员管理 | `PUT /api/users/{id}/profile` | 编辑员工资料 | UserProfileDTO | 204 无响应体 |
| 人员授权 | `PUT /api/users/{id}/department` | 跨部门调动 | UserDepartmentDTO | UserWithRolesVO |
| 角色与权限、部门节点 | `GET /api/roles` | 全组织目录或按当前节点筛选已设为可用及待配置的自定义角色 | 路径/query/无body，见规范 | RolePageVO |
| 角色与权限、应用配置 | `POST /api/roles` | 创建共享自定义角色定义，应用内及角色页使用同一接口 | RoleCreateDTO | RoleVO（201） |
| 角色与权限、部门节点 | `PATCH /api/roles/{id}` | 改名或启停角色 | RolePatchDTO | RoleVO |
| 角色与权限 | `DELETE /api/roles/{id}` | 仅可删除未被引用的自定义角色 | 无 | 204 |
| 角色与权限、部门节点 | `GET /api/roles/{id}/permissions` | 完整直接权限集合 | 路径/query/无body，见规范 | RolePermissionsVO |
| 角色与权限、部门节点 | `PUT /api/roles/{id}/permissions` | 整体替换角色权限 | IdsDTO | RolePermissionsVO |
| 角色继承 | `GET /api/roles/{id}/parents` | 读取直接父角色及可达父链 | 角色 ID | RoleHierarchyVO |
| 角色继承 | `PUT /api/roles/{id}/parents` | 整体替换直接父角色 | RoleParentsDTO | RoleHierarchyVO |
| 授权约束 | `GET /api/role-constraints` | 筛选和分页读取规则、适用范围、类型及成员名称 | keyword、relation、type、page、size | RoleConstraintPageVO |
| 授权约束 | `POST /api/role-constraints` | 新增规则并检查范围内的现有授权 | RoleConstraintDTO | RoleConstraintVO（201） |
| 授权约束 | `PUT /api/role-constraints/{id}` | 整体替换规则并按新范围检查现有授权 | RoleConstraintDTO | RoleConstraintVO |
| 授权约束 | `DELETE /api/role-constraints/{id}` | 删除规则，保留已授关系 | 规则 ID | 204 无响应体 |
| 应用管理 | `GET /api/systems/page` | 维护列表分页搜索和启用状态筛选 | SystemQueryDTO | SystemPageVO |
| 应用管理 | `POST /api/systems` | 登记并启用应用，自动生成登录资格，不授予角色 | SystemCreateDTO | SystemVO（201） |
| 应用管理 | `PATCH /api/systems/{id}` | 修改名称、入口地址或启用状态 | SystemPatchDTO | SystemVO |
| 应用管理 | `DELETE /api/systems/{id}` | 停用应用，保留配置、授权和历史 | 无body | SystemVO |
| 应用管理 | `DELETE /api/systems/{id}/registration` | 删除无业务资源和授权引用的误建应用 | 无 | 204 |
| 应用配置 | `GET /api/systems/{id}/configuration` | 读取配置和并发指纹 | 应用 ID | ApplicationConfigurationSnapshotVO |
| 应用配置 | `POST /api/systems/{id}/configuration/import` | 预览导入的接口 | ApplicationConfigurationImportDTO | ApplicationConfigurationImportVO |
| 应用配置 | `POST /api/systems/{id}/configuration/save` | 保存接口、权限和角色授权 | SaveApplicationConfigurationDTO | ApplicationConfigurationSnapshotVO |
| 资源与映射 | `GET /api/systems` | 已登记系统目录 | 路径/query/无body，见规范 | 数组 |
| 资源与映射 | `GET /api/permissions/tree` | 权限树目录 | 路径/query/无body，见规范 | 数组 |
| 资源与映射 | `GET /api/api-resources` | API候选分页 | 路径/query/无body，见规范 | ApiPageVO |
| 资源与映射 | `PATCH /api/permissions/{id}` | 维护权限父级类型状态 | PermissionPatchDTO | ResourcePermissionVO |
| 资源与映射 | `PATCH /api/api-resources/{id}` | 启停API资源 | ApiPatchDTO | ApiVO |
| 资源与映射 | `GET /api/permissions/{id}/apis` | 完整已保存API映射 | 路径/query/无body，见规范 | PermissionApisVO |
| 资源与映射 | `PUT /api/permissions/{id}/apis` | 整体替换权限API映射 | IdsDTO | PermissionApisVO |
| 鉴权日志 | `GET /api/authorization-logs` | 最小鉴权日志快照查询 | 查询条件见规范 | LogPageVO |
| 鉴权日志 | `GET /api/authorization-logs/{id}` | 查看单条事件，日志菜单已含对应读取权 | 日志 ID | LogEntryVO |

正式Vue初始展示RBAC和课程。后续可在应用管理登记第三个应用，随后按需维护资源和授权，启停操作在应用列表完成。RBAC本身沿用资源与API页，课程业务界面继续使用上游原始前端。页面、状态和原型边界见[前端设计](frontend-design.md)。

初始化走离线命令，不新增HTTP初始化入口。课程接入见[专门记录](course-integration.md)，RBAC不承载上游的课程业务路径、模拟外系统路径或旧归档接口。

| 通用应用身份（课程既有客户端使用） | 操作 | 成功原始响应 |
| --- | --- | --- |
| 登录 | `POST /auth/login` | ApplicationLoginVO |
| 每次Bearer请求 | `GET /auth/me` | ApplicationIdentityVO |
| 菜单/按钮检查 | `GET /auth/permissions/{permission}` | ApplicationPermissionVO |
| 添加教师时身份查询 | `GET /auth/users/{userId}` | ApplicationUserVO |
| 退出外部身份 | `POST /auth/logout` | 204无body |
| 逐层身份部门 | `GET /auth/departments` | ApplicationDepartmentPageVO |
| 部门直属身份用户 | `GET /auth/departments/{departmentId}/users` | ApplicationDepartmentUserPageVO |
| 全局API权限集合 | `GET /auth/api-permissions` | ApplicationApiAuthoritiesVO |
| 全局API门禁查询 | `GET /auth/api-permissions/{operationId}` | ApplicationApiAuthorityVO |

九项仅显式启用时提供，由 RBAC 各策略实现，不属于管理API或K；课程业务处理器仍在上游工程。


## RBAC2 授权约束

`GET /api/role-constraints?page=0&size=20` 接受 `keyword`、`relation` 和 `type` 组合筛选，返回 `items`、`total` 和已注册的 `types`。每项的 `description` 说明实际成员、条件和限制，`memberLabels` 按成员编号返回显示名称，供编辑时回显。新增 `POST /api/role-constraints` 返回 201，整体替换 `PUT /api/role-constraints/{id}` 返回 200，移除 `DELETE /api/role-constraints/{id}` 返回 204。四项操作分别授权，并要求可信根直属有效五级。缺身份返回 401，缺实际 API 或范围返回 403，格式、类型或成员错误返回 400，已获授权但编号不存在返回 404。

### 适用范围与规则成员

新增和替换时，`scope`、`scopeIds` 与 `relation`、`memberIds` 同级。读取时这些字段位于每条规则的 `definition` 内。`scopeIds` 选择受检查的主体，`memberIds` 和 `requiredIds` 选择其持有的角色或权限。三种规则共用下列范围。

| `scope` | 员工与角色（`USER_ROLE`） | 角色与权限（`ROLE_PERMISSION`） |
| --- | --- | --- |
| `ALL` | 全部员工 | 全部角色，含系统管理员 |
| `INCLUDE` | 仅指定的员工编号 | 仅指定的角色编号 |
| `EXCLUDE` | 排除指定员工，其余员工均适用 | 排除指定角色，其余角色均适用 |
| `DEPARTMENT` | 任职于所选部门或其任一下级部门的员工，按当前树取并集 | 不允许，返回 400 |

新增时省略 `scope` 按 `ALL` 处理。显式提交 `scope: null` 或 `scopeIds: null` 返回 400。`ALL` 的 `scopeIds` 可省略或传空数组。其他范围必须提交 1 至 64 个不同的有效正整数编号。含不存在的对象、已删除的部门、重复编号或错误的范围组合时返回 400 `INVALID_ARGUMENT`。替换已限定范围的规则时必须明确提交 `scope`，改回全局应传 `ALL` 并清空范围编号。扩大范围时若现有授权违规，返回 409，原规则保留。

规则返回的 `scopeLabels` 仅用于回显指定或排除的角色名。员工和部门名称由获准读取相应目录的客户端另行查询，不能根据 `memberLabels` 的同值编号推断。

### 判定与冲突

`USER_ROLE` 以范围内的每位员工为主体，使用直接授予角色及各自可达父角色的去重并集。`ROLE_PERMISSION` 以范围内的每个角色为主体，使用该角色和全部可达父角色直接配置权限的去重并集。排除一个角色不会阻断它对范围内子角色的权限贡献。不同角色分别检查，允许一条规则引用多个应用中的权限。停用人员、角色、权限或应用以及部门适用性均不清除保存的配置关系，因而不改变静态规则的计数；逐请求鉴权继续核对实际适用、启用状态及 API 映射。

`CARDINALITY` 为有组内成员的主体校验包含边界的上下限，未提供下限时取 0，必须提供上限。`MUTEX` 允许同一主体选择组内最多一项。`COREQUISITE` 在任一触发成员出现时要求完整必需集合。三个类型走同一个规则注册契约。调动员工时按新部门复核调动后保留的角色。即使角色或部门没有人员和其他配置，被范围直接引用时也不能删除。角色返回 409 `ROLE_IN_USE`，部门返回 409 `CONSTRAINT_SCOPE_IN_USE`。

共现规则使用 `COREQUISITE`。在 `USER_ROLE` 中两组编号都是角色，在 `ROLE_PERMISSION` 中两组编号都是权限。主体命中 `memberIds` 中任一项时，必须同时拥有 `requiredIds` 中全部项。只拥有必需项也合法。计算包含去重后的父链，冲突返回 409 `RBAC_CONSTRAINT_VIOLATION`，整次写入回滚。

规则写入与现有授权写操作使用同一根锁。规则、关联、父链更新在写后检查最终事实。发生 `409 RBAC_CONSTRAINT_VIOLATION` 时，关联和规则均回滚。中文提示说明冲突项及解决方法，涉及父角色时说明继承来源。`data.relation` 标明关系类型，`data.conflictIds` 返回需高亮的角色或权限编号。共现提示只标出已选触发项和缺失的必需项。管理员可在保留选择的情况下修正后重试。移除规则保留已授角色、权限和父边，K17 仍独立执行。 [RBAC2 用例](backend-test-cases.md)

## 应用配置与启停

应用配置的读取、导入预览和保存分别授权，均须具备对应 API 和可信根直属有效五级资格。不存在或范围外应用返回 403，RBAC 自身返回 409 `APPLICATION_CONFIGURATION_RBAC_RESERVED`。

读取快照返回入口地址、固定登录资格、API、权限树及本应用相关角色授权。导入预览返回 `apis`，元素包含 `method`、`path` 和 `enabled`。只解析内联路径，忽略文档中的 `operationId`，不写库。已有 API 的方法与路径、权限编码和 ID 保持稳定。替换接口时先新增路由，调整映射后停用旧路由。

应用配置可反复编辑，读取、导入预览和保存分别要求 `rbac.systems.configuration.read`、`rbac.systems.configuration.import` 和 `rbac.systems.configuration.save`。应用登记时创建固定登录资格。启停和入口地址在应用管理中单独维护。受保护的 RBAC 自身返回 409 和 `APPLICATION_CONFIGURATION_RBAC_RESERVED`。旧指纹优先返回 409 和 `APPLICATION_CONFIGURATION_STALE`，非法草稿返回 400 和 `APPLICATION_CONFIGURATION_INVALID`。

`POST /api/systems/{id}/configuration/save` 只提交 `{plan}`。写入在共同根锁后重验资格、实际 API、指纹和配置关系，原子保存差量，并执行维护者及授权约束检查。指纹包含应用编号、编码、名称、启用状态、配置及角色定义摘要。

| 操作 | 条件和效果 |
| --- | --- |
| 保存配置 | 不改变应用启停。快照中的入口地址和登录资格编码为只读值，不能通过保存重新指定。 |
| 配置接口 | 可先登记、再映射。未授权接口默认拒绝。启用的 API 类型权限须至少关联一个本应用的启用接口，且全部映射有效。 |
| 维护权限 | 固定登录资格仅用于准入，不能改名、停用、设置上级、接收下级或关联业务 API。 |
| 配置角色 | 可跳过。只更新明确提交的本应用权限子集，实际变更另需角色选权权限。 |
| 应用启停 | 在应用列表维护。停用后，原令牌的下一次受控访问即被拒绝。 |

配置指纹过期返回 409 `APPLICATION_CONFIGURATION_STALE`，无效的配置关系返回 400 `APPLICATION_CONFIGURATION_INVALID`，请求格式错误返回 400 `INVALID_ARGUMENT`，规范解析失败返回 400 `OPENAPI_INVALID`，持久化冲突返回 409 `DATA_CONFLICT`。写入失败整体回滚。

`entryUrl` 用于工作台进入应用及校验浏览器来源，最长 512 个字符。只接受具有主机名的 HTTP 或 HTTPS 地址，显式端口范围为 1 至 65535，不能包含用户凭据或片段。动态来源按启用应用登记地址的协议、主机、端口精确匹配，固定来源仍按配置处理。跳转不携带令牌。业务对象的访问权限由接入应用判断。
