# 统一权限管理系统 · 需求规格说明书

## 范围与使用者

员工用一个账号登录获准使用的应用。管理者在授权范围内维护组织、人员及角色。应用管理员登记应用、菜单和 API。审计人员按权限查询事件。管理员也是员工，能否操作由有效角色、组织位置和具体权限共同决定。

RBAC 管应用准入和全局操作权限。教师、学生档案和课程对象权限属于课程系统。工作台和我的权限只读本人数据。人员列表、部门树等业务查询获权后可读全公司，管理写入仍检查任职部门、级别和目标保护。

## 如何验收

先准备“操作”中指定的账号和数据，再逐项核对“验收”和“边界”。一次只改变一个条件。写入失败后重新查询原记录，撤权后使用原令牌再次请求。每张表的“测试用例”打开[完整用例](backend-test-cases.md)。中列列出主工程或共用的测试，右列列出独立函数式工程的专项测试。点击测试名称可直接查看源码。

- 公司根节点指系统确认的总公司节点。员工所在部门及其下级构成通常的管理范围。
- 有效权限来自当前适用且启用的角色及其有效父链。配置约束还要检查停用项，具体见 R25。
- 主工程提供结构化（Structured）、领域驱动（DDD）和满血模型（FullPower）三种实现。[函数式后端](../functional/docs/requirements.md)独立构建。四种实现共用适用的业务要求，R41 的响应式接口仅适用于满血模型。

R01 至 R34 按员工、管理者和接入应用的业务目标编排。R35 至 R41 说明初始化、数据保护及技术验收条件。不同入口、成功与失败、边界值都在对应需求下验收。测试文件沿用需求编号，文件名后半部分区分场景。

| 主题 | 需求编号 |
| --- | --- |
| [1. 登录、会话与撤权](#1-登录会话与撤权) | R01 至 R05 |
| [2. 工作台、导航与个人权限](#2-工作台导航与个人权限) | R06 至 R08 |
| [3. 组织与人员](#3-组织与人员) | R09 至 R15 |
| [4. 应用、接口与权限目录](#4-应用接口与权限目录) | R16 至 R20 |
| [5. 角色配置与授权](#5-角色配置与授权) | R21 至 R27 |
| [6. 外部身份与课程接入](#6-外部身份与课程接入) | R28 至 R32 |
| [7. 审计日志](#7-审计日志) | R33 至 R34 |
| [8. 初始化与数据保护](#8-初始化与数据保护) | R35 至 R37 |
| [9. 实现边界、事务与性能](#9-实现边界事务与性能) | R38 至 R41 |

## 1. 登录、会话与撤权

### R01 使用工号或手机号登录

**操作**　员工在管理端或已启用的外部应用输入工号或已登记的手机号和密码。分别提交正确凭据、错误凭据和不完整的表单。

**验收**　凭据正确且通过 R02 的准入检查时，返回 200 和本次会话的令牌。用工号和手机号分别登录同一账号，令牌不同，查询到的员工 ID 相同。标识保留前导零。同一人的工号和手机号相同仍可登录，未登记手机号时可用工号。

**边界**　缺少必填项、账号全为空白、账号超过 100 个字符或密码超过 200 个字符时返回 400。账号不存在、密码错误、账号停用或同一标识匹配多人时统一返回 401 和 `LOGIN_FAILED`。登录失败不签发令牌，不透露账号是否存在，每次只记录一条拒绝事件。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 登录成功与标识匹配 | [工号和手机号 HTTP](../backend/src/test/java/com/municipal/rbaccore/r01/R01ManagementLoginHttpTest.java) · [登录页面](../frontend/render-tests/r01-login-render.spec.mjs) | [登录成功](../functional/backend/src/test/java/com/municipal/rbaccore/r01/R01FunctionalManagementLoginTest.java) |
| 登录失败与输入校验 | [管理登录拒绝 HTTP](../backend/src/test/java/com/municipal/rbaccore/r01/R01ManagementLoginRejectionHttpTest.java) · [外部登录拒绝 HTTP](../backend/src/test/java/com/municipal/rbaccore/r01/R01ExternalLoginRejectionContractTest.java) · [BCrypt 输入边界](../backend/src/test/java/com/municipal/rbaccore/r01/R01PasswordHashingBoundaryTest.java) · [真实浏览器](../frontend/e2e/r01-login-retry.spec.mjs) | [登录拒绝](../functional/backend/src/test/java/com/municipal/rbaccore/r01/R01FunctionalRejectedCredentialsTest.java) |

### R02 核对目标应用的登录资格

**操作**　同一员工先只获得 RBAC 登录资格，再通过一个普通角色取得指定外部应用的登录资格。分别登录 RBAC 和该应用。

**验收**　仅有 RBAC 登录资格时可进入工作台，调用未授权的业务接口返回 403。外部应用已启用、员工凭据正确且拥有该应用的有效登录资格时，才签发该应用的令牌。

**边界**　其他应用的登录资格不能替代目标应用的授权。对于没有登记登录项的历史应用，员工至少要拥有该应用的一项有效权限。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 管理端与外部应用分别准入 | [管理准入 HTTP](../backend/src/test/java/com/municipal/rbaccore/r02/R02ManagementAdmissionHttpTest.java) · [外部应用准入 HTTP](../backend/src/test/java/com/municipal/rbaccore/r02/R02ExternalIdentityContractTest.java) · [页面渲染](../frontend/render-tests/r02-applications.spec.mjs) | [应用入口](../functional/backend/src/test/java/com/municipal/rbaccore/r02/R02FunctionalApplicationRouteTest.java) |

### R03 验证会话并退出登录

**操作**　同一员工建立两个会话，分别用 Bearer 令牌查询本人，再从账号菜单退出其中一个会话。

**验收**　退出前两个会话都能查询。退出后再次使用原令牌返回 401，另一个会话仍返回 200。

**边界**　过期、伪造、签发者或受众不符的令牌返回 401。管理端和外部应用的令牌不能互换使用。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 多会话并存与单次退出 | [退出 HTTP](../backend/src/test/java/com/municipal/rbaccore/r03/R03ManagementSessionHttpTest.java) · [JWT 校验](../backend/src/test/java/com/municipal/rbaccore/r03/R03JwtCodecTest.java) · [会话存储](../backend/src/test/java/com/municipal/rbaccore/r03/R03JwtIdentityStoreTest.java) · [页面渲染](../frontend/render-tests/r03-login-render.spec.mjs) · [真实浏览器](../frontend/e2e/r03-logout.spec.mjs) | [单会话退出](../functional/backend/src/test/java/com/municipal/rbaccore/r03/R03FunctionalSingleLogoutTest.java) |

### R04 修改本人密码

**操作**　已登录员工在账号菜单输入旧密码、新密码和确认密码。同时保留本人的另一个管理端会话、一个外部应用会话和另一名员工的会话。

**验收**　旧密码正确、两次输入的新密码一致且与旧密码不同时，保存成功并返回登录页。旧密码和本人原有令牌全部失效，新密码可登录，另一员工的会话不受影响。

**边界**　新密码不能为空或全为空白，按 UTF-8 编码最多 72 字节。分别测试 72 和 73 字节、旧密码错误、两次输入不同及复用旧密码。拒绝后原密码与会话仍有效。取消后重新打开，三个输入框为空。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 密码校验与旧会话失效 | [改密 HTTP 和事务](../backend/src/test/java/com/municipal/rbaccore/r04/R04ChangePasswordHttpTest.java) · [账号菜单和弹窗](../frontend/render-tests/r04-account.spec.mjs) | [改密确认](../functional/backend/src/test/java/com/municipal/rbaccore/r04/R04FunctionalPasswordConfirmationTest.java) |

### R05 在下一次请求中执行最新授权

**操作**　让一名员工通过两个角色获得同一操作权限。保持令牌不变，依次撤销两条授权，每次提交后重复请求。

**验收**　撤销第一条后仍可操作。撤销最后一条后，下一次请求被拒绝。若撤权事务回滚，原权限继续生效。

**边界**　分别停用账号、权限、接口或应用。在没有其他有效授权的情况下，旧令牌不能继续执行该操作。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 逐次撤权后用原令牌重试 | [管理授权重判 HTTP](../backend/src/test/java/com/municipal/rbaccore/r05/R05ManagementAuthorizationHttpTest.java) · [外部授权重判 HTTP](../backend/src/test/java/com/municipal/rbaccore/r05/R05ExternalIdentityContractTest.java) · [授权数据装载](../backend/src/test/java/com/municipal/rbaccore/r05/R05AuthorizationLoadingTest.java) · [写入回滚与原令牌](../backend/src/test/java/com/municipal/rbaccore/r05/R05ResourceContractTest.java) · [真实浏览器](../frontend/e2e/r05-authorization-refresh.spec.mjs) | [管理准入](../functional/backend/src/test/java/com/municipal/rbaccore/r05/R05FunctionalManagementRouteTest.java) |

## 2. 工作台、导航与个人权限

### R06 查看个人工作台并进入应用

**操作**　员工先只获得 RBAC 登录资格，再获得多个外部应用的登录资格。按应用名称或编码搜索、翻页，分别查看已配置地址和未配置地址的应用。

**验收**　工作台只展示本人资料、可登录应用、最近使用的五个不同应用和上次管理登录摘要。应用默认每页 6 项。外部应用已配置地址时可在新标签页打开，链接不携带令牌。

**边界**　未配置地址时提示暂未配置入口。停用应用或撤回登录资格后，该应用从列表和最近使用中消失。日志查询失败时仍可查看有权访问的应用。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 应用筛选、分页与跳转 | [工作台 HTTP](../backend/src/test/java/com/municipal/rbaccore/r06/R06WorkbenchHttpTest.java) · [工作台单元](../frontend/tests/r06-workspaces.test.mjs) · [工作台渲染](../frontend/render-tests/r06-workbench.spec.mjs) | [个人工作台](../functional/backend/src/test/java/com/municipal/rbaccore/r06/R06FunctionalPersonalWorkbenchTest.java) |

### R07 按权限显示菜单和操作入口

**操作**　用有权和无权的账号分别访问同一页面。再撤销已登录员工的权限，刷新页面。

**验收**　有权的员工可以看到相应菜单和可执行的操作。加载期间、查询结果为空或请求失败时，页面分别显示进度、空结果或错误提示。

**边界**　刷新后不再显示已失去权限的入口。无权或目标受保护时隐藏操作按钮，直接访问受限页面也无法取得数据。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 授权前后菜单和按钮的可见性 | [入口和操作页面](../frontend/render-tests/r07-permission-actions.spec.mjs) · [应用只读配置](../frontend/render-tests/r07-application-configuration.spec.mjs) · [导航决策](../frontend/tests/r07-navigation.test.mjs) · [类型契约](../frontend/tests/r07-http-contract.types.ts) · [真实浏览器](../frontend/e2e/r07-navigation-and-retry.spec.mjs) | [菜单可见性](../functional/backend/src/test/java/com/municipal/rbaccore/r07/R07FunctionalNavigationTest.java) |

### R08 查看本人或其他员工的有效权限

**操作**　员工从侧栏底部的个人中心打开“我的权限”。管理员从人员列表查看其他部门员工的有效权限，再撤销该项查看权限后重试。

**验收**　登录即可查看本人的角色和权限。获得独立查看权限后，可查看全公司任一员工的有效权限。权限按应用分别去重，保留角色来源和启停状态。直接来源显示角色名，继承来源在同一标签中显示授予角色和父角色。

**边界**　未获该项权限时，人员列表隐藏查看按钮，直接请求返回 403。不同应用的同名权限分开显示。空结果、停用和加载失败有不同提示。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 本人查询与跨部门查看 | [有效权限 HTTP](../backend/src/test/java/com/municipal/rbaccore/r08/R08EffectivePermissionHttpTest.java) · [本人及人员权限渲染](../frontend/render-tests/r08-effective-permissions.spec.mjs) · [真实浏览器](../frontend/e2e/r08-employee-permissions.spec.mjs) | [权限来源](../functional/backend/src/test/java/com/municipal/rbaccore/r08/R08FunctionalPermissionProjectionBoundaryTest.java) |

## 3. 组织与人员

### R09 查询部门和员工

**操作**　有相应读取权限的员工可浏览全公司的部门树和人员列表，按姓名、工号、状态、角色和部门组合筛选。选择部门时可只查直属员工，也可包含下级。

**验收**　列表只显示满足全部条件的员工，并显示已登记的完整手机号。筛选结果包含初始化管理员时，先将其排在首位，再按 R10 分页。其余员工按 ID 升序排列，跨页不重复、不遗漏。

**边界**　无对应读取权限时不能取得数据。指定不存在或已删除的部门时返回 404。筛选已排除管理员时不额外补入。缺少初始化来源记录时全部按 ID 升序，不凭工号判断管理员身份。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 部门目录与人员筛选 | [人员目录和组合筛选 HTTP](../backend/src/test/java/com/municipal/rbaccore/r09/R09PersonnelDirectoryHttpTest.java) · [部门目录 HTTP](../backend/src/test/java/com/municipal/rbaccore/r09/R09OrganizationDirectoryHttpTest.java) · [人员列表](../frontend/tests/r09-member-list.test.mjs) | [全公司目录](../functional/backend/src/test/java/com/municipal/rbaccore/r09/R09FunctionalCompanyDirectoryTest.java) · [组织树与人数](../functional/backend/src/test/java/com/municipal/rbaccore/r09/R09FunctionalDepartmentTreeTest.java) |
| 管理员排序与分页 | [管理员排序 HTTP](../backend/src/test/java/com/municipal/rbaccore/r09/R09InitialAdministratorOrderingHttpTest.java) | [分页排序](../functional/backend/src/test/java/com/municipal/rbaccore/r09/R09FunctionalPersonnelCountOrderTest.java) |

### R10 筛选管理列表并分页查看

**操作**　分别筛选人员、角色、可授角色、接口和应用列表。用相同条件查询第一页、末页和末页之后的一页。

**验收**　管理列表从第 0 页开始，默认每页 20 项，每页可选 1 至 100 项。先筛选再分页，总数等于符合条件的记录数。超过末页时列表为空，总数不变。

**边界**　页码为负数、每页为 0 或 101 项、参数不是整数时返回 400。工作台、外部目录和日志各有分页规则，分别见 R06、R30 和 R34。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 首页、末页与越界空页 | [五个入口的分页等价类](../backend/src/test/java/com/municipal/rbaccore/r10/R10ManagementPaginationContractTest.java) · [候选分页](../backend/src/test/java/com/municipal/rbaccore/r10/R10AssignableRolesPaginationHttpTest.java) · [角色分页快照](../backend/src/test/java/com/municipal/rbaccore/r10/R10RolePaginationHttpTest.java) · [前端单元](../frontend/tests/r10-resource-workspace.test.mjs) | [空页计数](../functional/backend/src/test/java/com/municipal/rbaccore/r10/R10FunctionalEmptyPageTest.java) |

### R11 按管理范围和人员级别限制写入

**操作**　让有全公司读取权的部门管理者依次选择下级、其他分支的员工、本人、同级和上级。对照页面按钮和接口响应。

**验收**　管理者有相应写权限、目标位于本人管理范围内且不受保护时，修改才能保存。能看到员工资料不代表能修改。

**边界**　普通管理者不能修改本人、同级、上级或范围外的员工。页面隐藏对应按钮，服务端拒绝写入。管理员之间的操作仍须满足 R27。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 跨部门写入与人员级别限制 | [人员写入保护 HTTP](../backend/src/test/java/com/municipal/rbaccore/r11/R11ProtectedPersonnelWritesHttpTest.java) · [人员写入标记 HTTP](../backend/src/test/java/com/municipal/rbaccore/r11/R11PersonnelWriteFlagsHttpTest.java) · [DDD 部门标记](../backend/src/test/java/com/municipal/rbaccore/r11/R11DddDepartmentWriteFlagsTest.java) · [Structured 部门标记](../backend/src/test/java/com/municipal/rbaccore/r11/R11StructuredDepartmentWriteFlagsTest.java) · [部门标记刷新](../frontend/tests/r11-department-workspace.test.mjs) · [越界写入浏览器](../frontend/e2e/r11-management-scope.spec.mjs) · [页面渲染](../frontend/render-tests/r11-permission-actions.spec.mjs) | [部门操作](../functional/backend/src/test/java/com/municipal/rbaccore/r11/R11FunctionalDepartmentAccessTest.java) · [同级保护](../functional/backend/src/test/java/com/municipal/rbaccore/r11/R11FunctionalPeerProtectionTest.java) |

### R12 新增、改名和删除部门

**操作**　管理者在可管理的节点下新增部门，为下级部门改名，再删除没有员工和下级的部门。

**验收**　保存后重新打开部门树，可以看到对应变更。删除空部门时同步移除它的可用角色关系。部门名称去除首尾空白后为 1 至 100 个字符，同一上级下不能重名。

**边界**　名称为空或过长、同级重名、层级类型不合法或部门非空时，操作失败，原树不变。部门管理者不能改名或删除自己的任职部门。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 新增、改名与删除空部门 | [部门维护 HTTP](../backend/src/test/java/com/municipal/rbaccore/r12/R12DepartmentMaintenanceHttpTest.java) · [部门领域规则](../backend/src/test/java/com/municipal/rbaccore/r12/R12DepartmentDomainPolicyTest.java) · [前端单元](../frontend/tests/r12-department-workspace.test.mjs) · [真实浏览器](../frontend/e2e/r12-department-maintenance.spec.mjs) | [部门校验](../functional/backend/src/test/java/com/municipal/rbaccore/r12/R12FunctionalDepartmentPreflightTest.java) · [节点改名](../functional/backend/src/test/java/com/municipal/rbaccore/r12/R12FunctionalRenameTest.java) · [组织根节点](../functional/backend/src/test/java/com/municipal/rbaccore/r12/R12FunctionalTrustedRootTest.java) · [节点操作资格](../functional/backend/src/test/java/com/municipal/rbaccore/r12/R12FunctionalNodeActionsTest.java) |

### R13 新增员工

**操作**　管理者可以在“人员管理”中逐个录入员工，也可以上传 Excel 文件一次新增多名员工。两种方式分别授权。工号、姓名和所属部门必填，手机号和岗位可选。

**验收**　提交时重新检查权限、所属部门和登录标识。保存成功后可在人员列表查到新员工。每个账号单独保存密码摘要，创建时没有角色，也不会自动生成课程档案。

**边界**　工号和姓名去除首尾空白后各为 1 至 100 个字符，密码最多 72 个 UTF-8 字节。工号、手机号不能与其他账号的登录标识重复。越权或输入无效时拒绝创建，响应和日志不泄露密码及手机号。

模板的部门下拉框列出下载时有权管理的部门，用完整路径和编号区分同名部门。部门发生变化后，应重新下载模板。确认导入时系统按最新的部门和管理范围重新校验。

| 新增方式 | 如何填写 | 如何处理失败 |
| --- | --- | --- |
| 单人新增 | 填写员工资料和初始密码。账号创建成功后可继续分配角色，也可跳过。 | 分配角色单独鉴权。分配失败时保留已创建的账号，可稍后重试。 |
| 批量新增 | 下载并填写 .xlsx 模板，每批 1 至 500 人，文件不超过 2 MiB。预检通过后设置统一初始密码并确认。 | 预检只报告错误行和原因，不创建账号。确认时重新核对权限、部门和登录标识。权限已撤销、部门已删除或任一行写入失败时，整批不导入。 |

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 单人新增 | [新增员工 HTTP](../backend/src/test/java/com/municipal/rbaccore/r13/R13PersonnelCreateHttpTest.java) · [新增员工渲染](../frontend/render-tests/r13-create-user.spec.mjs) · [真实浏览器](../frontend/e2e/r13-create-user.spec.mjs) | [新增校验](../functional/backend/src/test/java/com/municipal/rbaccore/r13/R13FunctionalCreateIdentifiersTest.java) · [登录标识核验顺序](../functional/backend/src/test/java/com/municipal/rbaccore/r13/R13FunctionalIdentifiersTest.java) |
| Excel 批量新增 | [表格边界](../backend/src/test/java/com/municipal/rbaccore/infrastructure/excel/R13EmployeeWorkbookTest.java) · [上传校验](../backend/src/test/java/com/municipal/rbaccore/api/user/R13EmployeeUploadContractTest.java) · [DDD 批次校验](../backend/src/test/java/com/municipal/rbaccore/r13/R13DddEmployeeBatchTest.java) · [FullPower 批次登记](../backend/src/test/java/com/municipal/rbaccore/r13/R13FullPowerEmployeeBatchTest.java) · [HTTP 契约](../backend/src/test/java/com/municipal/rbaccore/r13/R13EmployeeImportHttpTest.java) · [真实浏览器](../frontend/e2e/r13-user-import.spec.mjs) · [页面交互](../frontend/render-tests/r13-user-import.spec.mjs) | [表格预检快照](../functional/backend/src/test/java/com/municipal/rbaccore/r13/R13FunctionalEmployeeImportDecisionTest.java) |

### R14 编辑员工资料

**操作**　打开可管理员工的“编辑”窗口，核对工号、姓名、手机号和岗位。修改姓名、手机号或岗位，分别取消和保存。

**验收**　工号只读。保存时去除首尾空白，姓名为 1 至 100 个字符，手机号最多 32 个字符，岗位最多 191 个字符。手机号和岗位可清空。成功返回 204，按原筛选条件刷新。更换手机号后可用新号码登录，原号码不再作为该员工的手机号生效。

**边界**　取消或校验失败时保留原资料。登录标识与其他账号冲突时返回 409。无编辑权限或目标受保护时隐藏按钮。越权提交或取得写锁后已失权时返回 403。编辑不改变工号、密码、角色、部门和账号状态。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 资料保存、取消与手机号冲突 | [编辑资料 HTTP](../backend/src/test/java/com/municipal/rbaccore/r14/R14PersonnelProfileHttpTest.java) · [实体边界](../backend/src/test/java/com/municipal/rbaccore/r14/R14PersonnelProfileBoundaryTest.java) · [编辑弹窗](../frontend/render-tests/r14-edit-user.spec.mjs) | [手机号唯一性](../functional/backend/src/test/java/com/municipal/rbaccore/r14/R14FunctionalPhoneOwnershipTest.java) |

### R15 停用或调动员工

**操作**　管理者停用一名下级员工的账号。再将另一名员工调往其他部门，对比调动前后的角色。

**验收**　停用后，原会话的下一次请求被拒绝。调动员工时，只保留在原部门和新部门都适用的部门角色。调回原部门不会自动恢复已撤销的角色。

**边界**　原部门或目标部门超出管理范围时，调动失败，任职部门和已授角色不变。人员管理只提供停用操作，不删除员工。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 账号停用与跨部门调动 | [停用与调动 HTTP](../backend/src/test/java/com/municipal/rbaccore/r15/R15PersonnelStatusAndTransferHttpTest.java) · [部门角色归属 HTTP](../backend/src/test/java/com/municipal/rbaccore/r15/R15RoleTransferCleanupHttpTest.java) · [调动聚合](../backend/src/test/java/com/municipal/rbaccore/r15/R15PersonnelTransferAggregateTest.java) · [调动目标选项](../frontend/render-tests/r15-permission-actions.spec.mjs) · [真实浏览器](../frontend/e2e/r15-employee-transfer-and-disable.spec.mjs) | [调动预检](../functional/backend/src/test/java/com/municipal/rbaccore/r15/R15FunctionalTransferGateTest.java) · [跨部门撤回计划](../functional/backend/src/test/java/com/municipal/rbaccore/r15/R15FunctionalTransferTest.java) |

## 4. 应用、接口与权限目录

### R16 管理应用登记

**操作**　直属公司根节点的有效五级管理员在应用管理中填写编码和名称，可选填入口地址。创建后可改名、修改或清空地址、停用、重新启用，或删除误建且未使用的外部应用。

**验收**　创建后停留在列表。应用默认启用，自动生成与业务菜单同级的登录资格 `LOGIN`，不自动授权。无需登记地址或业务接口即可启用。修改资料保留应用 ID 和编码。停用后拒绝新登录和原令牌的下一次访问，保留已有配置和授权。

**边界**　创建须同时拥有新增和修改权限，删除另行授权。编码不可重复。外部应用的入口地址仅允许 HTTP 或 HTTPS，不能含账号、密码或片段。显式填写的端口须在 1 至 65535 之间。删除前须确认，取消不改变数据。

**删除条件**　仅可删除除自动登录资格和入口资料外没有其他配置或引用的外部应用。成功返回 204，原令牌不能用于同编码的新应用。RBAC 自身、已有业务权限或接口、已有角色授权或约束引用的应用均拒绝删除，返回 409 并保留原配置。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 登记、编辑与启停 | [应用登记与启停 HTTP](../backend/src/test/java/com/municipal/rbaccore/r16/R16ApplicationManagementContractTest.java) · [应用登记页面](../frontend/render-tests/r16-applications.spec.mjs) | [登录定义与入口地址](../functional/backend/src/test/java/com/municipal/rbaccore/r16/R16FunctionalApplicationRegistrationTest.java) · [启停与入口条件](../functional/backend/src/test/java/com/municipal/rbaccore/r16/R16FunctionalApplicationUpdateTest.java) |
| 删除未使用的应用 | [HTTP 契约](../backend/src/test/java/com/municipal/rbaccore/r16/R16ApplicationDeletionContractTest.java) · [真实浏览器](../frontend/e2e/r16-application-delete.spec.mjs) · [页面交互](../frontend/render-tests/r16-application-delete.spec.mjs) | [删除条件](../functional/backend/src/test/java/com/municipal/rbaccore/r16/R16FunctionalRegistrationDeletionTest.java) |

### R17 登记应用接口

**操作**　在应用配置中手工登记一个接口，再预览 OpenAPI 文档并勾选部分接口。分别取消和保存。

**验收**　取消不写入。保存只新增所选接口，已登记接口的方法、路径和 ID 保持不变。同一路径的不同 HTTP 方法可分别登记。

**边界**　文档可以省略 `operationId`。拒绝无法解析的文档或重复的方法与路径组合。替换接口时先登记新路由并调整映射，再停用旧路由。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 手工登记与 OpenAPI 导入 | [API 草稿与导入 HTTP](../backend/src/test/java/com/municipal/rbaccore/r17/R17ApplicationConfigurationContractTest.java) · [OpenAPI 解析](../backend/src/test/java/com/municipal/rbaccore/r17/R17OpenApiImportBoundaryTest.java) · [API 配置界面](../frontend/render-tests/r17-application-configuration.spec.mjs) · [登记至保存的浏览器测试](../frontend/e2e/r17-api-registration.spec.mjs) | [OpenAPI 导入](../functional/backend/src/test/java/com/municipal/rbaccore/r17/R17FunctionalOpenApiImportTest.java) |

### R18 维护权限树和接口映射

**操作**　在同一应用下创建菜单、按钮和接口权限，调整父节点及映射，停用一项权限，再尝试跨应用映射。

**验收**　只有菜单可包含下级。菜单和按钮可以不关联接口。启用接口型权限时，至少关联一个本应用的接口，且所选接口必须全部启用。成功后重新读取能看到新层级、启停状态和映射。

**边界**　不能停用固定登录资格或在其下挂载权限。按钮下挂子节点、形成环、跨应用映射或启用接口型权限时缺少有效映射，均拒绝保存，原有层级和映射保持不变。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 权限层级与同应用接口映射 | [应用权限保存 HTTP](../backend/src/test/java/com/municipal/rbaccore/r18/R18ApplicationConfigurationContractTest.java) · [权限树与映射 HTTP](../backend/src/test/java/com/municipal/rbaccore/r18/R18ResourceContractTest.java) · [权限模型约束](../backend/src/test/java/com/municipal/rbaccore/r18/R18PermissionTreeEntityTest.java) · [DDD 权限树](../backend/src/test/java/com/municipal/rbaccore/r18/R18PermissionTreeAggregateTest.java) · [DDD 映射不变量](../backend/src/test/java/com/municipal/rbaccore/r18/R18PermissionMappingAggregateTest.java) · [满血映射不变量](../backend/src/test/java/com/municipal/rbaccore/r18/R18FullPowerPermissionAggregateTest.java) · [前端单元](../frontend/tests/r18-mapping-candidates.test.mjs) · [真实浏览器](../frontend/e2e/r18-permission-mapping.spec.mjs) | [接口归属与映射](../functional/backend/src/test/java/com/municipal/rbaccore/r18/R18FunctionalApiOwnershipTest.java) · [菜单基础读取](../functional/backend/src/test/java/com/municipal/rbaccore/r18/R18FunctionalMenuMappingTest.java) · [父级和类型约束](../functional/backend/src/test/java/com/municipal/rbaccore/r18/R18FunctionalPermissionTreeTest.java) · [叶子菜单转换 HTTP](../functional/backend/src/test/java/com/municipal/rbaccore/r18/R18FunctionalLeafConversionTest.java) |

### R19 保存应用配置

**操作**　在启用和停用状态下，先保存尚未绑定权限的接口，再建立权限映射。可以选择已有角色，也可以暂不授权。具有创建角色权限时，还可以在此页新建角色。

**验收**　保存时只更新当前应用的配置，不改变应用启停、入口地址和登录资格。未获相应授权的员工不能使用业务接口。配置或编辑失败后，原有数据保持不变。

**边界**　登录资格固定在顶层，不可替换或停用，也不能设置上级、包含下级或关联业务接口。版本过期时先返回 409，即使草稿还包含映射错误。重新读取后，配置无效返回 400。实际修改角色授权但没有选权写权限时返回 403。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 配置保存与角色授权 | [配置指纹契约](../backend/src/test/java/com/municipal/rbaccore/r19/R19ConfigurationFingerprintContractTest.java) · [应用配置保存 HTTP](../backend/src/test/java/com/municipal/rbaccore/r19/R19ApplicationConfigurationContractTest.java) · [登录资格与配置集合边界](../backend/src/test/java/com/municipal/rbaccore/r19/R19ApplicationConfigurationMetadataBoundaryTest.java) · [应用内新增角色与保存界面](../frontend/render-tests/r19-application-configuration.spec.mjs) · [应用内新增角色真实浏览器验证](../frontend/e2e/r19-application-configuration.spec.mjs) | [配置指纹与授权差量](../functional/backend/src/test/java/com/municipal/rbaccore/r19/R19FunctionalApplicationConfigurationMetadataBoundaryTest.java) |

### R20 隔离不同应用的授权和浏览器来源

**操作**　一个角色同时持有两个应用的权限。只保存其中一个应用的配置，再从已登记和相似但未登记的来源发起跨域请求。

**验收**　另一个应用的授权不变。根据应用入口地址判断来源时，协议、主机和端口必须与已启用应用的地址一致。另行配置的固定来源按配置放行。

**边界**　相似域名、不同端口或仅由停用应用登记的来源均不放行。跨域许可不代替账号和令牌鉴权。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 应用授权隔离与跨域来源校验 | [应用权限子集和来源 HTTP](../backend/src/test/java/com/municipal/rbaccore/r20/R20ApplicationConfigurationContractTest.java) · [Origin 值边界](../backend/src/test/java/com/municipal/rbaccore/r20/R20IdentityOriginBoundaryTest.java) | [来源匹配](../functional/backend/src/test/java/com/municipal/rbaccore/r20/R20FunctionalCorsRoutingTest.java) |

## 5. 角色配置与授权

### R21 维护角色及部门可用范围

**操作**　管理员在“角色与权限”创建自定义角色。具备相应权限的公司根节点五级管理员可将同一角色设为多个部门可用，从角色页或部门页维护名称、状态和权限，也可删除误建的空角色。

**验收**　全公司角色目录和各部门读取的是同一份角色定义，修改后两处的角色 ID 和配置一致。可用角色按部门分页展示。设为部门可用不会自动授予员工，也不会自动向下级部门开放。

**边界**　无对应权限或管理资格时拒绝写入。删除需单独授权和确认，只有公司根节点直属的有效五级管理员能删除无引用的自定义角色。成功返回 204，角色从目录和分配候选中消失。

**删除条件**　系统内置和应用预置角色不可删除。角色仍关联员工、权限、所属部门、可用部门、父子角色或授权约束时返回 409，原角色及关联保持不变。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 角色定义与部门可用范围 | [角色读取与维护 HTTP](../backend/src/test/java/com/municipal/rbaccore/r21/R21RoleMaintenanceHttpTest.java) · [角色查询边界](../backend/src/test/java/com/municipal/rbaccore/r21/R21RoleMaintenanceBoundaryTest.java) · [部门角色界面](../frontend/render-tests/r21-department-roles.spec.mjs) · [真实浏览器部门角色配置](../frontend/e2e/r21-role-maintenance.spec.mjs) · [前端单元](../frontend/tests/r21-role-workspace.test.mjs) | [自定义角色](../functional/backend/src/test/java/com/municipal/rbaccore/r21/R21FunctionalCustomRoleTest.java) · [角色目录](../functional/backend/src/test/java/com/municipal/rbaccore/r21/R21FunctionalRoleCatalogTest.java) · [部门可用配置](../functional/backend/src/test/java/com/municipal/rbaccore/r21/R21FunctionalDepartmentAvailabilityTest.java) · [挂载变更与占用](../functional/backend/src/test/java/com/municipal/rbaccore/r21/R21FunctionalAvailabilityTest.java) |
| 删除未使用的自定义角色 | [HTTP 契约](../backend/src/test/java/com/municipal/rbaccore/r21/R21RoleDeletionContractTest.java) · [真实浏览器](../frontend/e2e/r21-role-delete.spec.mjs) · [页面交互](../frontend/render-tests/r21-role-delete.spec.mjs) | [删除条件](../functional/backend/src/test/java/com/municipal/rbaccore/r21/R21FunctionalRoleDeletionTest.java) |

### R22 为角色分配应用权限

**操作**　在角色页为同一角色选择多个应用的菜单、按钮和接口权限。搜索、折叠节点、切换应用后返回，最后保存并重新打开角色。

**验收**　登录资格排在首位，与一级菜单同级且不能展开。授予菜单后可读取页面所需的数据，写操作仍须单独授权。切换应用时保留各自的选择，摘要只统计当前应用。保存后重新打开，各应用的选择与提交内容一致。

**边界**　搜索无匹配项或折叠节点不改变已选数量。清空一个应用不影响其他应用。提交含未知或停用权限时整组拒绝，原有直接授权不变。只授菜单时不能执行写操作，缺少额外管理资格时仍不能访问受限页面。

| 菜单 | 随菜单授予的查看权限 |
| --- | --- |
| 部门管理 | 部门目录 |
| 人员管理 | 人员列表、用于筛选的部门树 |
| 角色与权限 | 角色列表及每个角色已选的权限 |
| 授权约束 | 约束规则列表 |
| 应用管理 | 应用目录和分页列表 |
| 资源与 API | 权限树、接口和映射 |
| 鉴权日志 | 日志列表和详情 |

权限摘要按业务名称展示菜单、按钮和接口。查看其他员工的有效权限仍需 R08 规定的独立权限。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 菜单、按钮与接口授权 | [目录、登录和菜单 HTTP](../backend/src/test/java/com/municipal/rbaccore/r22/R22PermissionNavigationHttpTest.java) · [角色权限整组校验 HTTP](../backend/src/test/java/com/municipal/rbaccore/r22/R22RolePermissionSetHttpTest.java) · [角色已选名称 HTTP](../backend/src/test/java/com/municipal/rbaccore/r22/R22RolePermissionLabelsHttpTest.java) · [权限树渲染](../frontend/render-tests/r22-permission-tree.spec.mjs) · [导航渲染](../frontend/render-tests/r22-navigation.spec.mjs) · [树单元](../frontend/tests/r22-permission-tree.test.mjs) · [导航单元](../frontend/tests/r22-navigation.test.mjs) · [首次目录与演示数据](../scripts/tests/test_r22_course_permission_tree.py) · [真实菜单与读取映射](../frontend/e2e/r22-menu-grants.spec.mjs) | [菜单映射与选权校验](../functional/backend/src/test/java/com/municipal/rbaccore/r22/R22FunctionalMenuRoutesTest.java) |
| 跨应用选择并保存权限 | [跨应用选权草稿](../frontend/render-tests/r22-permission-summary.spec.mjs) | 仅由前端验证 |

### R23 合并多个角色授予的权限

**操作**　把同一角色授给两名员工。再给其中一人增加一个跨应用角色，使两个角色在同一应用中授予部分相同的权限。

**验收**　查询目标应用时，只返回该应用的有效权限。重复权限只出现一次，仍能查到两个授予来源。

**边界**　撤销其中一个角色后，另一角色授予的权限仍然有效。另一名员工的角色和权限保持不变。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 重叠权限去重与撤销 | [共享角色 HTTP](../backend/src/test/java/com/municipal/rbaccore/r23/R23SharedRoleHttpTest.java) · [关联落库与唯一性](../backend/src/test/java/com/municipal/rbaccore/r23/R23JpaRoleRelationshipTest.java) · [共享与撤权 HTTP](../backend/src/test/java/com/municipal/rbaccore/r23/R23DepartmentRolePermissionUnionHttpTest.java) · [前端单元](../frontend/tests/r23-membership-confirmation.test.mjs) · [真实浏览器](../frontend/e2e/r23-role-memberships.spec.mjs) | [权限去重](../functional/backend/src/test/java/com/municipal/rbaccore/r23/R23FunctionalPermissionUnionTest.java) |

### R24 通过父角色继承权限

**操作**　为子角色配置多个父角色，让两条继承路径指向同一祖先。依次停用、恢复其中一个父角色，用原令牌重新查询。

**验收**　按应用合并父角色及其祖先授予的有效权限，去重并保留来源。停用只使经过该角色的路径失效，恢复后重新生效。

**边界**　拒绝直接或间接形成环的配置，并发提交也不能产生环。授予角色时须一并检查继承的权限。继承不提高管理级别，也不扩大管理范围。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 多条继承路径与父角色启停 | [满血角色继承](../backend/src/test/java/com/municipal/rbaccore/r24/R24FullPowerRoleAggregateTest.java) · [角色继承 HTTP](../backend/src/test/java/com/municipal/rbaccore/r24/R24RoleHierarchyHttpTest.java) · [外部身份继承](../backend/src/test/java/com/municipal/rbaccore/r24/R24InheritedExternalIdentityHttpTest.java) · [真实浏览器配置](../frontend/e2e/r24-role-hierarchy.spec.mjs) | [继承授权](../functional/backend/src/test/java/com/municipal/rbaccore/r24/R24FunctionalParentGateTest.java) · [配置、计划与生效父链](../functional/backend/src/test/java/com/municipal/rbaccore/r24/R24FunctionalRoleInheritanceTest.java) |

### R25 设置角色和权限的组合约束

**操作**　在“授权约束”中分别为员工与角色、角色与权限两类关系设置基数、互斥和共现规则。按名称、约束对象和类型筛选，翻页并核对规则说明和实际授权结果。

**验收**　直接配置和继承项合并去重，停用项也计入。基数上下限均为 2 时，选 0 或 2 项可保存，选 1 或 3 项被拒绝。互斥组最多选 1 项。设置“有 A 必须有 B”后，不选、仅选 B、同时选 A 和 B 均可保存。仅选 A 或保留 A 却撤销 B 时被拒绝。若有多个触发项，选中任一项就必须同时具备全部配套项。

**边界**　无读取权限时隐藏入口。新增、修改和删除分别鉴权。存量授权与新规则冲突、提交的授权违反规则或并发写入发生冲突时返回 409，原数据不变。页面保留选择，指出冲突项和处理方法，涉及继承时说明来源。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 基数、互斥与共现 | [满血规则判定](../backend/src/test/java/com/municipal/rbaccore/r25/R25FullPowerConstraintAggregateTest.java) · [HTTP 回归与扩展证明](../backend/src/test/java/com/municipal/rbaccore/r25/R25RoleConstraintHttpTest.java) · [接入事务](../backend/src/test/java/com/municipal/rbaccore/r25/R25ConstraintApplicationConfigurationHttpTest.java) · [前端渲染](../frontend/render-tests/r25-role-constraints.spec.mjs) · [真实浏览器](../frontend/e2e/r25-role-constraints.spec.mjs) | [规则方向与冲突来源](../functional/backend/src/test/java/com/municipal/rbaccore/r25/R25FunctionalConstraintRulesTest.java) |

### R26 为员工分配或撤销角色

**操作**　管理者从人员列表或部门名单打开员工的角色配置。查看当前角色和可授候选，选择要增加或撤销的角色并保存，再从另一入口核对结果。

**验收**　两处显示相同的已授角色。候选只包含允许授予的角色。系统在取得写锁后重新核对管理范围、级别和实际增删项。未获修改权的原有角色可以保留。若其中一项不允许撤回，即使待新增项合法也不得部分保存。等待写锁期间失去写权限返回 403。提交的原角色集合已过期时返回 409。保存成功后，两处均能读到最新结果。

**边界**　没有写权限、目标受保护或超出范围时隐藏操作，直接提交也不能改变角色。只在上级部门可用的自定义角色不能授给下级员工。关闭部门可用关系前须先撤回受影响的分配。

**可授范围**　部门管理者按级别分配或撤销内置角色。自定义角色须在员工任职节点可用，该角色和已启用父角色授予的全部权限都不能超出管理者的权限，包括为停用应用配置的启用权限。课程接入角色也遵守此规则。公司根节点直属的有效五级管理员可统一分配或撤销自定义角色。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 可授范围与提交校验 | [可授候选与范围 HTTP](../backend/src/test/java/com/municipal/rbaccore/r26/R26PersonnelRoleGrantHttpTest.java) · [角色归属与授权边界](../backend/src/test/java/com/municipal/rbaccore/r26/R26DepartmentRoleAssignmentBoundaryTest.java) · [实际授撤与锁定关联](../backend/src/test/java/com/municipal/rbaccore/r26/R26UserRoleAssignmentAggregateTest.java) · [部门挂载与授撤](../backend/src/test/java/com/municipal/rbaccore/r26/R26DepartmentAvailableRolesHttpTest.java) · [满血人员授撤](../backend/src/test/java/com/municipal/rbaccore/r26/R26FullPowerUserAggregateTest.java) · [前端单元](../frontend/tests/r26-locked-roles.test.mjs) | [委派范围](../functional/backend/src/test/java/com/municipal/rbaccore/r26/R26FunctionalDelegationBoundaryTest.java) · [空权限候选](../functional/backend/src/test/java/com/municipal/rbaccore/r26/R26FunctionalEmptyPermissionCandidatesTest.java) · [授撤事实与拒绝原因](../functional/backend/src/test/java/com/municipal/rbaccore/r26/R26FunctionalGrantPlanTest.java) · [父角色停用](../functional/backend/src/test/java/com/municipal/rbaccore/r26/R26FunctionalInheritedDelegationTest.java) · [部门缺失](../functional/backend/src/test/java/com/municipal/rbaccore/r26/R26FunctionalMissingDepartmentTest.java) · [角色变更](../functional/backend/src/test/java/com/municipal/rbaccore/r26/R26FunctionalRoleAssignmentsTest.java) · [角色适用性](../functional/backend/src/test/java/com/municipal/rbaccore/r26/R26FunctionalRoleSourceTest.java) |
| 从部门名单调整角色 | [人员角色 HTTP](../backend/src/test/java/com/municipal/rbaccore/r26/R26PersonnelRoleMaintenanceHttpTest.java) · [部门名单角色操作](../frontend/render-tests/r26-department-role-assignment.spec.mjs) · [真实浏览器授撤](../frontend/e2e/r26-department-role-assignment.spec.mjs) | [锁后撤权与整体替换](../functional/backend/src/test/java/com/municipal/rbaccore/r26/R26FunctionalPersonnelRolesTest.java) |

### R27 保留至少一名具备完整维护权限的管理员

**操作**　为两名管理员配置完整的维护权限，再并发撤销各自的关键权限。另让一名等待写锁的管理者在等待期间失去操作权限。

**验收**　每次提交后至少保留一名已启用、直属公司根节点的有效五级员工。该员工须同时具有 RBAC 登录资格和接口规范中标记为 `x-maintenance-member: true` 的全部 17 项权限。

**边界**　不能由多人分别持有部分权限来满足条件。将导致最后一人失去维护资格的变更必须被拒绝。等待写锁的管理者取得锁后须再次通过鉴权。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 并发撤权与最后一名维护者保护 | [人员写并发](../backend/src/test/java/com/municipal/rbaccore/r27/R27PersonnelMaintenanceProtectionTest.java) · [角色写并发](../backend/src/test/java/com/municipal/rbaccore/r27/R27RoleMaintenanceProtectionTest.java) · [资源写并发](../backend/src/test/java/com/municipal/rbaccore/r27/R27ResourceContractTest.java) · [真实浏览器](../frontend/e2e/r27-last-maintainer.spec.mjs) | [维护者保护](../functional/backend/src/test/java/com/municipal/rbaccore/r27/R27FunctionalMaintainerTest.java) |

## 6. 外部身份与课程接入

### R28 查询当前应用中的本人身份

**操作**　员工用应用令牌查询本人身份。管理员依次更改角色名称、停用角色或缩小角色的适用范围，每次变更后员工用原令牌再次查询。

**验收**　返回当前员工、目标应用、有效角色编码、权限短码及映射。角色改名后编码不变。

**边界**　失效的来源不再出现。其他应用的权限不得混入结果，失去应用准入资格后不能继续读取。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 角色变更后重新查询身份 | [本人身份 HTTP](../backend/src/test/java/com/municipal/rbaccore/r28/R28ExternalIdentityContractTest.java) · [外部身份读取边界](../backend/src/test/java/com/municipal/rbaccore/r28/R28IdentityBoundaryTest.java) | [外部身份](../functional/backend/src/test/java/com/municipal/rbaccore/r28/R28FunctionalExternalSubjectTest.java) |

### R29 查询当前应用的操作权限

**操作**　员工先查询自己在当前应用有权调用的接口短码集合，再逐项查询授权结果。撤销其他权限，只保留登录资格，再重复查询。

**验收**　集合按升序去重，逐项查询的结果与集合一致。仅有登录权时集合为空。已登记但未获授权的短码返回 `allowed=false`。

**边界**　未知短码和未登记为 API 权限的操作名返回 404，格式非法返回 400。其他应用的同名短码不能替代本应用的授权。课程对象权限仍由课程系统检查。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 接口短码查询与逐项鉴权 | [权限短码鉴权 HTTP](../backend/src/test/java/com/municipal/rbaccore/r29/R29ExternalIdentityContractTest.java) | [应用鉴权](../functional/backend/src/test/java/com/municipal/rbaccore/r29/R29FunctionalApplicationPermissionTest.java) · [权限映射](../functional/backend/src/test/java/com/municipal/rbaccore/r29/R29FunctionalApplicationViewTest.java) · [操作授权三种结果](../functional/backend/src/test/java/com/municipal/rbaccore/r29/R29FunctionalOperationTest.java) |

### R30 在外部应用查询组织和员工目录

**操作**　分别授予部门树、直属员工和单人查询权限。从公司根节点逐级展开到其他分支，按关键词查询直属员工，再按 ID 查人。

**验收**　每次展开部门时只返回它的直接下级。员工列表只含指定节点的直属员工。页码从 1 开始，默认每页 20 项，允许 1 至 100 项。无匹配时返回空列表和总数 0。

**边界**　缺少对应权限返回 403。页码为 0、每页超过 100 项或关键词超过 100 字符返回 400。不存在或已删除的部门返回 404。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 部门树、直属员工与单人查询 | [外部全组织目录 HTTP](../backend/src/test/java/com/municipal/rbaccore/r30/R30ExternalIdentityContractTest.java) · [外部目录读取边界](../backend/src/test/java/com/municipal/rbaccore/r30/R30IdentityBoundaryTest.java) | [外部目录](../functional/backend/src/test/java/com/municipal/rbaccore/r30/R30FunctionalExternalDirectoryTest.java) |

### R31 首次建立课程身份

**操作**　首次接入课程系统时，分别选取本部、分公司及其下属部门的员工。手动修改档案后，用原始数据重新执行，再用与原数据冲突的记录重试。

**验收**　课程库为本部员工建立教师档案，为分公司及其下属员工建立学生档案。RBAC 首次只创建两个课程角色。普通接入人员获授“课程系统用户”，该角色仅含课程登录资格。启用且直属可信根的有效五级管理员获授“课程管理员”，该角色包含登录资格和课程管理权限，无须叠加普通角色。初始化只为课程管理员建立教师档案，管理员从教师端登录，选择学生端时登录失败。

**边界**　接入回执匹配时保留人工调整，来源冲突时拒绝覆盖。分别核对 RBAC 和课程库的写入结果。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 首次建档、重复执行与数据冲突 | [课程首次接入](../scripts/tests/test_r31_course_initialization.py) | 共用课程首次接入脚本 |

### R32 凭课程登录资格进入教师端或学生端

**操作**　在 RBAC 中，给员工分配一个只含课程登录资格的普通角色。在课程系统中，分别使用已有教师档案的工号和已有学生档案的学号登录。

**验收**　凭据正确且档案匹配时可进入对应端，无须在 RBAC 另行绑定教师或学生角色。两类档案都存在时两端都可进入。教师端按全局授权码加载操作权限。

**边界**　入口缺少对应档案时课程系统返回 404。只有档案而没有有效课程登录资格时也不能进入。登录成功不自动获得课程对象权限。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 课程登录资格与本地档案匹配 | [RBAC 应用准入 HTTP](../backend/src/test/java/com/municipal/rbaccore/r32/R32ExternalIdentityContractTest.java) · [课程 HTTP](../scripts/r32_course_login_probe.py) · [夹具](../scripts/tests/test_r32_course_integration_fixture.py) · [源码导出](../scripts/tests/test_r32_prepare_course_source.py) · [课程浏览器](../scripts/verify_course_browser.mjs) · [RBAC 渲染](../frontend/render-tests/r32-application-login.spec.mjs) | [课程准入](../functional/backend/src/test/java/com/municipal/rbaccore/r32/R32FunctionalCourseAdmissionTest.java) |

## 7. 审计日志

### R33 记录并保护鉴权日志

**操作**　分别发起登录、未认证访问、授权拒绝、授权通过但业务失败的请求和外部权限查询。按响应中的请求编号核对 MongoDB 记录，再用不同权限的账号查询。

**验收**　每次鉴权只记录一条事件，可核对应用、判定、原因和 HTTP 状态。业务失败仍保留原鉴权结果。只有具备日志读取权限并满足公司根节点管理资格的账号才能查询。

**边界**　日志和查询结果不得包含密码、令牌、登录时输入的手机号或原始查询参数。审计写入失败时，原业务仍按自身结果提交或回滚，鉴权判定不变。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 按请求记录鉴权结果 | [审计写入 HTTP](../backend/src/test/java/com/municipal/rbaccore/r33/R33AuditRecordingHttpTest.java) · [外部身份审计 HTTP](../backend/src/test/java/com/municipal/rbaccore/r33/R33ExternalAuditRecordingContractTest.java) · [审计判定与业务状态](../backend/src/test/java/com/municipal/rbaccore/r33/R33ManagedAuditTest.java) · [前端单元](../frontend/tests/r33-log-result.test.mjs) | [鉴权日志](../functional/backend/src/test/java/com/municipal/rbaccore/r33/R33FunctionalAuthorizationAuditTest.java) |
| 读取限制与敏感信息保护 | [日志读取门禁 HTTP](../backend/src/test/java/com/municipal/rbaccore/r33/R33AuditVisibilityHttpTest.java) · [可信来源 IP](../backend/src/test/java/com/municipal/rbaccore/infrastructure/web/R33ClientIpTest.java) · [日志写故障脱敏](../backend/src/test/java/com/municipal/rbaccore/r33/R33AuditWriterBoundaryTest.java) · [前端单元](../frontend/tests/r33-audit.test.mjs) | [日志可见性](../functional/backend/src/test/java/com/municipal/rbaccore/r33/R33FunctionalAuditVisibilityTest.java) |

### R34 筛选鉴权日志并查看详情

**操作**　按用户、应用、事件、判定及时间筛选。读取第一页后写入新日志，再请求后续页并打开详情。

**验收**　日志按 ID 降序排列，默认每页 100 项。翻页沿用首次查询的结果范围，总数不变。鉴权日志菜单包含查看详情的权限，已有目录按实际接口映射判断。

**边界**　每页可选 1 至 500 项，填写 0 或 501 时拒绝查询。日志不存在时返回 404。日志库不可用时，有权查询的账号收到 503。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 条件筛选、分页快照与详情 | [日志筛选与快照 HTTP](../backend/src/test/java/com/municipal/rbaccore/r34/R34AuditSearchHttpTest.java) · [游标边界](../backend/src/test/java/com/municipal/rbaccore/r34/R34AuditCursorBoundaryTest.java) · [不完整恢复](../backend/src/test/java/com/municipal/rbaccore/r34/R34AuditStoreRecoveryTest.java) · [前端单元](../frontend/tests/r34-audit.test.mjs) · [真实浏览器](../frontend/e2e/r34-audit-log.spec.mjs) | [登录记录](../functional/backend/src/test/java/com/municipal/rbaccore/r34/R34FunctionalLoginHistoryTest.java) |

## 8. 初始化与数据保护

### R35 安全初始化组织和员工

**操作**　在已建表的空库中显式导入三份原始工作簿。对照正常启动、缺表启动、缺少凭据、目标库未隔离和开启自动建表的配置。

**验收**　服务启动只校验结构。导入后 111 条组织来源对应 110 个有效节点，10,000 名员工和一名独立管理员均已启用。相同密码使用独立的 BCrypt 盐，摘要不同。三份来源可追溯，原始文件摘要和课程工程提交保持不变。

**边界**　缺表时启动失败。配置不安全时在写入前终止，输出不含密码。来源数据不合法或中途写入失败时整批回滚。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 启动检查与原件保护 | [离线导入命令](../backend/src/test/java/com/municipal/rbaccore/r35/R35ImportCommandContractTest.java) · [主工程服务启动](../backend/src/test/java/com/municipal/rbaccore/r35/R35RuntimeCommandBoundaryTest.java) · [运行配置与专库守卫](../backend/src/test/java/com/municipal/rbaccore/r35/R35RuntimeDatabaseBoundaryTest.java) · [导入库守卫](../backend/src/test/java/com/municipal/rbaccore/r35/R35ImportDatabaseBoundaryTest.java) · [验收环境](../backend/scripts/tests/test_r35_accept_runtime.py) · [前端单元](../frontend/tests/r35-prototype.test.mjs) | [函数式服务启动](../functional/backend/src/test/java/com/municipal/rbaccore/r35/R35FunctionalRuntimeCommandBoundaryTest.java) |
| 首次导入组织和员工 | [真实 MySQL 导入](../backend/src/test/java/com/municipal/rbaccore/r35/R35ImportJpaContractTest.java) · [来源数据规划](../backend/src/test/java/com/municipal/rbaccore/r35/R35WorkbookImportPlannerTest.java) | [导入前检查](../functional/backend/src/test/java/com/municipal/rbaccore/r35/R35FunctionalImportReadBoundaryTest.java) · [组织依赖与合并](../functional/backend/src/test/java/com/municipal/rbaccore/r35/R35FunctionalDirectoryPlanTest.java) |

### R36 执行首次授权并保留后续变更

**操作**　依次执行预检、首次授权、人工修改和同来源重跑。分别在写入角色关系和回执时模拟失败。

**验收**　预检不写数据。首次成功时五个内置角色、授予关系与回执同时提交。重跑保留已修改的账号状态、密码、角色和部门。

**边界**　任一写入失败时整批授权回滚，原有账号仍保留，不产生成功回执。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 首次授权、重复执行与回滚 | [首次初始化与重跑 HTTP](../backend/src/test/java/com/municipal/rbaccore/r36/R36BootstrapAuthorizationHttpTest.java) · [首次授权边界](../backend/src/test/java/com/municipal/rbaccore/r36/R36InitializationPolicyBoundaryTest.java) · [离线入口](../backend/src/test/java/com/municipal/rbaccore/r36/R36BootstrapCommandTest.java) | [初始角色](../functional/backend/src/test/java/com/municipal/rbaccore/r36/R36FunctionalInitialRoleRulesTest.java) · [来源摘要](../functional/backend/src/test/java/com/municipal/rbaccore/r36/R36FunctionalPlannerProviderFailureTest.java) · [首次授权模板](../functional/backend/src/test/java/com/municipal/rbaccore/r36/R36FunctionalInitialGrantsTest.java) |

### R37 保护员工资料和授权关系

**操作**　对导入和新增的员工检查库内数据，执行登录和姓名查询。分别改动库内员工数据、员工与角色关系、角色与权限关系，不更新签名。

**验收**　密码存为 BCrypt 摘要，姓名、手机号及受保护来源字段使用带认证的 AES 加密。合法登录与姓名查询成功，三类数据的 HMAC 签名校验通过。

**边界**　篡改后拒绝相关操作并记录审计。合法修改资料或授权时同步更新签名，授权冲突回滚时数据和签名同时恢复。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 个人信息保护与篡改检测 | [数据库与索引](../backend/src/test/java/com/municipal/rbaccore/r37/R37PersonnelProtectionTest.java) · [签名校验](../backend/src/test/java/com/municipal/rbaccore/r37/R37FactIntegrityTest.java) · [来源保护](../backend/src/test/java/com/municipal/rbaccore/r37/R37SourceProtectionTest.java) · [密钥配置](../backend/src/test/java/com/municipal/rbaccore/r37/R37ProtectionConfigurationTest.java) · [真实 HTTP](../backend/src/test/java/com/municipal/rbaccore/r37/R37ProtectedHttpTest.java) · [缓存保护](../backend/src/test/java/com/municipal/rbaccore/r37/R37ProtectedCacheTest.java) · [关联写入 HTTP](../backend/src/test/java/com/municipal/rbaccore/r37/R37RoleMembershipHttpTest.java) · [部署密钥](../backend/scripts/tests/test_r37_swarm_protection.py) | [关系签名](../functional/backend/src/test/java/com/municipal/rbaccore/r37/R37FunctionalMembershipIntegrityTest.java) |

## 9. 实现边界、事务与性能

### R38 切换主工程实现并独立构建函数式后端

**操作**　依次以 structured、ddd 和 fullpower 启动主工程的服务、导入和首次授权入口。单独构建并启动函数式工程，核对两个 JAR 和路由。

**验收**　主工程每次只装配一种实现，共用控制器。DDD 通过领域仓储读写，FullPower 聚合自行取得业务事实并改变状态。独立函数式工程使用 MVC 路由。两工程遵守相同的 61 项 HTTP 契约、SQL 和 Vue 接口。授撤判定可单独用 Java 数据运行，重复计算得到相同的增删集合或拒绝原因。

**边界**　主工程不打包函数式实现，函数式包不含主工程三种业务实现。不支持的策略值在连接数据库前被拒绝。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 策略切换与两套构建产物隔离 | [策略装配](../backend/src/test/java/com/municipal/rbaccore/r38/R38BackendStrategyTest.java) · [分层依赖](../backend/src/test/java/com/municipal/rbaccore/r38/R38ArchitectureDependencyTest.java) · [双格式 OpenAPI](../backend/src/test/java/com/municipal/rbaccore/r38/R38OpenApiSourceContractTest.java) · [策略目录](../backend/src/test/java/com/municipal/rbaccore/config/R38StrategyCatalogTest.java) | [核心依赖与输入类型](../functional/backend/src/test/java/com/municipal/rbaccore/r38/R38FunctionalBoundaryTest.java) · [路由契约](../functional/backend/src/test/java/com/municipal/rbaccore/r38/R38FunctionalRoutesTest.java) · [双包隔离](../functional/tests/test_r38_distribution.py) · [独立 Stack](../functional/tests/test_r38_stack.py) |

### R39 保证写入前后数据一致

**操作**　提交一项涉及多个仓储的变更，分别验证正常保存、唯一键冲突和等待写锁时失权。为各字段设置不同的值，核对 CloneFactory 0.0.2 映射后的对象和数据库记录。

**验收**　映射后的各构造参数与来源逐项一致。对于不可变对象，调用方使用复制后返回的新对象。提交成功后，各仓储读到的都是本次修改后的值。

**边界**　唯一键冲突时返回 409。取得写锁后已失权时拒绝写入。任一步失败，所有相关仓储都保留原值。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 对象映射、锁后复核与事务回滚 | [MySQL 写入与回滚](../backend/src/test/java/com/municipal/rbaccore/r39/R39JpaTransactionBoundaryTest.java) · [锁与写入协议](../backend/src/test/java/com/municipal/rbaccore/r39/R39WriteProtocolBoundaryTest.java) · [CloneFactory 映射](../backend/src/test/java/com/municipal/rbaccore/r39/R39CloneFactoryMappingTest.java) | [写入冲突](../functional/backend/src/test/java/com/municipal/rbaccore/r39/R39FunctionalWriteConflictTest.java) |

### R40 缓存本人信息并及时执行撤权

**操作**　分别在首次访问和缓存命中时查询管理端身份、本人权限和外部应用身份。保持请求量一致，用另一实例撤权、停用应用或回滚变更，再模拟 Redis 不可用。

**验收**　缓存按版本与员工隔离，外部身份另按应用隔离。命中前重新检查准入。版本与授权取自同一数据库快照，修改一同提交或回滚。撤权提交后，原令牌的下一次请求按新权限判断。

**边界**　并发的旧请求不能把旧权限写入新版本。Redis 不可用时改读数据库，过期的缓存条目自动清除。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 缓存命中、撤权与故障回退 | [有效权限缓存 HTTP](../backend/src/test/java/com/municipal/rbaccore/r40/R40EffectivePermissionCacheHttpTest.java) · [应用身份缓存 HTTP](../backend/src/test/java/com/municipal/rbaccore/r40/R40ApplicationIdentityCacheHttpTest.java) · [Redis 故障回退](../backend/src/test/java/com/municipal/rbaccore/r40/R40CacheRedisUnavailableHttpTest.java) · [冷暖基线](../backend/src/test/java/com/municipal/rbaccore/r40/R40CacheBaselineHttpTest.java) · [业务调用量抽样](../frontend/e2e/r40-cache-workload.spec.mjs) · [Swarm 缓存配置](../backend/scripts/tests/test_r40_swarm_cache.py) | [退出与缓存](../functional/backend/src/test/java/com/municipal/rbaccore/r40/R40FunctionalSessionCacheTest.java) |

### R41 通过 FullPower 响应式接口查询本人

**操作**　使用相同数据分别通过 MVC 和 WebFlux 查询管理端和外部应用的本人身份。命中缓存后撤权，再模拟数据库超时和客户端取消请求。

**验收**　两端本人查询结果分别与 MVC 一致，缓存命中前仍检查准入，撤权在下一次请求生效。其他接口的分页与响应不变。

**边界**　数据库超时返回 500 和 `INTERNAL_ERROR`。取消请求会传递至 R2DBC 事务，解除锁后连接归还，再次查询成功。

| 验证场景（[测试用例](backend-test-cases.md)） | 主工程与共用测试 | 独立函数式测试 |
| --- | --- | --- |
| 响应式本人查询与日志切面 | [真实 HTTP 和专库](../backend/src/test/java/com/municipal/rbaccore/r41/R41ReactiveIdentityHttpTest.java) · [等量负载复跑](../backend/scripts/compare-reactive-identity.py) | [仅共用日志切面](../functional/backend/src/test/java/com/municipal/rbaccore/r41/R41FunctionalSharedLoggingTest.java) |

## 业务边界与来源

总公司可下设分公司、部门或项目。分公司下设部门或项目，部门下设项目。项目没有下级。部门名称去除首尾空白后为 1 至 100 个字符，同一上级下不可重名。

组织与人员导入以原工作簿为准。独立导入与首次授权见[初始化](initialization.md)。课程协议按老师提供的课程工程 `64ef8e8` 及接口文档核对，详见[课程接入](course-integration.md)。字段、错误码与分页上限见[业务契约](api-contract.md)及 [OpenAPI](../api/openapi.yaml)。

[原始资料与课堂纪要索引](https://github.com/minxuanbo/ooad-course-project/blob/5734a49abd37d2c4e5aff021749ccdf01629c4af/docs/requirements/sources.md)
