# 统一权限管理系统 · 需求规格说明书

## 范围与使用者

员工用一个账号登录获准使用的应用。管理者在授权范围内维护组织、人员及角色。应用管理员登记应用、菜单和 API。审计人员按权查询事件。管理员也是员工，能否操作由有效角色、组织位置和具体权限共同决定。

RBAC 管应用准入和全局操作权限。教师、学生档案和课程对象权限属于课程系统。工作台和我的权限只读本人数据。人员列表、部门树等业务查询获权后可读全公司，管理写入仍检查任职部门、级别和目标保护。

## 如何验收

先准备“操作”中指定的账号和数据，再逐项核对“验收”和“边界”。一次只改变一个条件。写入失败后重新查询原记录，撤权后使用原令牌再次请求。每条需求都可打开[完整用例](backend-test-cases.md)和同编号的测试源码。

- 公司根节点指系统确认的总公司节点。员工所在部门及其下级构成通常的管理范围。
- 有效权限来自当前适用且启用的角色及其有效父链。配置约束还要检查停用项，具体见 R28。
- 主工程提供结构化（Structured）、领域驱动（DDD）和满血模型（FullPower）三种实现。[函数式后端](../functional/docs/requirements.md)独立构建。四种实现共用适用的业务要求，R47 的响应式接口仅适用于满血模型。

需求按业务流程从 R01 连续编号至 R47。用例标题、测试目录和文件使用同一编号。

| 主题 | 需求编号 |
| --- | --- |
| [1. 登录、会话与撤权](#1-登录会话与撤权) | R01、R02、R03、R04、R05、R06 |
| [2. 工作台、导航与个人权限](#2-工作台导航与个人权限) | R07、R08、R09 |
| [3. 组织与人员](#3-组织与人员) | R10、R11、R12、R13、R14、R15、R16、R17 |
| [4. 应用、接口与权限目录](#4-应用接口与权限目录) | R18、R19、R20、R21、R22 |
| [5. 角色配置与授权](#5-角色配置与授权) | R23、R24、R25、R26、R27、R28、R29、R30、R31 |
| [6. 外部身份与课程接入](#6-外部身份与课程接入) | R32、R33、R34、R35、R36 |
| [7. 审计日志](#7-审计日志) | R37、R38、R39 |
| [8. 初始化与数据保护](#8-初始化与数据保护) | R40、R41、R42、R43 |
| [9. 实现边界、事务与性能](#9-实现边界事务与性能) | R44、R45、R46、R47 |

## 1. 登录、会话与撤权

### R01 用工号或手机号登录

**操作**　员工账号已启用，具有 RBAC 登录权限。用正确密码分别提交工号和已登记的手机号。

**验收**　两次均返回 200 和独立的登录令牌。分别查询本人，用户 ID 相同。工号和手机号按字符串匹配，保留前导零。同一人的工号和手机号相同也能登录。

**边界**　未登记手机号时仍可用工号登录。省略标识中的前导零不能匹配原账号。

[测试用例](backend-test-cases.md) · [工号和手机号 HTTP](../backend/src/test/java/com/municipal/rbaccore/r01/R01ManagementLoginHttpTest.java) · [登录页面](../frontend/render-tests/r01-login-render.spec.mjs)

**函数式验证**　[登录成功](../functional/backend/src/test/java/com/municipal/rbaccore/r01/R01FunctionalManagementLoginTest.java)

### R02 拒绝错误或不完整的登录请求

**操作**　在管理端和已启用的外部应用分别登录，每次只改变一个输入条件。

**验收**　正确凭据按 R03 判断准入。未知账号、错误密码、停用账号或同一标识命中两人时，统一返回 401 `LOGIN_FAILED`，不签发令牌，也不透露具体失败原因。

**边界**　缺少必填字段、账号全为空白、账号超过 100 字符或密码超过 200 字符时返回 400。每次失败只产生一条对应的拒绝日志。

[测试用例](backend-test-cases.md) · [管理登录拒绝 HTTP](../backend/src/test/java/com/municipal/rbaccore/r02/R02ManagementLoginRejectionHttpTest.java) · [外部登录拒绝 HTTP](../backend/src/test/java/com/municipal/rbaccore/r02/R02ExternalIdentityContractTest.java) · [BCrypt 输入边界](../backend/src/test/java/com/municipal/rbaccore/r02/R02PasswordHashingBoundaryTest.java) · [真实浏览器](../frontend/e2e/r02-structured.spec.mjs)

**函数式验证**　[登录拒绝](../functional/backend/src/test/java/com/municipal/rbaccore/r02/R02FunctionalRejectedCredentialsTest.java)

### R03 按应用检查登录资格

**操作**　同一员工先只获得 RBAC 登录权限，再通过普通角色获得指定外部应用的登录权限。

**验收**　仅获 RBAC 登录权时可访问个人工作台，访问未获权的业务接口返回 403。外部应用启用、接入状态为 CONNECTED 且员工具有该应用的有效登录权限时，才可取得该应用的令牌。

**边界**　其他应用的登录权不能代替目标应用的登录权。对没有登记登录项的历史应用，员工至少要有该应用的一项有效权限。

[测试用例](backend-test-cases.md) · [管理准入 HTTP](../backend/src/test/java/com/municipal/rbaccore/r03/R03ManagementAdmissionHttpTest.java) · [外部应用准入 HTTP](../backend/src/test/java/com/municipal/rbaccore/r03/R03ExternalIdentityContractTest.java) · [页面渲染](../frontend/render-tests/r03-applications.spec.mjs)

**函数式验证**　[应用入口](../functional/backend/src/test/java/com/municipal/rbaccore/r03/R03FunctionalApplicationRouteTest.java)

### R04 验证令牌与退出登录

**操作**　同一员工建立两个会话，分别用 Bearer 令牌查询本人，再从账号菜单退出其中一个会话。

**验收**　退出前两个会话都能查询。退出后再次使用原令牌返回 401，另一个会话仍返回 200。

**边界**　过期、伪造、签发者或受众不符的令牌返回 401。管理令牌不能调用外部应用的本人接口，反向也一样。

[测试用例](backend-test-cases.md) · [退出 HTTP](../backend/src/test/java/com/municipal/rbaccore/r04/R04ManagementSessionHttpTest.java) · [JWT 校验](../backend/src/test/java/com/municipal/rbaccore/r04/R04JwtCodecTest.java) · [会话存储](../backend/src/test/java/com/municipal/rbaccore/r04/R04JwtIdentityStoreTest.java) · [页面渲染](../frontend/render-tests/r04-login-render.spec.mjs) · [真实浏览器](../frontend/e2e/r04-structured.spec.mjs)

**函数式验证**　[单会话退出](../functional/backend/src/test/java/com/municipal/rbaccore/r04/R04FunctionalSingleLogoutTest.java)

### R05 修改本人密码

**操作**　已登录员工在账号菜单输入旧密码、新密码和确认密码。另保留本人的第二个管理会话、外部会话及另一员工的会话。

**验收**　旧密码正确、两次新密码完全相同且不同于旧密码时，保存成功并返回登录页。旧密码和本人原有令牌全部失效，新密码可登录，另一员工的会话不受影响。

**边界**　新密码不能为空或全为空白，按 UTF-8 编码最多 72 字节。分别测试 72 和 73 字节、旧密码错误、两次输入不同及复用旧密码。拒绝后原密码与会话仍有效。取消后重新打开，三个输入框为空。

[测试用例](backend-test-cases.md) · [改密 HTTP 和事务](../backend/src/test/java/com/municipal/rbaccore/r05/R05ChangePasswordHttpTest.java) · [账号菜单和弹窗](../frontend/render-tests/r05-account.spec.mjs)

**函数式验证**　[改密确认](../functional/backend/src/test/java/com/municipal/rbaccore/r05/R05FunctionalPasswordConfirmationTest.java)

### R06 授权变更后重新检查每次请求

**操作**　一个员工通过两个角色获得同一操作权限。保持令牌不变，先后撤销两条授权，每次提交后重新请求。

**验收**　撤销第一条后仍可操作，撤销最后一条后下一次请求被拒绝。回滚的修改不影响原有权限。

**边界**　分别停用账号、权限、API 或所属应用。其他准入条件不变且没有替代授权时，旧令牌不能继续执行该操作。

[测试用例](backend-test-cases.md) · [管理授权重判 HTTP](../backend/src/test/java/com/municipal/rbaccore/r06/R06ManagementAuthorizationHttpTest.java) · [外部授权重判 HTTP](../backend/src/test/java/com/municipal/rbaccore/r06/R06ExternalIdentityContractTest.java) · [授权数据装载](../backend/src/test/java/com/municipal/rbaccore/r06/R06AuthorizationLoadingTest.java) · [写入回滚与原令牌](../backend/src/test/java/com/municipal/rbaccore/r06/R06ResourceContractTest.java) · [真实浏览器](../frontend/e2e/r06-structured.spec.mjs)

**函数式验证**　[管理准入](../functional/backend/src/test/java/com/municipal/rbaccore/r06/R06FunctionalManagementRouteTest.java)

## 2. 工作台、导航与个人权限

### R07 查看个人工作台及独立的公司统计

**操作**　仅授予 RBAC 登录权。登录后按应用名称或编码搜索、翻页，再用有统计权限和无统计权限的账号分别查询公司统计。

**验收**　工作台只展示本人资料、可登录应用、最近使用的五个不同应用和上次管理登录摘要。应用默认每页 6 项，外部链接不携带令牌。首页不请求人员、组织统计或全局日志。

**边界**　统计接口无权时返回 403。有权时从公司根节点汇总，直属人数与含下级人数分开，启用数加停用数等于总人数。

[测试用例](backend-test-cases.md) · [工作台 HTTP](../backend/src/test/java/com/municipal/rbaccore/r07/R07WorkbenchHttpTest.java) · [工作台单元](../frontend/tests/r07-workspaces.test.mjs) · [工作台渲染](../frontend/render-tests/r07-workbench.spec.mjs) · [总览 HTTP](../backend/src/test/java/com/municipal/rbaccore/r07/R07ScopedOverviewHttpTest.java) · [部门人数投影](../backend/src/test/java/com/municipal/rbaccore/r07/R07DepartmentProjectionScopeTest.java) · [前端单元](../frontend/tests/r07-management.test.mjs)

**函数式验证**　[个人工作台](../functional/backend/src/test/java/com/municipal/rbaccore/r07/R07FunctionalPersonalWorkbenchTest.java)

### R08 根据权限显示菜单和操作入口

**操作**　分别使用有权和无权的账号登录，打开同一页面，再在会话期间撤权并刷新权限。

**验收**　有权时显示对应菜单和可执行操作。页面明确区分加载中、没有数据和加载失败。

**边界**　刷新后失权入口消失，直接访问对应页面也不能取得数据。无权或受保护目标的操作按钮隐藏。

[测试用例](backend-test-cases.md) · [入口和操作页面](../frontend/render-tests/r08-permission-actions.spec.mjs) · [应用只读配置](../frontend/render-tests/r08-onboarding.spec.mjs) · [导航决策](../frontend/tests/r08-navigation.test.mjs) · [类型契约](../frontend/tests/r08-http-contract.types.ts) · [真实浏览器](../frontend/e2e/r08-structured.spec.mjs)

**函数式验证**　[菜单可见性](../functional/backend/src/test/java/com/municipal/rbaccore/r08/R08FunctionalNavigationTest.java)

### R09 查看本人及其他员工的有效权限

**操作**　员工从侧栏底部的个人中心打开“我的权限”。另用有、无员工有效权限读取权的账号查看其他分支员工。

**验收**　登录即可查看本人的角色和权限。有员工有效权限读取权时可查看全公司员工。权限按应用分别去重，保留角色来源和启停状态。直接来源显示角色名，继承来源在同一标签中显示授予角色和父角色。

**边界**　缺少员工有效权限读取权时隐藏查看按钮，直接请求返回 403。不同应用的同名权限分开显示。空结果、停用和加载失败有不同提示。

[测试用例](backend-test-cases.md) · [有效权限 HTTP](../backend/src/test/java/com/municipal/rbaccore/r09/R09EffectivePermissionHttpTest.java) · [本人及人员权限渲染](../frontend/render-tests/r09-effective-permissions.spec.mjs) · [真实浏览器](../frontend/e2e/r09-structured.spec.mjs)

**函数式验证**　[权限来源](../functional/backend/src/test/java/com/municipal/rbaccore/r09/R09FunctionalPermissionProjectionBoundaryTest.java)

## 3. 组织与人员

### R10 查询全公司人员和部门

**操作**　获授相应读取权后，分别查询本部门、其他分支和全公司。组合姓名、工号、状态、角色、直属部门及包含下级等条件。

**验收**　读取范围覆盖全公司，返回记录逐项符合筛选条件。人员列表显示已登记的完整电话号码。

**边界**　未获相应读取权时不能取得对应列表或部门树。指定不存在或已删除的部门时，不能改为返回全部人员。

[测试用例](backend-test-cases.md) · [人员目录和组合筛选 HTTP](../backend/src/test/java/com/municipal/rbaccore/r10/R10PersonnelDirectoryHttpTest.java) · [部门目录 HTTP](../backend/src/test/java/com/municipal/rbaccore/r10/R10OrganizationDirectoryHttpTest.java) · [人员列表](../frontend/tests/r10-member-list.test.mjs)

**函数式验证**　[全公司目录](../functional/backend/src/test/java/com/municipal/rbaccore/r10/R10FunctionalCompanyDirectoryTest.java)

### R11 筛选管理列表并分页查看

**操作**　分别查询人员、角色、可授角色、API 和应用列表，先筛选，再检查第一页、末页和超过末页的结果。

**验收**　管理列表从第 0 页开始，默认每页 20 项。每页 1 项和 100 项均有效。总数等于筛选命中数，超过末页返回空列表且保留总数。

**边界**　负页码、每页 0 项或 101 项、非整数等非法参数返回 400。工作台、日志与外部目录分页分别见 R07、R39、R34。

[测试用例](backend-test-cases.md) · [五个入口的分页等价类](../backend/src/test/java/com/municipal/rbaccore/r11/R11ManagementPaginationContractTest.java) · [候选分页](../backend/src/test/java/com/municipal/rbaccore/r11/R11AssignableRolesPaginationHttpTest.java) · [角色分页快照](../backend/src/test/java/com/municipal/rbaccore/r11/R11RolePaginationHttpTest.java) · [前端单元](../frontend/tests/r11-resource-workspace.test.mjs)

**函数式验证**　[空页计数](../functional/backend/src/test/java/com/municipal/rbaccore/r11/R11FunctionalEmptyPageTest.java)

### R12 将初始化管理员排在人员列表首位

**操作**　准备使用自定义工号的初始化管理员和多名普通员工，按不同条件筛选并连续翻页。

**验收**　筛选结果包含初始化管理员时，管理员在分页前排第一，其余人员按 ID 升序。跨页不重复、不遗漏。

**边界**　筛选已排除管理员时不补入。缺少初始化来源记录时全部按 ID 升序，不能仅凭工号认定管理员。

[测试用例](backend-test-cases.md) · [管理员排序 HTTP](../backend/src/test/java/com/municipal/rbaccore/r12/R12InitialAdministratorOrderingHttpTest.java)

**函数式验证**　[分页排序](../functional/backend/src/test/java/com/municipal/rbaccore/r12/R12FunctionalPersonnelCountOrderTest.java)

### R13 区分全公司读取权和管理范围

**操作**　有全公司读取权的部门管理者分别选择下级员工、范围外员工、本人、同级和上级，检查页面并直接提交修改。

**验收**　有对应写权限且目标在管理范围内、未受保护时，修改可保存。显示在列表中不代表可以修改。

**边界**　普通管理者不能修改本人、同级、上级或范围外目标。页面隐藏对应按钮，服务端拒绝写入。管理员之间的操作仍受 R31 约束。

[测试用例](backend-test-cases.md) · [人员写入保护 HTTP](../backend/src/test/java/com/municipal/rbaccore/r13/R13ProtectedPersonnelWritesHttpTest.java) · [人员写入标记 HTTP](../backend/src/test/java/com/municipal/rbaccore/r13/R13PersonnelWriteFlagsHttpTest.java) · [DDD 部门标记](../backend/src/test/java/com/municipal/rbaccore/r13/R13DddDepartmentWriteFlagsTest.java) · [Structured 部门标记](../backend/src/test/java/com/municipal/rbaccore/r13/R13StructuredDepartmentWriteFlagsTest.java) · [部门标记刷新](../frontend/tests/r13-department-workspace.test.mjs) · [越界写入浏览器](../frontend/e2e/r13-structured.spec.mjs) · [页面渲染](../frontend/render-tests/r13-permission-actions.spec.mjs)

**函数式验证**　[部门操作](../functional/backend/src/test/java/com/municipal/rbaccore/r13/R13FunctionalDepartmentAccessTest.java) · [同级保护](../functional/backend/src/test/java/com/municipal/rbaccore/r13/R13FunctionalPeerProtectionTest.java)

### R14 新增、改名和删除部门

**操作**　管理者在可管节点创建下级，修改严格下级的名称，再删除没有员工和下级的节点。

**验收**　合法变更可从部门树读回，删除空节点同步清理其可用角色关系。名称去除首尾空白后为 1 至 100 个字符，同一上级下唯一。

**边界**　空白、超长、同一上级下重名、非法上下级类型和删除非空节点均失败，原树不变。局部管理者不能改名或删除自己的任职节点。

[测试用例](backend-test-cases.md) · [部门维护 HTTP](../backend/src/test/java/com/municipal/rbaccore/r14/R14DepartmentMaintenanceHttpTest.java) · [部门领域规则](../backend/src/test/java/com/municipal/rbaccore/r14/R14DepartmentDomainPolicyTest.java) · [前端单元](../frontend/tests/r14-department-workspace.test.mjs) · [真实浏览器](../frontend/e2e/r14-structured.spec.mjs)

**函数式验证**　[部门校验](../functional/backend/src/test/java/com/municipal/rbaccore/r14/R14FunctionalDepartmentPreflightTest.java) · [节点改名](../functional/backend/src/test/java/com/municipal/rbaccore/r14/R14FunctionalRenameTest.java) · [组织根节点](../functional/backend/src/test/java/com/municipal/rbaccore/r14/R14FunctionalTrustedRootTest.java)

### R15 新增员工并可选分配角色

**操作**　有权管理者在范围内填写工号、姓名、部门和初始密码，可选填手机号和岗位。创建后可继续分配初始角色。

**验收**　锁定后重新检查部门和登录标识。账号创建成功后只存密码哈希，创建响应和日志不泄露密码及手机号。可跳过角色分配，此时员工没有角色。

**边界**　工号和姓名去除首尾空白后均须为 1 至 100 个字符。初始密码按 UTF-8 计算，最多 72 字节。输入无效或登录标识与他人冲突时不创建账号。分配初始角色单独鉴权，分配失败仍保留已创建账号。新增员工不创建课程档案。

[测试用例](backend-test-cases.md) · [新增员工 HTTP](../backend/src/test/java/com/municipal/rbaccore/r15/R15PersonnelCreateHttpTest.java) · [新增员工渲染](../frontend/render-tests/r15-create-user.spec.mjs) · [真实浏览器](../frontend/e2e/r15-structured.spec.mjs)

**函数式验证**　[新增校验](../functional/backend/src/test/java/com/municipal/rbaccore/r15/R15FunctionalCreateIdentifiersTest.java)

### R16 编辑员工资料

**操作**　对可管理的人员打开“编辑”，检查原工号、姓名、手机号和岗位。修改后三项，分别执行取消和保存。

**验收**　工号只读。保存时去除首尾空白，姓名 1 至 100 字符，手机号最多 32 字符，岗位最多 191 字符，后两项可清空。成功返回 204，按原条件刷新。新手机号可登录，原手机号不再匹配该字段。

**边界**　取消、校验失败或标识冲突均不改变资料。与他人工号或手机号冲突返回 409。缺少编辑权限或目标受保护时隐藏按钮，越权提交或锁后失权返回 403。工号、密码、角色、部门和状态不变。

[测试用例](backend-test-cases.md) · [编辑资料 HTTP](../backend/src/test/java/com/municipal/rbaccore/r16/R16PersonnelProfileHttpTest.java) · [实体边界](../backend/src/test/java/com/municipal/rbaccore/r16/R16PersonnelProfileBoundaryTest.java) · [编辑弹窗](../frontend/render-tests/r16-edit-user.spec.mjs)

**函数式验证**　[手机号唯一性](../functional/backend/src/test/java/com/municipal/rbaccore/r16/R16FunctionalPhoneOwnershipTest.java)

### R17 停用或调动员工

**操作**　有权管理者先停用下级员工，再对另一员工执行部门调动，记录调动前后的角色。

**验收**　停用后原会话的下一次请求被拒绝。调动后只保留在原部门和新部门都适用的部门角色，调回时不自动恢复已撤角色。

**边界**　原部门或目标部门任一超出管理范围时，调动失败，任职部门与已授角色均保持不变。

[测试用例](backend-test-cases.md) · [停用与调动 HTTP](../backend/src/test/java/com/municipal/rbaccore/r17/R17PersonnelStatusAndTransferHttpTest.java) · [部门角色归属 HTTP](../backend/src/test/java/com/municipal/rbaccore/r17/R17RoleTransferCleanupHttpTest.java) · [调动聚合](../backend/src/test/java/com/municipal/rbaccore/r17/R17PersonnelTransferAggregateTest.java) · [调动目标选项](../frontend/render-tests/r17-permission-actions.spec.mjs) · [真实浏览器](../frontend/e2e/r17-structured.spec.mjs)

**函数式验证**　[调动预检](../functional/backend/src/test/java/com/municipal/rbaccore/r17/R17FunctionalTransferGateTest.java)

## 4. 应用、接口与权限目录

### R18 登记、改名和停用应用

**操作**　在 RBAC 和课程系统之外新增第三个应用，依次改名、配置、启用并停用。

**验收**　新应用初始停用且为 PENDING，可立即配置资源。改名保留应用 ID。列表显示启用或停用。

**边界**　停用后旧令牌不能继续访问，已保存的资源、授权和历史日志仍可查。重新启用按 R21 校验。

[测试用例](backend-test-cases.md) · [应用登记与启停 HTTP](../backend/src/test/java/com/municipal/rbaccore/r18/R18ApplicationManagementContractTest.java) · [应用登记页面](../frontend/render-tests/r18-applications.spec.mjs)

**函数式验证**　[启停状态](../functional/backend/src/test/java/com/municipal/rbaccore/r18/R18FunctionalAvailabilityTest.java)

### R19 手工登记或从 OpenAPI 导入接口

**操作**　手工增加一个接口，再预览一份含多个方法的 OpenAPI 文档。选中部分操作，分别取消和保存。

**验收**　取消不写入。保存只新增选中操作，已登记接口的方法、路径和 ID 不变。同一路径的不同 HTTP 方法可分别登记。

**边界**　重复操作编号或无法解析的文档被拒绝。替换路由时新增接口、更新映射与操作元数据、停用旧接口。

[测试用例](backend-test-cases.md) · [API 草稿与导入 HTTP](../backend/src/test/java/com/municipal/rbaccore/r19/R19OnboardingContractTest.java) · [OpenAPI 解析](../backend/src/test/java/com/municipal/rbaccore/r19/R19OpenApiImportBoundaryTest.java) · [API 配置界面](../frontend/render-tests/r19-onboarding.spec.mjs) · [登记至保存的浏览器测试](../frontend/e2e/r19-structured.spec.mjs)

**函数式验证**　[OpenAPI导入](../functional/backend/src/test/java/com/municipal/rbaccore/r19/R19FunctionalOpenApiImportTest.java)

### R20 维护权限树和接口映射

**操作**　在同一应用下创建菜单、按钮和接口权限，调整父节点及映射，停用一项权限，再尝试跨应用映射。

**验收**　只有菜单可包含下级。启用的接口型权限至少映射一个本应用内启用的接口。成功后重新读取能看到新层级、启停状态和映射。

**边界**　按钮下挂子节点、形成环、跨应用映射或缺少有效映射时拒绝保存，原父节点和映射均不变。

[测试用例](backend-test-cases.md) · [应用权限保存 HTTP](../backend/src/test/java/com/municipal/rbaccore/r20/R20OnboardingContractTest.java) · [权限树与映射 HTTP](../backend/src/test/java/com/municipal/rbaccore/r20/R20ResourceContractTest.java) · [权限模型约束](../backend/src/test/java/com/municipal/rbaccore/r20/R20PermissionTreeEntityTest.java) · [DDD 权限树](../backend/src/test/java/com/municipal/rbaccore/r20/R20PermissionTreeAggregateTest.java) · [DDD 映射不变量](../backend/src/test/java/com/municipal/rbaccore/r20/R20PermissionMappingAggregateTest.java) · [满血映射不变量](../backend/src/test/java/com/municipal/rbaccore/r20/R20FullPowerPermissionAggregateTest.java) · [前端单元](../frontend/tests/r20-management.test.mjs) · [真实浏览器](../frontend/e2e/r20-structured.spec.mjs)

**函数式验证**　[接口归属](../functional/backend/src/test/java/com/municipal/rbaccore/r20/R20FunctionalApiOwnershipTest.java)

### R21 保存配置并启用应用

**操作**　在启用和停用状态分别保存配置。为停用应用登记独立登录项和完整的受控操作映射，跳过角色授权后尝试启用。

**验收**　保存配置不改变启停状态。配置完整即可启用，状态变为 CONNECTED。管理员可选择角色、有权时新建角色或跳过。诊断可单独执行。

**边界**　配置不完整或外部应用的两个状态字段互相矛盾时启用失败，原状态不变。应用已启用但个人没有登录资格时仍不能登录。

[测试用例](backend-test-cases.md) · [配置保存与启用 HTTP](../backend/src/test/java/com/municipal/rbaccore/r21/R21OnboardingContractTest.java) · [保存与启用的聚合边界](../backend/src/test/java/com/municipal/rbaccore/r21/R21OnboardingMetadataBoundaryTest.java) · [探测结果](../backend/src/test/java/com/municipal/rbaccore/r21/R21OnboardingOrchestrationBoundaryTest.java) · [应用内新增角色、保存与启停界面](../frontend/render-tests/r21-onboarding.spec.mjs) · [应用内新增角色真实浏览器验证](../frontend/e2e/r21-structured.spec.mjs)

**函数式验证**　[操作配置](../functional/backend/src/test/java/com/municipal/rbaccore/r21/R21FunctionalOnboardingMetadataBoundaryTest.java) · [接入诊断](../functional/backend/src/test/java/com/municipal/rbaccore/r21/R21FunctionalOnboardingOrchestrationBoundaryTest.java)

### R22 隔离应用授权和浏览器来源

**操作**　一个角色同时持有两个应用的权限。只保存其中一个应用的配置，再从已登记和相似但未登记的来源发起跨域请求。

**验收**　另一个应用的授权不变。动态来源的协议、主机和端口必须与已启用且为 CONNECTED 的应用入口匹配。显式固定来源按配置放行。

**边界**　相似域名、不同端口及已停用的动态来源不能获得跨域许可。跨域许可不代替账号和令牌鉴权。

[测试用例](backend-test-cases.md) · [应用权限子集和来源 HTTP](../backend/src/test/java/com/municipal/rbaccore/r22/R22OnboardingContractTest.java) · [Origin 值边界](../backend/src/test/java/com/municipal/rbaccore/r22/R22IdentityOriginBoundaryTest.java)

**函数式验证**　[来源匹配](../functional/backend/src/test/java/com/municipal/rbaccore/r22/R22FunctionalCorsRoutingTest.java)

## 5. 角色配置与授权

### R23 创建角色并设置部门可用关系

**操作**　在“角色与权限”新建一个自定义角色。由有权的公司根节点五级管理员将它设为两个部门可用，再分别从部门页和角色页改名、启停和选权。

**验收**　两处读取到相同的角色 ID 和配置。角色目录按读取权限显示全公司角色，部门可用角色按所选节点分页。

**边界**　无对应写权限或管理资格时不能保存。为部门设置可用角色后，员工不会自动获得该角色。

[测试用例](backend-test-cases.md) · [角色读取与维护 HTTP](../backend/src/test/java/com/municipal/rbaccore/r23/R23RoleMaintenanceHttpTest.java) · [角色查询边界](../backend/src/test/java/com/municipal/rbaccore/r23/R23RoleMaintenanceBoundaryTest.java) · [部门角色界面](../frontend/render-tests/r23-department-roles.spec.mjs) · [真实浏览器部门角色配置](../frontend/e2e/r23-structured.spec.mjs) · [前端单元](../frontend/tests/r23-role-workspace.test.mjs)

**函数式验证**　[自定义角色](../functional/backend/src/test/java/com/municipal/rbaccore/r23/R23FunctionalCustomRoleTest.java) · [角色目录](../functional/backend/src/test/java/com/municipal/rbaccore/r23/R23FunctionalRoleCatalogTest.java) · [部门可用配置](../functional/backend/src/test/java/com/municipal/rbaccore/r23/R23FunctionalDepartmentAvailabilityTest.java)

### R24 按菜单授予查看权限

**操作**　在资源目录和角色选权页展开同一应用，分别只授予人员、角色、资源或日志菜单。

**验收**　登录资格与一级菜单同级，排在最前且不可展开。人员菜单包含人员列表和部门树。角色、资源和日志菜单分别包含角色权限、接口映射和日志详情的查看权。

**边界**　只授菜单时写操作仍被拒绝。授权摘要优先显示登录资格和业务名称，独立按钮和接口分别列出。

[测试用例](backend-test-cases.md) · [目录、登录和菜单 HTTP](../backend/src/test/java/com/municipal/rbaccore/r24/R24PermissionNavigationHttpTest.java) · [角色已选名称 HTTP](../backend/src/test/java/com/municipal/rbaccore/r24/R24RolePermissionLabelsHttpTest.java) · [权限树渲染](../frontend/render-tests/r24-permission-tree.spec.mjs) · [导航渲染](../frontend/render-tests/r24-navigation.spec.mjs) · [树单元](../frontend/tests/r24-permission-tree.test.mjs) · [导航单元](../frontend/tests/r24-navigation.test.mjs) · [首次目录与演示数据](../scripts/tests/test_r24_course_permission_tree.py) · [真实菜单与读取映射](../frontend/e2e/r24-structured.spec.mjs)

**函数式验证**　[菜单映射](../functional/backend/src/test/java/com/municipal/rbaccore/r24/R24FunctionalMenuRoutesTest.java)

### R25 跨应用保留选权草稿

**操作**　在角色页分别勾选两个应用的权限。搜索、折叠节点，切换应用后再返回，最后保存并重新打开。

**验收**　切换时两边的勾选都保留。摘要只统计当前应用的全部已选项。保存后两个应用的选项都能读回。

**边界**　搜索结果为空或折叠隐藏了已选项时，已选数不变。清空一个应用的选择不影响另一个应用。

[测试用例](backend-test-cases.md) · [跨应用选权草稿](../frontend/render-tests/r25-permission-summary.spec.mjs)

### R26 合并多个角色授予的权限

**操作**　把同一角色授给两名员工，再给其中一人增加一个跨应用角色，使两个角色在同一应用下有重叠权限。

**验收**　查询时只返回目标应用的权限。重复权限只出现一次，并能查到两个来源。

**边界**　撤回其中一个角色后，保留另一角色授予的权限。另一名员工的角色和权限不变。

[测试用例](backend-test-cases.md) · [共享角色 HTTP](../backend/src/test/java/com/municipal/rbaccore/r26/R26SharedRoleHttpTest.java) · [关联落库与唯一性](../backend/src/test/java/com/municipal/rbaccore/r26/R26JpaRoleRelationshipTest.java) · [共享与撤权 HTTP](../backend/src/test/java/com/municipal/rbaccore/r26/R26DepartmentRolePermissionUnionHttpTest.java) · [前端单元](../frontend/tests/r26-management.test.mjs) · [真实浏览器](../frontend/e2e/r26-structured.spec.mjs)

**函数式验证**　[权限去重](../functional/backend/src/test/java/com/municipal/rbaccore/r26/R26FunctionalPermissionUnionTest.java)

### R27 通过父角色继承权限

**操作**　为一个角色设置多个父角色，安排两条路径指向同一祖先。依次停用和恢复其中一个父角色，用原令牌重新查询。

**验收**　按应用合并有效父链的权限，去重并保留来源。停用后该路径不再贡献权限，恢复后重新生效。其他有效路径不受影响。

**边界**　拒绝自继承、间接成环及并发导致的环。授予时检查继承的权限。继承不提高管理级别，也不扩大可管理部门范围。

[测试用例](backend-test-cases.md) · [满血角色继承](../backend/src/test/java/com/municipal/rbaccore/r27/R27FullPowerRoleAggregateTest.java) · [角色继承 HTTP](../backend/src/test/java/com/municipal/rbaccore/r27/R27RoleHierarchyHttpTest.java) · [外部身份继承](../backend/src/test/java/com/municipal/rbaccore/r27/R27InheritedExternalIdentityHttpTest.java) · [真实浏览器配置](../frontend/e2e/r27-role-hierarchy.spec.mjs)

**函数式验证**　[继承授权](../functional/backend/src/test/java/com/municipal/rbaccore/r27/R27FunctionalParentGateTest.java) · [父链筛选](../functional/backend/src/test/java/com/municipal/rbaccore/r27/R27FunctionalRoleInheritanceTest.java)

### R28 限制员工的角色组合和角色的权限组合

**操作**　有权的公司根节点五级管理员分别对员工的角色、角色的权限设置规则。每次只启用一种规则。两类关系都用三个成员分别测试基数和互斥，再设置“有 A 必须有 B”的共现规则。

**验收**　直接配置和父链合并去重，停用项也计入。基数规则的最小值和最大值均设为 2 时，选 0 或 2 项均可，选 1 或 3 项被拒。互斥最多选 1 项。共现允许空集、仅 B、A 和 B 同时存在，拒绝仅 A 或单独撤回 B。

**边界**　无读取资格时隐藏入口，增删改分别鉴权。已有关系与新规则冲突、授权违反规则或并发写入产生冲突时，冲突请求返回 409，原规则与关系不变。

[测试用例](backend-test-cases.md) · [满血规则判定](../backend/src/test/java/com/municipal/rbaccore/r28/R28FullPowerConstraintAggregateTest.java) · [HTTP 回归与扩展证明](../backend/src/test/java/com/municipal/rbaccore/r28/R28RoleConstraintHttpTest.java) · [接入事务](../backend/src/test/java/com/municipal/rbaccore/r28/R28ConstraintOnboardingHttpTest.java) · [前端渲染](../frontend/render-tests/r28-role-constraints.spec.mjs) · [真实浏览器](../frontend/e2e/r28-role-constraints.spec.mjs)

**函数式验证**　[约束规则](../functional/backend/src/test/java/com/municipal/rbaccore/r28/R28FunctionalConstraintRulesTest.java)

### R29 判断管理者可授予或撤回哪些角色

**操作**　部门管理者分别选择本级允许的内置角色、员工任职节点可用的自定义角色，以及只在上级节点可用的角色。对照候选列表提交授撤。

**验收**　取得锁后再次检查管理范围、级别和实际增删项。授撤自定义角色时，该角色及启用父链的全部计划权限须在管理者权限内，停用应用的启用权限也计入。公司根节点有效五级管理员可集中授撤。

**边界**　部门配置不向下继承，课程角色也遵守此规则。不可改项允许原样保留。关闭部门可用关系前须先撤回受影响的分配。

[测试用例](backend-test-cases.md) · [可授候选与范围 HTTP](../backend/src/test/java/com/municipal/rbaccore/r29/R29PersonnelRoleGrantHttpTest.java) · [角色归属与授权边界](../backend/src/test/java/com/municipal/rbaccore/r29/R29DepartmentRoleAssignmentBoundaryTest.java) · [实际授撤与锁定关联](../backend/src/test/java/com/municipal/rbaccore/r29/R29UserRoleAssignmentAggregateTest.java) · [部门挂载与授撤](../backend/src/test/java/com/municipal/rbaccore/r29/R29DepartmentAvailableRolesHttpTest.java) · [满血人员授撤](../backend/src/test/java/com/municipal/rbaccore/r29/R29FullPowerUserAggregateTest.java) · [前端单元](../frontend/tests/r29-management.test.mjs)

**函数式验证**　[委派范围](../functional/backend/src/test/java/com/municipal/rbaccore/r29/R29FunctionalDelegationBoundaryTest.java) · [空权限候选](../functional/backend/src/test/java/com/municipal/rbaccore/r29/R29FunctionalEmptyPermissionCandidatesTest.java) · [授撤计划](../functional/backend/src/test/java/com/municipal/rbaccore/r29/R29FunctionalGrantPlanTest.java) · [父角色停用](../functional/backend/src/test/java/com/municipal/rbaccore/r29/R29FunctionalInheritedDelegationTest.java) · [部门缺失](../functional/backend/src/test/java/com/municipal/rbaccore/r29/R29FunctionalMissingDepartmentTest.java) · [角色变更](../functional/backend/src/test/java/com/municipal/rbaccore/r29/R29FunctionalRoleAssignmentsTest.java) · [角色适用性](../functional/backend/src/test/java/com/municipal/rbaccore/r29/R29FunctionalRoleSourceTest.java)

### R30 从部门名单调整员工角色

**操作**　打开有权查看的部门，分别选择直属和下级员工查看角色。给可管理的员工授予一个候选角色，再撤回。

**验收**　候选列表不包含不可授项。每次成功保存后重新打开，角色列表反映本次变更。

**边界**　缺写权限、目标在管理范围外或受保护时，页面隐藏操作。直接提交也无法改变角色。

[测试用例](backend-test-cases.md) · [人员角色 HTTP](../backend/src/test/java/com/municipal/rbaccore/r30/R30PersonnelRoleMaintenanceHttpTest.java) · [部门名单角色操作](../frontend/render-tests/r30-permission-actions.spec.mjs) · [真实浏览器授撤](../frontend/e2e/r30-structured.spec.mjs)

**函数式验证**　[员工角色授撤](../functional/backend/src/test/java/com/municipal/rbaccore/r30/R30FunctionalPersonnelRolesTest.java)

### R31 保留至少一名具备全部维护能力的管理员

**操作**　准备两名具备完整维护能力的管理员，同时撤销两人各自的关键权限。另让一个等待写锁的管理者在等待期间失权。

**验收**　每次提交后至少有一名已启用、直属公司根节点的有效五级员工，同时具备 RBAC 登录资格及全部 17 项维护能力。逐项核对接口规范中标为 `x-maintenance-member: true` 的操作。

**边界**　拒绝使最后一人失去资格的修改。多人分别拥有部分能力不能满足要求。等待者拿到锁后重新鉴权，失权则拒绝写入。

[测试用例](backend-test-cases.md) · [人员写并发](../backend/src/test/java/com/municipal/rbaccore/r31/R31PersonnelMaintenanceProtectionTest.java) · [角色写并发](../backend/src/test/java/com/municipal/rbaccore/r31/R31RoleMaintenanceProtectionTest.java) · [资源写并发](../backend/src/test/java/com/municipal/rbaccore/r31/R31ResourceContractTest.java) · [真实浏览器](../frontend/e2e/r31-structured.spec.mjs)

**函数式验证**　[维护者保护](../functional/backend/src/test/java/com/municipal/rbaccore/r31/R31FunctionalMaintainerTest.java)

## 6. 外部身份与课程接入

### R32 读取外部应用中的本人身份

**操作**　用应用令牌查询本人，再依次改名、停用角色或使该角色不再适用于本人，每次变更后用原令牌查询。

**验收**　返回当前员工、目标应用、有效角色编码、权限短码及映射。角色改名后编码不变。

**边界**　失效的来源不再出现。其他应用的权限不得混入结果，失去应用准入资格后不能继续读取。

[测试用例](backend-test-cases.md) · [本人身份 HTTP](../backend/src/test/java/com/municipal/rbaccore/r32/R32ExternalIdentityContractTest.java) · [外部身份读取边界](../backend/src/test/java/com/municipal/rbaccore/r32/R32IdentityBoundaryTest.java)

**函数式验证**　[外部身份](../functional/backend/src/test/java/com/municipal/rbaccore/r32/R32FunctionalExternalSubjectTest.java)

### R33 查询外部应用的操作权限

**操作**　先读取本应用已获授权的接口短码集合，再逐个按短码查询。撤销至只剩登录资格后重复查询。

**验收**　集合按升序去重，单个短码的允许结果与集合一致。仅有登录权时集合为空。其他操作标识按本应用登记的规则判断。

**边界**　未知操作返回 404，格式非法返回 400。其他应用相同的路径或同一路径的不同方法不代替当前授权。课程对象权限仍由课程系统检查。

[测试用例](backend-test-cases.md) · [操作标识和鉴权 HTTP](../backend/src/test/java/com/municipal/rbaccore/r33/R33ExternalIdentityContractTest.java) · [操作目录边界](../backend/src/test/java/com/municipal/rbaccore/r33/R33OperationCatalogBoundaryTest.java)

**函数式验证**　[应用鉴权](../functional/backend/src/test/java/com/municipal/rbaccore/r33/R33FunctionalApplicationPermissionTest.java) · [权限映射](../functional/backend/src/test/java/com/municipal/rbaccore/r33/R33FunctionalApplicationViewTest.java)

### R34 查询外部应用的组织与员工目录

**操作**　分别授予部门树、直属员工和单人查询权限。从公司根节点逐级展开到其他分支，按关键词查询直属员工，再按 ID 查人。

**验收**　每层只返回直接下级。员工列表只含指定节点的直属员工。页码从 1 开始，默认每页 20 项，允许 1 至 100 项。无匹配时返回空列表和总数 0。

**边界**　缺少对应权限返回 403。页码为 0、每页超过 100 项或关键词超过 100 字符返回 400。不存在或已删除的部门返回 404。

[测试用例](backend-test-cases.md) · [外部全组织目录 HTTP](../backend/src/test/java/com/municipal/rbaccore/r34/R34ExternalIdentityContractTest.java) · [外部目录读取边界](../backend/src/test/java/com/municipal/rbaccore/r34/R34IdentityBoundaryTest.java)

**函数式验证**　[外部目录](../functional/backend/src/test/java/com/municipal/rbaccore/r34/R34FunctionalExternalDirectoryTest.java)

### R35 首次建立课程身份

**操作**　用本部和分公司子树的员工执行首次接入。人工调整档案后，用相同来源再次执行，再换用冲突来源。

**验收**　本部员工建立教师档案，分公司及其下属员工建立学生档案。符合条件的根节点五级管理员同时具有课程管理员和教师身份。

**边界**　接入回执匹配时保留人工调整，来源冲突时拒绝覆盖。分别核对 RBAC 和课程库的写入结果。

[测试用例](backend-test-cases.md) · [课程首次接入](../scripts/tests/test_r35_course_initialization.py)

### R36 凭课程登录资格进入教师端或学生端

**操作**　通过普通角色只授予课程登录权限，不授予名为教师或学生的角色。分别用有对应课程档案的工号或学号进入两端。

**验收**　凭据正确且课程档案匹配时可进入对应端。有两种档案时两端都可进入。教师端按全局授权码加载操作权限。

**边界**　入口缺少对应档案时课程系统返回 404。只有档案而没有有效课程登录资格时也不能进入。登录成功不自动获得课程对象权限。

[测试用例](backend-test-cases.md) · [RBAC 应用准入 HTTP](../backend/src/test/java/com/municipal/rbaccore/r36/R36ExternalIdentityContractTest.java) · [课程 HTTP](../scripts/r36_course_login_probe.py) · [夹具](../scripts/tests/test_r36_course_integration_fixture.py) · [源码导出](../scripts/tests/test_r36_prepare_course_source.py) · [课程浏览器](../scripts/verify_course_browser.mjs) · [RBAC 渲染](../frontend/render-tests/r36-application-login.spec.mjs)

**函数式验证**　[课程准入](../functional/backend/src/test/java/com/municipal/rbaccore/r36/R36FunctionalCourseAdmissionTest.java)

## 7. 审计日志

### R37 按请求核对鉴权日志

**操作**　分别发起成功登录、未认证访问、鉴权通过后业务失败和外部权限查询。按每次响应的请求编号查找日志。

**验收**　每次鉴权只记录一条对应事件，能核对应用、判定、原因和 HTTP 状态。

**边界**　业务执行失败时保留鉴权通过的判定，另记实际业务响应状态，不重复记录为鉴权失败。

[测试用例](backend-test-cases.md) · [审计写入 HTTP](../backend/src/test/java/com/municipal/rbaccore/r37/R37AuditRecordingHttpTest.java) · [外部身份审计 HTTP](../backend/src/test/java/com/municipal/rbaccore/r37/R37ExternalIdentityContractTest.java) · [审计判定与业务状态](../backend/src/test/java/com/municipal/rbaccore/r37/R37ManagedAuditTest.java) · [前端单元](../frontend/tests/r37-log-result.test.mjs)

**函数式验证**　[鉴权日志](../functional/backend/src/test/java/com/municipal/rbaccore/r37/R37FunctionalAuthorizationAuditTest.java)

### R38 限制日志读取并保护敏感信息

**操作**　分别用有日志权限的根节点管理员、无权账号和局部管理者查询，比较查询结果和 MongoDB 原始记录。

**验收**　只有具备相应权限和根节点资格的账号可读。日志及查询响应均不含密码、令牌、登录时输入的手机号或原始查询串。

**边界**　模拟审计写入失败，核对原业务仍按自身结果提交或回滚，鉴权判定不变。

[测试用例](backend-test-cases.md) · [日志读取门禁 HTTP](../backend/src/test/java/com/municipal/rbaccore/r38/R38AuditVisibilityHttpTest.java) · [可信来源 IP](../backend/src/test/java/com/municipal/rbaccore/infrastructure/web/R38ClientIpTest.java) · [日志写故障脱敏](../backend/src/test/java/com/municipal/rbaccore/r38/R38AuditWriterBoundaryTest.java) · [前端单元](../frontend/tests/r38-audit.test.mjs)

**函数式验证**　[日志可见性](../functional/backend/src/test/java/com/municipal/rbaccore/r38/R38FunctionalAuditVisibilityTest.java)

### R39 筛选审计日志并查看详情

**操作**　按用户、应用、事件、判定及时间筛选。读取第一页后写入新日志，再请求后续页并打开详情。

**验收**　按 ID 倒序显示，默认返回 100 项，继续翻页时总数不变。日志菜单包含详情查看权，旧目录按实际映射鉴权。

**边界**　每页 1 至 500 项有效，0 或 501 被拒。不存在的日志返回 404。存储失联时已授权查询返回 503。

[测试用例](backend-test-cases.md) · [日志筛选与快照 HTTP](../backend/src/test/java/com/municipal/rbaccore/r39/R39AuditSearchHttpTest.java) · [游标边界](../backend/src/test/java/com/municipal/rbaccore/r39/R39AuditCursorBoundaryTest.java) · [不完整恢复](../backend/src/test/java/com/municipal/rbaccore/r39/R39AuditStoreRecoveryTest.java) · [前端单元](../frontend/tests/r39-audit.test.mjs) · [真实浏览器](../frontend/e2e/r39-structured.spec.mjs)

**函数式验证**　[登录记录](../functional/backend/src/test/java/com/municipal/rbaccore/r39/R39FunctionalLoginHistoryTest.java)

## 8. 初始化与数据保护

### R40 阻止误初始化并保留原始资料

**操作**　用完整和缺表的数据库分别启动服务，再以缺少凭据、未隔离或允许自动建表的配置运行初始化。

**验收**　合法启动仅校验既有表结构。处理前后核对原工作簿摘要与课程工程的固定提交，原件不变。

**边界**　缺表时启动失败，不能自动建表。非法初始化在写入之前结束，输出不含密码。

[测试用例](backend-test-cases.md) · [运行配置与专库守卫](../backend/src/test/java/com/municipal/rbaccore/r40/R40RuntimeDatabaseBoundaryTest.java) · [导入库守卫](../backend/src/test/java/com/municipal/rbaccore/r40/R40ImportDatabaseBoundaryTest.java) · [验收环境](../backend/scripts/tests/test_r40_accept_runtime.py) · [前端单元](../frontend/tests/r40-prototype.test.mjs)

**函数式验证**　[初始化命令](../functional/backend/src/test/java/com/municipal/rbaccore/r40/R40FunctionalRuntimeCommandBoundaryTest.java)

### R41 从工作簿导入组织和员工

**操作**　在空库中导入指定的三份工作簿，核对来源、组织层级、人员数量和初始密码。

**验收**　111 条组织来源映射到 110 个有效节点。10,000 名员工和一名独立管理员均已启用，三份来源都可追溯。

**边界**　相同初始密码使用独立的 BCrypt 盐，保存的摘要不同。输入不合法时检查导入失败且不留下部分数据。

[测试用例](backend-test-cases.md) · [真实 MySQL 导入](../backend/src/test/java/com/municipal/rbaccore/r41/R41ImportJpaContractTest.java) · [来源数据规划](../backend/src/test/java/com/municipal/rbaccore/r41/R41WorkbookImportPlannerTest.java)

**函数式验证**　[导入前检查](../functional/backend/src/test/java/com/municipal/rbaccore/r41/R41FunctionalImportReadBoundaryTest.java)

### R42 首次授权并安全重跑

**操作**　依次执行预检、首次授权、人工修改和同来源重跑。分别在写入角色关系和回执时模拟失败。

**验收**　预检不写数据。首次成功时五个内置角色、授予关系与回执同时提交。重跑保留已修改的账号状态、密码、角色和部门。

**边界**　任一写入失败时整批授权回滚，原有账号仍保留，不产生成功回执。

[测试用例](backend-test-cases.md) · [首次初始化与重跑 HTTP](../backend/src/test/java/com/municipal/rbaccore/r42/R42BootstrapAuthorizationHttpTest.java) · [首次授权边界](../backend/src/test/java/com/municipal/rbaccore/r42/R42InitializationPolicyBoundaryTest.java) · [离线入口](../backend/src/test/java/com/municipal/rbaccore/r42/R42BootstrapCommandTest.java)

**函数式验证**　[初始角色](../functional/backend/src/test/java/com/municipal/rbaccore/r42/R42FunctionalInitialRoleRulesTest.java) · [来源摘要](../functional/backend/src/test/java/com/municipal/rbaccore/r42/R42FunctionalPlannerProviderFailureTest.java)

### R43 保护员工资料及授权关系

**操作**　对导入和新增的员工检查库内数据，执行登录和姓名查询。分别改动库内员工数据、员工与角色关系、角色与权限关系，不更新签名。

**验收**　密码存为 BCrypt 摘要，姓名、手机号及受保护来源字段使用带认证的 AES 加密。合法登录与姓名查询成功，三类数据的 HMAC 签名校验通过。

**边界**　篡改后拒绝相关操作并记录审计。正常变更时签名同步更新，授权冲突回滚时数据和签名同时恢复。

[测试用例](backend-test-cases.md) · [数据库与索引](../backend/src/test/java/com/municipal/rbaccore/r43/R43PersonnelProtectionTest.java) · [签名校验](../backend/src/test/java/com/municipal/rbaccore/r43/R43FactIntegrityTest.java) · [来源保护](../backend/src/test/java/com/municipal/rbaccore/r43/R43SourceProtectionTest.java) · [密钥配置](../backend/src/test/java/com/municipal/rbaccore/r43/R43ProtectionConfigurationTest.java) · [真实 HTTP](../backend/src/test/java/com/municipal/rbaccore/r43/R43ProtectedHttpTest.java) · [缓存保护](../backend/src/test/java/com/municipal/rbaccore/r43/R43ProtectedCacheTest.java) · [关联写入 HTTP](../backend/src/test/java/com/municipal/rbaccore/r43/R43RoleMembershipHttpTest.java) · [部署密钥](../backend/scripts/tests/test_r43_swarm_protection.py)

**函数式验证**　[关系签名](../functional/backend/src/test/java/com/municipal/rbaccore/r43/R43FunctionalMembershipIntegrityTest.java)

## 9. 实现边界、事务与性能

### R44 选择后端实现并隔离函数式构建

**操作**　依次以 structured、ddd 和 fullpower 启动主工程的服务、导入和首次授权入口。单独构建并启动函数式工程，核对两个 JAR 和路由。

**验收**　主工程每次只装配一种实现，共用控制器。DDD 通过领域仓储读写，FullPower 聚合自行取得业务事实并改变状态。独立函数式工程使用 MVC 路由。两工程遵守相同的 58 项 HTTP 契约、SQL 和 Vue 接口。

**边界**　主工程不打包函数式实现，函数式包不含主工程三种业务实现。不支持的策略值在连接数据库前被拒绝。

[测试用例](backend-test-cases.md) · [策略装配](../backend/src/test/java/com/municipal/rbaccore/r44/R44BackendStrategyTest.java) · [分层依赖](../backend/src/test/java/com/municipal/rbaccore/r44/R44ArchitectureDependencyTest.java) · [双格式 OpenAPI](../backend/src/test/java/com/municipal/rbaccore/r44/R44OpenApiSourceContractTest.java) · [策略目录](../backend/src/test/java/com/municipal/rbaccore/config/R44StrategyCatalogTest.java)

**函数式验证**　[依赖隔离](../functional/backend/src/test/java/com/municipal/rbaccore/r44/R44FunctionalBoundaryTest.java) · [路由契约](../functional/backend/src/test/java/com/municipal/rbaccore/r44/R44FunctionalRoutesTest.java) · [双包隔离](../functional/tests/test_r44_distribution.py) · [独立 Stack](../functional/tests/test_r44_stack.py)

### R45 验证跨仓储回滚和对象映射

**操作**　一次写入涉及多个仓储。分别触发唯一键冲突及等待锁时失权。另用不同的字段值检查 CloneFactory 0.0.2 的生成代码与映射结果。

**验收**　映射后的各构造参数与来源逐项相符，不可变对象的调用方使用返回的新对象。正常事务中各仓储的修改一同生效。

**边界**　唯一键冲突返回 409，所有相关写入回滚。获得锁后发现失权时拒绝写入。

[测试用例](backend-test-cases.md) · [MySQL 写入与回滚](../backend/src/test/java/com/municipal/rbaccore/r45/R45JpaTransactionBoundaryTest.java) · [锁与写入协议](../backend/src/test/java/com/municipal/rbaccore/r45/R45WriteProtocolBoundaryTest.java) · [CloneFactory 映射](../backend/src/test/java/com/municipal/rbaccore/r45/R45CloneFactoryMappingTest.java)

**函数式验证**　[写入冲突](../functional/backend/src/test/java/com/municipal/rbaccore/r45/R45FunctionalWriteConflictTest.java)

### R46 缓存本人信息并在撤权后立即生效

**操作**　以相同请求量分别读取冷、暖缓存中的管理端身份、本人权限与外部身份。用另一实例撤权、停用应用或回滚写入，再模拟 Redis 失联。

**验收**　缓存按版本与员工隔离，外部身份另按应用隔离。命中前重新检查准入。版本与授权取自同一数据库快照，修改一同提交或回滚。撤权提交后，原令牌的下一次请求按新权限判断。

**边界**　并发的旧请求不能把旧权限写入新版本。Redis 不可用时改读数据库，旧键到期清除。

[测试用例](backend-test-cases.md) · [有效权限缓存 HTTP](../backend/src/test/java/com/municipal/rbaccore/r46/R46EffectivePermissionCacheHttpTest.java) · [应用身份缓存 HTTP](../backend/src/test/java/com/municipal/rbaccore/r46/R46ApplicationIdentityCacheHttpTest.java) · [Redis 故障回退](../backend/src/test/java/com/municipal/rbaccore/r46/R46CacheRedisUnavailableHttpTest.java) · [冷暖基线](../backend/src/test/java/com/municipal/rbaccore/r46/R46CacheBaselineHttpTest.java) · [业务调用量抽样](../frontend/e2e/r46-cache-workload.spec.mjs) · [Swarm 缓存配置](../backend/scripts/tests/test_r46_swarm_cache.py)

**函数式验证**　[退出与缓存](../functional/backend/src/test/java/com/municipal/rbaccore/r46/R46FunctionalSessionCacheTest.java)

### R47 用 FullPower 响应式接口查询本人

**操作**　使用相同数据分别通过 MVC 和 WebFlux 查询管理端和外部应用的本人身份。命中缓存后撤权，再模拟数据库超时和客户端取消请求。

**验收**　两端本人查询结果分别与 MVC 一致，缓存命中前仍检查准入，撤权在下一次请求生效。其他接口的分页与响应不变。

**边界**　超时返回 500 和 INTERNAL_ERROR。取消请求会传递至 R2DBC 事务，解除锁后连接归还，再次查询成功。

[测试用例](backend-test-cases.md) · [真实 HTTP 和专库](../backend/src/test/java/com/municipal/rbaccore/r47/R47ReactiveIdentityHttpTest.java) · [等量负载复跑](../backend/scripts/compare-reactive-identity.py)

**函数式验证**　[仅共用日志切面](../functional/backend/src/test/java/com/municipal/rbaccore/r47/R47FunctionalSharedLoggingTest.java)

## 业务边界与来源

总公司可下设分公司、部门或项目。分公司下设部门或项目，部门下设项目。项目没有下级。部门名称去除首尾空白后为 1 至 100 个字符，同一上级下不可重名。

组织与人员导入以原工作簿为准。独立导入与首次授权见[初始化](initialization.md)。课程协议按老师提供的课程工程 `64ef8e8` 及接口文档核对，详见[课程接入](course-integration.md)。字段、错误码与分页上限见[业务契约](api-contract.md)及 [OpenAPI](../api/openapi.yaml)。

[原始资料与课堂纪要索引](https://github.com/minxuanbo/ooad-course-project/blob/5734a49abd37d2c4e5aff021749ccdf01629c4af/docs/requirements/sources.md)
