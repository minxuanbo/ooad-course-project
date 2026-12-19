# 统一权限管理系统 · 需求规格说明书

## 范围与使用者

员工用一个账号登录获准使用的应用。管理者在授权范围内维护组织、人员及角色。应用管理员登记应用、菜单和 API。审计人员按权查询事件。管理员也是员工，能否操作由有效角色、组织位置和具体权限共同决定。

RBAC 管应用准入和全局操作权限。教师、学生档案和课程对象权限属于课程系统。工作台和我的权限只读本人数据。人员列表、部门树等业务查询获权后可读全公司，管理写入仍检查任职部门、级别和目标保护。

## 功能与验收

每条按一组条件执行。不同标识、边界值和失败原因要分别验证。下方链接打开[整份测试用例](backend-test-cases.md)或对应编号的完整源码。R01 至 R47 按业务主题归类。四套实现使用相同的业务验收条件，R45 专门核对 FullPower 的响应式路径。

## 1. 认证与会话

### R01 用工号或手机号登录

同一启用账号已获管理登录资格。分别用工号、登记手机号和正确口令登录。

**验收**　两次均取得管理令牌，分别查询本人得到同一用户 ID。手机号有前导零时按原值匹配。

[测试用例](backend-test-cases.md) · [工号和手机号 HTTP](../backend/src/test/java/com/municipal/rbaccore/r01/R01ManagementLoginHttpTest.java) · [登录页面](../frontend/render-tests/r01-login-render.spec.mjs)

### R02 拒绝无效凭据

分别向管理端和外部入口提交未知账号、错误口令、停用账号或跨账号歧义标识。

**验收**　均返回 401 LOGIN_FAILED，不签发令牌。按请求标识只查到一条对应拒绝日志。字段格式非法返回 400。

[测试用例](backend-test-cases.md) · [管理登录拒绝 HTTP](../backend/src/test/java/com/municipal/rbaccore/r02/R02ManagementLoginRejectionHttpTest.java) · [外部登录拒绝 HTTP](../backend/src/test/java/com/municipal/rbaccore/r02/R02ExternalIdentityContractTest.java) · [BCrypt 输入边界](../backend/src/test/java/com/municipal/rbaccore/r02/R02PasswordHashingBoundaryTest.java) · [真实浏览器](../frontend/e2e/r02-structured.spec.mjs)

### R03 按目标应用判断准入

给员工仅授 RBAC 登录资格，再分别请求工作台、未授权业务页和外部应用。

**验收**　工作台可用，未授权请求被拒。外部应用须启用且为 CONNECTED，员工须持有其登记的有效登录项。未登记登录项的历史接入至少要有一项该应用的有效权限。

[测试用例](backend-test-cases.md) · [管理准入 HTTP](../backend/src/test/java/com/municipal/rbaccore/r03/R03ManagementAdmissionHttpTest.java) · [外部应用准入 HTTP](../backend/src/test/java/com/municipal/rbaccore/r03/R03ExternalIdentityContractTest.java) · [页面渲染](../frontend/render-tests/r03-applications.spec.mjs)

### R04 验证会话与退出

持有效 Bearer 令牌读取本人，再从右上角账号菜单选择「退出登录」并重放原令牌。另试伪造、过期、签发者或受众错误的令牌。

**验收**　退出前可读，退出后原令牌和所有无效令牌都不能读取受控数据。管理令牌不能代替外部应用令牌。

[测试用例](backend-test-cases.md) · [退出 HTTP](../backend/src/test/java/com/municipal/rbaccore/r04/R04ManagementSessionHttpTest.java) · [JWT 校验](../backend/src/test/java/com/municipal/rbaccore/r04/R04JwtCodecTest.java) · [会话存储](../backend/src/test/java/com/municipal/rbaccore/r04/R04JwtIdentityStoreTest.java) · [页面渲染](../frontend/render-tests/r04-login-render.spec.mjs) · [真实浏览器](../frontend/e2e/r04-structured.spec.mjs)

### R46 修改本人密码

仅有 RBAC 登录资格的员工打开右上角账号菜单，选择「修改密码」，输入旧密码、新密码和确认新密码。分别尝试旧密码错误、两次输入不一致、复用旧密码、空白新密码以及 72 和 73 个 UTF-8 字节的新密码。

**验收**　旧密码正确，两次新密码完全相同、与旧密码不同、非空且不全为空白、最多 72 字节时保存。成功后返回登录页，旧密码和本人原有的管理端、外部应用令牌均失效，新密码可登录，其他账号不受影响。输入有误时提示原因，密码与原会话保持不变。取消后再次打开，三个输入框均为空。

[测试用例](backend-test-cases.md) · [改密 HTTP 和事务](../backend/src/test/java/com/municipal/rbaccore/r46/R46ChangePasswordHttpTest.java) · [账号菜单和弹窗](../frontend/render-tests/r46-account.spec.mjs)

### R05 提交后立即重验权限

用同一令牌重复访问。逐个撤回角色来源，或停用账号、权限、API 或应用，再分别提交和回滚。

**验收**　仍有有效来源且准入成立时可访问。最后来源撤销或准入失效后，下一请求即被拒绝。回滚不改变原结果。

[测试用例](backend-test-cases.md) · [函数式管理门禁](../backend/src/test/java/com/municipal/rbaccore/r05/R05FunctionalManagementRouteTest.java) · [管理授权重判 HTTP](../backend/src/test/java/com/municipal/rbaccore/r05/R05ManagementAuthorizationHttpTest.java) · [外部授权重判 HTTP](../backend/src/test/java/com/municipal/rbaccore/r05/R05ExternalIdentityContractTest.java) · [授权数据装载](../backend/src/test/java/com/municipal/rbaccore/r05/R05AuthorizationLoadingTest.java) · [写入回滚与原令牌](../backend/src/test/java/com/municipal/rbaccore/r05/R05ResourceContractTest.java) · [真实浏览器](../frontend/e2e/r05-structured.spec.mjs)

## 2. 组织与人员

### R06 查询全公司人员和部门

具备相应读取权的员工查询其他分支，并叠加姓名、工号、状态、角色和直属或含下级条件。

**验收**　可看到其他分支，结果逐项符合筛选条件。人员列表显示已登记的完整电话号码。没有相应读取权时不能取得列表或部门树。

[测试用例](backend-test-cases.md) · [人员目录和组合筛选 HTTP](../backend/src/test/java/com/municipal/rbaccore/r06/R06PersonnelDirectoryHttpTest.java) · [部门目录 HTTP](../backend/src/test/java/com/municipal/rbaccore/r06/R06OrganizationDirectoryHttpTest.java) · [人员列表](../frontend/tests/r06-member-list.test.mjs)

### R07 使用个人工作台

仅授管理登录权，搜索应用名称或编码、翻页并查看最近使用。另用获授公司统计读取权的账号查询统计。

**验收**　工作台只显示本人资料、可登录应用、最近五个不同应用和上次管理登录摘要。每页默认六项，外部链接不带令牌。首页不查组织统计、人员或全局日志。公司统计独立鉴权，无权返回 403，有权按公司根汇总，直属与累计人数分列，启用加停用等于总人数。

[测试用例](backend-test-cases.md) · [工作台 HTTP](../backend/src/test/java/com/municipal/rbaccore/r07/R07WorkbenchHttpTest.java) · [工作台单元](../frontend/tests/r07-workspaces.test.mjs) · [工作台渲染](../frontend/render-tests/r07-workbench.spec.mjs) · [总览 HTTP](../backend/src/test/java/com/municipal/rbaccore/r07/R07ScopedOverviewHttpTest.java) · [部门人数投影](../backend/src/test/java/com/municipal/rbaccore/r07/R07DepartmentProjectionScopeTest.java) · [前端单元](../frontend/tests/r07-management.test.mjs)

### R08 从部门节点调整员工角色

打开可读部门，分别选择直属和下级员工查看角色，再尝试授予、撤回。

**验收**　可查看获准读取的目标。候选列表排除不可授项。缺写权限、超出范围或目标受保护时，直接提交也不能改变角色。

[测试用例](backend-test-cases.md) · [人员角色 HTTP](../backend/src/test/java/com/municipal/rbaccore/r08/R08PersonnelRoleMaintenanceHttpTest.java) · [部门名单角色操作](../frontend/render-tests/r08-permission-actions.spec.mjs) · [真实浏览器授撤](../frontend/e2e/r08-structured.spec.mjs)

### R09 停用和调动人员

有权管理者停用下级员工，或在可管理部门间调动员工。另试只有源或目标在范围内的调动。

**验收**　停用后下次访问被拒。调动只保留两处均适用的部门角色，回迁不自动恢复。任一端越界时部门和角色均不变。

[测试用例](backend-test-cases.md) · [停用与调动 HTTP](../backend/src/test/java/com/municipal/rbaccore/r09/R09PersonnelStatusAndTransferHttpTest.java) · [部门角色归属 HTTP](../backend/src/test/java/com/municipal/rbaccore/r09/R09RoleTransferCleanupHttpTest.java) · [调动聚合](../backend/src/test/java/com/municipal/rbaccore/r09/R09PersonnelTransferAggregateTest.java) · [调动目标选项](../frontend/render-tests/r09-permission-actions.spec.mjs) · [真实浏览器](../frontend/e2e/r09-structured.spec.mjs)

### R10 维护部门树

管理者在本人节点新增合法下级，改名或删除严格下级。再试重名、非法层级、删除有员工或下级的节点。

**验收**　合法操作写入，删除空节点一并清理可用角色关系。非法请求保持原树。局部管理者不能改名或删除本人节点。

[测试用例](backend-test-cases.md) · [部门维护 HTTP](../backend/src/test/java/com/municipal/rbaccore/r10/R10DepartmentMaintenanceHttpTest.java) · [部门领域规则](../backend/src/test/java/com/municipal/rbaccore/r10/R10DepartmentDomainPolicyTest.java) · [前端单元](../frontend/tests/r10-department-workspace.test.mjs) · [真实浏览器](../frontend/e2e/r10-structured.spec.mjs)

### R11 区分读取与管理范围

有全组织读取权的局部管理者选择范围外目标、本人、同级或上级，尝试绕过界面直接写入。

**验收**　可读目标仍在列表，保护对象没有可执行的写入口。服务端拒绝越界、受保护或未授权写入，原数据不变。

[测试用例](backend-test-cases.md) · [人员写入保护 HTTP](../backend/src/test/java/com/municipal/rbaccore/r11/R11ProtectedPersonnelWritesHttpTest.java) · [人员写入标记 HTTP](../backend/src/test/java/com/municipal/rbaccore/r11/R11PersonnelWriteFlagsHttpTest.java) · [DDD 部门标记](../backend/src/test/java/com/municipal/rbaccore/r11/R11DddDepartmentWriteFlagsTest.java) · [Structured 部门标记](../backend/src/test/java/com/municipal/rbaccore/r11/R11StructuredDepartmentWriteFlagsTest.java) · [部门标记刷新](../frontend/tests/r11-department-workspace.test.mjs) · [越界写入浏览器](../frontend/e2e/r11-structured.spec.mjs) · [页面渲染](../frontend/render-tests/r11-permission-actions.spec.mjs)

### R12 按条件分页

对人员、角色、可授角色、API 和应用列表分别请求缺省页、大小 1 和 100、末页和超末页。

**验收**　从第 0 页开始，默认 20 项。总数与筛选一致，超末页为空且保留总数。负页、大小 0 或 101、非法格式均返回 400。

[测试用例](backend-test-cases.md) · [五个入口的分页等价类](../backend/src/test/java/com/municipal/rbaccore/r12/R12ManagementPaginationContractTest.java) · [候选分页](../backend/src/test/java/com/municipal/rbaccore/r12/R12AssignableRolesPaginationHttpTest.java) · [角色分页快照](../backend/src/test/java/com/municipal/rbaccore/r12/R12RolePaginationHttpTest.java) · [前端单元](../frontend/tests/r12-resource-workspace.test.mjs)

### R39 新增员工并可选授予角色

有权者在范围内填写工号、姓名、部门和初始口令，可选手机号、岗位和初始角色。另试跨账号重复标识。

**验收**　锁后复核范围和唯一性。失败不留账号，成功只存口令哈希，创建响应及日志不泄露口令和手机号。分配角色另行鉴权，跳过或失败仍保留新账号，不创建课程档案。

[测试用例](backend-test-cases.md) · [新增员工 HTTP](../backend/src/test/java/com/municipal/rbaccore/r39/R39PersonnelCreateHttpTest.java) · [新增员工渲染](../frontend/render-tests/r39-create-user.spec.mjs) · [真实浏览器](../frontend/e2e/r39-structured.spec.mjs)

### R47 编辑员工资料

有人员读取权的操作者打开人员管理。只有具备独立的“编辑员工”权限且目标可管理时，该行才显示“编辑”。弹窗回填工号、姓名、手机号和岗位，工号只读。姓名必填，手机号和岗位可以清空。

**验收**　取消后原资料不变。保存时去掉首尾空白，姓名为 1 至 100 个字符，手机号最多 32 个字符，岗位最多 191 个字符。成功返回 204 并按原查询条件刷新列表。新手机号立即可用于登录，原号不再作为手机号匹配。工号、口令、角色、部门和启停状态不变。与他人工号或手机号冲突返回 409。锁后失权、目标越界或受人员保护时返回 403，失败不写入任何字段。

[测试用例](backend-test-cases.md) · [编辑资料 HTTP](../backend/src/test/java/com/municipal/rbaccore/r47/R47PersonnelProfileHttpTest.java) · [实体边界](../backend/src/test/java/com/municipal/rbaccore/r47/R47PersonnelProfileBoundaryTest.java) · [编辑弹窗](../frontend/render-tests/r47-edit-user.spec.mjs)

### R40 管理员在人员列表置顶

筛选前后逐页查询人员，分别保留、排除初始化管理员，并测试自定义工号及无来源数据。

**验收**　在分页前按初始化来源置顶匹配的管理员，其余按 ID 升序且无跨页重复。被筛除时不插回，无来源时全部按 ID 升序。

[测试用例](backend-test-cases.md) · [管理员排序 HTTP](../backend/src/test/java/com/municipal/rbaccore/r40/R40InitialAdministratorOrderingHttpTest.java)

## 3. 共享角色、继承与约束

### R13 合并多个角色的权限

把同一角色授给两人，再给其中一人增加权限重叠的跨应用角色，最后撤回一条关联。

**验收**　按目标应用返回权限并集，重叠项只出现一次且保留各来源。撤回不影响另一人或剩余来源。

[测试用例](backend-test-cases.md) · [共享角色 HTTP](../backend/src/test/java/com/municipal/rbaccore/r13/R13SharedRoleHttpTest.java) · [关联落库与唯一性](../backend/src/test/java/com/municipal/rbaccore/r13/R13JpaRoleRelationshipTest.java) · [共享与撤权 HTTP](../backend/src/test/java/com/municipal/rbaccore/r13/R13DepartmentRolePermissionUnionHttpTest.java) · [前端单元](../frontend/tests/r13-management.test.mjs) · [真实浏览器](../frontend/e2e/r13-structured.spec.mjs)

### R14 维护共享角色

获准者在角色页创建自定义角色，由可信根有效五级管理员将它配置给两个部门，再从部门页或角色页改名、启停和选权。

**验收**　两处看到同一角色和同一份配置。全组织角色按读取权显示，部门候选按节点分页。缺对应写权限或维护资格时不能修改。

[测试用例](backend-test-cases.md) · [角色读取与维护 HTTP](../backend/src/test/java/com/municipal/rbaccore/r14/R14RoleMaintenanceHttpTest.java) · [角色查询边界](../backend/src/test/java/com/municipal/rbaccore/r14/R14RoleMaintenanceBoundaryTest.java) · [部门角色界面](../frontend/render-tests/r14-department-roles.spec.mjs) · [真实浏览器部门角色配置](../frontend/e2e/r14-structured.spec.mjs) · [前端单元](../frontend/tests/r14-role-workspace.test.mjs)

### R15 判断角色能否授撤

部门管理者比较候选和实际提交。分别试本级允许的内置角色、目标任职节点已开放的自定义角色及仅上级节点开放的角色。

**验收**　锁后按级别、范围及含父链的完整计划权限子集判断，停用应用的启用权限也计入。节点配置不向下继承，课程角色同样适用。不可改项可原样保留，关闭节点关系前先撤回受影响分配。可信根有效五级管理员可集中授撤。

[测试用例](backend-test-cases.md) · [可授候选与范围 HTTP](../backend/src/test/java/com/municipal/rbaccore/r15/R15PersonnelRoleGrantHttpTest.java) · [角色归属与授权边界](../backend/src/test/java/com/municipal/rbaccore/r15/R15DepartmentRoleAssignmentBoundaryTest.java) · [实际授撤与锁定关联](../backend/src/test/java/com/municipal/rbaccore/r15/R15UserRoleAssignmentAggregateTest.java) · [部门挂载与授撤](../backend/src/test/java/com/municipal/rbaccore/r15/R15DepartmentAvailableRolesHttpTest.java) · [函数决策](../backend/src/test/java/com/municipal/rbaccore/r15/R15FunctionalRoleAssignmentsTest.java) · [满血人员授撤](../backend/src/test/java/com/municipal/rbaccore/r15/R15FullPowerUserAggregateTest.java) · [前端单元](../frontend/tests/r15-management.test.mjs)

### R16 保护最后一名维护者

并发撤销不同维护者的资格，或让等待根锁的操作者失权。

**验收**　锁后重新鉴权，失权的写入失败。提交后至少一名启用且直属可信根的有效五级员工同时具有管理登录资格和全部 17 项维护能力，不能由多人拼凑。

[测试用例](backend-test-cases.md) · [人员写并发](../backend/src/test/java/com/municipal/rbaccore/r16/R16PersonnelMaintenanceProtectionTest.java) · [角色写并发](../backend/src/test/java/com/municipal/rbaccore/r16/R16RoleMaintenanceProtectionTest.java) · [资源写并发](../backend/src/test/java/com/municipal/rbaccore/r16/R16ResourceContractTest.java) · [真实浏览器](../frontend/e2e/r16-structured.spec.mjs)

### R41 继承角色权限

为角色设置多个父角色，尝试自继承、间接成环和并发成环。再停用并恢复一个父角色。

**验收**　成环写入被拒。有效父链按应用合并去重并保留来源。停用中断该路径，恢复后重新生效。旧令牌下一次请求反映变更。授予检查完整子集，继承不提升管理级别或范围。

[测试用例](backend-test-cases.md) · [函数式继承规则](../backend/src/test/java/com/municipal/rbaccore/r41/R41FunctionalRoleInheritanceTest.java) · [满血角色继承](../backend/src/test/java/com/municipal/rbaccore/r41/R41FullPowerRoleAggregateTest.java) · [角色继承 HTTP](../backend/src/test/java/com/municipal/rbaccore/r41/R41RoleHierarchyHttpTest.java) · [外部身份继承](../backend/src/test/java/com/municipal/rbaccore/r41/R41InheritedExternalIdentityHttpTest.java) · [真实浏览器配置](../frontend/e2e/r41-role-hierarchy.spec.mjs)

### R42 限制角色与权限组合

获权可信根有效五级管理员在角色页维护基数、互斥和共现规则。分别对人员角色和角色权限配置制造冲突。

**验收**　只有具备读取资格者看到入口，增改删各验对应权限。直接配置加去重父链计入规则，基数组内零项允许。并发写入串行校验，违反规则返回 409，原规则和关系不变。

[测试用例](backend-test-cases.md) · [函数式约束规则](../backend/src/test/java/com/municipal/rbaccore/r42/R42FunctionalConstraintRulesTest.java) · [满血规则判定](../backend/src/test/java/com/municipal/rbaccore/r42/R42FullPowerConstraintAggregateTest.java) · [HTTP 回归与扩展证明](../backend/src/test/java/com/municipal/rbaccore/r42/R42RoleConstraintHttpTest.java) · [接入事务](../backend/src/test/java/com/municipal/rbaccore/r42/R42ConstraintOnboardingHttpTest.java) · [前端渲染](../frontend/render-tests/r42-role-constraints.spec.mjs) · [真实浏览器](../frontend/e2e/r42-role-constraints.spec.mjs)

## 4. 应用与资源

### R17 登记和停用应用

在初始 RBAC 与独立接入的课程系统之外登记第三个应用，改名、进入配置、启用后再停用。

**验收**　登记后立即可配置，初始停用且为 PENDING。改名保留 ID。列表仅显示启停状态。停用后外部访问被拒，已存资源、授权和日志保留。

[测试用例](backend-test-cases.md) · [应用登记与启停 HTTP](../backend/src/test/java/com/municipal/rbaccore/r17/R17ApplicationManagementContractTest.java) · [应用登记页面](../frontend/render-tests/r17-applications.spec.mjs)

### R18 登记与导入 API

手工添加 API，或预览 OpenAPI 并选择部分操作，分别取消和保存草稿。

**验收**　取消不写入，保存只新增选中项。已有 API 的方法、路径和 ID 不变。更换路由须新增替代项、调整映射及操作元数据并停用旧项。

[测试用例](backend-test-cases.md) · [API 草稿与导入 HTTP](../backend/src/test/java/com/municipal/rbaccore/r18/R18OnboardingContractTest.java) · [OpenAPI 解析](../backend/src/test/java/com/municipal/rbaccore/r18/R18OpenApiImportBoundaryTest.java) · [API 配置界面](../frontend/render-tests/r18-onboarding.spec.mjs) · [登记至保存的浏览器测试](../frontend/e2e/r18-structured.spec.mjs)

### R19 维护权限树和 API 映射

新增、编辑或停用权限，尝试把节点挂到按钮下、形成环、跨应用映射或启用无有效映射的 API 型权限。

**验收**　仅菜单可有下级。启用的 API 型权限必须映射到本应用启用的 API。非法配置整体回滚，原父节点与映射不变。

[测试用例](backend-test-cases.md) · [应用权限保存 HTTP](../backend/src/test/java/com/municipal/rbaccore/r19/R19OnboardingContractTest.java) · [权限树与映射 HTTP](../backend/src/test/java/com/municipal/rbaccore/r19/R19ResourceContractTest.java) · [权限模型约束](../backend/src/test/java/com/municipal/rbaccore/r19/R19PermissionTreeEntityTest.java) · [DDD 权限树](../backend/src/test/java/com/municipal/rbaccore/r19/R19PermissionTreeAggregateTest.java) · [DDD 映射不变量](../backend/src/test/java/com/municipal/rbaccore/r19/R19PermissionMappingAggregateTest.java) · [满血映射不变量](../backend/src/test/java/com/municipal/rbaccore/r19/R19FullPowerPermissionAggregateTest.java) · [前端单元](../frontend/tests/r19-management.test.mjs) · [真实浏览器](../frontend/e2e/r19-structured.spec.mjs)

### R20 保存配置与启用应用

分别在启用和停用状态保存配置。使用有效独立登录项和完整受控操作映射，在未授权给角色时尝试启用。

**验收**　仅保存不改变状态，配置齐全即可启用。可选已有角色、按权新建角色或跳过授权。员工获得有效登录资格后才能进入。启用失败保留原状态。可独立运行诊断。

[测试用例](backend-test-cases.md) · [配置保存与启用 HTTP](../backend/src/test/java/com/municipal/rbaccore/r20/R20OnboardingContractTest.java) · [保存与启用的聚合边界](../backend/src/test/java/com/municipal/rbaccore/r20/R20OnboardingMetadataBoundaryTest.java) · [探测结果](../backend/src/test/java/com/municipal/rbaccore/r20/R20OnboardingOrchestrationBoundaryTest.java) · [应用内新增角色、保存与启停界面](../frontend/render-tests/r20-onboarding.spec.mjs) · [应用内新增角色真实浏览器验证](../frontend/e2e/r20-structured.spec.mjs)

### R21 隔离应用授权和浏览器来源

一个角色同时持有两个应用的权限。只保存其一，再从已登记及相似但未登记的 Origin 请求外部身份接口。

**验收**　另一应用授权不变。动态来源必须精确匹配已启用且 CONNECTED 的应用，显式固定来源按配置处理。

[测试用例](backend-test-cases.md) · [应用权限子集和来源 HTTP](../backend/src/test/java/com/municipal/rbaccore/r21/R21OnboardingContractTest.java) · [Origin 值边界](../backend/src/test/java/com/municipal/rbaccore/r21/R21IdentityOriginBoundaryTest.java)

## 5. 外部身份与课程

### R22 读取外部本人身份

用应用令牌读取本人，再将角色改名、停用或使其不再适用于本人。

**验收**　仅返回当前主体、目标应用及其有效角色编码、权限短码和映射。改名不改编码，失效来源不再出现。

[测试用例](backend-test-cases.md) · [本人身份 HTTP](../backend/src/test/java/com/municipal/rbaccore/r22/R22ExternalIdentityContractTest.java) · [外部身份读取边界](../backend/src/test/java/com/municipal/rbaccore/r22/R22IdentityBoundaryTest.java)

### R23 核对外部操作权限

分别查询全局 API 短码集合和单个操作，再以只有登录资格的账号重复。

**验收**　集合去重升序，单项与集合一致。仅登录时集合为空。其他标识按本应用操作目录判断，未知标识返回 404。课程对象权限由课程系统另验。

[测试用例](backend-test-cases.md) · [操作标识和鉴权 HTTP](../backend/src/test/java/com/municipal/rbaccore/r23/R23ExternalIdentityContractTest.java) · [操作目录边界](../backend/src/test/java/com/municipal/rbaccore/r23/R23OperationCatalogBoundaryTest.java) · [函数决策](../backend/src/test/java/com/municipal/rbaccore/r23/R23FunctionalApplicationPermissionTest.java)

### R24 读取外部组织目录

持本应用目录权限从可信根逐层查询部门，再按部门分页读取直属员工。

**验收**　只返回该节点直属员工。指定未知或已删除部门返回 404。缺对应权限时拒绝访问。

[测试用例](backend-test-cases.md) · [外部全组织目录 HTTP](../backend/src/test/java/com/municipal/rbaccore/r24/R24ExternalIdentityContractTest.java) · [外部目录读取边界](../backend/src/test/java/com/municipal/rbaccore/r24/R24IdentityBoundaryTest.java)

### R25 进入课程教师端或学生端

仅通过普通角色授予课程 LOGIN，用工号或学号分别选择教师端和学生端。

**验收**　正确凭据与对应课程档案匹配即可进入，无需同名 RBAC 角色。缺档案时课程返回 404，有双档案时两端均可进。教师端按全局授权码加载权限，课程对象访问另验。

[测试用例](backend-test-cases.md) · [RBAC 应用准入 HTTP](../backend/src/test/java/com/municipal/rbaccore/r25/R25ExternalIdentityContractTest.java) · [课程 HTTP](../scripts/r25_course_login_probe.py) · [夹具](../scripts/tests/test_r25_course_integration_fixture.py) · [源码导出](../scripts/tests/test_r25_prepare_course_source.py) · [课程浏览器](../scripts/verify_course_browser.mjs) · [RBAC 渲染](../frontend/render-tests/r25-application-login.spec.mjs)

### R26 首次分配课程身份

用本部和分公司人员执行首次接入，人工调整后以同一来源再次执行。

**验收**　本部人员有教师档案，分公司子树人员有学生档案，合格根五级管理员兼任课程管理员及教师。回执匹配时保留人工调整，来源冲突时拒绝覆盖。

[测试用例](backend-test-cases.md) · [课程首次接入](../scripts/tests/test_r26_course_initialization.py)

## 6. 审计与统计

### R27 记录一次鉴权结果

依次发起成功登录、未认证访问、获准后业务失败、外部权限查询，按请求标识核对事件。

**验收**　同一鉴权事件只记一次。获准后业务失败仍记为鉴权通过，业务响应状态独立记录。

[测试用例](backend-test-cases.md) · [审计写入 HTTP](../backend/src/test/java/com/municipal/rbaccore/r27/R27AuditRecordingHttpTest.java) · [外部身份审计 HTTP](../backend/src/test/java/com/municipal/rbaccore/r27/R27ExternalIdentityContractTest.java) · [审计判定与业务状态](../backend/src/test/java/com/municipal/rbaccore/r27/R27ManagedAuditTest.java) · [前端单元](../frontend/tests/r27-log-result.test.mjs)

### R28 保护日志可见性与隐私

分别用获权可信根账号、无权账号及局部账号查询日志，检查 MongoDB 原始记录，再模拟审计写入失败。

**验收**　只有获权可信根账号可读。口令、令牌、手机号登录输入、原始查询串不落库也不返回。审计写失败不改变业务提交或鉴权结论。

[测试用例](backend-test-cases.md) · [日志读取门禁 HTTP](../backend/src/test/java/com/municipal/rbaccore/r28/R28AuditVisibilityHttpTest.java) · [可信来源 IP](../backend/src/test/java/com/municipal/rbaccore/infrastructure/web/R28ClientIpTest.java) · [日志写故障脱敏](../backend/src/test/java/com/municipal/rbaccore/r28/R28AuditWriterBoundaryTest.java) · [前端单元](../frontend/tests/r28-audit.test.mjs)

### R29 筛选日志并读取详情

按用户、应用、事件、判定和时间筛选，翻页间产生新日志，再打开日志详情。

**验收**　按 ID 倒序，默认 100 项，limit 允许 1 至 500，继续页总数固定。日志菜单包含详情读取，旧目录按实际映射判断。未知 ID 返回 404，存储失联时已授权查询返回 503。

[测试用例](backend-test-cases.md) · [日志筛选与快照 HTTP](../backend/src/test/java/com/municipal/rbaccore/r29/R29AuditSearchHttpTest.java) · [游标边界](../backend/src/test/java/com/municipal/rbaccore/r29/R29AuditCursorBoundaryTest.java) · [不完整恢复](../backend/src/test/java/com/municipal/rbaccore/r29/R29AuditStoreRecoveryTest.java) · [前端单元](../frontend/tests/r29-audit.test.mjs) · [真实浏览器](../frontend/e2e/r29-structured.spec.mjs)

## 7. 管理端交互

### R30 按授权显示页面与操作

分别在加载中、无数据、请求失败和权限撤销后检查导航、直达页面和操作入口。

**验收**　三种加载结果有不同提示。失权后入口消失，直达页不可用。无权限或目标受保护的操作隐藏。

[测试用例](backend-test-cases.md) · [入口和操作页面](../frontend/render-tests/r30-permission-actions.spec.mjs) · [应用只读配置](../frontend/render-tests/r30-onboarding.spec.mjs) · [导航决策](../frontend/tests/r30-navigation.test.mjs) · [类型契约](../frontend/tests/r30-http-contract.types.ts) · [真实浏览器](../frontend/e2e/r30-structured.spec.mjs)

### R31 跨应用保留选权草稿

在两个应用勾选权限，搜索、折叠并切回原应用，再保存。

**验收**　摘要仅统计当前应用全部已选项，搜索不改变计数。切换不丢选择，保存后两边的勾选均可回读。

[测试用例](backend-test-cases.md) · [跨应用选权草稿](../frontend/render-tests/r31-permission-summary.spec.mjs)

### R32 按菜单授权读取

展开资源目录和角色选权，分别只选人员、角色、资源和日志菜单。

**验收**　登录资格与一级菜单同级、置顶且不可展开。人员菜单含列表和部门树。角色权限、API 映射、日志详情随对应菜单可读，写按钮不自动授予。摘要优先显示登录资格和业务名称，独立按钮与接口分列。

[测试用例](backend-test-cases.md) · [目录、登录和菜单 HTTP](../backend/src/test/java/com/municipal/rbaccore/r32/R32PermissionNavigationHttpTest.java) · [角色已选名称 HTTP](../backend/src/test/java/com/municipal/rbaccore/r32/R32RolePermissionLabelsHttpTest.java) · [权限树渲染](../frontend/render-tests/r32-permission-tree.spec.mjs) · [导航渲染](../frontend/render-tests/r32-navigation.spec.mjs) · [树单元](../frontend/tests/r32-permission-tree.test.mjs) · [导航单元](../frontend/tests/r32-navigation.test.mjs) · [首次目录与演示数据](../scripts/tests/test_r32_course_permission_tree.py) · [真实菜单与读取映射](../frontend/e2e/r32-structured.spec.mjs)

### R33 查看本人及员工有效权限

登录后从侧栏末尾的个人中心打开“我的权限”。有、无员工有效权限读取权的账号分别查看另一分支员工。

**验收**　本人可查自己的角色与权限。获权者可查全公司员工，未获权者看不到按钮且请求返回 403。按应用去重并保留来源及状态，跨应用同名项分开。直接来源只显示角色名，继承来源在同一标签显示“已授角色 继承自 来源角色”。空权限、停用和加载失败分别提示。

[测试用例](backend-test-cases.md) · [有效权限 HTTP](../backend/src/test/java/com/municipal/rbaccore/r33/R33EffectivePermissionHttpTest.java) · [本人及人员权限渲染](../frontend/render-tests/r33-effective-permissions.spec.mjs) · [真实浏览器](../frontend/e2e/r33-structured.spec.mjs)

## 8. 初始化与数据保护

### R34 导入组织和人员

对全新空库执行指定三份来源的导入，回读组织、员工和口令摘要。

**验收**　111 个组织来源映射为 110 个有效节点。10000 名员工和独立管理员均启用，口令使用独立 BCrypt 盐，三份来源均可追溯。

[测试用例](backend-test-cases.md) · [真实 MySQL 导入](../backend/src/test/java/com/municipal/rbaccore/r34/R34ImportJpaContractTest.java) · [来源数据规划](../backend/src/test/java/com/municipal/rbaccore/r34/R34WorkbookImportPlannerTest.java)

### R35 首次授权与安全重跑

依次执行预检、首次授权、人工修改、同来源重跑。另在写入角色关系或回执时模拟失败。

**验收**　预检无写入。五个内置角色、授予关系和回执一并提交，失败时全部回滚且保留账号。重跑不重置已修改的状态、密码、角色或部门。

[测试用例](backend-test-cases.md) · [首次初始化与重跑 HTTP](../backend/src/test/java/com/municipal/rbaccore/r35/R35BootstrapAuthorizationHttpTest.java) · [首次授权边界](../backend/src/test/java/com/municipal/rbaccore/r35/R35InitializationPolicyBoundaryTest.java) · [离线入口](../backend/src/test/java/com/municipal/rbaccore/r35/R35BootstrapCommandTest.java)

### R38 保护初始化环境和原件

在缺表的库启动产品，再用缺凭据或未隔离的配置初始化。比较导入和接入前后的原件。

**验收**　缺表时启动失败且不自动建表。非法初始化在写入前终止。原工作簿和课程工程内容保持不变。

[测试用例](backend-test-cases.md) · [运行配置与专库守卫](../backend/src/test/java/com/municipal/rbaccore/r38/R38RuntimeDatabaseBoundaryTest.java) · [导入库守卫](../backend/src/test/java/com/municipal/rbaccore/r38/R38ImportDatabaseBoundaryTest.java) · [验收环境](../backend/scripts/tests/test_r38_accept_runtime.py) · [前端单元](../frontend/tests/r38-prototype.test.mjs)

### R44 保护人员数据和授权关系

检查导入和新建员工的库内字段，分别篡改人员事实、直接角色或直接权限，再提交违反约束的授权。

**验收**　口令为 BCrypt，姓名、手机号和来源字段使用带认证的 AES 加密。合法登录与姓名查询可用。篡改后拒绝并审计，正常写入和回滚时关系与签名保持一致。

[测试用例](backend-test-cases.md) · [数据库与索引](../backend/src/test/java/com/municipal/rbaccore/r44/R44PersonnelProtectionTest.java) · [签名校验](../backend/src/test/java/com/municipal/rbaccore/r44/R44FactIntegrityTest.java) · [来源保护](../backend/src/test/java/com/municipal/rbaccore/r44/R44SourceProtectionTest.java) · [密钥配置](../backend/src/test/java/com/municipal/rbaccore/r44/R44ProtectionConfigurationTest.java) · [真实 HTTP](../backend/src/test/java/com/municipal/rbaccore/r44/R44ProtectedHttpTest.java) · [缓存保护](../backend/src/test/java/com/municipal/rbaccore/r44/R44ProtectedCacheTest.java) · [关联写入 HTTP](../backend/src/test/java/com/municipal/rbaccore/r44/R44RoleMembershipHttpTest.java) · [部署密钥](../backend/scripts/tests/test_r44_swarm_protection.py)

## 9. 架构、事务与性能

### R36 切换后端实现

分别以四个合法策略及未知值启动产品、导入和首次授权入口，再检查依赖。

**验收**　每次只装配一套实现，非法值在连库前失败。四套复用 Controller、契约、SQL 和 Vue。DDD 经领域仓储，Functional 核心不依赖持久化，FullPower 聚合经自身协作接口取得事实并改变状态。

[测试用例](backend-test-cases.md) · [策略装配](../backend/src/test/java/com/municipal/rbaccore/r36/R36BackendStrategyTest.java) · [分层依赖](../backend/src/test/java/com/municipal/rbaccore/r36/R36ArchitectureDependencyTest.java) · [双格式 OpenAPI](../backend/src/test/java/com/municipal/rbaccore/r36/R36OpenApiSourceContractTest.java)

### R37 验证事务和对象映射

跨仓储写入触发唯一键冲突，或等待锁期间失权。检查同名同型映射的生成代码和构造结果。

**验收**　冲突返回 409，相关写入一并回滚。锁后失权拒绝写入。CloneFactory 0.0.2 映射保留所有构造参数，调用者使用返回的新对象。

[测试用例](backend-test-cases.md) · [MySQL 写入与回滚](../backend/src/test/java/com/municipal/rbaccore/r37/R37JpaTransactionBoundaryTest.java) · [锁与写入协议](../backend/src/test/java/com/municipal/rbaccore/r37/R37WriteProtocolBoundaryTest.java) · [CloneFactory 映射](../backend/src/test/java/com/municipal/rbaccore/r37/R37CloneFactoryMappingTest.java)

### R43 缓存身份并及时撤权

用相同请求量分别读取冷、暖缓存，跨实例撤权、停用应用、回滚写入，再断开 Redis。

**验收**　本人身份、本人权限与外部身份按版本和主体隔离，外部投影另分应用。命中前重验准入。版本与授权事实取自同一数据库快照，并发撤权时旧请求不能把旧权限写进新版本缓存。授权和版本同事务提交或回滚，旧令牌下一请求按新事实判断。Redis 失联回退数据库，旧键按 TTL 回收。

[测试用例](backend-test-cases.md) · [有效权限缓存 HTTP](../backend/src/test/java/com/municipal/rbaccore/r43/R43EffectivePermissionCacheHttpTest.java) · [应用身份缓存 HTTP](../backend/src/test/java/com/municipal/rbaccore/r43/R43ApplicationIdentityCacheHttpTest.java) · [Redis 故障回退](../backend/src/test/java/com/municipal/rbaccore/r43/R43CacheRedisUnavailableHttpTest.java) · [冷暖基线](../backend/src/test/java/com/municipal/rbaccore/r43/R43CacheBaselineHttpTest.java) · [业务调用量抽样](../frontend/e2e/r43-cache-workload.spec.mjs) · [Swarm 缓存配置](../backend/scripts/tests/test_r43_swarm_cache.py)

### R45 用响应式接口读取本人身份

在 FullPower 下用相同数据对照 MVC 和 WebFlux 的管理端及外部本人查询，再模拟撤权、数据库超时和取消订阅。

**验收**　两端本人结果与 MVC 一致。命中缓存仍先验准入，撤权立即生效。超时返回 500 INTERNAL_ERROR。取消传递到 R2DBC 事务，解锁后连接归还且重试成功。其余路径分页和响应契约不变。

[测试用例](backend-test-cases.md) · [真实 HTTP 和专库](../backend/src/test/java/com/municipal/rbaccore/r45/R45ReactiveIdentityHttpTest.java) · [等量负载复跑](../backend/scripts/compare-reactive-identity.py)

## 业务边界与来源

总公司可下设分公司、部门或项目。分公司下设部门或项目，部门下设项目。项目没有下级。部门名称去除首尾空白后为 1 至 100 个字符，同一上级下不可重名。

组织与人员导入以原工作簿为准。独立导入与首次授权见[初始化](initialization.md)。课程协议按老师提供的课程工程 `64ef8e8` 及接口文档核对，详见[课程接入](course-integration.md)。字段、错误码与分页上限见[业务契约](api-contract.md)及 [OpenAPI](../api/openapi.yaml)。

[原始资料与课堂纪要索引](https://github.com/minxuanbo/ooad-course-project/blob/5734a49abd37d2c4e5aff021749ccdf01629c4af/docs/requirements/sources.md)
