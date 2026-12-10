# RBAC 需求说明

本文按使用者要完成的事情组织。需求按 R01–R43 连续编号。表内每条给出可观察结果，同时列出整份主题用例文档和对应测试源码。测试文件按现行需求编号命名，文件内的场景用同一 TC-R 编号标识。[逐条覆盖核验](requirements/coverage.md)记录场景、实际入口、断言与缺口，[测试与验收](testing-acceptance.md)记录执行结果。[接口契约](api-contract.md)和 [OpenAPI](../api/openapi.yaml)定义字段与错误。数据与规则依据见[资料来源](requirements/sources.md)。

Task 1 建立需求和验收用例，版本基线为 `cc44c39`。条目标出的后续 Task 描述验收目标，现有接口按仓库 1.14.1 契约解释。 [整改索引](https://github.com/minxuanbo/ooad-course-project/issues/65)

## 1. 认证与会话

| 编号 | 需求 | 可验收结果 | 用例文档 | 测试源码 |
| --- | --- | --- | --- | --- |
| R01 | 工号或手机号登录 | 启用且有管理登录权的账号提交正确凭据后，系统签发 RBAC 令牌。两种合法登录标识对应同一用户。 | [认证与会话用例](requirements/authentication-cases.md) | [工号和手机号 HTTP](../backend/src/test/java/com/municipal/rbaccore/r01/R01ManagementLoginHttpTest.java) · [登录页面](../frontend/render-tests/r01-login-render.spec.mjs) |
| R02 | 拒绝无效凭据 | 管理和外部登录均以 401 LOGIN_FAILED 拒绝未知账号、错误密码、停用账号和歧义标识。非法字段返回 400。拒绝响应不含令牌，使用请求标识可读回一条对应的拒绝日志。 | [认证与会话用例](requirements/authentication-cases.md) | [管理登录拒绝 HTTP](../backend/src/test/java/com/municipal/rbaccore/r02/R02ManagementLoginRejectionHttpTest.java) · [外部登录拒绝 HTTP](../backend/src/test/java/com/municipal/rbaccore/r02/R02ExternalIdentityContractTest.java) · [BCrypt 输入边界](../backend/src/test/java/com/municipal/rbaccore/r02/R02PasswordHashingBoundaryTest.java) |
| R03 | 应用准入 | 管理端要求独立 RBAC 登录权。外部应用须登记并启用，运行时同时核对 enabled、CONNECTED 和账号的目标应用登录权。仅有 RBAC 登录权时可查询本人，业务请求另验。 | [认证与会话用例](requirements/authentication-cases.md) | [管理准入 HTTP](../backend/src/test/java/com/municipal/rbaccore/r03/R03ManagementAdmissionHttpTest.java) · [外部应用准入 HTTP](../backend/src/test/java/com/municipal/rbaccore/r03/R03ExternalIdentityContractTest.java) |
| R04 | 验证会话与退出 | Bearer 令牌仅在对应受众有效；退出撤销当前会话。失效、伪造、错误签发者或错误受众不得访问受控接口。 | [认证与会话用例](requirements/authentication-cases.md) | [退出 HTTP](../backend/src/test/java/com/municipal/rbaccore/r04/R04ManagementSessionHttpTest.java) · [JWT 校验](../backend/src/test/java/com/municipal/rbaccore/r04/R04JwtCodecTest.java) · [会话存储](../backend/src/test/java/com/municipal/rbaccore/r04/R04JwtIdentityStoreTest.java) |
| R05 | 提交后权限生效 | 人员、角色、权限、API 或应用状态改变提交后，后续请求使用原令牌按新状态判断。任一有效授权来源仍成立时保留访问。 | [认证与会话用例](requirements/authentication-cases.md) | [管理授权重判 HTTP](../backend/src/test/java/com/municipal/rbaccore/r05/R05ManagementAuthorizationHttpTest.java) · [外部授权重判 HTTP](../backend/src/test/java/com/municipal/rbaccore/r05/R05ExternalIdentityContractTest.java) · [授权数据装载](../backend/src/test/java/com/municipal/rbaccore/r05/R05AuthorizationLoadingTest.java) |

## 2. 组织与人员管理

| 编号 | 需求 | 可验收结果 | 用例文档 | 测试源码 |
| --- | --- | --- | --- | --- |
| R06 | 查全部人员及部门 | 具备相应读取权限时可查询全组织人员及部门树。人员列表显示已登记的完整电话号码。按所选节点查直属或含下级人员，也可叠加姓名、工号、状态及角色条件。 | [组织与人员用例](requirements/organization-cases.md) | [人员目录和组合筛选 HTTP](../backend/src/test/java/com/municipal/rbaccore/r06/R06PersonnelDirectoryHttpTest.java) · [部门目录 HTTP](../backend/src/test/java/com/municipal/rbaccore/r06/R06OrganizationDirectoryHttpTest.java) · [人员列表](../frontend/tests/r06-member-list.test.mjs) |
| R07 | 全公司总览 | 有总览读取权时，从公司根统计全组织的人员和节点。直属与累计人数明确区分，启用数加停用数等于总人数。 | [组织与人员用例](requirements/organization-cases.md) | [总览 HTTP](../backend/src/test/java/com/municipal/rbaccore/r07/R07ScopedOverviewHttpTest.java) · [部门人数投影](../backend/src/test/java/com/municipal/rbaccore/r07/R07DepartmentProjectionScopeTest.java) |
| R08 | 从部门节点调整角色 | 从任一可读部门节点可查看直属或下级员工并按权限打开角色详情。可授候选、实际授予及撤回分别校验权限、管理范围和人员保护。 | [组织与人员用例](requirements/organization-cases.md) | [人员角色 HTTP](../backend/src/test/java/com/municipal/rbaccore/r08/R08PersonnelRoleMaintenanceHttpTest.java) · [部门名单角色操作](../frontend/render-tests/r08-permission-actions.spec.mjs) · [真实浏览器授撤](../frontend/e2e/r08-structured.spec.mjs) |
| R09 | 停用和调动人员 | 有权者可停用或调动管理范围内可维护的人员。调动同时检查源、目标部门。两处均适用的部门角色保留，其余部门关联在同一事务撤回。回迁或调往允许节点需另行授予已撤角色。 | [组织与人员用例](requirements/organization-cases.md) | [停用与调动 HTTP](../backend/src/test/java/com/municipal/rbaccore/r09/R09PersonnelStatusAndTransferHttpTest.java) · [部门角色归属 HTTP](../backend/src/test/java/com/municipal/rbaccore/r09/R09RoleTransferCleanupHttpTest.java) · [调动聚合](../backend/src/test/java/com/municipal/rbaccore/r09/R09PersonnelTransferAggregateTest.java) · [调动目标选项](../frontend/render-tests/r09-permission-actions.spec.mjs) |
| R10 | 新增、改名和删除部门 | 有操作权的管理者可新增合法下级、改名或删除可管理的空节点。局部管理者可在本人节点新增，只能改删严格下级。删除空节点清理其角色配置。 | [组织与人员用例](requirements/organization-cases.md) | [部门维护 HTTP](../backend/src/test/java/com/municipal/rbaccore/r10/R10DepartmentMaintenanceHttpTest.java) · [部门领域规则](../backend/src/test/java/com/municipal/rbaccore/r10/R10DepartmentDomainPolicyTest.java) |
| R11 | 全量读取与写入标记 | 可读取的范围外人员和部门显示为只读。服务端仍校验管理范围、本人与同级上级保护及实际 API。 | [组织与人员用例](requirements/organization-cases.md) | [人员写入保护 HTTP](../backend/src/test/java/com/municipal/rbaccore/r11/R11ProtectedPersonnelWritesHttpTest.java) · [人员写入标记 HTTP](../backend/src/test/java/com/municipal/rbaccore/r11/R11PersonnelWriteFlagsHttpTest.java) · [DDD 部门标记](../backend/src/test/java/com/municipal/rbaccore/r11/R11DddDepartmentWriteFlagsTest.java) · [Structured 部门标记](../backend/src/test/java/com/municipal/rbaccore/r11/R11StructuredDepartmentWriteFlagsTest.java) · [部门标记刷新](../frontend/tests/r11-department-workspace.test.mjs) · [越界写入浏览器](../frontend/e2e/r11-structured.spec.mjs) |
| R12 | 列表分页契约 | 人员、角色、可授角色、API 和应用列表从第 0 页开始，默认大小 20、上限 100。列表与总数使用同一筛选条件。 | [组织与人员用例](requirements/organization-cases.md) | [五个入口的分页等价类](../backend/src/test/java/com/municipal/rbaccore/r12/R12ManagementPaginationContractTest.java) · [候选分页](../backend/src/test/java/com/municipal/rbaccore/r12/R12AssignableRolesPaginationHttpTest.java) · [角色分页快照](../backend/src/test/java/com/municipal/rbaccore/r12/R12RolePaginationHttpTest.java) |
| R39 | 新增员工 | 具新增员工实际 API 且目标部门在管理子树内的操作者，录入工号、姓名、所属部门和初始口令新增员工，手机号及岗位沿用人员字段。锁后校验写资格、部门范围及工号/手机号跨用户唯一性；口令只保存哈希，创建响应和日志保护口令与手机号。新增失败整体回滚。角色可留空，具备分配权限时可从新增流程直接进入初始角色选择。课程档案独立维护。 | [组织与人员用例](requirements/organization-cases.md) | [新增员工 HTTP](../backend/src/test/java/com/municipal/rbaccore/r39/R39PersonnelCreateHttpTest.java) · [新增员工渲染](../frontend/render-tests/r39-create-user.spec.mjs) |
| R40 | 人员列表管理员前置排序 | 默认人员列表按初始化来源识别独立管理员并在数据库分页前置顶，兼容自定义工号；当前筛选结果内管理员优先，普通员工维持 id 稳定顺序。首页首条为管理员，翻页无重复，筛选排除管理员时不插回。 | [组织与人员用例](requirements/organization-cases.md) | [管理员排序 HTTP](../backend/src/test/java/com/municipal/rbaccore/r40/R40InitialAdministratorOrderingHttpTest.java) |

## 3. 角色与维护者保护

| 编号 | 需求 | 可验收结果 | 用例文档 | 测试源码 |
| --- | --- | --- | --- | --- |
| R13 | 共享角色与多重授权 | 同一用户可持有多个角色，同一角色可分给多个用户，角色可跨应用选权，权限按目标应用取去重并集。撤销指定关联后，其他有效来源仍生效。 | [角色授权用例](requirements/roles-cases.md) | [共享角色 HTTP](../backend/src/test/java/com/municipal/rbaccore/r13/R13SharedRoleHttpTest.java) · [关联落库与唯一性](../backend/src/test/java/com/municipal/rbaccore/r13/R13JpaRoleRelationshipTest.java) |
| R14 | 读取及维护角色 | 获得对应读取权时可查看全组织角色和已选权限。角色页统一创建自定义角色，可用关系由可信根有效五级管理员在部门节点配置。同一角色可供多个节点使用，部门列表分页读取本节点可用角色。两处可对同一角色改名、启停及配置权限，写操作仍要求实际 API 与定义维护资格。 | [角色授权用例](requirements/roles-cases.md) | [角色读取与维护 HTTP](../backend/src/test/java/com/municipal/rbaccore/r14/R14RoleMaintenanceHttpTest.java) · [角色查询边界](../backend/src/test/java/com/municipal/rbaccore/r14/R14RoleMaintenanceBoundaryTest.java) · [部门角色界面](../frontend/render-tests/r14-department-roles.spec.mjs) · [真实浏览器部门角色配置](../frontend/e2e/r14-structured.spec.mjs) |
| R15 | 按授予级别及权限子集筛选 | 可授候选与实际新增满足同一规则。锁后增删校验固定级别、完整计划权限子集以及目标任职部门的委派关系。部门管理者可授撤级别允许的内置角色，也可授撤目标任职节点已开放的自定义角色，包括课程接入角色。显式配置不继承至下级。可信根有效五级可集中授撤自定义角色。关闭节点关系前须撤回受影响的既有分配。已登记停用外部应用的启用权限也纳入子集。不可更改项可原样保留。 | [角色授权用例](requirements/roles-cases.md) | [可授候选与范围 HTTP](../backend/src/test/java/com/municipal/rbaccore/r15/R15PersonnelRoleGrantHttpTest.java) · [角色归属与授权边界](../backend/src/test/java/com/municipal/rbaccore/r15/R15DepartmentRoleAssignmentBoundaryTest.java) · [实际授撤与锁定关联](../backend/src/test/java/com/municipal/rbaccore/r15/R15UserRoleAssignmentAggregateTest.java) · [部门挂载与授撤](../backend/src/test/java/com/municipal/rbaccore/r15/R15DepartmentAvailableRolesHttpTest.java) |
| R16 | 根锁与最后维护者 | 写事务取得共同根锁后检查当前授权。写后至少一名启用、可信根直属、有效五级的用户同时拥有 RBAC 登录及完整 K17。 | [角色授权用例](requirements/roles-cases.md) | [人员写并发](../backend/src/test/java/com/municipal/rbaccore/r16/R16PersonnelMaintenanceProtectionTest.java) · [角色写并发](../backend/src/test/java/com/municipal/rbaccore/r16/R16RoleMaintenanceProtectionTest.java) · [资源写并发](../backend/src/test/java/com/municipal/rbaccore/r16/R16ResourceContractTest.java) |
| R41 | 角色继承与有效授权 | 管理员可为角色保存多个直接父角色，阻止自继承及多层或并发成环。持有角色及适用父链的有效权限按应用去重，保留直接或继承来源。停用节点中断该路径，启用可恢复。旧令牌的下一请求即时读取变化，撤一个来源仍有效，撤完失效。人员授予核对完整计划权限子集且保持部门和级别保护。 | [角色授权用例](requirements/roles-cases.md) | [角色继承 HTTP](../backend/src/test/java/com/municipal/rbaccore/r41/R41RoleHierarchyHttpTest.java) · [外部身份继承](../backend/src/test/java/com/municipal/rbaccore/r41/R41InheritedExternalIdentityHttpTest.java) · [真实浏览器配置](../frontend/e2e/r41-role-hierarchy.spec.mjs) |

## 4. 应用与资源维护

| 编号 | 需求 | 可验收结果 | 用例文档 | 测试源码 |
| --- | --- | --- | --- | --- |
| R17 | 登记、改名和启停应用 | 首次授权只登记 RBAC，独立课程首次接入后初始目录共两应用。获准管理者可登记第三个应用，从登记完成处或列表直接进入配置。新应用初始停用，技术状态为 PENDING，已有角色权限保持原值。列表只显示一个启用状态，停用时阻断外部访问并保留资源、授权和日志。 | [应用和界面用例](requirements/applications-cases.md) | [应用登记与启停 HTTP](../backend/src/test/java/com/municipal/rbaccore/r17/R17ApplicationManagementContractTest.java) · [应用登记页面](../frontend/render-tests/r17-applications.spec.mjs) |
| R18 | 登记和导入 API | 从应用配置手工添加 API，或预览 OpenAPI 后选择加入草稿。草稿保存后才写入当前应用。已登记的 API 方法、路径和 ID 是稳定引用。替换路由须新增替代项、显式调整对应映射和操作元数据，并停用旧 API。 | [应用和界面用例](requirements/applications-cases.md) | [API 草稿与导入 HTTP](../backend/src/test/java/com/municipal/rbaccore/r18/R18OnboardingContractTest.java) · [OpenAPI 解析](../backend/src/test/java/com/municipal/rbaccore/r18/R18OpenApiImportBoundaryTest.java) · [API 配置界面](../frontend/render-tests/r18-onboarding.spec.mjs) · [登记至保存的浏览器测试](../frontend/e2e/r18-structured.spec.mjs) |
| R19 | 权限树和同应用映射 | 可新增、编辑和停用权限并配置同应用 API。只有菜单可有下级，权限树无环；启用的 API 型权限须映射同应用的启用 API。非法树或映射使本次配置保存整体回滚。 | [应用和界面用例](requirements/applications-cases.md) | [应用权限保存 HTTP](../backend/src/test/java/com/municipal/rbaccore/r19/R19OnboardingContractTest.java) · [权限树与映射 HTTP](../backend/src/test/java/com/municipal/rbaccore/r19/R19ResourceContractTest.java) · [权限模型约束](../backend/src/test/java/com/municipal/rbaccore/r19/R19PermissionTreeEntityTest.java) · [DDD 权限树](../backend/src/test/java/com/municipal/rbaccore/r19/R19PermissionTreeAggregateTest.java) · [DDD 映射不变量](../backend/src/test/java/com/municipal/rbaccore/r19/R19PermissionMappingAggregateTest.java) |
| R20 | 保存配置与校验启用 | 无论应用是否启用，均可保存配置且保持应用状态。支持选择已有角色及按权限新增自定义角色，应用草稿随显式保存生效。启用要求独立登录项有效、已启用的受控操作均有有效映射。独立登录项可在应用启用后授给角色。启用成功后，员工按有效登录资格和权限访问。启用失败保留原状态。诊断可单独执行。 | [应用和界面用例](requirements/applications-cases.md) | [配置保存与启用 HTTP](../backend/src/test/java/com/municipal/rbaccore/r20/R20OnboardingContractTest.java) · [保存与启用的聚合边界](../backend/src/test/java/com/municipal/rbaccore/r20/R20OnboardingMetadataBoundaryTest.java) · [探测结果](../backend/src/test/java/com/municipal/rbaccore/r20/R20OnboardingOrchestrationBoundaryTest.java) · [应用内新增角色、保存与启停界面](../frontend/render-tests/r20-onboarding.spec.mjs) · [应用内新增角色真实浏览器验证](../frontend/e2e/r20-structured.spec.mjs) |
| R21 | 跨应用隔离及浏览器来源 | 角色可含不同应用的权限，保存某个应用的配置只更新其明确提交的权限子集。外部身份 CORS 动态允许已启用应用登记的精确 Origin，运行时同时核对 enabled 与 CONNECTED，并兼容显式固定来源。 | [应用和界面用例](requirements/applications-cases.md) | [应用权限子集和来源 HTTP](../backend/src/test/java/com/municipal/rbaccore/r21/R21OnboardingContractTest.java) · [Origin 值边界](../backend/src/test/java/com/municipal/rbaccore/r21/R21IdentityOriginBoundaryTest.java) |

## 5. 外部身份与课程

| 编号 | 需求 | 可验收结果 | 用例文档 | 测试源码 |
| --- | --- | --- | --- | --- |
| R22 | 返回同应用的有效角色和权限 | 外部会话的本人查询返回主体、当前应用、实际有效角色编码、权限短码和映射。角色改名不改变外部编码，停用或不适用角色不参与。 | [外部身份用例](requirements/external-cases.md) | [本人身份 HTTP](../backend/src/test/java/com/municipal/rbaccore/r22/R22ExternalIdentityContractTest.java) · [外部身份读取边界](../backend/src/test/java/com/municipal/rbaccore/r22/R22IdentityBoundaryTest.java) |
| R23 | 按实际 API 和操作标识鉴权 | operationId 定位当前应用方法和模板，门禁按当前真实映射及配置判断；未知标识 404，业务对象仍由接入应用判断。 | [外部身份用例](requirements/external-cases.md) | [操作标识和鉴权 HTTP](../backend/src/test/java/com/municipal/rbaccore/r23/R23ExternalIdentityContractTest.java) · [操作目录边界](../backend/src/test/java/com/municipal/rbaccore/r23/R23OperationCatalogBoundaryTest.java) |
| R24 | 外部目录分页 | 有本应用对应 API 权限时，从可信组织根逐层查看各部门，并可分页查询指定有效部门的直属员工。指定未知或已删除部门返回 404。 | [外部身份用例](requirements/external-cases.md) | [外部全组织目录 HTTP](../backend/src/test/java/com/municipal/rbaccore/r24/R24ExternalIdentityContractTest.java) · [外部目录读取边界](../backend/src/test/java/com/municipal/rbaccore/r24/R24IdentityBoundaryTest.java) |
| R25 | 统一登录课程并按本地身份进入工作区 | 课程登录由 RBAC 核对账号凭据和有效课程 `LOGIN`，随后按已认证主体查找本地档案。仅有一类档案时进入对应工作区，有两类档案时可选，无档案时登录成功并提示身份未分配。登录保持全部档案绑定，同一主体提交不同的旧 `role` 值时得到相同的本地档案 ID。课程管理及对象操作继续校验各自的权限。 | [课程统一登录用例](requirements/course-login-cases.md) | [RBAC 应用准入 HTTP](../backend/src/test/java/com/municipal/rbaccore/r25/R25ExternalIdentityContractTest.java) · [课程统一登录 HTTP 探针](../scripts/r25_course_login_probe.py) · [课程登录夹具测试](../scripts/tests/test_r25_course_integration_fixture.py) · [课程双策略及页面测试补丁](../integrations/course/course-unified-login.patch) · [课程浏览器验证](../scripts/verify_course_browser.mjs) · [应用配置提示渲染](../frontend/render-tests/r25-application-login.spec.mjs) |
| R26 | 首次课程身份分配 | 首次接入分配本部教师、分公司子树学生，合格 RBAC 根五级管理员同时为课程管理员及教师。首次匹配回执可重跑且保留后续人工变更。 | [外部身份用例](requirements/external-cases.md) | [课程首次接入](../scripts/tests/test_r26_course_initialization.py) |

## 6. 审计与统计

| 编号 | 需求 | 可验收结果 | 用例文档 | 测试源码 |
| --- | --- | --- | --- | --- |
| R27 | 记录认证与鉴权结果 | 对真实登录、未认证访问、授权及外部权限查询记录对应事件；同一事件不重复；业务状态与鉴权判定分开。 | [审计与交付用例](requirements/platform-cases.md) | [审计写入 HTTP](../backend/src/test/java/com/municipal/rbaccore/r27/R27AuditRecordingHttpTest.java) · [外部身份审计 HTTP](../backend/src/test/java/com/municipal/rbaccore/r27/R27ExternalIdentityContractTest.java) · [审计判定与业务状态](../backend/src/test/java/com/municipal/rbaccore/r27/R27ManagedAuditTest.java) |
| R28 | 控制日志可见性并脱敏 | 仅有实际日志权限的可信根账号可读。日志保存约定的最少字段，口令、令牌和原始查询串不得落入结果或存储。 | [审计与交付用例](requirements/platform-cases.md) | [日志读取门禁 HTTP](../backend/src/test/java/com/municipal/rbaccore/r28/R28AuditVisibilityHttpTest.java) · [可信来源 IP](../backend/src/test/java/com/municipal/rbaccore/infrastructure/web/R28ClientIpTest.java) · [日志写故障脱敏](../backend/src/test/java/com/municipal/rbaccore/r28/R28AuditWriterBoundaryTest.java) |
| R29 | 日志筛选与快照游标 | 日志按 ID 倒序，按用户、应用、事件、判定及时间组合筛选。limit 默认 100，范围 1 至 500，继续页保持快照 total。 | [审计与交付用例](requirements/platform-cases.md) | [日志筛选与快照 HTTP](../backend/src/test/java/com/municipal/rbaccore/r29/R29AuditSearchHttpTest.java) · [游标边界](../backend/src/test/java/com/municipal/rbaccore/r29/R29AuditCursorBoundaryTest.java) |

## 7. 后台交互

| 编号 | 需求 | 可验收结果 | 用例文档 | 测试源码 |
| --- | --- | --- | --- | --- |
| R30 | 按授权进入页面与使用操作 | 导航和页面内操作反映最新能力。隐藏无权操作及受保护目标的操作；加载、失败和零项分别提示。 | [应用和界面用例](requirements/applications-cases.md) | [入口和操作页面](../frontend/render-tests/r30-permission-actions.spec.mjs) · [应用只读配置](../frontend/render-tests/r30-onboarding.spec.mjs) · [导航决策](../frontend/tests/r30-navigation.test.mjs) |
| R31 | 保留跨应用选权草稿 | 角色选权的已选摘要只统计当前应用，搜索不缩小摘要，切换保留未保存的全部选项。 | [应用和界面用例](requirements/applications-cases.md) | [跨应用选权草稿](../frontend/render-tests/r31-permission-summary.spec.mjs) |
| R32 | 菜单与登录资格选权 | RBAC 权限目录和授权界面将登录资格置顶并与业务菜单同级，菜单和独立按钮分别勾选。展开、折叠、搜索或切换应用保留已选项。已选摘要显示业务名称，登录资格优先。RBAC 菜单授予页面基础读取，实际按钮和独立接口分别标注。侧栏、总览快捷入口和直达页面按当前实际路由权限开放。 | [应用和界面用例](requirements/applications-cases.md) | [目录、登录和菜单 HTTP](../backend/src/test/java/com/municipal/rbaccore/r32/R32PermissionNavigationHttpTest.java) · [角色已选名称 HTTP](../backend/src/test/java/com/municipal/rbaccore/r32/R32RolePermissionLabelsHttpTest.java) · [权限树渲染](../frontend/render-tests/r32-permission-tree.spec.mjs) · [导航渲染](../frontend/render-tests/r32-navigation.spec.mjs) · [树单元](../frontend/tests/r32-permission-tree.test.mjs) · [导航单元](../frontend/tests/r32-navigation.test.mjs) · [课程首次目录](../scripts/tests/test_r32_course_permission_tree.py) |
| R33 | 查本人及人员有效权限 | 成功登录后可从左侧导航末尾的「个人中心」打开「我的权限」页面，查看自己的角色和有效权限；获授独立详情读取权时可查看全组织员工的有效权限，缺该权限时隐藏按钮且直接请求返回 403。按应用组织登录、菜单、按钮和接口。同一 RBAC 页面由旧版基础读取提供入口时仅显示一个菜单，合并来源。有效权限取角色权限的去重并集，同名权限跨应用分别展示，每项返回来源角色及状态；区分缺读取权、无有效权限、应用停用与读取失败。 | [应用和界面用例](requirements/applications-cases.md) | [有效权限 HTTP](../backend/src/test/java/com/municipal/rbaccore/r33/R33EffectivePermissionHttpTest.java) · [本人及人员权限渲染](../frontend/render-tests/r33-effective-permissions.spec.mjs) |

## 8. 首次初始化与工程约束

| 编号 | 需求 | 可验收结果 | 用例文档 | 测试源码 |
| --- | --- | --- | --- | --- |
| R34 | 显式导入账号及组织 | 新空库导入后三份来源可追溯。111 个组织来源映射 110 个有效部门，10000 名员工和独立管理员均启用并使用独立 BCrypt 盐。 | [审计与交付用例](requirements/platform-cases.md) | [真实 MySQL 导入](../backend/src/test/java/com/municipal/rbaccore/r34/R34ImportJpaContractTest.java) · [来源数据规划](../backend/src/test/java/com/municipal/rbaccore/r34/R34WorkbookImportPlannerTest.java) |
| R35 | 预检、首次授权和重复执行 | 预检只读，五个基础角色及回执在同一授权事务提交。回执匹配时，重跑保留后续状态、密码、角色和部门调整。 | [审计与交付用例](requirements/platform-cases.md) | [首次初始化与重跑 HTTP](../backend/src/test/java/com/municipal/rbaccore/r35/R35BootstrapAuthorizationHttpTest.java) · [首次授权边界](../backend/src/test/java/com/municipal/rbaccore/r35/R35InitializationPolicyBoundaryTest.java) · [离线入口](../backend/src/test/java/com/municipal/rbaccore/r35/R35BootstrapCommandTest.java) |
| R36 | 双策略契约与依赖 | 按配置每次只装配一种策略。两策略共享 Controller、用例接口、SQL、OpenAPI 和 Vue。DDD 应用通过领域仓储，持久化由基础设施适配。 | [审计与交付用例](requirements/platform-cases.md) | [双策略装配](../backend/src/test/java/com/municipal/rbaccore/r36/R36BackendStrategyTest.java) · [分层依赖](../backend/src/test/java/com/municipal/rbaccore/r36/R36ArchitectureDependencyTest.java) · [双格式 OpenAPI](../backend/src/test/java/com/municipal/rbaccore/r36/R36OpenApiSourceContractTest.java) |
| R37 | 事务、锁和字段映射 | 跨仓储业务写在 Service 事务内完成并翻译约束冲突。相同类型的直接映射使用项目固定的真实 CloneFactory 0.0.2。 | [审计与交付用例](requirements/platform-cases.md) | [MySQL 写入与回滚](../backend/src/test/java/com/municipal/rbaccore/r37/R37JpaTransactionBoundaryTest.java) · [锁与写入协议](../backend/src/test/java/com/municipal/rbaccore/r37/R37WriteProtocolBoundaryTest.java) · [CloneFactory 映射](../backend/src/test/java/com/municipal/rbaccore/r37/R37CloneFactoryMappingTest.java) |
| R38 | 环境和原资料边界 | 产品启动只校验结构。首次初始化使用明确隔离库与外部凭据。原 Excel、历史证据和课程原工程保持可追溯。 | [审计与交付用例](requirements/platform-cases.md) | [运行配置与专库守卫](../backend/src/test/java/com/municipal/rbaccore/r38/R38RuntimeDatabaseBoundaryTest.java) · [导入库守卫](../backend/src/test/java/com/municipal/rbaccore/r38/R38ImportDatabaseBoundaryTest.java) · [验收环境](../backend/scripts/tests/test_r38_accept_runtime.py) |

## 9. 运行与缓存

| 编号 | 需求 | 可验收结果 | 用例文档 | 测试源码 |
| --- | --- | --- | --- | --- |
| R43 | 高频读缓存 | 依据可复跑基线选择本人身份、本人有效权限和外部应用身份投影接入 Spring Cache 与 Redis。每次请求仍先校验令牌、账号、应用与入口准入；缓存键含共享版本及人员、应用作用域。任一成功写请求提交后推进版本，撤权、角色继承、应用停用和实例间变更在下一请求按当前事实判断。Redis 不可用时回退数据库，TTL 兜底旧快照。 | [缓存策略](cache-policy.md) | [有效权限缓存 HTTP](../backend/src/test/java/com/municipal/rbaccore/r33/R33EffectivePermissionCacheHttpTest.java) · [应用身份缓存 HTTP](../backend/src/test/java/com/municipal/rbaccore/r22/R22ApplicationIdentityCacheHttpTest.java) · [Redis 故障回退](../backend/src/test/java/com/municipal/rbaccore/r33/R33CacheRedisUnavailableHttpTest.java) · [冷暖基线](../backend/src/test/java/com/municipal/rbaccore/r33/R33CacheBaselineHttpTest.java) |

## 设计边界

实体、关联与物理表由[领域模型](domain-model.md)和[数据库设计](database-design.md)说明。权限模型通过共享角色、人员授撤及实际鉴权结果验收。整改前的编号、源码行追溯及执行版本分别见[原需求版本](https://github.com/minxuanbo/ooad-course-project/blob/cc44c39/docs/requirements.md)及[历史验收](testing-acceptance.md)。

组织类型的合法下级为总公司下的分公司、部门或项目，分公司下的部门或项目，部门下的项目。项目是末级。部门名称去首尾空白后须为 1 至 100 字符，同一上级下不可重名。动态应用的目录编号及角色关系规则见[接口契约](api-contract.md)。
