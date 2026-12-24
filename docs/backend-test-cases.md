# 统一权限管理平台 · 测试用例

[需求规格说明书](requirements.md) · [执行方法](#执行方法) · [现场检查与实测边界](#现场检查与实测边界)

按编号查找用例。对表中的每种输入分别执行，记录响应和持久化结果。写入被拒后重新读取原对象，涉及撤权时复用旧令牌。展开各节的源码清单可核对白盒分支、数据库约束及具体断言。测试设计不代表执行结果。

| 层次 | 验证方法 |
| --- | --- |
| HTTP 与安全 | 比较正常、未认证、缺权、目标不存在和冲突响应，核对数据隔离与审计 |
| 领域与仓储 | 检查边界值、失败分支、约束、锁后重验及回滚，数据库集成使用隔离 MySQL |
| 前端与接入 | 区分可控响应渲染、真实服务浏览器验证、离线脚本与两库联调 |
| 架构与运行 | 检查依赖和装配，记录策略、输入、缓存、故障及未验证事项 |

同一业务目标下按场景分组。以 R13 为例，单人新增和 Excel 批量新增使用不同的权限和测试文件，分别检查账号创建、角色分配与批次回滚。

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

### R01 · 使用工号或手机号登录

#### 登录成功与标识匹配

- **前提与输入**　同一启用账号的正确工号、已登记的手机号、两字段同值及带前导零的工号；另准备无手机号的账号。
- **操作**　分别登录和查询本人。
- **预期**　合法凭据返回 200 和受众为 `rbac` 的令牌。同一账号得到相同用户 ID，保留工号前导零，无手机号仍可用工号。以 `requestId` 查到一条 `LOGIN_SUCCESS`，判定为允许，HTTP 200，原因 `OK`，归属 `rbac`。

<details>
<summary>TC-R01 登录成功与标识匹配的源码与断言</summary>

- **TC-R01 正常**。实际 `POST /api/auth/login` 分别按同一启用账号工号和手机登录，返回 200、相同用户，身份字段与数据库真值一致，原令牌查询本人及权限仍可使用。每次成功登录都按响应标识读回唯一的允许事件，验证 HTTP 200、`OK` 和应用归属 `rbac`。 [R01_DualLoginReturnsSameIdentity](../backend/src/test/java/com/municipal/rbaccore/r01/R01ManagementLoginHttpTest.java)
- **TC-R01 异常与边界**。无手机号时工号仍可用，原手机号不再匹配。同账号两列同值仍对应一个用户。带前导零时只匹配完整工号，口令空白按原值匹配。前导零省略或口令被裁剪返回 401。会话受众由实际返回 JWT 校验。 [R01_IdentifierBoundaries](../backend/src/test/java/com/municipal/rbaccore/r01/R01ManagementLoginHttpTest.java) · [管理端 JWT HTTP](../backend/src/test/java/com/municipal/rbaccore/r03/R03ManagementSessionHttpTest.java)

- 后端补充用例　[R01LoginEntrySourceTest](../backend/src/test/java/com/municipal/rbaccore/r01/R01LoginEntrySourceTest.java) · [R01UserIdentifierTest](../backend/src/test/java/com/municipal/rbaccore/r01/R01UserIdentifierTest.java)

**函数式工程**

- [登录成功](../functional/backend/src/test/java/com/municipal/rbaccore/r01/R01FunctionalManagementLoginTest.java)　同一员工用工号和手机号分别登录后身份一致且会话独立。

</details>

#### 登录失败与输入校验

分别向管理端和已启用应用的登录接口提交请求。每次只改变下表所列条件，核对 HTTP 状态、错误码、响应中的令牌字段和审计结果。

| 输入类别 | 预期 |
| --- | --- |
| 标识未登记、同一标识命中两个用户、账号停用、密码不匹配 | 均返回 401 `LOGIN_FAILED`。响应不揭示账号的具体状态，审计记录凭据失败。 |
| 已知账号提交只含空白的非空口令，且该口令与所设口令不同 | 口令按原字符串校验，返回 401 `LOGIN_FAILED`。 |
| 账号标识省略、为 null、空字符串、全空白或超过 100 字符 | 返回 400。 |
| 口令省略、为 null、空字符串或超过 200 字符 | 返回 400。 |
| 账号标识或口令为数字、布尔值、数组或对象 | 返回 400。 |
| 账号标识分别为 1、100 字符，口令分别为 1、200 字符，格式合法但未匹配正确凭据 | 进入凭据校验，返回 401 `LOGIN_FAILED`。 |

每类失败均无令牌，且响应体与 `X-Request-Id` 的标识一致。以各响应的 `requestId` 查询日志，均应有一条 `LOGIN_FAILED` 且判定为拒绝。凭据失败记录 HTTP 401 和原因 `LOGIN_FAILED`。格式错误记录 HTTP 400 和原因 `INVALID_ARGUMENT`。管理端和格式错误归属 `rbac`，已启用外部应用的凭据失败归属目标应用。 [管理端登录拒绝 HTTP](../backend/src/test/java/com/municipal/rbaccore/r01/R01ManagementLoginRejectionHttpTest.java) · [外部应用登录拒绝 HTTP](../backend/src/test/java/com/municipal/rbaccore/r01/R01ExternalLoginRejectionContractTest.java)

<details>
<summary>TC-R01 登录失败与输入校验的源码与断言</summary>

- **TC-R01 凭据异常**。在实际 `POST /api/auth/login` 和 `POST /auth/login` 用未知标识、错误口令、停用账号、两个用户标识碰撞分别验证 401 `LOGIN_FAILED`、无令牌。停用和错误口令分别按工号和手机号请求。 [R01_RejectsUnknownAndAmbiguousAccount、R01_DisabledAndWrongPasswordAreUniform](../backend/src/test/java/com/municipal/rbaccore/r01/R01ManagementLoginRejectionHttpTest.java) · [R01_RejectsUnknownWrongDisabledAndAmbiguousCredentials](../backend/src/test/java/com/municipal/rbaccore/r01/R01ExternalLoginRejectionContractTest.java)
- **TC-R01 格式与边界**。两个入口分别覆盖省略、null、空串、非字符串，账号全空白与超长、口令超长返回 400。账号 1/100 和口令 1/200 字符合法边界进入凭据检查，空白非空口令保留原值，未匹配返回 401。两类失败均按响应 ID 读唯一持久化审计，核对状态、稳定码、应用、POST 路径和拒绝结果。 [R01_ValidatesLoginInput](../backend/src/test/java/com/municipal/rbaccore/r01/R01ManagementLoginRejectionHttpTest.java) · [R01_ValidatesApplicationCredentials](../backend/src/test/java/com/municipal/rbaccore/r01/R01ExternalLoginRejectionContractTest.java) · [BCrypt 白盒](../backend/src/test/java/com/municipal/rbaccore/r01/R01PasswordHashingBoundaryTest.java)
- **TC-R01 正常对照**。成功凭据归 R01，浏览器检查失败提示、键盘重试和成功进入工作台。 [真实 Chrome 登录重试](../frontend/e2e/r01-login-retry.spec.mjs)

**函数式工程**

- [登录拒绝](../functional/backend/src/test/java/com/municipal/rbaccore/r01/R01FunctionalRejectedCredentialsTest.java)　未知账号和两类登录标识的错误密码均不签发令牌。

</details>

### R02 · 核对目标应用的登录资格

| 前置与操作 | 预期 |
| --- | --- |
| 凭据正确，仅有 RBAC 登录权。登录管理端，再访问本人和未授予的业务 API。 | 登录返回 200，JWT 受众为 `rbac`。本人查询成功，未授权业务请求返回 403。 |
| 凭据正确，无 RBAC 登录权。分别使用空角色、仅外部应用权限、仅管理菜单权限的账号登录管理端。 | 返回 403 `MANAGEMENT_ACCESS_DENIED`。 |
| 外部应用已登记且启用，凭据正确且有该应用有效登录权。登录后使用令牌查询外部本人。 | 登录及本人查询返回 200。JWT 受众及本人查询中的应用编码均为目标应用。 |
| 外部应用未知或已停用。分别以正确和错误凭据登录。 | 均在校验凭据前返回 403 `APPLICATION_ACCESS_DENIED`。 |
| 外部应用已登记、已启用且指定了登录短码，凭据正确。账号无该应用登录权限，或仅有其他应用、停用角色或停用资格提供的登录权限。 | 返回 403 `APPLICATION_ACCESS_DENIED`。同一已启用应用使用错误口令时，按 TC-R01 返回 401。 |
| 旧接入未指定登录短码，分别保留一项有效业务权限、停用全部权限。 | 前者可登录，后者返回 403。不能从一个权限的名称推断该应用指定了登录项。 |
| `systems` 缺失、为 null、为空数组、含多个值，单个元素为空白、超过 100 字符或类型不符，或把管理端 `rbac` 作为外部登录目标。 | 返回 400 `INVALID_ARGUMENT`，按响应请求标识核对唯一拒绝日志。 |

每次登录按 `requestId` 核对一条日志。成功签发令牌对应 `LOGIN_SUCCESS`、允许、HTTP 200、原因 `OK`。准入失败无令牌，记录 `LOGIN_FAILED`、拒绝、HTTP 403，原因与响应错误码一致。非法 `systems` 记录 `LOGIN_FAILED`、拒绝、HTTP 400、原因 `INVALID_ARGUMENT`。管理端及登记、启用检查前拒绝的外部请求归属 `rbac`。通过这些检查后，登录和拒绝均归属目标应用。

<details>
<summary>TC-R02 对应源码与断言</summary>

- **TC-R02 正常与最小授权**。实际 `POST /api/auth/login` 只授 RBAC 登录可访问本人，业务 GET 仍拒绝，新增一个菜单只开放对应读取。外部 `POST /auth/login` 正确且有已启用应用授权时，`GET /auth/me` 返回同一主体、有效角色和短码。 [R02_LoginOnlyAndSingleMenu](../backend/src/test/java/com/municipal/rbaccore/r02/R02ApplicationManagementContractTest.java) · [R02_CourseLoginDoesNotBypassManagement](../backend/src/test/java/com/municipal/rbaccore/r02/R02ExternalIdentityContractTest.java)
- **TC-R02 异常**。无管理登录权、仅外部同路径或仅父菜单均返回管理准入拒绝。正确凭据但缺目标应用资格返回 `APPLICATION_ACCESS_DENIED`。未知应用和已停用应用均以正确和错误凭据验证 403、无令牌及按响应 ID 持久化的一条拒绝。 [R02_ManagementAdmissionRequiresPermission、R02_RejectsExternalAndNavigationOnlyRoles](../backend/src/test/java/com/municipal/rbaccore/r02/R02ManagementAdmissionHttpTest.java) · [R02_ApplicationEligibilityAndUnknownPermission、R02_ApplicationStateRejectsBeforeCredentialCheck](../backend/src/test/java/com/municipal/rbaccore/r02/R02ExternalIdentityContractTest.java)
- **TC-R02 准入边界**。通过真实外部登录分别提交缺失、null、空数组、多值、空白或超长编码、错误类型以及 `rbac` 编码，逐次核对 400 和同请求的拒绝审计。外部应用关闭后旧会话也会拒绝。显式指定登录项后，分别停用唯一角色、停用登录项，均返回 403 且只记录一条拒绝审计。旧接入未指定短码时，另验有其他有效权限和无任何有效权限的差异。 [R02_RejectsMalformedApplicationSelection、R02_ApplicationEligibilityAndUnknownPermission](../backend/src/test/java/com/municipal/rbaccore/r02/R02ExternalIdentityContractTest.java)

- 后端补充用例　[R02ManagementIdentityHttpTest](../backend/src/test/java/com/municipal/rbaccore/r02/R02ManagementIdentityHttpTest.java)
- 页面渲染补充用例　[r02-login-render](../frontend/render-tests/r02-login-render.spec.mjs)

- **TC-R02 边界**。停用的管理应用不能提供登录路由。

**函数式工程**

- [应用入口](../functional/backend/src/test/java/com/municipal/rbaccore/r02/R02FunctionalApplicationRouteTest.java)　管理应用停用时不能提供登录路由。

</details>

### R03 · 验证会话并退出登录

- **前提与输入**　有效、缺失、非 Bearer、篡改、过期、错误签发者、错误受众和撤销令牌；同一账号同时有两个会话。
- **操作**　访问本人和受控接口，随后从右上角账号菜单选择「退出登录」、重复退出、再次访问。
- **预期**　合法令牌可查询本人。缺失、过期、错误或已撤销的令牌返回 401。退出只撤销当前会话。JWT 包含身份与会话字段，角色和权限从当前数据取得。

<details>
<summary>TC-R03 对应源码与断言</summary>

- **TC-R03 正常与边界**。真实管理登录返回标准 JWT 和 `rbac` 受众，管理会话 `GET /api/me` 成功，`POST /api/auth/logout` 返回 200，旧会话再读返回 401。外部退出返回 204，当前令牌失效，其他会话仍有效。撤权后的外部身份仍可退出。 [R03_ManagementHttpUsesJwt](../backend/src/test/java/com/municipal/rbaccore/r03/R03ManagementSessionHttpTest.java) · [R03_LogoutIsAudienceScoped、R03_LogoutAfterRevocation](../backend/src/test/java/com/municipal/rbaccore/r03/R03ExternalIdentityContractTest.java)
- **TC-R03 异常和执行边界**。外部 HTTP 拒绝篡改签名、伪造受众和无签名令牌，真实跨应用使用返回 401。到期、错误签发者、缺声明及重启失效通过编解码或会话存储测试控制时钟和进程状态。完整 HTTP 时钟推进与重启联动尚无对应场景。 [R03_TamperedJwtIsRejected](../backend/src/test/java/com/municipal/rbaccore/r03/R03ExternalIdentityContractTest.java) · [跨受众 HTTP](../backend/src/test/java/com/municipal/rbaccore/r02/R02ExternalIdentityContractTest.java) · [JWT 约束白盒](../backend/src/test/java/com/municipal/rbaccore/r03/R03JwtCodecTest.java) · [会话存储白盒](../backend/src/test/java/com/municipal/rbaccore/r03/R03JwtIdentityStoreTest.java)

- 脚本补充用例　[test_r03_deployment_gateway](../scripts/tests/test_r03_deployment_gateway.py)

**函数式工程**

- [单会话退出](../functional/backend/src/test/java/com/municipal/rbaccore/r03/R03FunctionalSingleLogoutTest.java)　退出一个会话不影响同一员工的另一个会话。

</details>

### R04 · 修改本人密码

只授予测试账号 RBAC 登录资格，保留两个管理会话、一个外部应用令牌和另一员工的会话。分别检查登录结果、令牌状态和页面反馈。

| 用例 | 输入与操作 | 可观察结果 |
| --- | --- | --- |
| TC-R04-A | 先用外部令牌改密，再用管理令牌提交正确旧密码及两次相同的新密码，保留首尾空格 | 前者 401，后者 200 且不回显密码。旧密码登录失败，新密码可登录。本人三个旧令牌均失效，改密之前开始的登录不能再签发本人令牌，另一员工仍可访问及登录 |
| TC-R04-B | 缺少身份、缺字段、旧密码错误、确认不一致、复用、空或全为空白（普通空格、不换行空格、BOM）、73 字节，最后提交 24 个三字节汉字 | 无身份返回 401，输入非法返回 400，均不改密码或注销。恰好 72 字节可保存并登录 |
| TC-R04-C | 键盘展开菜单、Esc 收起。提交不匹配的新密码，随后模拟旧密码错误并重试成功 | 本地校验失败不发送请求。服务端拒绝时提示原因，成功后清理令牌并提示重新登录 |
| TC-R04-D | 390 像素宽度点击菜单外部，再打开弹窗输入密码、取消并重开 | 菜单收起，弹窗清空输入，提交按钮在视口内 |
| TC-R04-E | 在事务中登记本人令牌撤销，再标记回滚 | 回滚后原令牌仍然有效，先前开始的登录仍可签发 |
| TC-R04-F | 追加目标用户字段，再撤回本人的全部角色并用原令牌提交 | 附带目标返回 400，准入撤销后返回 403，均拒绝改密 |

[改密 HTTP 和事务](../backend/src/test/java/com/municipal/rbaccore/r04/R04ChangePasswordHttpTest.java) · [账号菜单和弹窗](../frontend/render-tests/r04-account.spec.mjs)

**函数式工程**

- [改密确认](../functional/backend/src/test/java/com/municipal/rbaccore/r04/R04FunctionalPasswordConfirmationTest.java)　确认密码不匹配时保留原密码和当前会话。

### R05 · 在下一次请求中执行最新授权

对照[锁后复核与即时生效](backend-design.md#72-根锁即时生效与完整维护者)。保留同一令牌，分别在变更提交后和回滚后重新请求，记录实际响应，避免重新登录掩盖旧令牌上的授权变化。

- **前提与输入**　同一操作分别由零个、一个或两个角色授予。分别准备角色、权限、API、账号、应用停用，以及撤权回滚。
- **操作**　按类别修改后立即用原令牌访问。
- **预期**　只要账号有效、仍能登录且至少一个角色授予该操作，就可继续访问。停用账号后下一次请求被拒绝。撤权回滚后原授权仍有效。

- 入口与参数顺序。使用未认证、仅有管理登录资格及具备人员读取 API 的会话提交非法人员分页。对应返回 401、403 和 400。已认证的实际 API 拒绝按该响应的请求标识只记录一次。 [管理授权 HTTP 测试](../backend/src/test/java/com/municipal/rbaccore/r05/R05ManagementAuthorizationHttpTest.java)

<details>
<summary>TC-R05 对应源码与断言</summary>

- **TC-R05 正常与边界**。`GET /api/users` 在两条有效映射下撤去其中一条仍是 200，撤完变为 403。分别停用和恢复角色、资源和应用，原令牌立即重判。角色权限写入后，外部受控请求使用原令牌反映新授权。 [R05_RecomputesEnabledChainsAndOrMappings](../backend/src/test/java/com/municipal/rbaccore/r05/R05ManagementAuthorizationHttpTest.java) · [R05_ChangesActualAuthorizationImmediately](../backend/src/test/java/com/municipal/rbaccore/r05/R05ResourceContractTest.java) · [R05_RevocationUsesCurrentRelations、R05_PersonRoleChangesAreImmediate](../backend/src/test/java/com/municipal/rbaccore/r05/R05ExternalIdentityContractTest.java)
- **TC-R05 异常**。撤回管理准入后原令牌的本人、菜单权限及人员读取返回拒绝，再次登录也失败。人员通过管理端停用并落库后，原外部令牌下一次访问本人返回 401。非法分页分别用匿名、只有登录和持有读取 API 的身份请求，返回 401、403、400，已识别的 403 审计按响应标识只出现一次。 [R05_PersonnelListChecksAccessBeforeInvalidPagination、R05_UsesCurrentPermissionsRatherThanRoleNames](../backend/src/test/java/com/municipal/rbaccore/r05/R05ManagementAuthorizationHttpTest.java) · [R05_DisabledUserLosesExternalSessionAccess](../backend/src/test/java/com/municipal/rbaccore/r05/R05ExternalIdentityContractTest.java)
- **TC-R05 回滚证据**。资源关系写入故障后的原映射由真实 HTTP 与数据库读回验证，根锁期间的撤权拒绝归 TC-R27。R05_RollbackPreservesAccess 用同一令牌对比人员查询。映射改写被数据库拒绝时返回 409，人员仍可读，日志仍拒绝。撤销成功后人员查询返回 403。 [R39_RollsBackDatabaseFailure](../backend/src/test/java/com/municipal/rbaccore/r39/R39ResourceContractTest.java) · [R27_RechecksPermissionAfterWaitingForLock](../backend/src/test/java/com/municipal/rbaccore/r27/R27ResourceContractTest.java)

- 后端补充用例　[R05ApplicationManagementContractTest](../backend/src/test/java/com/municipal/rbaccore/r05/R05ApplicationManagementContractTest.java) · [R05AuthorizationMappingBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r05/R05AuthorizationMappingBoundaryTest.java) · [R05ManagementPreflightTest](../backend/src/test/java/com/municipal/rbaccore/r05/R05ManagementPreflightTest.java) · [R05PermissionProjectionHttpTest](../backend/src/test/java/com/municipal/rbaccore/r05/R05PermissionProjectionHttpTest.java) · [R05PersonnelRevocationHttpTest](../backend/src/test/java/com/municipal/rbaccore/r05/R05PersonnelRevocationHttpTest.java) · [R05RoleAuthorizationBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r05/R05RoleAuthorizationBoundaryTest.java) · [R05RoleAuthorizationHttpTest](../backend/src/test/java/com/municipal/rbaccore/r05/R05RoleAuthorizationHttpTest.java)

- **TC-R05 边界**。路由为空、缺少操作上下文或锁后失权时拒绝写入。　[R05PreflightTemplateTest](../backend/src/test/java/com/municipal/rbaccore/infrastructure/web/R05PreflightTemplateTest.java) · [R05ManagementWriteGuardTest](../backend/src/test/java/com/municipal/rbaccore/r05/R05ManagementWriteGuardTest.java)

**函数式工程**

- [管理准入](../functional/backend/src/test/java/com/municipal/rbaccore/r05/R05FunctionalManagementRouteTest.java)　函数式管理门禁要求同应用且完整启用。

</details>

## 2. 工作台、导航与个人权限

### R06 · 查看个人工作台并进入应用

| 场景 | 操作 | 预期 |
| --- | --- | --- |
| TC-R06-A | 分别用未登录、仅有 RBAC 登录资格的账号访问工作台，追加他人的 userId。 | 未登录返回 401。登录后只取本人资料、可用应用和本人成功登录，不能查询他人记录。首页不发人员、组织统计、全局日志或应用管理请求。 |
| TC-R06-B | 配置多个应用和同名权限，分别测试授权匹配、缺少登录资格、停用、撤权。 | 仅已启用且本人具备相应登录资格的应用可见。撤权后再次请求，应用列表和最近使用同步移除。 |
| TC-R06-C | 按名称或编码搜索，覆盖首末页、无匹配、负页码和超大页大小。 | 先筛选再计数分页，空列表有提示，非法分页返回 400。 |
| TC-R06-D | 分别打开有地址、缺地址、非法地址的入口，检查手机布局。 | 仅有效 HTTP(S) 地址可在新标签页打开，不附加令牌。当前系统不跳转，缺地址或非法地址没有链接。窄屏无横向溢出。 |
| TC-R06-E | 本人重复成功登录，穿插他人登录。模拟审计不可用或请求失败。 | 最近五个应用去重，管理端上次登录显示时间与掩码 IP。无记录与读取失败有不同提示，审计故障仍能查看入口，翻页失败后按原条件重试失败页。 |

<details>
<summary>TC-R06 对应源码与断言</summary>

- **TC-R06-A 至 E**。仅登录、本人隔离、九个外部应用的登录资格、停用和撤回、最近五个不同应用随撤权更新、搜索及分页见[工作台 HTTP](../backend/src/test/java/com/municipal/rbaccore/r06/R06WorkbenchHttpTest.java)。[首页单元](../frontend/tests/r06-workspaces.test.mjs)检查请求范围，[多应用渲染](../frontend/render-tests/r06-workbench.spec.mjs)检查同首字应用的名称、编码和入口、搜索、翻页失败重试、审计不可用提示、普通跳转和窄屏。故障与重试见 [R07](../frontend/tests/r07-workspaces.test.mjs)。

- 前端单元补充用例　[r06-workspaces](../frontend/tests/r06-workspaces.test.mjs)

- **TC-R06 边界**。审计服务故障时保留应用列表、分页结果及历史不可用提示。　[R06WorkbenchFallbackTest](../backend/src/test/java/com/municipal/rbaccore/infrastructure/logging/R06WorkbenchFallbackTest.java)

**函数式工程**

- [个人工作台](../functional/backend/src/test/java/com/municipal/rbaccore/r06/R06FunctionalPersonalWorkbenchTest.java)　仅登录员工可查自己的应用但不能读取全公司人员。

</details>

### R07 · 按权限显示菜单和操作入口

- **前提与输入**　只有登录权、只有查询能力、读写能力齐全、撤权以及查询超时等账号或状态。
- **操作**　检查侧栏、个人工作台、直接 URL、查询和保存失败。
- **预期**　只显示获权的菜单与操作。直接提交未授权写入返回 403，原记录保持不变。缺少资料或加载失败时不能显示为正常的空列表。菜单基础读取见 TC-R22。

<details>
<summary>TC-R07 对应源码与断言</summary>

- **TC-R07，导航准入、只读与撤权。** Vue 实际页面从登录、侧栏和直达路由操作。导航白盒 `导航仅请求一次本人能力，下一导航仍读取最新撤权结果` 断言 `/api/me` 重读和路由重定向。构建渲染模拟资源只读、无映射读权和保存收到 403，分别断言隐藏、无权请求缺席及立即刷新能力。无权写的服务端结果由 R05/R26 HTTP 契约验证。 [导航单测](../frontend/tests/r07-navigation.test.mjs) · [页面构建渲染](../frontend/render-tests/r07-permission-actions.spec.mjs) · [管理授权 HTTP](../backend/src/test/java/com/municipal/rbaccore/r05/R05ManagementAuthorizationHttpTest.java)
- **TC-R07，失败、零项与布局。** 读取失败不会把旧映射或零项当成功，撤权后旧按钮关闭，恢复可重试。独立 Chrome 场景在 390–1280 px 检验管理路由可见及无页面横向溢出，通过真实 `GET/PUT /api/users/{id}/roles` 在模拟失败后回读原授权 `[4]`，重试成功后回读 `[4,8]`。页面提示、布局和浏览器状态需要浏览器断言，后端 HTTP 只验证实际权限和持久状态。 [资源视图单测](../frontend/tests/r07-resource-workspace.test.mjs) · [浏览器验收](../frontend/e2e/r07-navigation-and-retry.spec.mjs)

- 后端补充用例　[R07FrontendWorkspaceBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r07/R07FrontendWorkspaceBoundaryTest.java) · [R07RoleWorkbenchHttpTest](../backend/src/test/java/com/municipal/rbaccore/r07/R07RoleWorkbenchHttpTest.java)
- 前端单元补充用例　[r07-audit](../frontend/tests/r07-audit.test.mjs) · [r07-department-workspace](../frontend/tests/r07-department-workspace.test.mjs) · [r07-selection-retry](../frontend/tests/r07-selection-retry.test.mjs) · [r07-member-list](../frontend/tests/r07-member-list.test.mjs) · [r07-role-workspace](../frontend/tests/r07-role-workspace.test.mjs) · [r07-workspaces](../frontend/tests/r07-workspaces.test.mjs)
- 页面渲染补充用例　[r07-applications](../frontend/render-tests/r07-applications.spec.mjs) · [r07-login-render](../frontend/render-tests/r07-login-render.spec.mjs)
- 浏览器补充用例　[r07-prototype-alignment](../frontend/e2e/r07-prototype-alignment.spec.mjs)

**函数式工程**

- [菜单可见性](../functional/backend/src/test/java/com/municipal/rbaccore/r07/R07FunctionalNavigationTest.java)　仅授予详情查看权时不显示列表菜单。撤回人员列表读取权后对应入口消失。

</details>

### R08 · 查看本人或其他员工的有效权限

| 用例 | 前置与操作 | 预期 |
| --- | --- | --- |
| TC-R08-A | 比较无授权、单一有效角色、两个有效角色授同一权限和不同应用有同名权限的本人及人员详情。 | 同一应用内权限去重并显示来源，不同应用分别显示。本人页和人员弹窗中，「系统管理员」与「业务主管 继承自 组织查询员」各占一个蓝底标签。窄屏可展开查看编码。无有效权限时显示成功的空结果。 |
| TC-R08-B | 逐一撤销重复来源，或停用角色、调动使部门角色不适用。另准备未开放应用的权限。 | 尚有有效来源时保留，失去最后一个有效来源后移除。停用与不适用来源不提供有效权限，未开放应用与可通行权限区分。 |
| TC-R08-C | 分别以缺详情读取权的账号、获授读取权的局部领导和共同根账号查看人员。选择同部门、下级部门、范围外及未知目标，再模拟读取故障。 | 有独立读取权即可查看全组织员工，未知目标返回 404。授权撤回后原会话下一请求返回 403。前端仅在获授时显示有效权限按钮，读取失败与空结果分别显示。 |
| TC-R08-D | 仅授予 RBAC 登录资格，从侧栏进入「我的权限」。随后直接刷新页面，分别模拟会话失效后导航及详情读取时登录资格撤回。 | 侧栏最后一组为「个人中心」，其中「我的权限」打开本人有效权限页面。有效会话可刷新进入，确认失去登录资格后回到登录页并卸载旧详情。 |

HTTP 与前端渲染覆盖见[有效权限 HTTP](../backend/src/test/java/com/municipal/rbaccore/r08/R08EffectivePermissionHttpTest.java)及[权限渲染](../frontend/render-tests/r08-effective-permissions.spec.mjs)。有效权限、关联应用和已授角色分别返回。停用应用以及停用角色保留状态，无有效权限时返回空并集。人员详情需要独立读取权，具备时全组织可查。

<details>
<summary>TC-R08 对应源码与断言</summary>

- **TC-R08-A，本人与人员有效权限并集及来源。** `R08EffectivePermissionHttpTest` 在隔离 MySQL 中经 Controller 验证：同一权限多角色时只出现一次并保留两个来源角色；人员详情返回直接权限与来源、已授角色和关联应用状态，并用 `login` 标记登记的登录资格。本人入口使用 `/api/me/permissions`，人员入口使用 `/api/users/{id}/permissions`。 [有效权限 HTTP](../backend/src/test/java/com/municipal/rbaccore/r08/R08EffectivePermissionHttpTest.java)
- **TC-R08-B，提交后重算与停用。** 同例撤单个来源仍保留权限，撤完全部来源即失效，旧JWT下一请求重算；停用角色仅移除其来源，停用外部应用仅移除该应用权限而保留 RBAC 权限；部门可用角色关系由拒绝改为允许时即时生效。独立人员详情权获授后跨部门可读，撤回后原令牌返回 403。覆盖未知人员 404、无有效权限空集合。前端覆盖跨部门详情、无权隐藏、403、500、已授角色状态和会话失效。 [权限渲染](../frontend/render-tests/r08-effective-permissions.spec.mjs) · [真实浏览器独立授权验证](../frontend/e2e/r08-employee-permissions.spec.mjs)
- **TC-R08-D，本人权限导航。** Chrome 构建渲染使用模拟 HTTP，验证仅有登录资格时也可从侧栏进入「我的权限」。同时具备人员目录、角色目录及审计读取权时，「个人中心」作为最后一组独立展示，「人员管理」位于「组织管理」。进入后才加载本人权限，支持直接刷新。导航校验失败或详情读取时确认撤回登录资格，均回到登录页。 [本人权限渲染](../frontend/render-tests/r08-effective-permissions.spec.mjs)
- **验证范围。** 人员详情已在真实浏览器连接隔离后端验证。本人菜单路由和读取失败界面以模拟 HTTP 验证。

- **TC-R08 边界**。同路径写接口和不同路径读接口均不能推导出人员菜单，未登记的应用不展示。　[R08DddNavigationSourceTest](../backend/src/test/java/com/municipal/rbaccore/r08/R08DddNavigationSourceTest.java) · [R08FullPowerNavigationSourceTest](../backend/src/test/java/com/municipal/rbaccore/r08/R08FullPowerNavigationSourceTest.java) · [R08PermissionProjectionBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r08/R08PermissionProjectionBoundaryTest.java)

**函数式工程**

- [权限来源](../functional/backend/src/test/java/com/municipal/rbaccore/r08/R08FunctionalPermissionProjectionBoundaryTest.java)　未登记应用不展示，历史错配不能获得人员菜单。

</details>

## 3. 组织与人员

### R09 · 查询部门和员工

#### 部门目录与人员筛选

- **前提与输入**　准备两个同级部门及各自的下级，包含重名人员、停用人员和持有相同角色的员工。分别用有权和无权的账号查询，另测含通配符的关键词、不存在和已删除的部门。
- **操作**　读取完整目录，再查询其他分支和组合过滤。
- **预期**　返回真实父子关系及符合全部条件的分页结果。人员条目返回已登记的完整电话号码，未登记为 null。没有读取权时返回 403。指定不存在的部门返回 404。只查直属员工时，缺少部门编号返回 400。
- JPA 部门范围用例。用根、部门、项目和兄弟部门组成夹具。向上查询返回自身及有效祖先，向下查询返回自身及有效后代。不存在或已删除的起点返回空集。用隔离事务模拟有子项的墓碑，分别核对向上和向下的递归路径都止于墓碑。 [部门目录和 JPA 范围用例](../backend/src/test/java/com/municipal/rbaccore/r09/R09OrganizationDirectoryHttpTest.java)

<details>
<summary>TC-R09 部门目录与人员筛选的源码与断言</summary>

- **TC-R09 正常**。真实 `GET /api/users` 和 `GET /api/departments/tree` 从局部账号读取全组织，核对原父链、直属/含子树和角色、启停、关键词条件，计数与实际 ID 对齐，停用角色仍可依保存关系筛人。 [R09_DepartmentAndRoleMembers、R09_ReadsFullTreeAndPersonDirectory](../backend/src/test/java/com/municipal/rbaccore/r09/R09PersonnelDirectoryHttpTest.java) · [R09_DirectoryShowsStoredPersonSummary](../backend/src/test/java/com/municipal/rbaccore/r09/R09OrganizationDirectoryHttpTest.java)
- **TC-R09 异常与边界**。参数非法为 400，未知或墓碑部门 404，未知角色和无匹配关键字为空页，合法上限页码无条目且总数保留。真实 JPA 查询验证递归含自身、起点不存在为空、墓碑阻断父子遍历。目录为读取操作，无业务写入回滚。 [R09_MemberQueryValidation、R09_RejectsInvalidPersonnelFilters](../backend/src/test/java/com/municipal/rbaccore/r09/R09PersonnelDirectoryHttpTest.java) · [R09_UserSearchRejectsDepartmentTombstone、R09_RecursiveDepartmentQueriesStopAtTombstones](../backend/src/test/java/com/municipal/rbaccore/r09/R09OrganizationDirectoryHttpTest.java)
- **TC-R09 组织边界**。组织缺少[可信根](../backend/src/test/java/com/municipal/rbaccore/r09/R09TrustedRootBoundaryTest.java)或[本人任职节点](../backend/src/test/java/com/municipal/rbaccore/r09/R09DepartmentProjectionScopeTest.java)时拒绝构造目录。[部门搜索](../frontend/tests/r09-department-search.test.mjs)保留匹配项的祖先，并按子树连续显示。

- 后端补充用例　[R09PersonnelQueryValidationTest](../backend/src/test/java/com/municipal/rbaccore/r09/R09PersonnelQueryValidationTest.java)
- 前端单元补充用例　[r09-department-workspace](../frontend/tests/r09-department-workspace.test.mjs) · [r09-workspaces](../frontend/tests/r09-workspaces.test.mjs)

- **TC-R09 边界**。限定的查询范围为空时，人员页和总数均为空。　[R09FullPowerEmptyPersonnelScopeTest](../backend/src/test/java/com/municipal/rbaccore/r09/R09FullPowerEmptyPersonnelScopeTest.java)

**函数式工程**

- [组织树与人数](../functional/backend/src/test/java/com/municipal/rbaccore/r09/R09FunctionalDepartmentTreeTest.java)　从指定根按编号先序展示并汇总人数，空的非叶节点仍不可删除。
- [全公司目录](../functional/backend/src/test/java/com/municipal/rbaccore/r09/R09FunctionalCompanyDirectoryTest.java)　人员目录按全公司分页且指定不存在的部门不返回全量。
- 补充验证　[DDD 空范围及筛选](../backend/src/test/java/com/municipal/rbaccore/r09/R09DddDirectoryJpaTest.java)

</details>

#### 管理员排序与分页

- **前提与输入**　真实初始化来源含唯一 BOOTSTRAP 管理员（工号可自定义），其余为员工；默认列表、翻页、按不含管理员的部门直属筛选。
- **操作**　读取人员列表各页并与数据库核实首条及顺序。
- **预期**　管理员按初始化来源识别并置于数据库分页前首位，工号可自定义；其余按 id 稳定升序，跨页 ID 无重复；筛选排除管理员时不插回。没有 BOOTSTRAP 来源时，按 ID 升序返回首页，不凭工号置顶。 [管理员排序](../backend/src/test/java/com/municipal/rbaccore/r09/R09InitialAdministratorOrderingHttpTest.java)

<details>
<summary>TC-R09 管理员排序与分页的源码与断言</summary>

- **TC-R09-A，管理员置顶与稳定分页。** `R09InitialAdministratorOrderingHttpTest.R09_InitialAdminOrdering` 在真实导入的万人库中按 `import_sources` 的 BOOTSTRAP 来源识别管理员，验证自定义工号仍固定首位、跨页ID无重复、选择不含管理员的部门直属筛选后不插回且其余按 ID 升序。 [管理员排序](../backend/src/test/java/com/municipal/rbaccore/r09/R09InitialAdministratorOrderingHttpTest.java)
- **TC-R09-B，缺少初始化来源。** `R09_WithoutBootstrapSource` 暂时将来源改为普通员工，通过 HTTP 读取首页两条，与数据库按 ID 升序选取的前两条核对，最后恢复来源。

- **TC-R09 边界**。核对三种实现的分页与计数查询，仅内容页按人员顺序排序。　[R09PersonnelCountOrderTest](../backend/src/test/java/com/municipal/rbaccore/r09/R09PersonnelCountOrderTest.java)

**函数式工程**

- [分页排序](../functional/backend/src/test/java/com/municipal/rbaccore/r09/R09FunctionalPersonnelCountOrderTest.java)　函数式人员查询只给内容页排序。

</details>

### R10 · 筛选管理列表并分页查看

同一矩阵分别适用 `GET /api/users`、`GET /api/roles`、`GET /api/users/{id}/assignable-roles`、`GET /api/api-resources` 和 `GET /api/systems/page`。

- **前提与输入**　分别准备 0、1、20、21 条和多页记录。页码 `page` 依次取默认值、0、末页、末页之后、2147483647、-1、2147483648、小数和非数字。每页条数 `size` 分别取默认值、0、1、100、101、负数和非数字。
- **操作**　对各接口分别查询，比较相邻页、排序及 total。
- **预期**　省略参数返回第 0 页、大小 20。合法输入按稳定顺序分页，超末页 `items` 为空且 `total` 保留。负数、超过 2147483647 的页码、超出 1 至 100 的每页条数和非整数输入均返回 400。可授角色总数只统计允许授予的角色。

候选快照用例在实际计数返回后暂停取页。同一隔离库中另一个 HTTP 请求启用候选，提交后恢复原查询。原响应的总数、条目数与 ID 均来自启用前，同一令牌下一次请求可读到启用后的两个候选。 [候选分页与快照源码](../backend/src/test/java/com/municipal/rbaccore/r10/R10AssignableRolesPaginationHttpTest.java)

<details>
<summary>TC-R10 对应源码与断言</summary>

- **TC-R10 正常与边界。** 五个 GET 列表分别以 0、1、20、21 条匹配数据验证缺省第 0 页及大小 20、大小 1/100、末页、超末页、int32 最大页码。比较 `total`、条目数、相邻页合并后的 ID 顺序及唯一性。 [R10ManagementPaginationContractTest.R10_ValidPagesUseSameFilteredTotal](../backend/src/test/java/com/municipal/rbaccore/r10/R10ManagementPaginationContractTest.java)
- **TC-R10 异常。** 对同五个入口分别提交负数、超 int32、小数、非数字及大小 0/101，逐项得到 400 `INVALID_ARGUMENT`。 [R10ManagementPaginationContractTest.R10_InvalidPagesReturnBadRequest](../backend/src/test/java/com/municipal/rbaccore/r10/R10ManagementPaginationContractTest.java)
- **TC-R10 快照。** 候选取页前由另一真实 HTTP 写启用候选，旧请求的数量和 ID 同属旧快照，后续同令牌请求读到更新结果。角色分页另有并发创建测试。其余三个入口有稳定分页断言，未逐个注入计数与取页之间的并发。 [候选 R10_AssignablePageKeepsCountSnapshot](../backend/src/test/java/com/municipal/rbaccore/r10/R10AssignableRolesPaginationHttpTest.java) · [角色 R10_KeepsPageSnapshot](../backend/src/test/java/com/municipal/rbaccore/r10/R10RolePaginationHttpTest.java)

- 后端补充用例　[R10ApplicationManagementContractTest](../backend/src/test/java/com/municipal/rbaccore/r10/R10ApplicationManagementContractTest.java) · [R10ApplicationQueryBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r10/R10ApplicationQueryBoundaryTest.java) · [R10ResourceContractTest](../backend/src/test/java/com/municipal/rbaccore/r10/R10ResourceContractTest.java)
- 前端单元补充用例　[r10-workspaces](../frontend/tests/r10-workspaces.test.mjs)

**函数式工程**

- [空页计数](../functional/backend/src/test/java/com/municipal/rbaccore/r10/R10FunctionalEmptyPageTest.java)　不填搜索词并查询超过末页的页码时，保留总数且不再查询列表内容。

</details>

### R11 · 按管理范围和人员级别限制写入

使用具备人员和部门读取权限的局部管理者。每类先查列表并核对标记和按钮，再请求对应的写 API。

| 对象或授权类别 | 预期 |
| --- | --- |
| 管理范围外的人员和部门 | 查询中可见。人员 `writable=false`，部门 `canCreate`、`canEdit`、`canDelete` 均为 false。直接请求写入返回 403，数据保持原值。 |
| 管理范围内的本人、同级或上级人员 | 人员 `writable=false`。查看角色仍按详情读取权限判断，写入受人员保护。 |
| 管理范围内可维护的较低级别人员，分别授予或撤销角色详情、候选、替换 API 权限 | 人员 `writable=true` 表达部门范围和人员级别满足条件。详情和候选按各自读取 API 控制，只有同时有替换权时才可提交。直接调用未授予的写 API 返回 403。 |
| 本部门、下级空节点、项目、已有员工或下级的部门、仍有历史角色归属的部门 | 部门标记按可管理范围、节点条件和对应 API 计算。本部门可新增合法下级，局部管理者不能改名或删除本部门，项目不可新增下级。有所属角色时禁删。直接删除有员工或有效下级的节点，按 TC-R12 拒绝。 |

<details>
<summary>TC-R11 对应源码与断言</summary>

- **TC-R11 正常与边界**。真实 `GET /api/users` 看见范围外人员且标记只读，本人为只读，范围内低级员工可写。两套部门视图白盒验证全树父链、真实创建/改名/删除路由及项目、可信根、占用、所属角色等标记。 [R11_DirectorySeparatesReadingAndWriting](../backend/src/test/java/com/municipal/rbaccore/r11/R11PersonnelWriteFlagsHttpTest.java) · [DDD 部门标记](../backend/src/test/java/com/municipal/rbaccore/r11/R11DddDepartmentWriteFlagsTest.java) · [Structured 部门标记](../backend/src/test/java/com/municipal/rbaccore/r11/R11StructuredDepartmentWriteFlagsTest.java) · [有角色的空部门禁止删除](../backend/src/test/java/com/municipal/rbaccore/r11/R11RoleOwnedDepartmentWriteFlagsTest.java)
- **TC-R11 异常**。范围外写角色返回 403 且原集合为空。同级人员的角色、状态及调动写均返回 403。真实 Chrome 在管理范围变化后遇到拒绝并禁用再次提交。部门占用删除由 TC-R12 的 HTTP 用例核对，部门按钮组合仍以白盒为主。 [范围拒绝后关系不变](../backend/src/test/java/com/municipal/rbaccore/r11/R11PersonnelWriteFlagsHttpTest.java) · [R11_PeerProtection](../backend/src/test/java/com/municipal/rbaccore/r11/R11ProtectedPersonnelWritesHttpTest.java) · [范围变化浏览器](../frontend/e2e/r11-management-scope.spec.mjs)

- **TC-R11 边界**。用本人、下级和缺少可信根的组织核对编辑标记与实际写入限制。　[R11FullPowerMissingRootTest](../backend/src/test/java/com/municipal/rbaccore/r11/R11FullPowerMissingRootTest.java) · [R11PersonnelTargetVisibilityTest](../backend/src/test/java/com/municipal/rbaccore/r11/R11PersonnelTargetVisibilityTest.java)

**函数式工程**

- [部门操作](../functional/backend/src/test/java/com/municipal/rbaccore/r11/R11FunctionalDepartmentAccessTest.java)　函数式部门按钮按各自路由及部门占用计算。
- [同级保护](../functional/backend/src/test/java/com/municipal/rbaccore/r11/R11FunctionalPeerProtectionTest.java)　同级保护同时限制可授查询和实际授予。

</details>

### R12 · 新增、改名和删除部门

- **前提与输入**　遍历四种部门类型的合法或非法父子组合。名称空白、1、100、101 字符及同父重名、异父同名。目标为根、空节点、有人、有效下级、仍是历史角色归属、仅有可用配置及范围外节点。
- **操作**　分别新增、改名、删除并读回。
- **预期**　合法操作提交，改名保留 ID，删除逻辑隐藏并清理节点自身的可用配置，保留共享角色和其他节点配置。历史归属仍阻止删除。非法类型或参数 400，同父重名及不可删状态 409，越界写拒绝。

<details>
<summary>TC-R12 对应源码与断言</summary>

- **TC-R12 正常**。实际 `POST/PATCH/DELETE /api/departments`（修改和删除含 ID）核对父子类型矩阵、根名修改、局部新增、严格下级改删、删除后目录隐藏，以及改名后返回真实人数。 [R12_DepartmentTypeMatrixAndRootRename、R12_DepartmentLifecycle、R12_RenamedDepartmentReportsCurrentUsage](../backend/src/test/java/com/municipal/rbaccore/r12/R12DepartmentMaintenanceHttpTest.java)
- **TC-R12 异常与边界**。空白名、非法类型及禁止字段返回 400。同父去首尾空格后的重名返回 `DEPARTMENT_NAME_CONFLICT`。匿名 401，局部操作者改本人或上级 403，未知及墓碑 404，有员工、下级或历史角色归属的节点禁删。名称长度 1 和 100 新增成功，101 新增和改名均返回 400，数据库中没有新增行且原名称不变。 [R12_DepartmentBoundaries、R12_ApiPermissionDoesNotReplaceManagerQualification](../backend/src/test/java/com/municipal/rbaccore/r12/R12DepartmentMaintenanceHttpTest.java) · [有所属角色的部门禁删](../backend/src/test/java/com/municipal/rbaccore/r12/R12DepartmentRoleDeletionHttpTest.java) · [部门规则白盒](../backend/src/test/java/com/municipal/rbaccore/r12/R12DepartmentDomainPolicyTest.java)

- 后端补充用例　[R12DepartmentTreeEntityTest](../backend/src/test/java/com/municipal/rbaccore/r12/R12DepartmentTreeEntityTest.java) · [R12OrganizationHierarchyPolicyTest](../backend/src/test/java/com/municipal/rbaccore/r12/R12OrganizationHierarchyPolicyTest.java) · [R12StructuredDepartmentPreflightTest](../backend/src/test/java/com/municipal/rbaccore/r12/R12StructuredDepartmentPreflightTest.java)
- 浏览器补充用例　[r12-prototype-alignment](../frontend/e2e/r12-prototype-alignment.spec.mjs)

- **TC-R12 边界**。分别检查可信根、严格下级、可新增节点类型和部门占用，冲突请求不能修改节点。　[R12DddDepartmentScopeTest](../backend/src/test/java/com/municipal/rbaccore/r12/R12DddDepartmentScopeTest.java) · [R12DepartmentMutationBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r12/R12DepartmentMutationBoundaryTest.java) · [R12FullPowerOrganizationBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r12/R12FullPowerOrganizationBoundaryTest.java)

**函数式工程**

- [节点操作资格](../functional/backend/src/test/java/com/municipal/rbaccore/r12/R12FunctionalNodeActionsTest.java)　节点可写范围、本人任职节点、项目叶子和角色归属共同限制操作。
- [部门校验](../functional/backend/src/test/java/com/municipal/rbaccore/r12/R12FunctionalDepartmentPreflightTest.java)　函数式预检拒绝已删除部门，新增子节点不能借用总公司类型。
- [节点改名](../functional/backend/src/test/java/com/municipal/rbaccore/r12/R12FunctionalRenameTest.java)　部门改名不能混入角色授权或只有半条关系。
- [组织根节点](../functional/backend/src/test/java/com/municipal/rbaccore/r12/R12FunctionalTrustedRootTest.java)　只有可信总部能新增分公司。

</details>

### R13 · 新增员工

- **TC-R13 函数式预检**　构造预检后清空调用方的表格行，重复预检仍返回原行号和原冲突结果。另对传入的部门索引与计数清空，确认快照仍保留原编号和标识。

#### 单人新增

使用有、无新增权限的账号分别提交 `POST /api/users`。每次只改变一项输入，检查响应、员工列表、角色关系和数据库记录。[新增员工 HTTP](../backend/src/test/java/com/municipal/rbaccore/r13/R13PersonnelCreateHttpTest.java)

| 用例 | 输入与操作 | 预期结果 |
| --- | --- | --- |
| TC-R13-A | 在可管理的部门创建员工。姓名和工号分别用去除首尾空白后为 1 或 100 个字符的值，手机号留空或填写唯一号码。 | 返回 201。保存所属部门与可选字段，初始角色为空。密码只存 BCrypt 摘要，响应和日志不含密码或手机号。 |
| TC-R13-B | 分别用英文和中文构造 72 和 73 字节的密码。另测缺少密码、未选部门、姓名或工号全为空白或长达 101 字符。 | 其他条件合法时 72 字节可创建。73 字节、必填项缺失或格式不合法返回 400，不创建员工。 |
| TC-R13-C | 缺少新增权限、选择上级或其他分支、选择已删除的部门，再用根管理员选择不存在的部门。 | 缺权限返回 403 PERMISSION_DENIED，越界返回 403 MANAGEMENT_SCOPE_DENIED，根管理员查询未知部门返回 404。均不新增员工。 |
| TC-R13-D | 新工号或手机号与他人的工号或手机号重复，分别尝试同字段、跨字段冲突。 | 返回 409 DATA_CONFLICT，原账号不变，也不留下部分记录。 |
| TC-R13-E | 创建成功后选择角色、跳过分配或提交被拒的分配。另用有新增权限的一级账号进入新增页。 | 分配另行鉴权和提交。成功后可读回角色，跳过或被拒后保留已创建账号和原有角色。一级账号能新增员工，页面隐藏初始分配入口。 |
| TC-R13-F | 打开分配页面后，由另一管理员先更改新员工的角色，再提交旧页面上的选择。 | 返回 409 USER_ROLES_CHANGED，保留先提交的角色。重新读取后可提交新选择。 |

<details>
<summary>TC-R13 单人新增的源码与断言</summary>

- **TC-R13-A/B，写入与脱敏。** `R13PersonnelCreateHttpTest` 验证：有权者在管理子树内新增，工号/姓名去空白、部门与可选手机号岗位落库，响应不含口令或手机号，口令只存BCrypt哈希；空白手机号存空值。前后端校验口令上限为 72 个 UTF-8 字节，覆盖未超限和超限的多字节口令。缺新增API返回403 PERMISSION_DENIED；越界部门返回403 MANAGEMENT_SCOPE_DENIED；共同根范围请求未知部门404；工号或手机号冲突、非法输入均整体回滚且用户数不变。前端渲染核对新增入口仅在具备写API时显示，提交归一化字段并刷新列表。渲染及端到端覆盖新增后直接分配初始角色，渲染额外覆盖跳过分配。人员目录回读电话号码。 [新增员工 HTTP](../backend/src/test/java/com/municipal/rbaccore/r13/R13PersonnelCreateHttpTest.java) · [新增员工渲染](../frontend/render-tests/r13-create-user.spec.mjs) · [真实浏览器新增及回读](../frontend/e2e/r13-create-user.spec.mjs)
- **未验证：** 并发唯一冲突的独立注入、课程档案同步（课程为独立库，本入口不触碰）。

- **TC-R13 边界**。核对姓名、工号与手机号规范化，写入异常时验证业务错误响应。　[R13PersonnelWriteBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r13/R13PersonnelWriteBoundaryTest.java)

**函数式工程**

- [登录标识核验顺序](../functional/backend/src/test/java/com/municipal/rbaccore/r13/R13FunctionalIdentifiersTest.java)　工号优先核验，空白和重复手机号不产生额外查询。
- [新增校验](../functional/backend/src/test/java/com/municipal/rbaccore/r13/R13FunctionalCreateIdentifiersTest.java)　空手机号与同人同号只查一次且拒绝已删除部门。

</details>

#### Excel 批量新增

| 用例 | 操作与预期 |
| --- | --- |
| TC-R13-G 模板与行数 | 用两个管理范围不同的账号分别下载。可选部门与各自范围一致。首行表头不计入人数，空表和第 501 名被拒绝，1 名与 500 名可读取，文本工号保留前导零。 |
| TC-R13-H 预检 | 用工号重复、手机号占用、跨行工号与手机号相同、越权部门、错误列和公式分别上传。行级错误给出原行号及修正原因，文件级错误明确提示。不创建员工。 |
| TC-R13-I 确认与回滚 | 确认时重查最新目录、权限和登录标识。有效批次返回 201，每人独立保存口令哈希，无角色。模拟第二行写入冲突，验证第一行也不存在，审计不含口令。 |
| TC-R13-J 上传边界 | 缺少文件、超过 2 MiB 或读取失败均返回 400，提示原因且不泄露文件路径。分别测试含宏、无工作表、无表头、压缩包内超过 128 项或展开后超过 16 MiB 的文件，均拒绝导入。 |
| TC-R13-K 部门变更 | 使用同一行工号和手机号相同的合法表格。预检通过后删除目标部门，再下载的模板不含该部门，旧表预检指出错误行，确认返回 400，员工总数不变。 |
| TC-R13-L 批次校验 | 在 DDD 和 FullPower 中将已删除部门与有效部门的员工放在同一批次。只查询有效行的登录标识，整批拒绝且不生成口令。FullPower 另验证成功登记的批次不能重复登记。 |

[表格边界](../backend/src/test/java/com/municipal/rbaccore/infrastructure/excel/R13EmployeeWorkbookTest.java) · [上传校验](../backend/src/test/java/com/municipal/rbaccore/api/user/R13EmployeeUploadContractTest.java) · [DDD 批次校验](../backend/src/test/java/com/municipal/rbaccore/r13/R13DddEmployeeBatchTest.java) · [FullPower 批次登记](../backend/src/test/java/com/municipal/rbaccore/r13/R13FullPowerEmployeeBatchTest.java) · [HTTP 契约](../backend/src/test/java/com/municipal/rbaccore/r13/R13EmployeeImportHttpTest.java) · [真实浏览器](../frontend/e2e/r13-user-import.spec.mjs) · [页面交互](../frontend/render-tests/r13-user-import.spec.mjs) · [表格预检快照](../functional/backend/src/test/java/com/municipal/rbaccore/r13/R13FunctionalEmployeeImportDecisionTest.java)

### R14 · 编辑员工资料

| 用例 | 操作与预期 |
| --- | --- |
| TC-R14-A | 分别用无编辑权、越界和有权账号打开人员列表。只有可编辑行出现按钮。取消不提交，姓名为空白禁用保存，连续提交只发一次请求。 |
| TC-R14-B | 保留原号、换新号、使用本人工号作为手机号、清空手机号和岗位。成功返回 204，无响应体。未提交的新搜索词不改变保存后的列表查询，检查新旧登录标识、签名、审计、角色、部门和停用状态。 |
| TC-R14-C | 分别缺少一个键、混入工号或角色、传错误类型以及超长文本。返回 400。手机号在去除首尾空白及控制字符后与他人工号或手机号冲突返回 409。原记录不变，页面保留冲突草稿。 |
| TC-R14-D | 未登录返回 401。越权、受保护人员及等待根锁时撤回编辑权返回 403。全局操作者访问不存在的人员返回 404。两人并发争用同号只能有一人成功。 |

<details>
<summary>TC-R14 对应源码与断言</summary>

[真实 HTTP、并发和锁后重验](../backend/src/test/java/com/municipal/rbaccore/r14/R14PersonnelProfileHttpTest.java) · [实体校验](../backend/src/test/java/com/municipal/rbaccore/r14/R14PersonnelProfileBoundaryTest.java) · [页面交互与失权](../frontend/render-tests/r14-edit-user.spec.mjs)

**函数式工程**

- [手机号唯一性](../functional/backend/src/test/java/com/municipal/rbaccore/r14/R14FunctionalPhoneOwnershipTest.java)　本人沿用手机号可保存但命中其他账号时拒绝。

</details>

### R15 · 停用或调动员工

- **前提与输入**　目标包含本人、同级、较低级与上级。目标部门分别是本部、下级、外部、不存在和已删除的部门。账号持有适用与不适用部门角色。
- **操作**　逐类停用或调动，核对旧 JWT、归属、职位和角色。
- **预期**　范围和级别均满足才提交。合法调动保留人员 ID 与职位。两处任职节点均适用的部门角色保留，其他部门关联同事务撤回。调入允许该角色的新部门时，原先失效的授权不会自动生效。根管理员调入未知部门返回 404。已删除节点不在有效管理范围，调入返回 403。失败保留原部门与角色，停用使令牌失效。

<details>
<summary>TC-R15 对应源码与断言</summary>

- **调动后的角色保留与撤回。** 真实 HTTP 核对两个已配置节点间保留角色、调到未配置节点时撤回、回迁保持撤回。原节点已失效的历史关系在调往允许节点时也撤回。 [部门角色调动](../backend/src/test/java/com/municipal/rbaccore/r15/R15RoleTransferCleanupHttpTest.java)

- **TC-R15 正常**。真实 `PATCH /api/users/{id}/status` 后旧会话访问和再登录为 401，原部门和角色读库保持。真实 `PUT /api/users/{id}/department` 调动至直属或下级并读回相同人员 ID 和最新部门，仅撤去不再适用的部门角色。 [R15_DisableEndsSessionAndLogin、R15_MovesWithinDoubleScope](../backend/src/test/java/com/municipal/rbaccore/r15/R15PersonnelStatusAndTransferHttpTest.java) · [R15_DepartmentAssignmentAndTransfer](../backend/src/test/java/com/municipal/rbaccore/r15/R15RoleTransferCleanupHttpTest.java)
- **TC-R15 异常与边界**。重复停用幂等，尝试用此接口启用为 400。源或目标越界拒绝，根管理员操作未知部门为 404，数据库原归属和角色保持。本人、同级和上级受保护。已删除目标不属于有效范围，返回 403 MANAGEMENT_SCOPE_DENIED。原会话读回部门不变，查库核对角色保留。 [R15_MovesWithinDoubleScope、R15_RejectsSelfAndGlobalAdministratorChanges](../backend/src/test/java/com/municipal/rbaccore/r15/R15PersonnelStatusAndTransferHttpTest.java) · [角色和任职的一次聚合变更](../backend/src/test/java/com/municipal/rbaccore/r15/R15PersonnelTransferAggregateTest.java) · [调动到墓碑部门白盒](../backend/src/test/java/com/municipal/rbaccore/r15/R15DddPersonnelTransferBoundaryTest.java)

- **TC-R15 边界**。调入已删除部门失败。停用账号保留角色记录，但不再提供授权。　[R15FullPowerTransferBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r15/R15FullPowerTransferBoundaryTest.java) · [R15FullPowerPersonnelTransferBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r15/R15FullPowerPersonnelTransferBoundaryTest.java)

**函数式工程**

- [跨部门撤回计划](../functional/backend/src/test/java/com/municipal/rbaccore/r15/R15FunctionalTransferTest.java)　调动仅保留在原部门和目标部门均适用的角色，不按启停状态撤销。
- [调动预检](../functional/backend/src/test/java/com/municipal/rbaccore/r15/R15FunctionalTransferGateTest.java)　缺少请求路由时拒绝人员调动预检。

</details>

## 4. 应用、接口与权限目录

### R16 · 管理应用登记

#### 登记、编辑与启停

- **前提与输入**　以可信根直属有效五级管理员分别准备同时有新增和修改权限、缺少其中一项的账号。准备新编码、已有编码、空白或超长名称、合法地址、含凭据或片段的地址及非 HTTP(S) 地址。
- 页面。获准新增时，加号与按钮垂直中心偏差不超过 1 像素，与文字相隔至少 6 像素。点击「新增应用」打开登记弹窗。
- **操作**　新增第三个应用。查看创建结果及列表，检查固定登录资格和角色授权。修改名称及地址，清空地址，再停用、启用并按状态筛选。
- **预期**　成功返回 201。管理员仍在应用列表，新应用默认启用，自动生成顶层 `LOGIN`，不自动授予角色。无业务接口也能启用。地址未提供时可留空，单独改名保留原地址，地址传空字符串时清空。输入不合法返回 400，重复编码返回 409，缺权限返回 403。

<details>
<summary>TC-R16 登记、编辑与启停的源码与断言</summary>

- **TC-R16 正常及边界。** 核对创建的应用编号和状态、登录资格、启停后的原授权，以及长度上限、搜索和分页。 [R16ApplicationManagementContractTest 的 CreateReviseRemoveAndRestore、ValidBoundariesAndCurrentState](../backend/src/test/java/com/municipal/rbaccore/r16/R16ApplicationManagementContractTest.java)
- **TC-R16 异常。** 未认证返回 401，缺少维护权限或尝试停用未知应用返回 403。重复编码返回 409 `APPLICATION_CODE_CONFLICT`，超长、空白、非法地址和错误类型返回 400。检查没有残留记录或部分更新。 [R16ApplicationManagementContractTest 的 RejectUnauthorizedAndUnknown、AccessPrecedesInvalidInput、RejectConflictAndInvalidFields](../backend/src/test/java/com/municipal/rbaccore/r16/R16ApplicationManagementContractTest.java)
- **TC-R16 浏览器和离线边界。** 构建渲染检查新增应用按钮的加号居中和文字间距、单一启停列、按状态筛选、登记后停留列表、编辑及启停。首次目录只登记 RBAC、课程独立接入另由 TC-R36、TC-R31 验证。 [R16 应用管理页面](../frontend/render-tests/r16-applications.spec.mjs)

- 后端补充用例　[R16ApplicationPersistenceBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r16/R16ApplicationPersistenceBoundaryTest.java) · [R16ExternalIdentityContractTest](../backend/src/test/java/com/municipal/rbaccore/r16/R16ExternalIdentityContractTest.java) · [R16ResourceContractTest](../backend/src/test/java/com/municipal/rbaccore/r16/R16ResourceContractTest.java)
- 脚本补充用例　[test_r16_deployment_bindings](../scripts/tests/test_r16_deployment_bindings.py)

- **TC-R16 登记授权**。使用直属根部门且有新增权限的账号，级别不足时返回 403 `MANAGEMENT_SCOPE_DENIED`。升至五级但缺修改权限时返回 403 `PERMISSION_DENIED`，补齐授权后登记成功。
- **TC-R16 地址**。端口为 1、65535 的地址可保存，清空后回读 `entryUrl` 为空。端口为 0、65536，地址含账号密码、片段或协议不受支持时拒绝登记。给 RBAC 自身或缺少登录资料的外部应用设置地址时返回 400，同次提交的名称不变。 [R16_applicationEntry](../backend/src/test/java/com/municipal/rbaccore/r16/R16ApplicationManagementContractTest.java)
- **TC-R16 函数式**。[登录定义与入口地址](../functional/backend/src/test/java/com/municipal/rbaccore/r16/R16FunctionalApplicationRegistrationTest.java)验证固定登录资格置顶且无接口映射，空白地址不产生链接，保留有效地址的端口和查询参数。
- [启停与入口条件](../functional/backend/src/test/java/com/municipal/rbaccore/r16/R16FunctionalApplicationUpdateTest.java)　启用才复核配置，外部地址清空与省略含义不同，内置应用拒绝地址。

</details>

#### 删除未使用的应用

| 用例 | 操作与预期 |
| --- | --- |
| TC-R16-A 空登记 | 分别在启用和停用状态删除仅有默认登录资格的应用，核对登记、资料和登录资格一起移除。同编码重建不复用旧会话。 |
| TC-R16-B 引用保护 | 对 RBAC、自有业务接口、非登录权限及已被引用的登记尝试删除。返回 409，重新查询时原有配置仍在。 |
| TC-R16-C 权限与确认 | 缺少独立删除权限、级别不足或不在可信根时拒绝。界面取消不发出删除请求，操作失败保留原行。 |
| TC-R16-D 删除回滚 | 在隔离库让应用主记录删除触发引用冲突。接口返回 409 `DATA_CONFLICT`，回读应用、入口资料和登录资格，三者均保留。 |

[HTTP 契约](../backend/src/test/java/com/municipal/rbaccore/r16/R16ApplicationDeletionContractTest.java) · [真实浏览器](../frontend/e2e/r16-application-delete.spec.mjs) · [页面交互](../frontend/render-tests/r16-application-delete.spec.mjs) · [函数式决策](../functional/backend/src/test/java/com/municipal/rbaccore/r16/R16FunctionalRegistrationDeletionTest.java)

### R17 · 登记应用接口

使用有权配置的管理员，准备一个新应用和一个已有 API 的应用。每次操作前后读取应用配置快照，核对 API、权限映射和角色授权。

| 输入与操作 | 预期 |
| --- | --- |
| 手工登记 HTTP 方法及合法路径模板，再以另一方法登记同一路径。 | 两条路由可独立勾选。保存前重读没有变化，保存后可查到两条记录。 |
| 非法方法、空路径、路径含空白、查询串或片段、长度超过 512，或方法与路径组合重复。 | 前端拒绝添加并保留草稿。直接提交非法路由、重复路由或错误引用返回 400。 |
| 分别预览合法 OpenAPI 3 JSON 和 YAML，预览后关闭、选零项、部分或全部加入。 | 预览返回解析出的操作。关闭或选零项不改目录，部分或全部选择仅改变当前草稿，保存后才可读到实际新增项。 |
| 导入不含 operationId 的接口，或导入已停用的同一路由。 | 同一路由只保留一条，原启停状态不变。 |
| 预览空白、超限、格式错误的文档，或含重复键、集合别名、外部路径引用、重复路由、零项或超过 1000 项操作的规范。 | 返回 400，已有 API、映射和角色关系保持原值。使用合法文档验证 1 项及 1000 项的边界。 |
| 修改已登记的路径。先新增替代路由、重新映射，再显式停用原路由并保存。 | 原路由保留原 ID 及方法、路径，新路由和映射可读回。直接从保存请求删除既有路由时返回 400，其他应用不受影响。 |

<details>
<summary>TC-R17 对应源码与断言</summary>

- **TC-R17 正常。** `GET /api/systems/{id}/configuration` 读目录和指纹，`POST .../import` 的合法 JSON 预览返回 `GET /documents` 且库中 API 数不变。`POST .../save` 保存手工 API，停止旧路由后保留其 ID，权限关联明确转向不同 ID 的新路由。 [R17ApplicationConfigurationContractTest 的 SnapshotAndReadOnlyImport、SaveManualRouteAndKeepPreviousIdentity、RevokeMappingAndRetainApi](../backend/src/test/java/com/municipal/rbaccore/r17/R17ApplicationConfigurationContractTest.java)
- **TC-R17 异常与边界。** 删除已有路由返回 400 `APPLICATION_CONFIGURATION_INVALID` 并保留原 API。白盒解析接受有效 YAML 及 1、1000 项，拒绝 0、1001 项、重复键、重复的方法与路径组合、缺字段、外链、坏方法结构与非法路径，解析失败用 `OPENAPI_INVALID` 表示。 [R17ApplicationConfigurationContractTest](../backend/src/test/java/com/municipal/rbaccore/r17/R17ApplicationConfigurationContractTest.java) · [R17OpenApiImportBoundaryTest.R17_OpenApiGrammar](../backend/src/test/java/com/municipal/rbaccore/r17/R17OpenApiImportBoundaryTest.java)
- **TC-R17 浏览器边界。** 浏览器渲染测试核对空选、部分勾选、全选和重复导入，已有停用路由不重复添加或自动启用。连接真实后端的浏览器用例核对手工登记、导入、保存及回读。畸形规范由解析器白盒测试覆盖。 [R17 配置页渲染](../frontend/render-tests/r17-application-configuration.spec.mjs) · [R17 登记至保存浏览器](../frontend/e2e/r17-api-registration.spec.mjs)

**函数式工程**

- [OpenAPI导入](../functional/backend/src/test/java/com/municipal/rbaccore/r17/R17FunctionalOpenApiImportTest.java)　同一路径可登记不同方法，重复路由拒绝导入。

</details>

### R18 · 维护权限树和接口映射

- **前提与输入**　合法树、按钮父节点、自指、间接环、未知、重复或跨系统映射，API 型权限的空映射或停用接口。
- **操作**　按条件保存草稿，再核对原 ID、映射和角色选项。
- **预期**　合法变更提交后可以查到。权限树或映射无效时返回 400，旧关联完整保留。已登记权限的编码与 ID 不变。

领域白盒用例向 `Permission.replaceApis` 传入已装载的 API 和完整的请求 ID 集合。包含其他应用、漏装或装载了数量相同的错误 ID 时应抛出 `INVALID_MAPPING`，原映射保持。领域构造同样拒绝跨应用的映射。同应用的停用 API 可保留为配置，完整的空集合可清空映射。 [DDD 映射不变量测试](../backend/src/test/java/com/municipal/rbaccore/r18/R18PermissionMappingAggregateTest.java)

<details>
<summary>TC-R18 对应源码与断言</summary>

- **FullPower 领域测试。** 权限对象拒绝跨应用映射且保留自身关系，合法重提可恢复当前映射。 [满血映射不变量](../backend/src/test/java/com/municipal/rbaccore/r18/R18FullPowerPermissionAggregateTest.java)

- **TC-R18 正常及状态。** 应用配置保存后核对原权限编码和 ID。资源入口读取树及映射，`PATCH /api/permissions/{id}` 分别保留未传字段、显式移回根级及停用。`PUT /api/permissions/{id}/apis` 保存、重复提交、清空并读回。 [R18ApplicationConfigurationContractTest.R18_ConfigurationSaveRetainsPermissionIdentity](../backend/src/test/java/com/municipal/rbaccore/r18/R18ApplicationConfigurationContractTest.java) · [R18ResourceContractTest 的 ReadsTreesAndMappings、PersistsNodeAndMappingChanges](../backend/src/test/java/com/municipal/rbaccore/r18/R18ResourceContractTest.java)
- **TC-R18 异常与边界。** 通过资源维护接口停用固定登录资格或在其下挂载权限时返回 400，登录资格仍启用且没有子项。拒绝未知或重复关联、按钮父节点、自指、循环和非法类型。配置保存不支持启用 API 权限无有效映射，错误后读回原配置。跨应用父引用的损坏数据在读取时返回 409，不返回其他应用节点。实体和领域测试各检查同应用和树规则。 [R18ApplicationConfigurationContractTest.R18_InvalidConfigurationReferences](../backend/src/test/java/com/municipal/rbaccore/r18/R18ApplicationConfigurationContractTest.java) · [R18ResourceContractTest.R18_RejectsInvalidInputAndTrees](../backend/src/test/java/com/municipal/rbaccore/r18/R18ResourceContractTest.java) · [R18PermissionTreeIntegrityHttpTest](../backend/src/test/java/com/municipal/rbaccore/r18/R18PermissionTreeIntegrityHttpTest.java) · [R18PermissionTreeEntityTest](../backend/src/test/java/com/municipal/rbaccore/r18/R18PermissionTreeEntityTest.java) · [R18PermissionTreeAggregateTest](../backend/src/test/java/com/municipal/rbaccore/r18/R18PermissionTreeAggregateTest.java) · [同应用和完整映射不变量](../backend/src/test/java/com/municipal/rbaccore/r18/R18PermissionMappingAggregateTest.java)

- 后端补充用例　[R18PermissionCatalogHttpTest](../backend/src/test/java/com/municipal/rbaccore/r18/R18PermissionCatalogHttpTest.java)
- 前端单元补充用例　[r18-resource-workspace](../frontend/tests/r18-resource-workspace.test.mjs)
- 浏览器补充用例　[r18-prototype-alignment](../frontend/e2e/r18-prototype-alignment.spec.mjs)
- 脚本补充用例　[test_r18_course_integration_fixture](../scripts/tests/test_r18_course_integration_fixture.py) · [test_r18_configuration_initialization](../scripts/tests/test_r18_application_configuration_initialization.py)

- **TC-R18 边界**。历史跨应用映射不能产生管理路由。短码导出拒绝混入跨应用映射的权限。　[R18DddPermissionBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r18/R18DddPermissionBoundaryTest.java) · [R18FullPowerPermissionBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r18/R18FullPowerPermissionBoundaryTest.java)

**函数式工程**

- [叶子菜单转换 HTTP](../functional/backend/src/test/java/com/municipal/rbaccore/r18/R18FunctionalLeafConversionTest.java)　有子项的菜单不能改成按钮，移走最后一项后允许转换并持久化。
- [父级和类型约束](../functional/backend/src/test/java/com/municipal/rbaccore/r18/R18FunctionalPermissionTreeTest.java)　父级必须同应用且为菜单，不能让有子项的权限变成按钮或形成环。
- [菜单基础读取](../functional/backend/src/test/java/com/municipal/rbaccore/r18/R18FunctionalMenuMappingTest.java)　仅折叠父菜单已完整包含的基础读取，保留独立写入和额外接口。
- [接口归属与映射](../functional/backend/src/test/java/com/municipal/rbaccore/r18/R18FunctionalApiOwnershipTest.java)　同路径的其他应用接口不能替代本应用映射。映射须核对每个编号及所属应用，空集可清空。

</details>

### R19 · 保存应用配置

分别以当前配置指纹和过期指纹保存。每次读回应用状态、API、映射及本应用的角色子集。对已启用应用保留一张令牌，用于检查后续请求。

| 前置与操作 | 预期 |
| --- | --- |
| 草稿已有尚未保存的 API 或权限变更。从“角色授权”新增自定义角色，再为新角色勾选当前应用的权限并保存配置。 | 创建角色后保留应用草稿并选中新角色。创建时角色权限为空。勾选的权限和当前应用的其他草稿变更在保存配置后读回，人员角色分配保持原值。 |
| 账号可查看应用和配置权限，但没有角色创建能力。从“角色授权”查看已有角色，再保存应用配置。 | 无法通过应用配置创建新角色。已有角色选权和应用配置保存仍按各自权限执行。 |
| 分别在已启用和已停用的应用中保存未映射的接口。 | 允许分步保存，应用启停不变。没有权限映射的接口不会产生授权。 |
| 新应用没有接口。新增权限，依次查看按钮、接口、菜单三种类型的提示，最后保存菜单。 | 菜单和按钮可以先保存。界面仅对启用的接口型权限提示必须关联接口。保存后应用仍启用，接口列表仍为空。 |
| 尝试替换、改名或停用固定登录资格，给它设置父节点、子节点或关联业务接口。另试将按钮设为父项。 | 返回 400，提示具体原因，原登录资格及已有关系保留。 |
| 应用缺少登记资料，但仍有名为 LOGIN 的菜单。读取配置后尝试启用。 | 可读到现有权限，入口地址和登录资格编码为空。启用返回 400 `APPLICATION_CONFIGURATION_INVALID`，应用保持停用。 |
| 应用已启用，尚无角色获授登录资格。给一名员工授予仅有该资格的角色后再次登录。 | 未获资格时返回 403，获得资格后可登录，业务接口仍需单独授权。 |
| 启用 API 类型权限时不给任何映射，或映射到停用接口。 | 返回 400 `APPLICATION_CONFIGURATION_INVALID`，原配置保持不变。 |
| 停用应用已保存有效的登录项、权限映射和角色授权。在列表中重新启用。 | 返回 200，已保存的映射与授权保持不变，具备登录资格的员工可登录。 |
| 以 `{plan}` 保存仅含本应用角色子集的配置。再尝试覆盖只读的入口地址。 | 仅更新明确提交的角色授权，未提交的角色和其他应用不受影响。入口地址只能由应用管理维护。 |
| 通过 `DELETE` 或 `PATCH enabled=false` 停用应用。尝试新登录并使用旧令牌查询权限。 | 两次访问均被拒绝，目录、配置、人员和角色授权仍保留。 |
| 使用旧指纹保存，或使用只读账号执行写入。 | 旧指纹返回409 `APPLICATION_CONFIGURATION_STALE`，只读账号返回403。实际变更当前应用的角色权限子集还需角色选权API。失败后配置保持原值。 |

<details>
<summary>TC-R19 对应源码与断言</summary>

- **TC-R19 正常。** 核对启用应用分步保存、授权后登录与业务访问、停用后立即拒绝、重新启用保留配置及跨应用隔离。 [R19ApplicationConfigurationContractTest](../backend/src/test/java/com/municipal/rbaccore/r19/R19ApplicationConfigurationContractTest.java)
- **TC-R19 异常与边界。** 身份缺失、未授权、级别不足及缺角色选权权限均拒绝。旧指纹返回 409 `APPLICATION_CONFIGURATION_STALE`，非法配置返回 400，核对原状态。同步检查序列化失败、集合隔离和提交后修改调用方列表的结果。 [配置保存 HTTP](../backend/src/test/java/com/municipal/rbaccore/r19/R19ApplicationConfigurationContractTest.java) · [配置指纹契约](../backend/src/test/java/com/municipal/rbaccore/r19/R19ConfigurationFingerprintContractTest.java) · [登录资格与配置集合边界](../backend/src/test/java/com/municipal/rbaccore/r19/R19ApplicationConfigurationMetadataBoundaryTest.java)
- **TC-R19 浏览器。** 真实浏览器从配置新增角色后继续保存草稿并重读授权。构建渲染分别覆盖缺角色创建资格时编辑已有角色、读取失败重试和并发保留草稿。 [R19 真实浏览器](../frontend/e2e/r19-application-configuration.spec.mjs) · [R19 构建渲染](../frontend/render-tests/r19-application-configuration.spec.mjs)

- 后端补充用例　[R19ExternalIdentityContractTest](../backend/src/test/java/com/municipal/rbaccore/r19/R19ExternalIdentityContractTest.java)

- **TC-R19 边界**。保存后启用不重写角色。缺少登录定义时保持原状态。　[R19FullPowerSavedConfigurationTest](../backend/src/test/java/com/municipal/rbaccore/r19/R19FullPowerSavedConfigurationTest.java)

**函数式工程**

- [配置指纹与授权差量](../functional/backend/src/test/java/com/municipal/rbaccore/r19/R19FunctionalApplicationConfigurationMetadataBoundaryTest.java)　先核对指纹，再校验草稿内容。改动原始列表后，配置计划和授权差量保持不变。

</details>

### R20 · 隔离不同应用的授权和浏览器来源

- **前提与输入**　同一角色持有 A 与 B 权限；地址为空、合法、含凭据或片段。来源为允许 Origin、同主机异端口、其他主机、停用应用。
- **操作**　保存 A 的角色子集，再尝试外部与管理端跨域请求。
- **预期**　B 和人员角色不变；动态精确 Origin 仅开放给外部身份接口，显式固定来源沿既有策略。非法 URL 400，应用地址不触发服务端请求。

<details>
<summary>TC-R20 对应源码与断言</summary>

- **TC-R20 正常及范围。** 同一角色含两个应用的权限，保存当前应用的角色子集并再次读取，核对其他应用及人员角色关系仍在。撤回本应用 LOGIN 后旧令牌拒绝，未登记为 API 短码的方法名返回 404。 [R20ApplicationConfigurationContractTest.R20_ReconfigureAndRevokeLogin](../backend/src/test/java/com/municipal/rbaccore/r20/R20ApplicationConfigurationContractTest.java)
- **TC-R20 边界。** 真实 `OPTIONS /auth/me` 依次在启用前、启用后、停用后返回 403、200、403，获准时返回精确 Origin。固定来源、不同来源和管理入口 CORS 通过外部 HTTP 测试核对。跨系统关系拒绝并保持原映射。空地址、含凭据或片段、大小写与端口边界另按值对象测试。 [R20_DynamicIdentityOrigin](../backend/src/test/java/com/municipal/rbaccore/r20/R20ApplicationConfigurationContractTest.java) · [R20ExternalIdentityContractTest](../backend/src/test/java/com/municipal/rbaccore/r20/R20ExternalIdentityContractTest.java) · [R20IdentityOriginBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r20/R20IdentityOriginBoundaryTest.java)

- 后端补充用例　[R20ApplicationIdentityBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/infrastructure/persistence/entity/R20ApplicationIdentityBoundaryTest.java) · [R20JpaApplicationIsolationTest](../backend/src/test/java/com/municipal/rbaccore/r20/R20JpaApplicationIsolationTest.java) · [R20ResourceContractTest](../backend/src/test/java/com/municipal/rbaccore/r20/R20ResourceContractTest.java)
- **TC-R20 部署来源。** 发布前离线检查两端的 HTTP 或 HTTPS 来源。省略端口、端口 1 和 65535 可通过，拒绝空端口、非数字端口、0、65536、路径、查询、片段和空白。网关只对允许的来源返回跨域响应，预检不调用身份服务。 [部署来源与课程网关](../scripts/tests/test_r20_deployment_gateway.py)

**函数式工程**

- [来源匹配](../functional/backend/src/test/java/com/municipal/rbaccore/r20/R20FunctionalCorsRoutingTest.java)　精确匹配接入路径且跨域策略不误放相似地址。

</details>

## 5. 角色配置与授权

### R21 · 维护角色及部门可用范围

#### 角色定义与部门可用范围

| 用例 | 数据与操作 | 可核对结果 |
| --- | --- | --- |
| TC-R21-A | 在角色页创建一个无所属部门的共享角色，再从两个兄弟部门分别选择同一角色。打开第三个部门及其子节点查看。 | 全组织目录保留同一角色 ID。两个获准节点可读，未配置节点和未配置的子节点仅在待配置列表可见。 |
| TC-R21-B | 有权管理员从部门节点选入角色，从部门和全组织角色页维护名称、状态及权限。再尝试有持有者时移除关系。 | 两处读取相同定义及权限。仍有持有者时返回 409，显式撤权后可移除该节点关系，其他节点不受影响。 |
| TC-R21-C | 分别用只读、缺对应写API、局部管理者和可信根有效五级主体检查两个入口。另验证缺部门目录读取权、重复编码、无效分类及未知角色。 | 两个入口使用相同的写入资格。角色页新建共享定义无需预读部门目录；已有部门角色按同一写资格维护。缺操作权限时拒绝，未知角色详情返回 404。 |
| TC-R21-D | 在“角色与权限”仅填编码与名称创建角色，再打开部门节点的“选择已有角色”。 | 定义显示在全组织目录和该节点待配置列表。设为可用后，同一角色进入该节点的可用列表。 |

白盒用例执行部门角色创建、修改和权限替换，核对取得根锁后每次写入只执行一次当前操作鉴权。创建时不查询历史所属部门。实际 HTTP 核对新建请求携带历史归属时返回 400，既有历史归属仍可按字段筛选。 [角色维护边界测试](../backend/src/test/java/com/municipal/rbaccore/r21/R21RoleMaintenanceBoundaryTest.java)

<details>
<summary>TC-R21 角色定义与部门可用范围的源码与断言</summary>

- **TC-R21-A、B、D 正常。** `GET /api/roles` 按所属部门和类型筛选，跨部门只读账号按各自读取权限获取详情。`POST /api/roles` 建立空权限定义，`PATCH` 改名和启停，`PUT/GET /api/roles/{id}/permissions` 保存和读回。既有应用预置角色在 JPA 建立并从目录读回来源。 [R21RoleMaintenanceHttpTest 的 OwnershipAndPresetRoundTrip、RoleLifecycle、ReadsRolesAcrossDepartments](../backend/src/test/java/com/municipal/rbaccore/r21/R21RoleMaintenanceHttpTest.java)
- **TC-R21-C 异常和边界。** 未知详情 404，缺 API 或范围 403，拒绝非法定义和隐式类型转换，重复及并发重复编码只有一次创建成功。Structured 和 DDD 白盒分别核对有效五级、墓碑所属节点、锁后一次当前操作鉴权。 [R21RoleMaintenanceHttpTest 的 RejectsInvalidDefinitions、AccessPrecedesValidation、SerializesDuplicateCreation](../backend/src/test/java/com/municipal/rbaccore/r21/R21RoleMaintenanceHttpTest.java) · [R21RoleMaintenanceBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r21/R21RoleMaintenanceBoundaryTest.java)
- **TC-R21-A～D 浏览器。** 真实浏览器从角色页创建共享角色，分别在工程部、财务部设置同一角色可用，独立移除后回读两个节点。构建渲染覆盖局部领导只读、缺部门/权限树读取权，以及写拒绝保留草稿。课程接入角色与其他自定义角色共用维护入口。 [真实浏览器节点与角色页](../frontend/e2e/r21-role-maintenance.spec.mjs) · [页面渲染及拒绝](../frontend/render-tests/r21-department-roles.spec.mjs)

- 页面渲染补充用例　[r21-permission-actions](../frontend/render-tests/r21-permission-actions.spec.mjs)
- 浏览器补充用例　[r21-prototype-alignment](../frontend/e2e/r21-prototype-alignment.spec.mjs)

- **TC-R21 边界**。验证角色类型、同号冲突、候选权限的应用归属和已有部门配置下的修改保护。　[R21RoleInputTest](../backend/src/test/java/com/municipal/rbaccore/api/role/dto/R21RoleInputTest.java) · [R21DddPermissionSelectionTest](../backend/src/test/java/com/municipal/rbaccore/r21/R21DddPermissionSelectionTest.java) · [R21DelegatedRoleHttpTest](../backend/src/test/java/com/municipal/rbaccore/r21/R21DelegatedRoleHttpTest.java) · [R21FullPowerRoleIdentityTest](../backend/src/test/java/com/municipal/rbaccore/r21/R21FullPowerRoleIdentityTest.java)

**函数式工程**

- [挂载变更与占用](../functional/backend/src/test/java/com/municipal/rbaccore/r21/R21FunctionalAvailabilityTest.java)　挂载变更仅在影响任职资格时核对占用，撤销时区分覆盖与移除。
- [自定义角色](../functional/backend/src/test/java/com/municipal/rbaccore/r21/R21FunctionalCustomRoleTest.java)　取消固定级别后角色可自定义且更名保留编码。
- [角色目录](../functional/backend/src/test/java/com/municipal/rbaccore/r21/R21FunctionalRoleCatalogTest.java)　函数式读取要求实际路由，替换时只校验本次所选权限的应用归属。未登记应用的权限不能选入，可以从原授权中移除。
- [部门可用配置](../functional/backend/src/test/java/com/municipal/rbaccore/r21/R21FunctionalDepartmentAvailabilityTest.java)　缺少管理员资格或部门已删除时，不能把角色设为该部门可用。
- 补充验证　[DDD 预置角色往返](../backend/src/test/java/com/municipal/rbaccore/r21/R21DddPresetJpaTest.java)

</details>

#### 删除未使用的自定义角色

| 用例 | 操作与预期 |
| --- | --- |
| TC-R21-E 无引用角色 | 新建空自定义角色并删除。核对 204、角色列表和候选，重复删除返回 404。 |
| TC-R21-F 逐类引用 | 分别为角色设置授权、员工、部门可用关系、父角色、子角色或约束引用，每次只改变一项。删除失败不解除任何关系。 |
| TC-R21-G 受保护对象 | 对系统内置、应用预置角色执行删除，或用仅有角色编辑权的账号操作。保护与拒绝结果可在列表回读。 |
| TC-R21-H 删除回滚 | 在隔离库让空角色删除触发引用冲突。接口返回 409 `DATA_CONFLICT`，原角色仍在。 |

[HTTP 契约](../backend/src/test/java/com/municipal/rbaccore/r21/R21RoleDeletionContractTest.java) · [真实浏览器](../frontend/e2e/r21-role-delete.spec.mjs) · [页面交互](../frontend/render-tests/r21-role-delete.spec.mjs) · [函数式决策](../functional/backend/src/test/java/com/municipal/rbaccore/r21/R21FunctionalRoleDeletionTest.java)

### R22 · 为角色分配应用权限

#### 菜单、按钮与接口授权

| 用例 | 前置与操作 | 预期 |
| --- | --- | --- |
| TC-R22-A | 新建 RBAC 目录。另备已登记自定义登录编码、未登记登录编码及保留旧初始化回执的目录。 | 新目录的 RBAC 登录资格与七个菜单同级，且不含子项。旧目录若把业务菜单挂在登录资格下，资源目录、角色选权和应用配置均按同级展示，登录项没有折叠箭头。外部登录标记按登记编码识别，未登记时无标记。重复初始化保留旧目录，旧目录仍能识别登录节点，固定登录资格不可重新指定。 |
| TC-R22-B | 依次只授 RBAC 登录、再授人员菜单、再授部门菜单。核对全组织人员、部门树与部门列表。另以只有细粒度查询权限的既有角色访问。 | 只授登录可以进入个人工作台。人员菜单授予人员列表及供筛选的部门树读取，部门菜单授予部门列表读取。细粒度授权继续开放其实际映射的读取接口。 |
| TC-R22-C | 有登录和菜单但无按钮时直接调用人员及部门写接口。另用有角色授撤和候选权限的负责人操作范围外员工。 | 缺按钮时写接口返回 403。目标越界时即使有按钮权限，候选及授撤仍返回 403，角色集合保持原值。只授菜单未授登录时管理登录返回 403。 |
| TC-R22-D | 在目录、角色选权、应用配置和应用的角色授权中展开、折叠、搜索子项并切应用。搜索“查看部门树”，查看人员管理菜单及其读取项详情。只勾选该菜单并保存，再查看和移除已独立授予的基础读取。 | 登录项优先，新增权限时不能选择登录资格为上级。搜索保留匹配权限的业务祖先，清空恢复原折叠状态。父项与子项独立选择，跨应用草稿保留。部门管理、人员管理按菜单显示。查询人员和查看部门树归入人员管理菜单详情，可查看原编码并返回。仅选该菜单时只提交其 ID，新增员工未勾选。已有独立授权可单独撤销。旧目录中未被菜单覆盖的辅助读取显示为“独立查看项”。用平铺目录重复操作，人员管理可展开新增员工，登录资格没有展开箭头。只选新增员工时，新增授权仅含其原 ID，父级保持不变。摘要显示业务名称与类别，技术目录可检查 API 类型与映射。 |
| TC-R22-E | 检查侧栏和直达人员、部门及应用配置页。用只有人员读取的旧授权重复操作，再在请求间撤销读取。切应用时模拟候选拒绝且本人授权刷新暂时失败，之后恢复刷新。 | 侧栏和直达页均使用当前实际读取权限，应用配置另核对五级和可信根。旧人员角色仍能读取列表，缺树权限时禁用部门筛选。确认撤权后关闭失效入口或操作。刷新暂时失败时暂停操作，重新确认可访问后恢复未提交的选权草稿。 |
| TC-R22-F | 用仓库的课程接入配置构造登录、菜单和业务权限目录，分别提供正确关系、非菜单父级或成环关系。再次读取既有回执。 | 新目录的 LOGIN、四个一级业务菜单及独立的 IDR、IDU 均无上级。只有显式配置的操作挂到业务菜单下，短码和角色映射保留。将 LOGIN 设为父项或子项、指定非法父级或成环均在生成写入前拒绝。布局字段不改变既有回执的摘要。 |
| TC-R22-G | 分别撤回权限树、API 目录或映射详情的一项读取权，通过业务拒绝触发权限刷新。 | 已失权的目录、详情和编辑器关闭。另一目录仍获准时切换到该目录。 |
| TC-R22-H | 从空库生成虚构验收数据，核对两个应用的权限层级。以演示管理员读取后端权限树和自身角色授权，进入资源与API，展开人员管理菜单。 | 登录资格没有子项。七个 RBAC 业务菜单均在根节点，系统管理员直接持有全部七项。人员管理菜单仅映射查询人员和查看部门树，新增员工可见为独立按钮。课程操作按接入配置归组。 |
| TC-R22-I | 仅授登录及角色与权限、资源与API、鉴权日志菜单，分别读取详情、尝试写入并撤回日志菜单。 | 可读取角色权限、权限与 API 映射、日志详情。不能保存角色权限或映射。撤回后同一令牌再读日志详情返回 403。工作台不作为授权候选。 |
| TC-R22-J | 读取含停用权限的原授权。提交缺少数组、格式错误、重复编号、含未知编号或同时含有效和停用权限的集合，最后只提交有效项。 | 每次非法提交均返回 400，数据库中的完整授权保持不变。移除停用项后保存成功，回读只含提交的有效项。 |

<details>
<summary>TC-R22 菜单、按钮与接口授权的源码与断言</summary>

- **TC-R22-A/B/C/I。** HTTP 验证新目录登录与业务菜单同级、外部登录编码、未配置登录标记、旧回执复用、角色权限、API 映射和日志详情随菜单读取，人员和部门菜单基础路由、细粒度只读兼容、缺按钮和越界拒绝。回读越界目标的角色集合确认无写入。 [目录、登录和菜单 HTTP](../backend/src/test/java/com/municipal/rbaccore/r22/R22PermissionNavigationHttpTest.java)
- **TC-R22-D/E/G。** HTTP 验证只读角色摘要的名称、类型及跨应用登录标记。浏览器渲染使用固定响应验证旧课程目录与自定义登录编码均独立置顶、菜单对齐、业务祖先保留、折叠、显式选择、只读兼容、授权刷新和失权数据清除。资源目录和角色选权渲染用例核对基础查看项不重复列出、按查看名称搜索菜单、读取详情往返及只提交人员菜单 ID。平铺目录渲染用例验证操作可展开和搜索，单独勾选操作只添加其原 ID。树与导航单元测试核对七个菜单的顺序、旧平铺目录的六组操作与已有父级保留、失效映射、跨应用显示和实际读取判定。 [角色已选名称 HTTP](../backend/src/test/java/com/municipal/rbaccore/r22/R22RolePermissionLabelsHttpTest.java) · [权限树渲染](../frontend/render-tests/r22-permission-tree.spec.mjs) · [导航渲染](../frontend/render-tests/r22-navigation.spec.mjs) · [树单元](../frontend/tests/r22-permission-tree.test.mjs) · [导航单元](../frontend/tests/r22-navigation.test.mjs)
- **TC-R22-F。** 离线测试核对首次 SQL 中 `LOGIN` 与四个业务菜单、两个独立操作均无上级，登录资格没有子项。逐项检查业务父级、角色授予与 API 映射，验证非法父级、环和旧回执复用。不连接数据库。 [课程首次目录](../scripts/tests/test_r22_course_permission_tree.py)
- **TC-R22-H。** 离线检查虚构验收数据的父级、管理员菜单授权和人员读取映射。真实浏览器用例连接隔离的验收服务，核对后端七个菜单及管理员直接授权，展开人员管理菜单并检查两个读取接口和独立新增按钮。 [验收数据生成](../scripts/tests/test_r22_course_permission_tree.py) · [真实菜单与读取映射](../frontend/e2e/r22-menu-grants.spec.mjs)

- **TC-R22 边界**。父菜单停用、类型不符、无映射或写接口均不得作为默认菜单读取。

**函数式工程**

- [菜单映射与选权校验](../functional/backend/src/test/java/com/municipal/rbaccore/r22/R22FunctionalMenuRoutesTest.java)　现行人员菜单包含人员列表和部门树两项读取。旧版回执仍沿用原映射，不能追加查看权。允许跨应用选权，拒绝数量相同但编号不符、重复和停用项，空集合可清空。

</details>

#### 跨应用选择并保存权限

- **前提与输入**　准备两个应用，分别包含编码相同的权限。覆盖单选、多选、清空、筛选无结果和加载失败。
- **操作**　切换应用和筛选，确认清空或保存，重新打开。
- **预期**　摘要只显示当前应用的已选权限。保存时提交全部应用的选择。清空操作需要确认。登录资格排序见 TC-R22，人员有效权限去重见 TC-R08。

<details>
<summary>TC-R22 跨应用选择并保存权限的源码与断言</summary>

- **TC-R22-J 角色权限整体替换。** 使用真实 HTTP 请求逐项提交非法集合，每次拒绝后都从 MySQL 回读原授权。最后移除停用项，核对完整替换结果。 [角色权限整组校验 HTTP](../backend/src/test/java/com/municipal/rbaccore/r22/R22RolePermissionSetHttpTest.java)
- **TC-R22 应用切换与权限摘要。** 使用真实 Vue 和模拟 HTTP。搜索、切换应用和读取失败重试都保留草稿，晚到的响应不能覆盖当前选择。提交含停用项的集合时显示失败并保留草稿，移除停用项后可重新保存。另验证不同应用的同码菜单可独立移除，清空全部授权需确认，重新打开后两个应用均显示零项。 [四组渲染用例](../frontend/render-tests/r22-permission-summary.spec.mjs)

</details>

### R23 · 合并多个角色授予的权限

- **前提与输入**　U 和 V，角色 A 和 B，两个角色在目标部门均可用。A 与 B 各有独立权限及重叠权限，授予权限跨 RBAC 和课程应用。
- **操作**　给员工 U 授予 A 和 B，给员工 V 授予 A。只撤回 U 的 A，再修改角色 A 的权限。
- **预期**　U 只失去唯一经 A 授予的权限，V 的角色不被撤。更改角色权限后持有者按最新状态重算。一个应用中的重复权限只出现一次，各应用分别检查登录和同应用 API 映射。

<details>
<summary>TC-R23 对应源码与断言</summary>

- **TC-R23 正常与异常。** `PUT /api/roles/{id}/permissions` 保存同一角色的已登记跨应用权限并查询关系表，清空后确认关系为空。保存及撤回再用原 Bearer 查人员和日志，核对 200、缺实际 API 的 403、缺共同根的 403 以及撤回登录资格后的 403。 [R23SharedRoleHttpTest 两个场景](../backend/src/test/java/com/municipal/rbaccore/r23/R23SharedRoleHttpTest.java)
- **TC-R23 关联边界。** JPA 重读多角色、零角色、共享实际 API、空权限角色，MySQL 分别拒绝三张关联表的重复行并返回 1062。外部 HTTP 的同一短码多来源和撤回见 TC-R28-B。两人共享 A，一人另持 B。对该员工撤掉 A 后，仅 A 提供的权限消失，重叠权限仍有一份。另一人仍有 A。随后改变 A 并撤去最后一项关联，分别用两人的原令牌验证权限与准入。 [R23JpaRoleRelationshipTest](../backend/src/test/java/com/municipal/rbaccore/r23/R23JpaRoleRelationshipTest.java)

- 后端补充用例　[R23RoleAssociationEntityTest](../backend/src/test/java/com/municipal/rbaccore/r23/R23RoleAssociationEntityTest.java)
- 前端单元补充用例　[r23-member-list](../frontend/tests/r23-member-list.test.mjs)

**函数式工程**

- [权限去重](../functional/backend/src/test/java/com/municipal/rbaccore/r23/R23FunctionalPermissionUnionTest.java)　两名员工共享一个角色。其中一人再获得相同权限时，权限只显示一次并列出两个来源。撤回共享角色后，另一人的权限不变。

</details>

### R24 · 通过父角色继承权限

| 类别 | 操作与预期 |
| --- | --- |
| 直接与多父 | 新角色父集合为空。为下游角色保存多个父角色并回读直接集合及可达祖先，再用空集合清除。重复 ID 返回 400，未知角色返回 404。 |
| 多层与去重 | 建立两条可达同一来源的路径，并为持有角色直接配置同一个权限。本人和人员明细均只显示一项权限，可辨认直接和继承来源。一个持有角色通往同一来源的多条路径只显示一次。 |
| 停用与旧令牌 | 只停用中间节点时，该路径停止。另一条路径仍可提供许可。删除最后有效路径后，原 Bearer 的下一请求拒绝。重新启用节点或加回有效路径可恢复权限。 |
| 外部应用 | 只通过父角色取得课程 LOGIN 和课程受控 API。外部本人返回原统一主体，角色编码来自实际持有关系。撤回课程 API 权限后，同一令牌查询该短码返回 `allowed=false`。再增加仅有其他应用权限的父角色，结果仍为拒绝。移除最后 LOGIN 来源后外部本人接口拒绝。 |
| 部门与授予子集 | 同一个部门父角色对允许节点的员工生效，对其他员工不生效。局部领导不能维护继承关系。候选及写入检查直接角色及启用父链的完整计划权限集合，缺少继承权限时排除候选并拒绝写入。若员工依赖该父角色，改变节点可用性返回 409，原有效权限保留。 |
| 并发与维护者 | 自继承、已有路径成环均返回 409。同时提交两个会成环的方向时只提交一条。撤去最后维护者依赖的继承关系返回 409，原关系与原令牌读取保持。 |
| 页面 | 角色与权限页打开角色继承，按角色名或编码搜索候选，每页最多 6 条。保存区留在居中弹窗底部，保存前确认影响。服务端拒绝环时显示原因并保留草稿，再打开已保存配置核对原关系。员工通过两个父角色分别取得人员菜单和有效权限按钮。依次撤销父边，原会话刷新后先隐藏按钮，再隐藏人员菜单。 |

[角色继承 HTTP](../backend/src/test/java/com/municipal/rbaccore/r24/R24RoleHierarchyHttpTest.java) · [外部会话 HTTP](../backend/src/test/java/com/municipal/rbaccore/r24/R24InheritedExternalIdentityHttpTest.java) · [真实浏览器](../frontend/e2e/r24-role-hierarchy.spec.mjs)

<details>
<summary>TC-R24 对应源码与断言</summary>

- **FullPower 领域测试。** 角色实例向协作者取得候选与当前图，拒绝成环且保留自身父集合，合法重提更新同一实例。 [满血角色继承](../backend/src/test/java/com/municipal/rbaccore/r24/R24FullPowerRoleAggregateTest.java)

- **TC-R24 正常。** 通过管理接口建立多层、多父关系。核对继承菜单、按钮、实际 API、本人和员工明细、去重来源及启停时的权限重算。外部身份验证课程 LOGIN、同应用 API、父链不能跨应用补齐权限、统一主体及原 token 的后续结果。 [角色继承 HTTP](../backend/src/test/java/com/municipal/rbaccore/r24/R24RoleHierarchyHttpTest.java) · [外部会话 HTTP](../backend/src/test/java/com/municipal/rbaccore/r24/R24InheritedExternalIdentityHttpTest.java)
- **TC-R24 异常与边界。** 非法父集合、自继承、跨层环、反向边并发、部门范围、候选子集及最后维护者保护均使用真实 HTTP 与 MySQL。浏览器验证保存、循环错误提示、草稿保留及回读，并核对原会话刷新后菜单和独立按钮分别撤销。 [角色继承 HTTP](../backend/src/test/java/com/municipal/rbaccore/r24/R24RoleHierarchyHttpTest.java) · [真实浏览器](../frontend/e2e/r24-role-hierarchy.spec.mjs)

- **TC-R24 边界**。父角色标识错配、读写越权或保存冲突时不能替换父关系。核对冲突与存储故障的响应及回滚。　[R24DddHierarchyPropagationTest](../backend/src/test/java/com/municipal/rbaccore/r24/R24DddHierarchyPropagationTest.java) · [R24FullPowerHierarchyPropagationTest](../backend/src/test/java/com/municipal/rbaccore/r24/R24FullPowerHierarchyPropagationTest.java) · [R24RoleGraphBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r24/R24RoleGraphBoundaryTest.java) · [R24RoleParentTransactionHttpTest](../backend/src/test/java/com/municipal/rbaccore/r24/R24RoleParentTransactionHttpTest.java)

**函数式工程**

- [继承授权](../functional/backend/src/test/java/com/municipal/rbaccore/r24/R24FunctionalParentGateTest.java)　缺少路由时继承读取和全局写入均在变更前拒绝。
- [配置、计划与生效父链](../functional/backend/src/test/java/com/municipal/rbaccore/r24/R24FunctionalRoleInheritanceTest.java)　函数式来源按启用状态和任职部门筛选完整路径。防环包含停用边。检查委派时保留直接角色，只沿启用父链收集计划权限。

</details>

### R25 · 设置角色和权限的组合约束

从[授权约束菜单](frontend-design.md#授权约束)进入。可对照[静态约束模型](backend-design.md#9225-组织维护与静态约束)，核查冲突发生在保存规则还是后续变更授权时。

| 编号 | 输入及操作 | 预期 |
| --- | --- | --- |
| TC-R25-A | 管理员创建两角色互斥规则及基数规则，按名称、对象和类型组合筛选，检查无匹配、越末页和非法输入 | 新增返回 201，回读相同编号、关系、类型、成员、中文说明和名称。无匹配时总数为 0，越末页保留总数，名称超过 100 字符或类型格式错误返回 400 |
| TC-R25-B | 一名员工依次提交用户—角色约束的组外、低于下限、等于上下限、超上限、互斥双成员、共现缺项和补齐集合 | 组内没有选项、恰好达到下限或上限时可保存。低于下限但大于零、超过上限、同时选中互斥项或缺少必需项时返回 409，员工原有角色不变 |
| TC-R25-C | 从角色直接或父链获得角色—权限规则成员，尝试超过基数、互斥双选及撤回共现依赖 | 超过上限、选中两项互斥权限或撤回必需权限时返回 409。角色权限和继承关系不变。已有授权违反新规则时，规则不能保存，修正后重试成功 |
| TC-R25-D | 给已有角色增加停用父角色，使员工配置角色集触发互斥 | 拒绝新增父边，已授集合不变，排除通过停用再启用绕过 |
| TC-R25-E | 并发保存规则与其冲突的员工授予 | 恰好一项提交，另一项 409，两张表回读相容 |
| TC-R25-F | 匿名、范围外、重复成员、未知 ID 或类型、倒置边界、修改冲突、未知编号和移除规则 | 分别为 401、403、400、409 或 404；修改冲突保留原规则，移除不撤销授权且重试可保存 |
| TC-R25-G | 只注册第四种奇数组合规则并经 HTTP 管理、授予 | 新类型可保存，奇数通过，偶数拒绝，已有规则类型不依赖新类型 |
| TC-R25-H–J | 分别以局部账号、缺读取权的管理员和有权管理员打开授权约束，按名称、对象和类型筛选并翻页。新增共现规则，触发冲突后重试。 | 无权时菜单隐藏且直接访问被拒绝。有权时列表说明规则含义，新增、编辑和移除按各自权限显示。冲突提示说明原因及解决办法，保留选择。 |
| TC-R25-K | 同一角色通过直接与祖先路径重复获得，新增其他父角色或撤除共现依赖 | 重复角色计一次，违反上限或共现时拒绝父关系更改 |
| TC-R25-L | 并发配置角色权限与互斥规则 | 恰好一项成功，失败写保留原集合 |
| TC-R25-M | 规则新增请求等待根锁，持锁事务撤销规则新增权限 | 等待者锁后重新鉴权并返回 403，规则目录为空 |
| TC-R25-N | 应用接入保存同时修改权限名称和存在冲突的角色权限子集 | 返回 409，回读原权限名称、指纹和授予，移除规则后同一草稿保存成功 |
| TC-R25-O | 角色权限的互斥和共现规则在两个应用的权限树中分别选择成员 | 切换应用保留已选编号，共现分别提交触发和必需编号，互斥只提交成员列表，保存后回读 |
| TC-R25-P | 对用户配置角色 A 依赖角色 B，依次提交仅 A、仅 B、两者、撤回 B、同时撤回两者 | 仅 A 返回 409。仅 B 和两者均可保存。单独撤回 B 返回 409，回读仍有 A 和 B。同时撤回成功 |
| TC-R25-Q | 对角色配置权限 A 依赖权限 B，两个权限映射相同 API，重复上述五次变更 | 只按权限编号判定。仅 A 及单独撤回 B 返回 409，原集合不变。仅 B、两者和空集均成功 |
| TC-R25-R | 将早班和晚班设为两个触发角色，值班员为配套角色。分别只增加早班或晚班。 | 规则说明明确选中任一项即可触发。两次均返回 409，提示缺少值班员，原角色不变。 |
| TC-R25-S | 同一员工产生约束冲突时，分别在无请求上下文、规则管理和新增人员的上下文查询提示信息。 | 前两种情况下不返回姓名，人员操作的提示能定位到该员工。 |
| TC-R25-T | 系统管理员角色同时持有权限 A、B，其他角色各持有其中一项。新建全局互斥，改为排除管理员后再保存，最后将范围改回全部。 | 首次返回 409，排除后返回 201 并回显范围和角色名。改回全部仍返回 409，保留排除范围及原授权。 |
| TC-R25-U | 仅指定子角色。给范围外的父角色配置两项互斥权限，再让子角色继承它。另用排除父角色的规则重复。 | 父角色不受该规则约束。子角色合并继承项后发生冲突，父边写入回滚。即使父角色被排除，子角色仍计算来自它的权限。 |
| TC-R25-V | 对持有相同角色组合的两名员工分别设置指定、排除范围。另选多个含重叠子树的部门，将持有冲突角色的员工调入其下级。 | 指定只检查入选员工，排除只检查其余员工。部门按当前任职关系取并集。若任职部门与资料签名不符，返回 500 `PERSONNEL_DATA_INVALID`，不写入规则。调入后违规返回 409，原部门和原角色均保留。 |
| TC-R25-W | 依次提交显式为空值的范围或编号列表、全局且带编号、非全局且为空、重复编号、对象不存在、65 个编号、在角色规则中指定部门，以及替换限定规则时省略范围。用 1 个或 64 个有效编号复测。 | 前述非法输入返回 400 且不改变规则。边界数量合法，若既有配置符合规则则保存。已有全局规则仍可省略范围。 |
| TC-R25-X | 删除被范围直接引用的空角色或空部门，解除范围引用后重试。 | 引用期间删除角色返回 409 `ROLE_IN_USE`，删除部门返回 409 `CONSTRAINT_SCOPE_IN_USE`，不自动移除规则。解除引用后，若满足其余删除条件则成功。 |
| TC-R25-UI | 编辑角色范围，在员工与部门之间切换，并以无人员读取权的管理员查看已有指定员工规则。 | 范围内的角色显示名称和编号，权限按自己的编号回显，切换对象清空旧选择。无目录读取权时不请求员工列表，保留已选编号。 |
| TC-R25 冲突提示 | 将教师与学生设为互斥。分别直接授予两者、通过父角色获得其中之一后再授另一项。另检查基数越界及缺少共现成员。 | 请求返回 409 `RBAC_CONSTRAINT_VIOLATION`，原授权不变。提示列出冲突项及调整建议，涉及继承时说明来源。表单保留已选项，标出冲突成员，共现时不误标已满足的依赖。技术详情可用于定位请求。 |

[约束 HTTP 与白盒扩展](../backend/src/test/java/com/municipal/rbaccore/r25/R25RoleConstraintHttpTest.java) · [接入事务](../backend/src/test/java/com/municipal/rbaccore/r25/R25ConstraintApplicationConfigurationHttpTest.java) · [前端渲染](../frontend/render-tests/r25-role-constraints.spec.mjs) · [真实浏览器](../frontend/e2e/r25-role-constraints.spec.mjs)

<details>
<summary>TC-R25 对应源码与断言</summary>

- **TC-R25-T 至 X，范围与继承。** [DDD 范围判定](../backend/src/test/java/com/municipal/rbaccore/r25/R25DddConstraintScopeTest.java)核对指定、排除、父链贡献、部门并集与空节点引用。满血规则核对调动前后的适用对象，保留冲突主体和继承来源。 [满血规则判定](../backend/src/test/java/com/municipal/rbaccore/r25/R25FullPowerConstraintAggregateTest.java)

- **TC-R25-A–G、K–N、P–Q。** 两类关系各三种规则，覆盖配置与读回、阈值边界、既有冲突、父链、批量原子性、锁内并发、拒绝后重试和新类型注册。 [HTTP 回归](../backend/src/test/java/com/municipal/rbaccore/r25/R25RoleConstraintHttpTest.java) · [接入事务](../backend/src/test/java/com/municipal/rbaccore/r25/R25ConstraintApplicationConfigurationHttpTest.java)
- **TC-R25-H–J、O、UI。** 渲染核对适用范围、缺少读取权、390 像素窄屏、草稿和跨应用候选，真实浏览器核对人员授予失败、规则移除后重试和服务器回读。 [渲染](../frontend/render-tests/r25-role-constraints.spec.mjs) · [浏览器](../frontend/e2e/r25-role-constraints.spec.mjs)

- **TC-R25 边界**。[授权 HTTP](../backend/src/test/java/com/municipal/rbaccore/r25/R25RoleConstraintHttpTest.java) 核对基数、互斥及共现冲突的提示与高亮编号。[员工授角渲染](../frontend/render-tests/r25-role-constraints.spec.mjs) 核对“教师”和“学生”冲突时保留选择及展开技术详情。

**函数式工程**

- [规则方向与冲突来源](../functional/backend/src/test/java/com/municipal/rbaccore/r25/R25FunctionalConstraintRulesTest.java)　函数式规则先筛选适用主体，再按组内计数和触发集处理边界。共现保留方向。修改原始集合后，首个冲突仍保留当时的直接和继承来源。

</details>

### R26 · 为员工分配或撤销角色

#### 可授范围与提交校验

- **前提与输入**　五个基础级别、手工定义和课程接入的自定义角色、管理者拥有角色需要的全部权限或缺少其中一项、停用的权限节点、已登记停用外部应用的启用权限。目标分别为本部门、下级、外部及同级人员。
- **操作**　读取候选角色，分别提交可授和不可授的角色。再测试重复角色、未知 ID，以及保留或撤回锁定的角色。
- **预期**　二至四级管理者只能授予本级及以下的内置角色。启用根五级可集中授撤自定义角色，课程接入角色也可由获委派的部门管理者分配。部门管理者授撤自定义角色时，目标任职节点的可用配置、操作者管理范围和权限子集必须同时成立。历史兼容范围继续受原所属部门的管理保护。停用外部应用的启用权限按计划授权纳入子集，授予成功后保留关系，应用启用前访问拒绝。不可撤项可保留。

共享定义的授撤覆盖默认新建、挂载前后的候选与实际请求、持有者保护和撤回后的解除挂载。课程接入角色同样可以挂载，部门管理者缺少相应课程权限时，候选和实际授予均拒绝。 [部门可用角色 HTTP 测试](../backend/src/test/java/com/municipal/rbaccore/r26/R26DepartmentAvailableRolesHttpTest.java)

<details>
<summary>TC-R26 可授范围与提交校验的源码与断言</summary>

- **FullPower 领域测试。** 员工先核对快照和全部实际授撤，再改变自身角色集合。拒绝后集合保持。 [满血人员授撤](../backend/src/test/java/com/municipal/rbaccore/r26/R26FullPowerUserAggregateTest.java)

- **部门可用角色。** 同一个角色给两处获准部门使用，未配置的子节点拒绝新授。验证新建的默认类型可挂载，部门管理者的候选及提交随可用关系变化。有持有者时拒绝移除关系。保留对历史资格和实际数据库约束的覆盖。 [部门可用政策](../backend/src/test/java/com/municipal/rbaccore/r26/R26DepartmentAvailableRolesHttpTest.java)

- **TC-R26 正常。** `GET /api/users/{id}/assignable-roles` 仅计启用且计划权限为本人子集的候选，实际 `PUT /api/users/{id}/roles` 重复提交幂等，空集合清除，保存后检查人员关联。对已停用外部应用，补齐当前操作者计划权限后才出现候选并成功落库。 [R26PersonnelRoleGrantHttpTest 的 AssignableRolesAreSubsetOfActor、ReplacesRolesAtomically、PlansPermissionsForStoppedApplications](../backend/src/test/java/com/municipal/rbaccore/r26/R26PersonnelRoleGrantHttpTest.java)
- **TC-R26 异常与边界。** 同一 API 的其他权限不算本人持有，少一项、外部未登记关联、停用角色及越界均拒绝，重复、未知和非数字 ID 返回 400。移出可信根后，即使五级也不能继续集中分配未挂载的自定义角色。其他合法变化可以保留不可撤项。节点开放只适用于目标任职部门，管理员的管理子树另行校验。 [R26PersonnelRoleGrantHttpTest 的 RejectsDifferentPermissionForSameApi、RejectsExternalRoleGrants、RestrictsCustomRolesToRootLevelFive](../backend/src/test/java/com/municipal/rbaccore/r26/R26PersonnelRoleGrantHttpTest.java) · [R26OrganizationRoleGrantHttpTest 的 PreservedCustomRoleDoesNotBlockOtherChanges](../backend/src/test/java/com/municipal/rbaccore/r26/R26OrganizationRoleGrantHttpTest.java) · [R26DepartmentRoleAssignmentBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r26/R26DepartmentRoleAssignmentBoundaryTest.java)
- **TC-R26 核验范围。** 已覆盖关键级别、范围与权限子集代表场景。源码没有逐一枚举五个级别和不同部门配置的全组合，组合矩阵也涉及 R11 的保护与 R27 的维护者条件。

- **人员授撤领域规则。** 用同一个人员角色维护对象取得锁定编号并保存合法差量。拒绝撤销锁定角色或提交与已解析角色不符的 ID，原有人员状态保持。 [R26 人员角色授撤聚合](../backend/src/test/java/com/municipal/rbaccore/r26/R26UserRoleAssignmentAggregateTest.java)

- 后端补充用例　[R26ExternalIdentityContractTest](../backend/src/test/java/com/municipal/rbaccore/r26/R26ExternalIdentityContractTest.java) · [R26RoleGrantScopePolicyTest](../backend/src/test/java/com/municipal/rbaccore/r26/R26RoleGrantScopePolicyTest.java) · [R26StructuredPersonnelRoleBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r26/R26StructuredPersonnelRoleBoundaryTest.java)

- **TC-R26 边界**。逐项改变级别、范围、节点挂载、旧归属与权限子集，候选列表和实际授撤须一致。　[R26DddDelegationBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r26/R26DddDelegationBoundaryTest.java) · [R26EmptyPermissionCandidatesTest](../backend/src/test/java/com/municipal/rbaccore/r26/R26EmptyPermissionCandidatesTest.java) · [R26FullPowerDelegationBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r26/R26FullPowerDelegationBoundaryTest.java) · [R26PersonnelDelegationBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r26/R26PersonnelDelegationBoundaryTest.java) · [R26DepartmentPolicyBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r26/R26DepartmentPolicyBoundaryTest.java)

**函数式工程**

- [委派范围](../functional/backend/src/test/java/com/municipal/rbaccore/r26/R26FunctionalDelegationBoundaryTest.java)　缺少管理级别、角色资格、部门范围或撤回依据时拒绝授撤。
- [空权限候选](../functional/backend/src/test/java/com/municipal/rbaccore/r26/R26FunctionalEmptyPermissionCandidatesTest.java)　空权限只能委派空角色，候选总数和内容一致。
- [授撤事实与拒绝原因](../functional/backend/src/test/java/com/municipal/rbaccore/r26/R26FunctionalGrantPlanTest.java)　锁后快照不可变，原样保留不可授撤角色。从 {7, 9} 改为 {7, 12} 只撤 9、增 12。撤回越权时返回角色 9、撤回方向和权限超限原因，两组差量均为空。
- [父角色停用](../functional/backend/src/test/java/com/municipal/rbaccore/r26/R26FunctionalInheritedDelegationTest.java)　父角色停用后其额外权限不再阻止下级角色的撤回。
- [部门缺失](../functional/backend/src/test/java/com/municipal/rbaccore/r26/R26FunctionalMissingDepartmentTest.java)　未指定目标部门时只使用历史归属且空范围不放行。
- [角色变更](../functional/backend/src/test/java/com/municipal/rbaccore/r26/R26FunctionalRoleAssignmentsTest.java)　函数式授撤按实际差量保留锁定角色。
- [角色适用性](../functional/backend/src/test/java/com/municipal/rbaccore/r26/R26FunctionalRoleSourceTest.java)　删除历史归属后失去适用性，显式挂载也不能激活停用角色。
- 补充验证　[结构化空候选](../backend/src/test/java/com/municipal/rbaccore/r26/R26StructuredCandidateJpaTest.java)

</details>

#### 从部门名单调整角色

部门可用角色弹窗维护本节点的可用关系。编辑其中的共享角色会影响所有使用该角色的部门。即使操作者有全局约束读取权，也不在部门弹窗显示[授权约束页面](frontend-design.md#授权约束)。员工实际持有的角色通过[人员授权](backend-design.md#931-人员角色整体替换)核对。

- **前提与输入**　直属、下级、兄弟、上级、本人、同级和未知人员。操作者分别具备详情读取、详情和候选读取、详情和候选及替换权限，以及具详情和替换但缺候选权。
- **操作**　在部门名单打开角色详情，再读取候选、增加和撤销。
- **预期**　有读权可跨部门查看完整已保存角色，未知人员详情返回 404。目标可维护且具候选读取权时可以查看候选，同时具替换权时才能在界面完成授撤。越界、缺权及受保护目标的提交返回拒绝，原关系保留。

<details>
<summary>TC-R26 从部门名单调整角色的源码与断言</summary>

- **TC-R26 正常与边界**。真实 `GET/PUT /api/users/{id}/roles` 核对空集、授权后读回、停用角色及范围外仍可读且不可撤回，未知目标 404。真实浏览器从部门节点授撤角色并重开详情，对照锁定项保持及只授候选读权时只读。 [R26_ReadsCurrentRolesAcrossDepartments](../backend/src/test/java/com/municipal/rbaccore/r26/R26PersonnelRoleMaintenanceHttpTest.java) · [部门节点授撤及候选只读](../frontend/e2e/r26-department-role-assignment.spec.mjs)
- **TC-R26 异常**。真实写请求在匿名、未拥有角色替换 API、目标越界和本人调动时，先于参数错误返回 401 或 403。范围拒绝后集合不变归 TC-R11 的持久化断言，候选分页及权限子集归 TC-R10/TC-R26。 [R26_ChecksAccessBeforeInvalidInput](../backend/src/test/java/com/municipal/rbaccore/r26/R26PersonnelRoleMaintenanceHttpTest.java) · [越界后关系保持](../backend/src/test/java/com/municipal/rbaccore/r11/R11PersonnelWriteFlagsHttpTest.java)

**函数式工程**

- [锁后撤权与整体替换](../functional/backend/src/test/java/com/municipal/rbaccore/r26/R26FunctionalPersonnelRolesTest.java)　给下级员工授予候选角色，再由上级管理员撤回。每次提交后重新读取该员工的角色列表。锁等待期间撤销写权限返回 403 和 PERMISSION_DENIED。整批撤回越权返回 403，过期请求返回 409，分别直接核对数据库中的角色集合。

</details>

### R27 · 保留至少一名具备完整维护权限的管理员

- **前提与输入**　状态含唯一维护者、两名维护者、两人各自只具备 17 项维护能力中的一部分。尝试两笔互相撤权，并在等待锁时改变操作者或目标。
- **操作**　对人员、角色、资源分别尝试更新。
- **预期**　如果变更会使最后一名维护者失去资格，返回 409 LAST_ADMIN_REQUIRED 并回滚。等待期间失去权限的请求返回 403。

<details>
<summary>TC-R27 对应源码与断言</summary>

- **TC-R27 唯一维护者、多人拆分与多角色汇总。** 人员停用、移出根和撤回角色，角色停用和清空权限，权限、API 及映射变化分别走真实管理写入口。检查 409 `LAST_ADMIN_REQUIRED`、原状态回滚，以及同一有效根账号拥有完整 K 后的允许结果。 [R27PersonnelMaintenanceProtectionTest](../backend/src/test/java/com/municipal/rbaccore/r27/R27PersonnelMaintenanceProtectionTest.java) · [R27RoleMaintenanceProtectionTest](../backend/src/test/java/com/municipal/rbaccore/r27/R27RoleMaintenanceProtectionTest.java) · [R27ResourceContractTest](../backend/src/test/java/com/municipal/rbaccore/r27/R27ResourceContractTest.java)
- **TC-R27 锁等待与并发边界。** 两次冲突写争用同一根锁，至少一名完整维护者保留。等待期间撤销原令牌的写入权限或把目标调出范围，恢复执行后同一旧请求返回 403，原人员/角色/资源状态保持。领域测试分别排除停用和非根账号，不使用 HTTP，因为它只接收内存领域事实。 [R27_RechecksTargetScopeAfterLockWait](../backend/src/test/java/com/municipal/rbaccore/r27/R27PersonnelMaintenanceProtectionTest.java) · [R27_RechecksAfterWaiting](../backend/src/test/java/com/municipal/rbaccore/r27/R27RoleMaintenanceProtectionTest.java) · [R27_RechecksPermissionAfterWaitingForLock](../backend/src/test/java/com/municipal/rbaccore/r27/R27ResourceContractTest.java) · [R27MaintainerQualificationPolicyTest](../backend/src/test/java/com/municipal/rbaccore/r27/R27MaintainerQualificationPolicyTest.java)

- 后端补充用例　[R27ApplicationManagementContractTest](../backend/src/test/java/com/municipal/rbaccore/r27/R27ApplicationManagementContractTest.java) · [R27HttpMaintenanceProtectionTest](../backend/src/test/java/com/municipal/rbaccore/r27/R27HttpMaintenanceProtectionTest.java) · [R27StructuredGlobalScopeBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r27/R27StructuredGlobalScopeBoundaryTest.java)

- **TC-R27 边界**。分别移除有效五级和登录资格，仅持有维护接口不足以成为有效维护者。

**函数式工程**

- [维护者保护](../functional/backend/src/test/java/com/municipal/rbaccore/r27/R27FunctionalMaintainerTest.java)　拥有全部维护路由仍需登录权限和有效五级。

</details>

## 6. 外部身份与课程接入

### R28 · 查询当前应用中的本人身份

为 A 应用保留一个独立启用的登录授权，以便分开观察登录资格和其他权限。使用 A 应用令牌请求 `GET /auth/me` 和 `GET /auth/permissions/{permission}`。

| 用例 | 数据与操作 | 可核对结果 |
| --- | --- | --- |
| TC-R28-A | 启用角色在 A 中授予有效短码，另有只贡献 B 应用权限的角色。A、B 各有一个同码权限并映射不同路由。 | `/auth/me` 返回 200，`subject` 等于登录账号 ID，`system` 为 A。`roles` 和 `permissions` 仅包含贡献 A 权限的角色编码和 A 的短码。同码项的 `permissionApis` 仅含 A 的方法和路径。 |
| TC-R28-B | 两个启用角色都授予 A 中同一个有效短码。改其中一个的展示名，再撤掉其中一个关联，最后撤掉另一个。 | 改名后角色编码不变。两条来源时短码只出现一次。撤掉一条后仍存在，撤掉最后一条后消失。短码查询始终返回 200，`allowed` 依次为 `true`、`true`、`false`。 |
| TC-R28-C | 分别停用唯一贡献某短码的角色、停用该短码、停用该短码的必需 API，或把持有部门角色的人员移出适用子树。 | 从原令牌的下次 `/auth/me` 响应中移除相应短码及 `permissionApis`。只贡献该失效短码的角色编码一并移除。短码查询返回 200 和 `allowed=false`。 |
| TC-R28-D | 分别查询未知短码、仅 B 中登记的短码；随后改用管理端令牌查询外部本人。 | 前两类均返回 200 和 `allowed=false`，管理端令牌调用 `/auth/me` 返回 401。 |

<details>
<summary>TC-R28 对应源码与断言</summary>

- **外部角色与接口权限。** 真实 HTTP 核对当前节点显式允许的共享角色进入外部本人角色编码。角色尚未获得相应 API 权限时请求返回拒绝，补授后用同一令牌查询得到允许。 [部门角色与权限短码](../backend/src/test/java/com/municipal/rbaccore/r28/R28ExternalIdentityContractTest.java)

- **TC-R28-A、B 正常。** `GET /auth/me` 返回当前应用、主体与所授有效短码；同码跨应用仅输出本应用路由，重复角色来源只导出一次。改名不改编码，撤一个来源仍为 `allowed=true`，停用最后来源后立即从本人及短码查询中消失。 [R28ExternalIdentityContractTest.R28_ProjectsCurrentApplicationAndDeduplicatesRoleSources](../backend/src/test/java/com/municipal/rbaccore/r28/R28ExternalIdentityContractTest.java)
- **TC-R28-C、D 异常与边界。** 任意已登记应用按实际数据发令牌及导出角色，撤去其唯一资格后原令牌读本人返回 403。不存在短码和管理端令牌访问外部本人已有 HTTP 检查。权限所属应用停用有白盒用例。真实 HTTP 另核对历史映射同时关联本应用和跨应用 API 时拒绝短码、管理端回读完整映射、修改启停字段保留原关联，显式修复后同一令牌重新取得资格。人员移出部门角色适用子树的持久关系和管理授权由 TC-R15 核对，当前缺同一场景的外部 `/auth/me` 角色和短码组合断言。 [R28ExternalIdentityContractTest.R28_RegisteredApplicationIsGeneric](../backend/src/test/java/com/municipal/rbaccore/r28/R28ExternalIdentityContractTest.java) · [R28IdentityBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r28/R28IdentityBoundaryTest.java) · [身份受众和未知短码 HTTP](../backend/src/test/java/com/municipal/rbaccore/r02/R02ExternalIdentityContractTest.java) · [R15RoleTransferCleanupHttpTest](../backend/src/test/java/com/municipal/rbaccore/r15/R15RoleTransferCleanupHttpTest.java)

- 脚本补充用例　[test_r28_course_audit_gateway](../scripts/tests/test_r28_course_audit_gateway.py) · [test_r28_deployment_gateway](../scripts/tests/test_r28_deployment_gateway.py)

**函数式工程**

- [外部身份](../functional/backend/src/test/java/com/municipal/rbaccore/r28/R28FunctionalExternalSubjectTest.java)　外部令牌只能读取本应用的身份和权限。

</details>

### R29 · 查询当前应用的操作权限

对照[对象级权限与课程接入](backend-design.md#83-对象级权限与课程接入)检查多来源去重。RBAC 通用集合与课程网关过滤后的集合分开记录，课程的全局码清单见[接入说明](course-integration.md)。

| 用例 | 数据与操作 | 可核对结果 |
| --- | --- | --- |
| TC-R29-A | 员工拥有 A 应用的 API 权限短码及完整有效映射。查询 `GET /auth/api-permissions/{operationId}`。 | 返回 200，回显短码及 `allowed=true`。 |
| TC-R29-B | 分别撤销映射、停用目标 API、只在 B 应用授予同名短码，再用 A 的原令牌查询。 | A 仍登记该权限，各次均返回 200 和 `allowed=false`。 |
| TC-R29-C | 查询未知短码、仅在 B 登记的短码，或传入含空格的编码。 | 前两类返回 404 `API_OPERATION_NOT_FOUND`，非法格式返回 400。 |
| TC-R29-D | 将未登记为 API 权限的普通方法名作为短码查询。 | 返回 404，方法名不能替代权限编码。 |
| TC-R29-E | 通过课程身份适配请求一个有多条必要路由的短码。先准备完整集合，再移除其中一条必要路由。 | 完整集合返回 `allowed=true`，缺任一必要路由时返回 `allowed=false`。 |
| TC-R29-F | 已登录人员查询本应用的 API 权限码，在隔离 MySQL 统计本次授权的组织祖先查询。 | 正确匹配返回 `allowed=true`，组织祖先查询执行一次。 |
| TC-R29-G | 使用外部令牌读取 `GET /auth/api-permissions`，再按码单查。依次停用一条必要路由、一个权限，撤销至只留 LOGIN，再恢复。 | 集合仅有当前受众有效的 API 短码，升序去重。每步单查回显短码且 allowed 与集合一致。仅登录时 operationIds 为空数组。 |
| TC-R29-H | 匿名、管理端令牌、停用应用分别查集合。再让课程接入上游返回无效集合或断连。 | 依次返回 401、401、403。接入层不能以空集代替错误，返回 503。 |

<details>
<summary>TC-R29 对应源码与断言</summary>

- **TC-R29-G、H 全局权限集合。** [真实 HTTP](../backend/src/test/java/com/municipal/rbaccore/r29/R29ExternalIdentityContractTest.java)逐项比对集合、登录资格、受众、停用路由和撤权。[继承投影](../backend/src/test/java/com/municipal/rbaccore/r24/R24InheritedExternalIdentityHttpTest.java)验证父角色贡献。[接入网关](../scripts/tests/test_r29_deployment_gateway.py)核对上游缺字段、停用映射、依赖失效和精确路由。

- **TC-R29-A～D 正常和异常。** 单项检查仅接受已登记的 API 权限短码。授权变更后复用原令牌，核对不同应用的同名短码不会串用，方法名不能代替权限编码。 [短码与同名隔离](../backend/src/test/java/com/municipal/rbaccore/r29/R29ExternalIdentityContractTest.java)
- **TC-R29-E、F 边界。** 多路由缺一项时拒绝，课程接入层再次复核必要路由。一次权限判定只查一次组织祖先。 [课程路由复核](../scripts/tests/test_r29_application_configuration_initialization.py) · [多路由短码与查询次数](../backend/src/test/java/com/municipal/rbaccore/r29/R29ExternalIdentityContractTest.java)

- 脚本补充用例　[test_r29_course_integration_fixture](../scripts/tests/test_r29_course_integration_fixture.py) · [test_r29_deployment_gateway](../scripts/tests/test_r29_deployment_gateway.py) · [test_r29_configuration_initialization](../scripts/tests/test_r29_application_configuration_initialization.py)

- **TC-R29 边界**。核对空目录、未登记系统和异应用映射，不能返回无权操作的短码。

**函数式工程**

- [操作授权三种结果](../functional/backend/src/test/java/com/municipal/rbaccore/r29/R29FunctionalOperationTest.java)　区分未知操作、已登记未获授和已获授，忽略目录外授权。
- [应用鉴权](../functional/backend/src/test/java/com/municipal/rbaccore/r29/R29FunctionalApplicationPermissionTest.java)　函数式外部门禁只使用可见权限与本应用贡献者。
- [权限映射](../functional/backend/src/test/java/com/municipal/rbaccore/r29/R29FunctionalApplicationViewTest.java)　外部投影排除异应用与停用映射，应用停用时拒绝业务授权。

</details>

### R30 · 在外部应用查询组织和员工目录

目录从可信组织根延伸到各有效分支。各入口独立按当前应用的实际 API 映射授权。

使用属于分支 A 的外部账号。目录树、部门直属员工和独立查人分别准备各自的 API 映射。分支 B 含直属员工、下级部门及下级员工各一组。

| 用例 | 数据与操作 | 可核对结果 |
| --- | --- | --- |
| TC-R30-A | `GET /auth/departments` 省略 `parentId`，再用可信根和分支 B 的 ID 分别展开。 | 第一次只返回可信根，随后每级只返回对应父节点的直接下级。跨到 B 仍返回 200。每条含 `id`、`code`、`name`、`parentId` 和 `hasChildren`。 |
| TC-R30-B | `GET /auth/departments/{departmentId}/users` 查询 B，分别提交命中和无结果的关键词。 | 只返回 B 的直属员工，`total` 精确反映当前关键词下的直属员工数。合法无匹配返回 200、空 `items` 和 `total=0`。人员项含 `userId`、`no`、`name`、`departmentId`、`departmentName`。 |
| TC-R30-C | 在两个目录接口分别准备空集、1 条和多页数据。省略分页字段或使用 `page=1`、`pageSize=1`、`pageSize=100`，再查末页、末页后第一页和 `page=2147483647`。另用 100 字符的合法关键词筛选。 | 省略时响应为第 1 页、大小 20。合法分页保持同一筛选的 `total`，末页返回剩余身份，超末页和最大页码返回空 `items`。有效空部门或匹配为空时返回 200、空 `items` 和 `total=0`。 |
| TC-R30-D | 对两个目录分别传 `page=0`、负数、非整数或 `2147483648`，以及 `pageSize=0`、负数、非整数、`101` 或 `2147483648`。另传 101 字符关键词，并分别查询正数但不存在或已删除的部门 ID。 | 参数格式和范围错误返回 400 `INVALID_ARGUMENT`。具备对应目录权限时，部门不存在或已删除返回 404 `IDENTITY_DEPARTMENT_NOT_FOUND`。 |
| TC-R30-E | 分别仅授部门目录、直属员工和独立查人其中一个 API，逐项查询；再使用无令牌请求。 | 每个令牌仅对自己持有实际映射的接口有权，另两项返回 403。无令牌返回 401。独立查人结果只含 `userId`、`no`、`name`，未知合法 ID 返回 404。 |

[两个目录的真实 HTTP 用例](../backend/src/test/java/com/municipal/rbaccore/r30/R30ExternalIdentityContractTest.java)

<details>
<summary>TC-R30 对应源码与断言</summary>

- **TC-R30-A、B 正常。** `GET /auth/departments` 从可信根逐层读取跨部门树，逐项核对根与子节点的精确字段和值。`GET /auth/departments/{departmentId}/users` 仅取实际部门直属人员和约定身份字段，在查询和人员调动后逐项比对结果。 [R30ExternalIdentityContractTest 的 DepartmentDirectoryTraversesOrganizationFromTrustedRoot、DepartmentUsersAreMinimalAndPermissionControlled](../backend/src/test/java/com/municipal/rbaccore/r30/R30ExternalIdentityContractTest.java)
- **TC-R30-C 分页边界。** 对两个目录分别请求缺省页、`page=1`、`pageSize=1/100`、末页、末页后和 int32 最大页码，核对回显、总数、有序条目和空数组。分别对有效空集、关键词无匹配和单条结果核对 `total` 及 `items`。 [R30ExternalIdentityContractTest 的 DepartmentDirectoryPaginationClasses、DepartmentUsersPaginationClasses](../backend/src/test/java/com/municipal/rbaccore/r30/R30ExternalIdentityContractTest.java)
- **TC-R30-D、E 异常及权限。** 两条路由各提交非法零值、负值、小数、非数字、int32 溢出、页大小 101 和 101 字符关键词，均返回 400 `INVALID_ARGUMENT`。有效 ID 但部门缺失或已删除返回 404，无令牌 401，只有三个入口中一个能力时另外两项 403。按请求标识从 MongoDB 回读对应的拒绝审计，核对 403 和拒绝标记。查人提供最小字段，超过安全整数上限返回 400。 [R30ExternalIdentityContractTest 的 RejectsInvalidPaginationOnEachDirectory、DirectoryAndUserLookupGrantsAreIndependent、UserLookupIsPermissionControlled、UserIdentityRejectsUnsafeInteger](../backend/src/test/java/com/municipal/rbaccore/r30/R30ExternalIdentityContractTest.java)

- 脚本补充用例　[test_r30_course_identity_routes](../scripts/tests/test_r30_course_identity_routes.py) · [test_r30_course_integration_fixture](../scripts/tests/test_r30_course_integration_fixture.py)

**函数式工程**

- [外部目录](../functional/backend/src/test/java/com/municipal/rbaccore/r30/R30FunctionalExternalDirectoryTest.java)　撤销外部查人权限后同一令牌不可再读目标。

</details>

### R31 · 首次建立课程身份

使用已完成 RBAC 首次授权的隔离库和独立课程库，预览及应用入口见[课程接入](course-integration.md)。

| 用例 | 数据与操作 | 可核对结果 |
| --- | --- | --- |
| TC-R31-A | 预览本部直属、本部职能部门和项目、分公司直属及下属员工；加入姓名相同但编号不同的员工。在预览前后比较两库。 | 预览均以来源编号和归属分类。本部员工为教师，分公司子树员工为学生，同名不合并。两库的身份、授权和回执不发生变更。 |
| TC-R31-B | 准备启用、可信根直属、具有效五级管理资格的管理员，以及级别或组织归属不满足的对照账号，执行首次接入。 | 合格账号在两个接入角色中只获得 `course-admin`，该角色含 LOGIN 和全部课程业务权限。其教师档案绑定同一 RBAC `user_id`。其余接入人员无论档案类型都只获得 `course-user`，该角色仅含 LOGIN。 |
| TC-R31-C | 分别使用未绑定、已有匹配绑定、同一 `user_id` 冲突或已有教师删除标记的夹具执行接入。 | 合法新绑定只写一次，已有匹配绑定保留原资料。冲突及已删除教师报 `COURSE_BINDING_CONFLICT`，不改写旧身份。 |
| TC-R31-D | 完成首次接入后修改角色关联及课程档案，再用原来源重跑。另以来源摘要变化的夹具尝试重跑。 | 匹配回执时跳过，角色和课程档案保留人工修改。来源变化时报告回执冲突，原回执和人工修改保留。 |
| TC-R31-E | 模拟课程库已成功提交而 RBAC 发布失败。解除故障后用原来源重试。 | 失败时课程绑定已存在，RBAC 尚无本次完整发布回执。重试沿用原绑定，RBAC 事务提交后只存在一份目录和回执。 |

<details>
<summary>TC-R31 对应源码与断言</summary>

- **TC-R31-A/B，分类与合格管理员。** 首次接入走 `initialize_course_integration.py` 的预览和 `--apply`。规划用例 `headquarters_leader_and_ordinary_employee_are_teachers` 与 `branch_leader_is_student_and_same_admin_manages_both` 比较教师、学生和管理员的精确 ID 集合，验证分公司领导仍归学生，管理员与教师使用同一主体。生成的 SQL 须为每人分配一个接入角色，并将 LOGIN 分别授予这两个角色。核对档案时保留样例库的额外演示对象，拒绝没有对应员工的数字账号绑定。来源缺失、组织不一致、初始管理员降级分别报 `SOURCE_MAPPING_INCOMPLETE`、`SOURCE_ORGANIZATION_MISMATCH`、`INITIAL_ADMIN_INVALID`。 [课程首次接入源码](../scripts/initialize_course_integration.py) · [Python 规划测试](../scripts/tests/test_r31_course_initialization.py)
- **TC-R31-C/D/E，绑定冲突、回执和中断重试。** `existing_matching_course_binding_is_preserved` 断言生成 SQL 无插入和更新，异类冲突及教师墓碑均拒绝，`receipt_does_not_reset_runtime_role_or_display_changes` 与 `source_change_invalidates_receipt` 分别断言回执摘要稳定和变化。部署首发另比较工号旧绑定原位转换、冲突和不重写。同名异编号的两库预览前后对照，以及课程库先提交后 RBAC 发布失败的真实故障恢复，需要专门的双库运行证据。脚本为离线入口，HTTP 不适用。 [本机规划与绑定测试](../scripts/tests/test_r31_course_initialization.py) · [部署绑定测试](../scripts/tests/test_r31_deployment_bindings.py)

- 脚本补充用例　[test_r31_course_integration_cleanup](../scripts/tests/test_r31_course_integration_cleanup.py)

</details>

### R32 · 凭课程登录资格进入教师端或学生端

分开记录 RBAC 策略和课程策略。用同一账号核对应用准入及本地档案匹配，不能从登录成功推断可以访问具体课程。

使用[独立夹具](../scripts/course_integration_fixture.py)和老师原版 `64ef8e8`。课程入口 `POST /login` 接收 `role`、`account`、`password`。校验顺序与 R02 的 RBAC 应用准入分开。

| 编号 | 前置和操作 | 可观察结果 |
| --- | --- | --- |
| TC-R32-A | 5 号教师和 9 号学生共用 course-user。8 号教师仅持有 course-admin 这一课程角色。18 号员工只通过父角色获得 LOGIN，以工号选教师。 | 5、9 号分别进入对应工作区，均仅有 LOGIN。8 号从教师端登录成功，具有全局课程查询权限 CV。改选学生端返回 404（LOGIN_ACCOUNT_NOT_FOUND）。若既非课程组长也未任课，读取该课程教学班返回 403。18 号登录 200，teacherId 为 18，studentId 为空。能读取本人任课课程，读全部课程返回 403。 |
| TC-R32-B | 19 号员工通过同一角色获得 LOGIN，以学号选学生。 | 登录 200，studentId 为 19，teacherId 为空。本人选课只有课程 1，教师里程碑入口返回 403。 |
| TC-R32-C | 分别给有效教师传错误密码、给入口传 admin。 | 分别返回 401、400，均无 accessToken。 |
| TC-R32-D | 教师 7、学生 11 有本地档案，只有学期菜单而无 LOGIN。 | 两入口均拒绝，返回 403。另用 14 号教师、16 号学生的不同主体绑定，网关返回 403，原绑定不变。 |
| TC-R32-E | 33 号员工直接获授 LOGIN 且无档案。先向 RBAC 登录，再分别请求课程两入口。 | RBAC 签发应用令牌，后端授权数组为空。两次课程登录均为 404 LOGIN_ACCOUNT_NOT_FOUND。 |
| TC-R32-F | 31 号员工分别选择教师和学生。 | 两次均成功，分别返回教师档案 31、学生档案 33，统一主体均为 31。 |
| TC-R32-G | 教师 18 选学生、学生 19 选教师。 | 均为 404 LOGIN_ACCOUNT_NOT_FOUND，不能通过选择入口取得另一种身份。 |
| TC-R32-H | 具备全局查询权限的教师 23 登录。保留 LOGIN，撤销管理员授权后再恢复。 | 初始可查看全局目录，原令牌撤权后 403，恢复后 200。退出后授权集合返回 401。 |
| TC-R32-I | 用原版课程网页分别登录单档案、双档案与无档案账号。 | 成功时进入对应工作台。缺少档案时出现错误提示。网络请求携带选定入口。 |

[真实 HTTP 探针](../scripts/r32_course_login_probe.py) · [浏览器](../scripts/verify_course_browser.mjs) · [源码导出测试](../scripts/tests/test_r32_prepare_course_source.py) · [接入配置](course-integration.md)

<details>
<summary>TC-R32 对应源码与断言</summary>

- **TC-R32-A 至 H。** [HTTP 探针](../scripts/r32_course_login_probe.py)分别核对单档案、双档案、无档案、错选入口、密码错误、无准入、越权和原令牌撤权。[RBAC 身份测试](../backend/src/test/java/com/municipal/rbaccore/r32/R32ExternalIdentityContractTest.java)核对通用登录资格不产生师生角色。[隔离夹具](../scripts/tests/test_r32_course_integration_fixture.py)分开设置准入和本地档案。
- **TC-R32-I。** [课程浏览器](../scripts/verify_course_browser.mjs)在两个原版入口分别验证跳转和拒绝。[导出测试](../scripts/tests/test_r32_prepare_course_source.py)确认旧补丁不生效。[RBAC 配置提示](../frontend/render-tests/r32-application-login.spec.mjs)检查本地身份与准入的说明。

**函数式工程**

- [课程准入](../functional/backend/src/test/java/com/municipal/rbaccore/r32/R32FunctionalCourseAdmissionTest.java)　只授课程登录资格不派生教师或学生角色。

</details>

## 7. 审计日志

### R33 · 记录并保护鉴权日志

#### 按请求记录鉴权结果

每次保存响应 `X-Request-Id`，用同一个 ID 检索事件，确认只有一条对应记录。

| 用例 | 输入与操作 | 可核对结果 |
| --- | --- | --- |
| TC-R33-A | 成功登录 RBAC 或外部应用；分别使用错口令、有效凭据但无准入权的账号登录。 | 成功记录 `LOGIN_SUCCESS`、`allowed=true` 和适用应用编码；失败记录 `LOGIN_FAILED`、`allowed=false` 和实际 HTTP 状态。 |
| TC-R33-B | 缺令牌、损坏令牌和有效但无目标操作权的令牌分别访问受控接口。 | 401 记录 `UNAUTHENTICATED`、`allowed=false`；真实门禁产生的 403 记录 `AUTHORIZATION`、`allowed=false`。 |
| TC-R33-C | 有权执行的普通操作返回 200；另执行已过 API 门禁但目标不存在的操作，使业务返回 404。 | 事件均为 `AUTHORIZATION`、`allowed=true`，分别记录实际状态 200 和 404。 |
| TC-R33-D | 已准入外部账号分别查询已授与未授短码、已授与未授 API 短码。 | 每次返回 200 并记录 `PERMISSION_CHECK`。真为 `allowed=true`，假为 `allowed=false` 及 `PERMISSION_NOT_GRANTED`。 |

<details>
<summary>TC-R33 按请求记录鉴权结果的源码与断言</summary>

- **TC-R33-A/B/C，登录、未认证、授权与业务结果。** 登录拒绝按 R01 核对。外部登录成功和损坏的 Bearer 各按响应请求 ID 查询唯一审计行，核对状态、事件、原因和身份。真实 `POST /api/roles` 创建返回 201，同一请求只写一条 `AUTHORIZATION`，日志状态为 201 且不含请求体。无令牌及已认证无权在 R33 的 HTTP 断言分别落一条 401 和 403。管理切面白盒把允许后的 400、404、409、500 判作已授权，范围拒绝仍为拒绝。外部身份查询以真实 404 验证允许标记。 [R33_RecordsExternalLoginAndInvalidSessionByRequestId](../backend/src/test/java/com/municipal/rbaccore/r33/R33ExternalAuditRecordingContractTest.java) · [角色创建 HTTP](../backend/src/test/java/com/municipal/rbaccore/r33/R33RoleAuditHttpTest.java) · [请求审计 HTTP](../backend/src/test/java/com/municipal/rbaccore/r33/R33AuditVisibilityHttpTest.java) · [切面边界](../backend/src/test/java/com/municipal/rbaccore/r33/R33ManagedAuditTest.java) · [身份查询 HTTP](../backend/src/test/java/com/municipal/rbaccore/r30/R30ExternalIdentityContractTest.java)
- **TC-R33-D，外部核验和审计写故障。** `GET /auth/permissions/{permission}` 与 `GET /auth/api-permissions/{operationId}` 逐项断言已授和未授均为 200、只有对应权限事件，未授记录 `PERMISSION_NOT_GRANTED`。`R33_IsolatesAuditStorageFailure` 在隔离 MongoDB 的审计集合启用校验规则，令真实日志写入失败，HTTP 仍为原 200、403、401 并各产生运维事件，解除故障后恢复持久化。 [外部核验 HTTP](../backend/src/test/java/com/municipal/rbaccore/r33/R33ExternalAuditRecordingContractTest.java) · [审计故障 HTTP](../backend/src/test/java/com/municipal/rbaccore/r33/R33AuditRecordingHttpTest.java)

- 后端补充用例　[R33RequestAuditBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/infrastructure/web/R33RequestAuditBoundaryTest.java)
- 浏览器补充用例　[r33-prototype-alignment](../frontend/e2e/r33-prototype-alignment.spec.mjs)
- 脚本补充用例　[test_r33_course_audit_gateway](../scripts/tests/test_r33_course_audit_gateway.py) · [test_r33_gateway_audit_storage](../scripts/tests/test_r33_gateway_audit_storage.py)

- **TC-R33 边界**。最终拒绝覆盖先前允许判定，写入故障不得丢失驱动重试标签，非法序号不得入库。　[R33AuditTransactionTest](../backend/src/test/java/com/municipal/rbaccore/infrastructure/logging/R33AuditTransactionTest.java)

**函数式工程**

- [鉴权日志](../functional/backend/src/test/java/com/municipal/rbaccore/r33/R33FunctionalAuthorizationAuditTest.java)　每次成功读取人员都有独立请求号和唯一允许日志。

</details>

#### 读取限制与敏感信息保护

| 用例 | 输入与操作 | 可核对结果 |
| --- | --- | --- |
| TC-R33-E | 用同时具备可信根归属及日志 API 权、仅有根归属、仅有日志 API 权、两项都无、无令牌的会话请求 `GET /api/authorization-logs`。 | 两项都有返回 200，后三种有身份的对照分类返回 403，无令牌返回 401。只具有日志业务权限的根账号也能取得已登记应用筛选项。 |
| TC-R33-F | 分别通过可信代理的单个合法 IP、可信代理的多值或非法转发头、不可信连接方伪造头进入；另查历史无来源的日志。 | 单个合法转发 IP 成为 `clientIp`。无可信单值时使用连接对端。历史无来源为 `null`。 |
| TC-R33-G | 使用有唯一标记的测试口令、JWT、Authorization 头、手机号登录输入和查询字符串发起相应请求，再比较日志响应与存储。 | 每个标记都未出现在记录中。已核实账号记录工号，路径不含原查询字符串，未知主体字段可为 `null`。 |

<details>
<summary>TC-R33 读取限制与敏感信息保护的源码与断言</summary>

- **TC-R33-E，日志入口的交集权限。** `R33_RequiresGlobalScopeAndLogPermission` 通过 `GET /api/authorization-logs` 断言实际日志权与根范围同时成立时返回 200，部门内误授有日志权仍 403，其他账号无权时拒绝且按请求 ID 只记一次。另校验只有日志列表权限的根账号访问同一条日志的详情返回 403 且记录一次拒绝，访问人员也返回 403。日志列表仍提供全部系统目录。仅有登录权的根账号与无日志权的局部账号返回 403。匿名访问日志列表返回 401，每次拒绝按请求标识回读唯一审计。 [权限 HTTP](../backend/src/test/java/com/municipal/rbaccore/r33/R33AuditVisibilityHttpTest.java) · [应用目录 HTTP](../backend/src/test/java/com/municipal/rbaccore/r33/R33ExternalAuditVisibilityContractTest.java)
- **TC-R33-F/G，来源与脱敏。** `R33_RequestSourceIp` 从登录、允许、匿名和提前拒绝的请求 ID 读库，校验实际回环来源及伪造转发头无效，`R33ClientIpTest` 给出可信代理、单值、多值和非法 IP 的组件分支。真实日志请求验证原始查询串剥离，读库断言不泄漏口令或 JWT。历史空 IP 和后台无请求身份的行为以组件/序列化证据为主。 [可信 IP 边界](../backend/src/test/java/com/municipal/rbaccore/infrastructure/web/R33ClientIpTest.java) · [写故障及字段脱敏](../backend/src/test/java/com/municipal/rbaccore/r33/R33AuditRecordingHttpTest.java) · [后台调用边界](../backend/src/test/java/com/municipal/rbaccore/r33/R33RequestAuditPrivacyTest.java)

- 脚本补充用例　[test_r33_gateway_audit_access](../scripts/tests/test_r33_gateway_audit_access.py)

- **TC-R33 边界**。局部范围不能绕过审计详情查询的全局权限检查。　[R33AuditScopeTest](../backend/src/test/java/com/municipal/rbaccore/r33/R33AuditScopeTest.java)

**函数式工程**

- [日志可见性](../functional/backend/src/test/java/com/municipal/rbaccore/r33/R33FunctionalAuditVisibilityTest.java)　范围不足时拒绝日志列表和单条详情。

</details>

### R34 · 筛选鉴权日志并查看详情

| 用例 | 输入与操作 | 可核对结果 |
| --- | --- | --- |
| TC-R34-A | 登录具读取资格的可信根账号。为指定工号准备 501 条日志，分别省略 `limit`、传 1 和传 500，再用 500 的游标取末页。另筛选无匹配日志的工号。 | 三次首批分别返回 100、1 和 500 条，ID 严格倒序，`total=501`。末页返回其余 1 条，沿用原 `snapshotId` 和 `total`，`hasMore=false`、`nextCursor=null`。无匹配时返回 `items=[]`、`total=0`、当前已提交 ID 上界、`hasMore=false`、`nextCursor=null`。 |
| TC-R34-B | 逐个改变用户、应用、事件、判定及时间中的一个维度。准备紧邻起止边界内外的记录。 | 仅所有筛选均满足的记录入结果。`from` 恰好命中时保留，`to` 恰好命中时排除。 |
| TC-R34-C | 分别输入 `limit=0`、`limit=501`、非整数、整数溢出、非法判定值、非正用户 ID、非法日期、带非 UTC 时区的时间、起止相等、起点晚于终点。 | 返回 400 `INVALID_ARGUMENT`，`data=null`。 |
| TC-R34-D | 首次查询后，用原游标合法翻页；另分别修改筛选条件、`limit` 或游标中的字符。 | 原条件下后续页不重复记录且 `total` 保持。修改绑定条件或破坏游标后返回 400 `INVALID_CURSOR`。 |
| TC-R34-E | 首次取得快照后再追加匹配的日志，继续翻页，再清空游标刷新。另使用并行写事务控制提交时序。 | 旧快照的成员和 `total` 均不增加。新日志在重新查询中可见。并行写入不会让晚提交的较小 ID 混入旧快照。 |
| TC-R34-F | 按 ID 回读列表记录。用旧目录仅映射列表的角色、匿名请求和未知 ID 分别查详情。 | 获授权的回读与列表一致；旧目录仅映射列表时返回 403，匿名返回 401，未知 ID 返回 404。 |
| TC-R34-G | 停止 MongoDB，分别用匿名、未获授权及已授权会话查询日志，同时通过 RBAC 提交业务变更；用原目录重启数据库。 | 分别返回 401、403、503。业务写入提交。恢复后能读旧事件和新事件；断连期间失败的事件不补写。 |

<details>
<summary>TC-R34 对应源码与断言</summary>

- **TC-R34-A/C，分页边界、空集、非法输入。** 在 `GET /api/authorization-logs` 上，`R34_UsesDefaultAndInclusiveBatchLimits` 用 501 条夹具与实际数据库倒序 ID 逐项相比，默认 100、最小 1、最大 500，继续页恰剩 1 条、快照与 total 稳定、无下一页。空筛选返回空数组、总数 0、实际库快照 ID、无下一页且游标为 null。非法零值、501、分数、整型溢出、无效用户或判定、非 UTC 或反向时间一律 400 `INVALID_ARGUMENT`，`data=null`。 [日志查询 HTTP](../backend/src/test/java/com/municipal/rbaccore/r34/R34AuditSearchHttpTest.java)
- **TC-R34-B/D/E，筛选、游标和并发。** `R34_CombinesAuditFiltersWithHalfOpenTimeBounds` 在单维差异的候选中只保留同时满足用户 ID、用户名、应用、事件、判定和时间的行，时间起点包括、结束排除。HTTP 翻页保持 ID 集合、快照和总数，刷新可见新项。变更筛选或批量、改动服务签发游标签名的一个字符均返回 400 `INVALID_CURSOR`。MongoDB 组件测试延迟较小 ID 的事务提交，并用限时等待核对后续追加与旧快照的隔离。浏览器另走日志页的筛选、续批及重置，课程业务日志分页通过独立审计库验证。 [HTTP 与提交时序](../backend/src/test/java/com/municipal/rbaccore/r34/R34AuditSearchHttpTest.java) · [游标签名边界](../backend/src/test/java/com/municipal/rbaccore/r34/R34AuditCursorBoundaryTest.java) · [浏览器用例](../frontend/e2e/r34-audit-log.spec.mjs) · [课程日志真实库](../scripts/tests/test_r34_deployment_gateway.py)

- 前端单元补充用例　[r34-log-race](../frontend/tests/r34-log-race.test.mjs) · [r34-log-systems](../frontend/tests/r34-log-systems.test.mjs) · [r34-timezone](../frontend/tests/r34-timezone.test.mjs)
- 脚本补充用例　[test_r34_course_audit_gateway](../scripts/tests/test_r34_course_audit_gateway.py)

- **TC-R34-F/G，详情与恢复。** 已授权时按日志 ID 回读详情并核对来源 IP 和北京时间。在旧目录仅有列表读取映射时隐藏详情按钮，直接访问仍返回 403。断连演练检查 401、403、503 和恢复后的读写，模拟不完整恢复的组件测试另验序号缺失。 [详情布局及权限](../frontend/e2e/r34-prototype-alignment.spec.mjs) · [详情 HTTP](../backend/src/test/java/com/municipal/rbaccore/r34/R34AuditSearchHttpTest.java) · [不完整恢复](../backend/src/test/java/com/municipal/rbaccore/r34/R34AuditStoreRecoveryTest.java)

- **TC-R34 边界**。分别提交仅起始时间和纳秒级半开区间，分页与计数使用相同的毫秒边界。在查询网关模拟存储故障，列表和详情均产生 503 `AUDIT_STORAGE_UNAVAILABLE`，对外提示不包含底层异常。 [R34LogTimeTest](../backend/src/test/java/com/municipal/rbaccore/infrastructure/logging/R34LogTimeTest.java)

**函数式工程**

- [登录记录](../functional/backend/src/test/java/com/municipal/rbaccore/r34/R34FunctionalLoginHistoryTest.java)　按账号及事件筛选日志，再按编号核对详情。

</details>

## 8. 初始化与数据保护

### R35 · 安全初始化组织和员工

#### 启动检查与原件保护

| 用例 | 输入与操作 | 可核对结果 |
| --- | --- | --- |
| TC-R35-A | 对照正确结构、缺表结构、试图开启自动初始化或自动建表的产品配置。 | 合法启动校验既有结构。结构不合法或开启非法初始化的配置均失败，未自动建表、导入或授予角色。 |
| TC-R35-B | 检查离线命令分别使用正确隔离库与外部凭据、缺凭据、错误目标库或自动建表模式的行为。 | 只允许明确隔离库和完整外部凭据。其余配置写前拒绝，输出中无口令。 |
| TC-R35-C | 静态比对原始 Excel、课程固定来源和既有验证证据的版本及本轮改动。 | 原始 Excel 仍可对照其文件摘要，课程原工程保留可追溯的固定提交，本轮证据说明对应源码版本、运行环境及未验证范围。 |

<details>
<summary>TC-R35 启动检查与原件保护的源码与断言</summary>

- **TC-R35-A/B，启动与隔离配置。** 历史双策略产品包曾在空隔离库因缺表拒绝启动，启动后表数仍为零。本轮三套实现均核对配置和模型，未逐套用产品包重做空库启动实验。配置守卫逐项对照正确库、非本地测试库、错误库名、自动 DDL、旧初始化和凭据。在 Hibernate 模型专库中按名称核对 18 张映射表、核心外键与联合主键。首次建库 SQL 另有授权缓存版本表。Python 验收脚本拒绝试图覆盖数据源的 Spring 或 JVM 配置，敏感参数不输出。另有健康及 Prometheus 的真实 HTTP 断言。 [运行库守卫](../backend/src/test/java/com/municipal/rbaccore/r35/R35RuntimeDatabaseBoundaryTest.java) · [MySQL 元数据](../backend/src/test/java/com/municipal/rbaccore/r35/R35JpaSchemaContractTest.java) · [隔离验收脚本](../backend/scripts/tests/test_r35_accept_runtime.py) · [健康 HTTP](../backend/src/test/java/com/municipal/rbaccore/r35/R35ManagementHealthHttpTest.java)
- **TC-R35-C，维护资料边界。** 通过原件哈希、课程来源目录与固定提交、证据记录和 Git 差异检查，确认资料可追溯。源码边界测试核对旧产物已移除、构建部署入口存在，真实导入测试比对来源文件摘要；原件留存和课程来源版本属于静态验收，不适用模拟 HTTP。 [工程产物边界](../backend/src/test/java/com/municipal/rbaccore/r35/R35RuntimeArtifactBoundaryTest.java) · [课程来源](course-integration.md) · [资料来源](requirements.md#业务边界与来源)

- 后端补充用例　[R35RuntimePasswordConfigurationTest](../backend/src/test/java/com/municipal/rbaccore/config/R35RuntimePasswordConfigurationTest.java) · [R35ImportConfigurationTest](../backend/src/test/java/com/municipal/rbaccore/r35/R35ImportConfigurationTest.java) · [R35ModelDatabaseGuardTest](../backend/src/test/java/com/municipal/rbaccore/r35/R35ModelDatabaseGuardTest.java) · [主工程服务启动](../backend/src/test/java/com/municipal/rbaccore/r35/R35RuntimeCommandBoundaryTest.java)
- 脚本补充用例　[test_r35_jacoco_evidence](../backend/scripts/tests/test_r35_jacoco_evidence.py) · [test_r35_course_initialization](../scripts/tests/test_r35_course_initialization.py) · [test_r35_deployment_bindings](../scripts/tests/test_r35_deployment_bindings.py) · [test_r35_deployment_gateway](../scripts/tests/test_r35_deployment_gateway.py)

- **TC-R35 边界**。连接串无效、多主机、非本机、错误副本集或未指定直连时，拒绝启动审计测试。　[R35AuditDatabaseGuardTest](../backend/src/test/java/com/municipal/rbaccore/config/R35AuditDatabaseGuardTest.java)

**函数式工程**

- [组织依赖与合并](../functional/backend/src/test/java/com/municipal/rbaccore/r35/R35FunctionalDirectoryPlanTest.java)　按父级依赖排列组织，跳过合并行，缺失父级或成环时不生成部分计划。
- [离线导入命令](../backend/src/test/java/com/municipal/rbaccore/r35/R35ImportCommandContractTest.java)　将目录和口令传给导入用例，检查输出不泄露明文口令，命令结束后关闭上下文。
- [函数式服务启动](../functional/backend/src/test/java/com/municipal/rbaccore/r35/R35FunctionalRuntimeCommandBoundaryTest.java)　核对独立工程以 Servlet 模式启动，加载服务运行配置。

</details>

#### 首次导入组织和员工

[TC-R35 合成数据校验](../backend/src/test/java/com/municipal/rbaccore/r35/R35DemoWorkbookTest.java) 在临时目录生成两份虚构工作簿，用正式导入规划器核对 110 个目标部门、10,000 名员工和根节点归属。该测试不连接数据库。以下涉及原件的用例需[另行配置私有目录](initialization.md#source-files)。

| 用例 | 输入与操作 | 可核对结果 |
| --- | --- | --- |
| TC-R35-D | 向已建结构的空库显式导入已核对的原始资料和必填口令。 | 111 条组织来源只通过合并原“公司领导”映射至 110 个部门。10000 员工和独立管理员均启用，工号、组织归属、源行和文件摘要可追溯。 |
| TC-R35-E | 让两个员工使用同一个初始口令，并给管理员配置独立口令。 | 同口令员工的 BCrypt 哈希不同，逐一校验均可通过。管理员使用独立配置口令，数据库中只保存编码值。 |
| TC-R35-F | 分别准备重复工号、重复手机号、跨账号工号与手机号碰撞、工号缺失、可选手机号缺失及带前导零标识。 | 冲突、缺失必填工号拒绝导入，已验证手机号缺省仍可通过工号定位。前导零保留。 |
| TC-R35-G | 分别准备缺父、多根、循环、同级重名和无法唯一定位员工部门的来源。另试缺任一初始口令。 | 所有不合法输入均失败，部门、账号和来源映射计数及内容与执行前相同。 |
| TC-R35-H | 在持久化阶段触发唯一键或外键冲突后，检查隔离库并恢复原输入重试。 | 冲突时整批回滚，原始文件摘要不变。解除故障后的合法重试成功。 |

<details>
<summary>TC-R35 首次导入组织和员工的源码与断言</summary>

- **TC-R35-D/E，真实 MySQL 显式导入。** 隔离空库通过 `ImportUseCase` 读真实工作簿，`R35_ImportsCompletePopulationIntoMySql` 断言 111 条组织来源、110 个有效部门、10000 名员工和独立管理员、文件摘要与来源行映射。比较 BCrypt 哈希和口令资格，同口令不同盐。 [真实 MySQL](../backend/src/test/java/com/municipal/rbaccore/r35/R35ImportJpaContractTest.java) · [入口复现](initialization.md)
- **TC-R35-F/G/H，来源、配置和持久化失败。** 工作簿和输入边界检查前导零、稀疏记录、标识碰撞、缺必填字段、缺父、循环、多根和重名。库测试检查缺口令、排序规则失配、非空无来源和来源漂移。触发员工插入的 1062 后人员、部门与来源均为 0，去除故障后同一来源导入并逐行核对；非唯一约束故障也验证整体回滚。SQL 与 CLI 入口是显式离线操作，无业务 Controller。 [工作簿规划](../backend/src/test/java/com/municipal/rbaccore/r35/R35WorkbookImportPlannerTest.java) · [输入边界](../backend/src/test/java/com/municipal/rbaccore/r35/R35ImportInputBoundaryTest.java) · [MySQL 拒绝与重试](../backend/src/test/java/com/municipal/rbaccore/r35/R35ImportJpaContractTest.java)

- 后端补充用例　[R35ImportPasswordConfigurationTest](../backend/src/test/java/com/municipal/rbaccore/config/R35ImportPasswordConfigurationTest.java) · [R35WorkbookFileBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/infrastructure/excel/R35WorkbookFileBoundaryTest.java) · [R35BootstrapCredentialsBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r35/R35BootstrapCredentialsBoundaryTest.java) · [R35ExcelImportTest](../backend/src/test/java/com/municipal/rbaccore/r35/R35ExcelImportTest.java) · [R35ExcelReaderBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r35/R35ExcelReaderBoundaryTest.java) · [R35ExcelSourceTest](../backend/src/test/java/com/municipal/rbaccore/r35/R35ExcelSourceTest.java) · [R35ImportPolicyBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r35/R35ImportPolicyBoundaryTest.java) · [R35ImportReadBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r35/R35ImportReadBoundaryTest.java) · [R35SourceCellsJsonTest](../backend/src/test/java/com/municipal/rbaccore/r35/R35SourceCellsJsonTest.java)

- **TC-R35 边界**。拒绝在已有组织的空账号库中自动合并，校验乱序父链及重复目标。　[R35FullPowerImportPolicyTest](../backend/src/test/java/com/municipal/rbaccore/r35/R35FullPowerImportPolicyTest.java)

**函数式工程**

- [导入前检查](../functional/backend/src/test/java/com/municipal/rbaccore/r35/R35FunctionalImportReadBoundaryTest.java)　已有员工或组织时拒绝导入。父子节点乱序时先保存父节点，缺少上级时停止导入。

</details>

### R36 · 执行首次授权并保留后续变更

| 用例 | 输入与操作 | 可核对结果 |
| --- | --- | --- |
| TC-R36-A | 在已导入账号且没有授权目录和回执的库预检。分别以新文件路径和已有文件路径输出预检清单。 | 新文件输出五角色清单，已有文件保持原内容，两次的数据库均无变化。 |
| TC-R36-B | 对同一有效资料执行首次授权。 | 按清单产生 1 名管理员、64 名公司领导、106 名部门经理、72 名项目经理及 9758 名普通员工关联。目录只登记 RBAC，五角色、人员关联及回执同一事务提交。 |
| TC-R36-C | 首次成功后更改人员密码、启用状态、角色及部门，再用匹配回执重跑。 | 返回跳过结果，调整后的密码、状态、角色和部门保持，回执未重复写入。 |
| TC-R36-D | 分别使用未导入或缺失来源的库、来源与确认摘要不符、回执不匹配、已有部分目录但无回执的库。 | 每类均拒绝，原目录、人员关联与回执无变化。 |
| TC-R36-E | 分别在首次授权保存人员角色和插入回执阶段触发持久化错误，再解除故障重试。 | 失败无部分提交，合法重试只生成一套目录、角色关联及回执。 |

<details>
<summary>TC-R36 对应源码与断言</summary>

- **TC-R36-A/B，预检与首次授权。** 首次授权由独立命令行显式运行。`R36BootstrapCommandTest` 校验 CSV、已有路径和格式拒绝、输出回执及关闭上下文，依赖通过替身隔离。实际 MySQL 夹具预检只读并核对 1、64、106、72、9758 的角色计划，成功发布后核对 5 角色、10001 条关联、1 个 RBAC 应用和 1 份回执。离线步骤无 Controller。 [命令入口测试](../backend/src/test/java/com/municipal/rbaccore/r36/R36BootstrapCommandTest.java) · [首次授权数据库断言](../backend/src/test/java/com/municipal/rbaccore/shared/ManagementHttpFixture.java)
- **TC-R36-C/D/E，合法重跑与失败。** `R36_DoesNotRestoreAdjustedGrants` 调真实库的首次授权用例，检查 `alreadyInitialized=true`、0 个新分配，口令哈希、账号状态、部门、角色及资源均保留调整后的值，回执仍只有一份。`R36_BootstrapPreflightRejectsStoredSourceDrift` 对数据库缺源、摘要、行号、绑定和来源类型损坏返回 `BOOTSTRAP_CONFLICT`。计划边界检查失配回执、已有人工修改，以及无回执的旧目录。实际初始化夹具分别在写人员角色和插入最终回执时注入 MySQL 1062。两次失败均核对应用、API、权限、角色、人员角色、角色权限和回执为空，保留 10001 个账号。解除故障后重试成功。 [真实服务与 MySQL](../backend/src/test/java/com/municipal/rbaccore/r36/R36BootstrapAuthorizationHttpTest.java) · [回执与边界测试](../backend/src/test/java/com/municipal/rbaccore/r36/R36InitializationPolicyBoundaryTest.java) · [首次写入故障与重试](../backend/src/test/java/com/municipal/rbaccore/shared/ManagementHttpFixture.java)

- 后端补充用例　[R36CatalogGranularityTest](../backend/src/test/java/com/municipal/rbaccore/r36/R36CatalogGranularityTest.java) · [R36InitializationAdapterBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r36/R36InitializationAdapterBoundaryTest.java) · [R36InitializationReadBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r36/R36InitializationReadBoundaryTest.java) · [R36InitialRoleRulesTest](../backend/src/test/java/com/municipal/rbaccore/r36/R36InitialRoleRulesTest.java) · [R36PlannerProviderFailureTest](../backend/src/test/java/com/municipal/rbaccore/r36/R36PlannerProviderFailureTest.java)

- **TC-R36 边界**。目录非空、账号漂移或摘要失败时不得错误认领初始化成功，重跑匹配回执保留后续修改。　[R36FullPowerInitializationTest](../backend/src/test/java/com/municipal/rbaccore/r36/R36FullPowerInitializationTest.java)

**函数式工程**

- [首次授权模板](../functional/backend/src/test/java/com/municipal/rbaccore/r36/R36FunctionalInitialGrantsTest.java)　首次授权按角色选择权限并去重补齐所属菜单，普通员工不获管理权。
- [初始角色](../functional/backend/src/test/java/com/municipal/rbaccore/r36/R36FunctionalInitialRoleRulesTest.java)　五角色清单覆盖10000员工，公司领导64、部门经理106、项目经理72、普通9758。
- [来源摘要](../functional/backend/src/test/java/com/municipal/rbaccore/r36/R36FunctionalPlannerProviderFailureTest.java)　首次授权预检无法计算来源摘要时停止生成计划。

</details>

### R37 · 保护员工资料和授权关系

三套实现共用受保护的人员数据。切换策略复核时沿用同一组密钥和版本，用工号与手机号分别定位同一员工，核对授权结果和[存储边界](database-design.md#4-三套实现共用存储)。记录中只保留脱敏数据。

#### 存储与查询

- 生产运行及离线导入使用 BCrypt 工作因子 10。隔离测试配置使用 4，工号仍是用户名。本人修改密码见 R04，沿用新增员工的 BCrypt 字节上限。
- 姓名、手机号和导入来源记录用 AES-256-GCM 保存。各字段使用独立用途和随机 96 位 nonce，认证标签为 128 位。版本与字段用途都参与认证。
- 工号保留二进制精确匹配。手机号以 HMAC-SHA-256 计算唯一的精确匹配索引，保留前导零和既有跨字段冲突判断。索引暴露号码是否存在及同版本下跨快照的相等性。数据库可观察到密文长度。没有密钥时，数据库不能用该索引验证任意手机号猜测。
- 人员搜索先在数据库应用授权部门和启用状态筛选，再对姓名或工号做大小写无关的字面匹配。指定角色时，先校验候选人员的直接角色集合，再应用角色筛选和分页，空集合也参与校验。姓名搜索和角色筛选的成本随范围内候选数量增加，两种条件都未指定时由数据库分页。外部目录仍限于授权部门，不提供手机号子串查询。

#### 签名与事务

- 人员事实签名以唯一、不可改的工号为主体，覆盖 BCrypt 哈希、姓名、手机号、手机号索引、岗位、部门编号及启用状态。
- 用户—角色及角色—权限分别以工号和角色编码区分主体，签名覆盖直接关联的全部成员主键，按数字排序。初始空集合也产生签名。删除最后一条关系会使旧签名校验失败。
- HMAC-SHA-256 使用独立用途及 UTF-8 长度前缀。授权决策、RBAC2 校验和部门角色占用检查都使用已验证的成员集合。管理登录从同一数据库快照读取签名与成员。授权写入沿用共同根锁与锁后重验，业务行、关联、签名和缓存版本同事务提交或回滚。
- 数据异常返回 HTTP 500 和统一的 `PERSONNEL_DATA_INVALID`。拒绝审计保留请求标识及错误码，不记录密码、密钥、签名、姓名、手机号或搜索条件。保存全部旧有效签名后对数据库做整体回放的场景需要外部单调状态，本轮签名未提供这项能力。角色继承关系属于 R24，不在本轮三类签名范围内。

#### 初始化配置

设置同一份 `RBAC_PROTECTION_VERSION`，并通过运行环境或 Swarm secret 分别提供 `RBAC_PROTECTION_AES_KEY` 和 `RBAC_PROTECTION_HMAC_KEY`。两把值都使用独立的 32 字节随机值经 Base64 编码。应用、离线导入、首次授权和课程首次接入使用同一组配置。错误版本或密钥会拒绝读取受保护数据。本轮签入只支持单版本，全新库直接使用现行 DDL。

#### 验收场景

| 编号 | 前置与操作 | 期望 |
| --- | --- | --- |
| TC-R37-01 | 从空库导入虚构资料和新增虚构员工，通过工号和带前导零的手机号登录 | 直接读 SQL 为密文和 BCrypt，两个入口返回同一身份，错误口令被拒绝 |
| TC-R37-02 | 在授权路径用姓名片段及含百分号的字面条件查询 | 匹配和分页与授权范围一致 |
| TC-R37-03 | 提供缺失、重复或格式错误的密钥，再以格式正确的错误密钥读取 | 配置失败或请求拒绝 |
| TC-R37-04 | 独立修改人员事实、删除用户最后一个直接角色、删除角色最后一个直接权限 | 每种修改都拒绝，真实 HTTP 可按请求标识查到拒绝审计 |
| TC-R37-05 | 两个新增请求争用同一手机号，已有合法角色分配后尝试违反 RBAC2 互斥规则 | 只有一个账号提交。被拒绝的写入保持先前成员及签名 |
| TC-R37-06 | 角色筛选分页和取消部门角色可用性两条路径遇到不可信的员工角色集合 | 两条路径都拒绝并审计，部门可用性保持原配置 |
| TC-R37-07 | 管理登录读取授权时，另一个事务提交有效的权限更新 | 登录在同一数据库快照内校验签名和成员，更新后也能正常登录 |
| TC-R37-08 | 核对实际完整性错误、OpenAPI 与全新 Swarm 配置 | HTTP 500 错误码列入契约。生成两把独立密钥。部署前拒绝缺失或无效版本、数据卷重名和非法副本集成员名 |

<details>
<summary>TC-R37 对应源码与断言</summary>

- **TC-R37-01 至 03，口令、密文、索引和配置。** 新增员工使用 BCrypt，工号和手机号登录定位同一身份，姓名按字面匹配。核对 SQL 密文、原始导入行保护和缺失、重复或错误密钥。 [真实 HTTP](../backend/src/test/java/com/municipal/rbaccore/r37/R37ProtectedHttpTest.java) · [保护组件](../backend/src/test/java/com/municipal/rbaccore/r37/R37PersonnelProtectionTest.java) · [密钥配置](../backend/src/test/java/com/municipal/rbaccore/r37/R37ProtectionConfigurationTest.java) · [导入来源](../backend/src/test/java/com/municipal/rbaccore/r37/R37SourceProtectionTest.java)
- **TC-R37-04 至 07，完整性、审计、回滚及并发。** 管理登录拒绝不可信人员或授权关系，按请求标识回读审计。角色筛选分页和部门角色配置也需校验关联。验证并发新增冲突、RBAC2 写入回滚及成功授权更新与登录并发。 [签名](../backend/src/test/java/com/municipal/rbaccore/r37/R37FactIntegrityTest.java) · [真实 HTTP](../backend/src/test/java/com/municipal/rbaccore/r37/R37ProtectedHttpTest.java) · [关联查询与写入](../backend/src/test/java/com/municipal/rbaccore/r37/R37RoleMembershipHttpTest.java)
- **TC-R37-08，契约与部署。** 真实完整性错误码属于 OpenAPI，YAML 和派生 JSON 语义一致。首次部署生成独立密钥，校验并渲染保护版本。核对六个卷的命名、审计副本集地址以及数据库与应用各自可读的凭据。 [真实 HTTP](../backend/src/test/java/com/municipal/rbaccore/r37/R37ProtectedHttpTest.java) · [契约同源](../backend/src/test/java/com/municipal/rbaccore/r38/R38OpenApiSourceContractTest.java) · [部署入口](../backend/scripts/tests/test_r37_swarm_protection.py)

输入和数据边界见本节前面的验收场景。

- **TC-R37 边界**。拒绝复用密钥，嵌套异常不得掩盖完整性错误，循环异常链应终止。　[R37IntegrityErrorTest](../backend/src/test/java/com/municipal/rbaccore/r37/R37IntegrityErrorTest.java)

**函数式工程**

- [关系签名](../functional/backend/src/test/java/com/municipal/rbaccore/r37/R37FunctionalMembershipIntegrityTest.java)　成员顺序不影响验签但撤掉一个授权会触发完整性拒绝。

</details>

## 9. 实现边界、事务与性能

### R38 · 切换主工程实现并独立构建函数式后端

按[包图](backend-design.md#91-包图)从同一 Controller 追到所选实现，再用[人员授权请求](backend-design.md#931-人员角色整体替换)核对未变项、撤回项、新增项及拒绝后的回读。

| 用例 | 输入与操作 | 可核对结果 |
| --- | --- | --- |
| TC-R38-A | 分别向产品及离线入口提供 `structured`、`ddd`、`fullpower` 和未知策略配置，检查业务实现注册。 | 每个合法值只注册对应实现，未知值在连库前失败。 |
| TC-R38-B | 检查三种策略的 Controller 入参、依赖和持久化路径。 | Controller 依赖共同用例端口，各策略共用 API、SQL 及 Vue。DDD 应用依赖领域仓储接口，其 JPA 调用由基础设施执行。各策略之间没有调用依赖。 |
| TC-R38-C | 解析仓库 YAML 和 JSON 两份规范，对比 HTTP 操作、输入、响应结构及状态码，抽查各策略的公共接口。 | 两份规范解析结果一致，同操作的字段、状态码和错误格式跨策略一致。 |
| TC-R38-D | 分别构建两份 JAR，核对类清单、函数式路由和独立 Stack 的服务配置。 | 主包不含函数式实现，独立包不含主工程三套实现。独立路由与 61 个操作一致，两份 JAR 各自拥有独立的启动入口。 |

<details>
<summary>TC-R38 对应源码与断言</summary>

- **TC-R38-A/B，装配与依赖。** `R38BackendStrategyTest` 分别以 Structured、DDD、FullPower 和未知配置装配产品、首次授权和离线导入，断言单策略、拒绝错误值。ArchUnit/源码断言核对共享 Controller 只引用端口、DDD 不访问 JPA/实体、领域仓储不引技术模型、公共基础设施与策略隔离，FullPower 聚合和领域仓储不依赖框架，三套实现不互相引用。装配拒绝早于建连，无业务 HTTP。 [策略装配](../backend/src/test/java/com/municipal/rbaccore/r38/R38BackendStrategyTest.java) · [依赖约束](../backend/src/test/java/com/municipal/rbaccore/r38/R38ArchitectureDependencyTest.java) · [策略目录](../backend/src/test/java/com/municipal/rbaccore/config/R38StrategyCatalogTest.java)
- **TC-R38-C，契约和路由边界。** 比对 YAML/JSON 解析树并对声明的网络错误码做契约断言。真实 Controller 测试以未知路径及错误方法验证 404/405 和稳定错误外壳。各策略共享套件，用同一断言集合评估响应。前端应用只构建一份。 [OpenAPI 语义一致](../backend/src/test/java/com/municipal/rbaccore/r38/R38OpenApiSourceContractTest.java) · [真实路由错误](../backend/src/test/java/com/municipal/rbaccore/r38/R38HttpRouteErrorTest.java)

- 后端补充用例　[R38DecimalBindingContractTest](../backend/src/test/java/com/municipal/rbaccore/r38/R38DecimalBindingContractTest.java) · [R38LegacyArchitectureBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r38/R38LegacyArchitectureBoundaryTest.java) · [R38ManagementErrorSchemaTest](../backend/src/test/java/com/municipal/rbaccore/r38/R38ManagementErrorSchemaTest.java) · [R38OptionalInputBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r38/R38OptionalInputBoundaryTest.java) · [R38SharedErrorContractTest](../backend/src/test/java/com/municipal/rbaccore/r38/R38SharedErrorContractTest.java)
- 脚本补充用例　[test_r38_accept_runtime](../backend/scripts/tests/test_r38_accept_runtime.py)

**函数式工程**

- [核心依赖与输入类型](../functional/backend/src/test/java/com/municipal/rbaccore/r38/R38FunctionalBoundaryTest.java)　函数式核心只依赖 JDK、协议值和核心自身。同时核对角色明细的输入类型，禁止服务预先提交逐项资格结论。
- [路由契约](../functional/backend/src/test/java/com/municipal/rbaccore/r38/R38FunctionalRoutesTest.java)　函数式应用实际开放的操作与 OpenAPI 完全一致。
- 补充验证　[双包隔离](../functional/tests/test_r38_distribution.py) · [独立 Stack](../functional/tests/test_r38_stack.py)

</details>

### R39 · 保证写入前后数据一致

事务入口、隔离级别和角色保护按现行设计检查。 [后端事务与一致性](backend-design.md#7-事务与一致性)

| 用例 | 输入与操作 | 可核对结果 |
| --- | --- | --- |
| TC-R39-A | 检查三套策略的管理写、分页、外部身份和初始化预览，另追踪 MongoDB 日志追加事务。 | 数据源为 `READ_COMMITTED`。需要一致快照的分页、外部身份及预览入口使用 `REPEATABLE_READ`。共同根写守卫加入外层写事务，MongoAuditStore 通过独立 MongoDB 会话事务追加日志，失败通知与业务提交分开。生产源码没有显式 `readOnly = true`。 |
| TC-R39-B | 使用两个会话，先占用根锁并撤销第二会话的操作权，再释放根锁让第二个写继续。另触发数据库唯一键异常和最后维护者保护。 | 等待者锁后重新读取当前权限并拒绝写入。唯一键冲突产生业务 409，最后维护者冲突为 409 `LAST_ADMIN_REQUIRED`，相关写入均回滚。 |
| TC-R39-C | 检查构建依赖和注解处理器，并使用同名同类型普通字段、不可变对象全部构造参数、缺省及显式空值、派生值和多来源关系作映射输入。 | 依赖和处理器版本均为真实 `CloneFactory 0.0.2`。直接映射值正确，不可变映射接收返回值并完整构造。未传与明确清空保持各自语义。派生及多来源关系由业务显式组装。 |

<details>
<summary>TC-R39 对应源码与断言</summary>

- **TC-R39-A，静态事务对照。** 核对三套 Service 入口的事务注解、作用范围和隔离。日志追加由 MongoAuditStore 独立开启 MongoDB 会话事务。后端设计还列明根锁、锁后权限重读与独立审计写入的传播边界。逐入口 MySQL 会话隔离仍以实际行为证据为限。 [事务与一致性](backend-design.md#7-事务与一致性)
- **TC-R39-B，实际并发和失败回滚。** 候选总数与条目同快照、并发等待后重新授权分别见 R10、R27。人员、角色、部门、权限 API 和应用配置的真实 HTTP 注入 MySQL 保存失败，断言稳定 409 或 500，配置、角色和绑定不发生部分写入。JPA 测试以真实 1062、1452 和 1048 验证重名、外键与必填引用。 [候选 HTTP](../backend/src/test/java/com/municipal/rbaccore/r10/R10AssignableRolesPaginationHttpTest.java) · [锁后复核](../backend/src/test/java/com/municipal/rbaccore/r27/R27PersonnelMaintenanceProtectionTest.java) · [角色回滚](../backend/src/test/java/com/municipal/rbaccore/r39/R39RoleWriteTransactionHttpTest.java) · [配置回滚](../backend/src/test/java/com/municipal/rbaccore/r39/R39ApplicationConfigurationContractTest.java) · [JPA 约束](../backend/src/test/java/com/municipal/rbaccore/r39/R39JpaTransactionBoundaryTest.java)
- **TC-R39-C，映射边界。** 真实 CloneFactory 生成结果检查五类不可变身份响应完整构造、角色更新保留缺省值、权限父级区分缺省与显式 null，实际人员查询比对数据库工号、姓名、岗位和部门。直接处理器字节码和空值语义使用组件断言。 [CloneFactory 映射](../backend/src/test/java/com/municipal/rbaccore/r39/R39CloneFactoryMappingTest.java) · [人员回读与回滚](../backend/src/test/java/com/municipal/rbaccore/r39/R39PersonnelWriteAndMappingHttpTest.java)

- 后端补充用例　[R39ErrorFallbackTest](../backend/src/test/java/com/municipal/rbaccore/api/shared/error/R39ErrorFallbackTest.java) · [R39WriteErrorTranslationTest](../backend/src/test/java/com/municipal/rbaccore/infrastructure/persistence/ddd/R39WriteErrorTranslationTest.java) · [R39DepartmentWriteRollbackHttpTest](../backend/src/test/java/com/municipal/rbaccore/r39/R39DepartmentWriteRollbackHttpTest.java) · [R39EntityMutationBoundaryTest](../backend/src/test/java/com/municipal/rbaccore/r39/R39EntityMutationBoundaryTest.java) · [R39GeneratedPatchMappingTest](../backend/src/test/java/com/municipal/rbaccore/r39/R39GeneratedPatchMappingTest.java) · [R39RequiredEntityFieldsTest](../backend/src/test/java/com/municipal/rbaccore/r39/R39RequiredEntityFieldsTest.java) · [R39ResourceContractTest](../backend/src/test/java/com/municipal/rbaccore/r39/R39ResourceContractTest.java)

- **TC-R39 边界**。通过真实映射器更新部分字段，未提交的 API 和部门属性保留原值。

**函数式工程**

- [写入冲突](../functional/backend/src/test/java/com/municipal/rbaccore/r39/R39FunctionalWriteConflictTest.java)　正常保存返回原值且并发及唯一约束失败翻译为冲突。

</details>

### R40 · 缓存本人信息并及时执行撤权

同一份虚构数据分别在关闭缓存、冷缓存和预热后执行。检查 HTTP 结果和命中计数，执行步骤见[缓存策略](backend-design.md#75-缓存与授权版本)。

| 用例 | 前置与动作 | 可核对结果 |
| --- | --- | --- |
| TC-R40-A | 同一人连续查本人及有效权限，随后换人、换应用、等待 TTL 到期或修改父角色。 | 同一版本第二次命中，跨人和跨应用不串用。到期或授权版本改变后重新计算，结果与当前授权一致。 |
| TC-R40-B | 两个实例共享数据库与缓存。预热后分别提交撤权、触发 RBAC2 拒绝、断开 Redis 后写入再恢复。 | 提交变更后另一实例下一次读取已失权。拒绝写入不改变授权和版本。缓存不可用时从库读取，恢复后不返回旧授权。 |
| TC-R40-C | 以原令牌读取外部身份，分别撤销业务权限、登录资格和停用应用。另比较相同请求数下的冷暖读取。 | 仅撤业务权限时身份仍可读且不再含该项。撤登录资格或停用后拒绝。记录命中、查询次数、延迟及非预期错误。 |
| TC-R40-D | 系统管理员和部门经理分别访问管理页面，教师、学生和课程管理员通过课程接口请求自己的工作区。 | 每类主体均能访问其授权入口。工作流结果与访问频率分开记录，统计频率时只计实际到达 RBAC 的请求。 |
| TC-R40-E | 从 Swarm 示例渲染两个缓存服务，复查内网地址、卷、口令文件、更新策略和镜像来源。再指定外部仓库及浮动版本。 | 两套 Redis 共用 SWR 镜像，各自挂载独立卷和口令，均先停后启。错误来源及浮动版本在渲染前被拒绝。 |

<details>
<summary>TC-R40 对应源码与断言</summary>

- **TC-R40-A，命中、隔离和 TTL。** 同一版本的重复请求检查 Redis 命中，TTL 到期检查未命中。分别覆盖多个账号、同一账号的两个应用、同版本并行读取和角色继承写入后重算。 [有效权限缓存](../backend/src/test/java/com/municipal/rbaccore/r40/R40EffectivePermissionCacheHttpTest.java) · [应用身份缓存](../backend/src/test/java/com/municipal/rbaccore/r40/R40ApplicationIdentityCacheHttpTest.java)
- **TC-R40-B，回滚、并发和故障。** MySQL 同事务的版本读取覆盖并发撤权前后的读快照。暂停 Redis 连接并提交撤权，恢复原 Redis 后立即读到新权限。两个应用实例共享缓存与数据库，写入另一个实例后回读。暖缓存下的 RBAC2 违规写回滚并保留原版本及授权，解除规则后合法提交即时生效。 [有效权限缓存](../backend/src/test/java/com/municipal/rbaccore/r40/R40EffectivePermissionCacheHttpTest.java) · [Redis 不可用](../backend/src/test/java/com/municipal/rbaccore/r40/R40CacheRedisUnavailableHttpTest.java)
- **TC-R40-C，外部准入及冷暖基线。** 业务权限撤回、登录资格撤回及应用停用均使用真实管理写入口；覆盖旧令牌和新签发。测量两条管理和三条外部读路径的等量冷暖 HTTP、命中、延迟及 ORM 查询。 [管理读基线](../backend/src/test/java/com/municipal/rbaccore/r40/R40CacheBaselineHttpTest.java) · [外部应用测试](../backend/src/test/java/com/municipal/rbaccore/r40/R40ApplicationIdentityCacheHttpTest.java) · [缓存策略](backend-design.md#75-缓存与授权版本)
- **TC-R40-D，业务调用量与选路。** 在独立验收环境设置 `UI_ACCEPTANCE=1`、`UI_BASE_URL` 和 `R40_COURSE_BASE_URL`，用实际管理端和课程端完成五类角色工作流。从 RBAC 后端的成功读请求计数识别反复调用的路径，并核对课程网关转发与直接门禁的区别。结合独立冷暖基线选择投影。 [业务工作流](../frontend/e2e/r40-cache-workload.spec.mjs)
- **TC-R40-E，缓存服务部署。** [Swarm 渲染及错误配置](../backend/scripts/tests/test_r40_swarm_cache.py)验证两个缓存服务与各自后端的绑定，运行状态按[部署检查](../deploy/README.md#6-老师验收与日志)另行核实。

- **TC-R40 边界**。无效命名空间、非正有效期及缺失版本表不能产生可用缓存配置。　[R40CacheContractTest](../backend/src/test/java/com/municipal/rbaccore/infrastructure/cache/R40CacheContractTest.java)

**函数式工程**

- [退出与缓存](../functional/backend/src/test/java/com/municipal/rbaccore/r40/R40FunctionalSessionCacheTest.java)　缓存预热后退出会话不再命中且同账号其他会话继续可用。

</details>

### R41 · 通过 FullPower 响应式接口查询本人

| 用例 | 输入与操作 | 可核对结果 |
| --- | --- | --- |
| TC-R41-A | 满血版分别登录管理端和已启用的外部应用，访问自己的身份入口及另一个受众的入口。 | 成功响应遵守原结构，跨受众返回 401。WebFlux 两条路由计数增加，R2DBC 池分配连接，Hibernate 语句数不变。 |
| TC-R41-B | 预热外部身份缓存，再停用该应用当前要求的登录短码。另比较已登记与未登记跨域来源。 | 暖读命中。提交后同一令牌下一次请求返回 403。只有允许的来源获跨域响应。 |
| TC-R41-C | 用另一个本机 MySQL 连接占用人员表，等待高频身份读取超时，释放锁后重试。 | 超时返回 500 和 `INTERNAL_ERROR`，R2DBC 已借出连接回到零，后续请求返回 200。主动取消正在等待的订阅时，R2DBC 事务收到取消信号，测试解锁后连接归还。 |
| TC-R41-D | 分别比较 MVC 与 WebFlux 的 HTTP 响应、并发读和拒绝；继续用 MVC 查外部目录首尾和非法分页。 | 身份数据相等、无意外 HTTP 状态。目录仍按原分页协议处理。记录 P50、P95、吞吐、实际连接和 WebFlux 计数。 |

<details>
<summary>TC-R41 对应源码与断言</summary>

- **TC-R41-A/B，受众、授权与路由。** 以管理和外部 JWT 分别查询本人，核对两条路由计数、R2DBC 分配和 Hibernate 语句数。跨受众返回 401。预热后停用已指定的登录短码，同一令牌下一次请求返回 403。分别检查已登记来源与未知来源。
- **TC-R41-C，等待超时和取消。** 占用人员表使 HTTP 等待超时，核对 500 INTERNAL_ERROR。另取消应用订阅并观察事务取消信号，解除锁后连接归还、请求恢复。代理断连不在这项断言内。
- **TC-R41-D，分页与对照。** 目录继续通过 MVC 核对首批、越界与非法参数。吞吐和延迟单独用[对照脚本](../backend/scripts/compare-reactive-identity.py)测量。

[响应式真实 HTTP 与事务测试](../backend/src/test/java/com/municipal/rbaccore/r41/R41ReactiveIdentityHttpTest.java)

- **TC-R41 边界**。核对历史部门角色、路由开关、传输校验和订阅时机，失败和取消均须如实记录。　[R41ReactiveConnectionTest](../backend/src/test/java/com/municipal/rbaccore/config/R41ReactiveConnectionTest.java) · [R41LayerLoggingTest](../backend/src/test/java/com/municipal/rbaccore/infrastructure/logging/R41LayerLoggingTest.java) · [R41ReactiveTransportTest](../backend/src/test/java/com/municipal/rbaccore/infrastructure/reactive/R41ReactiveTransportTest.java)

**函数式工程**

- [仅共用日志切面](../functional/backend/src/test/java/com/municipal/rbaccore/r41/R41FunctionalSharedLoggingTest.java)　共用日志切面关闭调试时透传发布者且不主动订阅。

</details>

## 执行方法

[函数式后端](../functional/README.md)独立构建和回归。在隔离环境执行 `mvn -f functional/backend/pom.xml clean verify`。函数式工程复用适用的 HTTP 与契约测试，各节的源码清单列出同编号的独立测试。R31 由接入脚本验证。R22 的角色选权和整组拒绝由后端 HTTP 测试验证，跨应用切换和草稿保留由 Vue 渲染测试验证。R41 在独立包只检查共用日志切面，WebFlux 和 R2DBC 接口由主工程 FullPower 验证。两工程分别检查覆盖率。

在仓库根运行 [python scripts/verify_requirement_links.py](../scripts/verify_requirement_links.py) 核对编号、文件、测试方法与链接。主工程 Java 用例按三种策略在独立数据库中执行。仅属于特定策略的用例须记录跳过原因。脚本和渲染不能代替真实 HTTP 验证。

后端使用 JDK 21、MySQL 8.4 和 CloneFactory 0.0.2。按[回归专库配置](../backend/README.md#2-本地回归与隔离)为每套实现准备 6 个可丢弃的专库。主工程在仓库根运行 `mvn -f backend/pom.xml clean package`。业务库与测试库保持隔离，使用本次构建的 JAR 执行[运行验收](../backend/scripts/accept-runtime.py)。

| 需单独验证的场景 | 运行位置与操作 | 能核对的结果 |
| --- | --- | --- |
| R31 课程首次接入 | 在仓库根运行 `python -m unittest discover -s scripts/tests -p "test_r31*.py"` | 检查身份分配、回执与清理规则。两库联调需另行验证。 |
| R22 跨应用选权 | 在 frontend 目录运行 `npm run test:render -- r22-permission-summary.spec.mjs` | 浏览器加载实际 Vue 页面，使用可控响应检查勾选、切换、清空和保存。 |
| R41 响应式本人查询 | 主工程设置 `APP_BACKEND_STRATEGY=fullpower`，准备隔离库和 Redis，运行 `mvn -f backend/pom.xml -Dtest=R41ReactiveIdentityHttpTest test` | 核对响应式接口的身份结果、撤权、超时与取消。检查跳过数为 0。 |

跨策略 JaCoCo 按[覆盖率复现](../backend/README.md#7-jacoco-跨策略复现)分别clean完整测试后保存摘要与exec，核对全部生产字节码一致再合并，并将合并数据交给原pom六项零遗漏检查。单元端口故障测试与真实MySQL契约分开说明，不把合并覆盖率替代线上验收。

前端执行 `npm run typecheck`、`npm test`、`npm run build`。类型检查包括 OpenAPI 生成声明一致性、HTTP 签名编译期用例和 Vue 模板检查。R15 浏览器验收会停用专用夹具账号，重跑前使用新建或重新装载的隔离夹具。浏览器夹具及显式启用方法见[前端说明](../frontend/README.md)。两系统HTTP/浏览器验证脚本见scripts目录帮助，含写入的探针只指向明确验收环境。服务器验收和离线监控命令见[部署](../deploy/README.md)及[监控](../deploy/monitoring.md)。纯文档改动无需重跑全部MySQL，配置改动使用实际工具验证。

<details>
<summary>共用夹具与辅助脚本</summary>

这些文件负责构造数据、驱动请求或复用断言。执行结果按调用它们的编号测试统计。

| 入口 | 用途 |
| --- | --- |
| [导入契约](../backend/src/test/java/com/municipal/rbaccore/shared/ImportReadContractFixture.java) | R35 由结构化与函数式测试各自创建服务，共用非空库检查和父子节点保存顺序断言 |
| [函数式人员](../functional/backend/src/test/java/com/municipal/rbaccore/shared/FunctionalPersonnelFixture.java) | 为 R26、R23 的实际 HTTP 请求加载同一套组织与人员数据 |
| [管理入口](../backend/src/test/java/com/municipal/rbaccore/shared/ManagementHttpFixture.java) · [组织](../backend/src/test/java/com/municipal/rbaccore/shared/OrganizationManagementHttpFixture.java) · [人员](../backend/src/test/java/com/municipal/rbaccore/shared/PersonnelManagementHttpFixture.java) | 在隔离 MySQL 准备账号、管理范围、部门及真实会话 |
| [角色](../backend/src/test/java/com/municipal/rbaccore/shared/RoleManagementHttpFixture.java) · [资源](../backend/src/test/java/com/municipal/rbaccore/shared/ResourceContractFixture.java) · [接入](../backend/src/test/java/com/municipal/rbaccore/shared/ApplicationConfigurationContractFixture.java) | 准备角色、权限和 API 映射，回读关系表 |
| [外部身份](../backend/src/test/java/com/municipal/rbaccore/shared/ExternalIdentityContractFixture.java) · [MongoDB](../backend/src/test/java/com/municipal/rbaccore/shared/MongoAuditFixture.java) · [Redis](../backend/src/test/java/com/municipal/rbaccore/shared/RedisCacheTestFixture.java) | 构造应用受众、读取审计和验证缓存依赖 |
| [页面渲染](../frontend/render-tests/login-render.fixture.mjs) · [模拟布局](../frontend/e2e/prototype-alignment.fixture.mjs) · [真实 HTTP 浏览器](../frontend/e2e/structured.fixture.mjs) | 区分拦截请求和真实会话。真实浏览器夹具的文件名保留 structured，策略由实际启动的后端决定 |
| [虚构员工](../scripts/ui_acceptance_fixture.py) · [课程数据](../scripts/course_integration_fixture.py) · [课程联调](../scripts/verify_course_integration.py) · [负载对照](../backend/scripts/compare-reactive-identity.py) | 构造独立数据或运行专项检查。联调与性能数据分别记录 |

</details>

## 现场检查与实测边界

按老师给出的顺序演示。以下分工按岗位列出，组内现场指定姓名。三套指 RBAC 的 Structured、DDD、FullPower。老师的课程工程保持原样，使用 `64ef8e8` 独立导出。记录每次演练的提交、镜像摘要、实际策略、开始与结束时间、脱敏请求编号和异常处置。同一项若更换制品，单独记录。本次实际验证范围见[验证记录](#验证记录)。

### 七项检查与失败处理

| 检查项与演示人 | 入口及前置 | 现场操作与预期 | 已有证据与失败恢复 |
| --- | --- | --- | --- |
| 1 运维同学 | 获授权的 manager、发布清单和备份校验，[Swarm 服务定义](../deploy/stack.yml) | 按[部署第 6 节](../deploy/README.md#6-老师验收与日志)展示节点、任务、副本、镜像和健康状态。应用期望副本为 1，node-exporter 按符合条件的节点数核对。只公开课程与 RBAC 前端 | 两端各三种实现，共九种配置组合。线上只运行选中的一组，核查结果见[验证记录](#验证记录)。副本不足先看任务错误与节点条件，必要时恢复旧清单，禁止重做初始化 |
| 2 前端与接入同学 | 两个前端、隔离浏览器会话、非维护者演示账号和授权管理员。准备有教师档案、有学生档案及无档案的虚构员工，均具课程准入 | 打开 RBAC 层日志，重复读本人身份，执行下文的授撤。分别查看 Redis、MongoDB、课程独立审计。用课程原前端选端，核对授权集合与单项，再验证对象级拒绝 | [新版接入验证](course-integration.md)说明接入语义，线上核对范围见[验证记录](#验证记录)。若端别不符先核对课程档案和主体绑定，禁止强行改绑。演练结束恢复临时授权 |
| 3 测试同学 | [需求](requirements.md)选择 R01、R05、R26、R27、R25，核对正常、异常及边界输入 | 正确凭据与登录资格应成功，无效凭据返回 401。授撤后原会话权限变化，锁后撤权和最后维护者检查应阻止非法写入。再用 R25-P、Q 说明 A 依赖 B 和反向不触发 | 用追溯脚本核对全部需求和测试文件，数量见[验证记录](#验证记录)。失败时分开检查测试夹具、实际 Controller 响应和事务后关联。只在专库复验，不向部署库运行回归 |
| 4 设计同学 | [体系结构与设计原则](backend-design.md#9-三套实现的设计与差异)、[领域模型](backend-design.md#92-领域模型) | 从总体结构图定位请求和数据流，指出领域模型及三组 API 设计差异。按七项原则说明收益与局限，重点演示约束按类型扩展 | 对照 61 项接口及 2 类离线入口，35 组主工程图件。若图与运行版本冲突，核对提交、方法和生成源后重绘 |
| 5 代码分层 | [包图](backend-design.md#91-包图)、[架构依赖断言](../backend/src/test/java/com/municipal/rbaccore/r38/R38ArchitectureDependencyTest.java) | 从 UserController 沿用例端口到选中的服务。核对共享层不调用具体应用服务，领域仓储不暴露 JPA 实体 | 对照 R38 的装配和依赖断言。若出现跨层引用，按实际包名和导入路径定位 |
| 6 三种实现 | [人员角色替换](backend-design.md#931-人员角色整体替换)、[授权约束](backend-design.md#9225-组织维护与静态约束) | 同一请求下，Structured 在事务服务逐项处理，DDD 生成新人员快照，FullPower 由人员查询目录并改变自身。对比三种实现遇到共现冲突后的回滚 | 用 R25-G、P、Q 在隔离库复核类型扩展与单向依赖。先核对直接成员和父链，再定位冲突 |
| 7 后端技术 | [构建依赖](../backend/pom.xml)、内网指标和日志，三个独立的本机测试环境 | 按下表先展示依赖与开关，再用真实调用和专库断言说明技术的使用。每次只启一套，切换后重新登录 | 三套结果分开记录。现场切换还需考虑单副本重启。启动失败查看选型、驱动及网络，回到上一次可用策略，不在一个服务中混用两套 |

### 第二项的复现路径

1. 管理端准备一名普通员工，仅通过一个临时角色取得部门目录读取权，另行保留登录资格。管理员使用另一账号。员工登录后请求 `GET /api/departments` 并重复读取 `GET /api/me`，记录身份投影 TTL、版本和命中指标增量。管理员撤回唯一的部门读取来源，原令牌再读部门应返回 403。读取本人身份仍成功且不含原能力。恢复授权后再次读取部门应成功。若撤权后仍可读取，先检查其他直接角色和父链。
2. 从成功登录和拒绝响应各取一个 X-Request-Id，按[部署指南](../deploy/README.md#62-用同一员工关联三个观察点)投影 MongoDB 的 request_id、event_type、allowed 和 http_status。运行日志显示调用与耗时，RBAC 审计记录准入决定，课程业务审计在独立 MySQL。不得展示 JWT、密码、完整号码或真实档案。
3. 课程按所选入口先查本地档案。只有课程登录资格、无其他全局码时，RBAC 集合应为 `{"operationIds":[]}`。有相应档案才能进入所选端，缺档案时原版课程可先返回 404。对有授权的教师，在课程服务日志追踪 listApiPermissions 和 SpringSecurityLoginContextGateway.authenticate，与 RBAC 的 [apiPermissions](../backend/src/main/java/com/municipal/rbaccore/api/identity/ApplicationIdentityController.java) 对时。用同一应用会话对照集合与单项 CV，区分单项返回 false、HTTP 拒绝与未知码。在独立演示库选一门已有的申请状态课程（APPLICATION=1），当前教师不是该门课的教学组长。通过课程后端 `POST /courses/{courseId}/submit-review` 核对 403，再由有权者回读仍为申请状态。CourseDetailController.submitCourseReview 进入 DddCourseService.submitCourseReview 或满血版 Course.submitReview，调用 requireLeader 判断该门课的教学组长，CV 不能代替这项检查。该对象级演示仍待现场验证。课程 Security 上下文由课程装配，RBAC 不定义师生身份。对照 [R32 本机探针](../scripts/r32_course_login_probe.py) 的仅登录、教师任课、学生选课、全局权限集合和逐项断言。该脚本依赖隔离夹具且会临时改权，不向现场业务库运行。
4. 双端演示使用不同浏览器上下文并注意单会话撤销。若重登使旧令牌失效，先重新建立基线。验证撤权期间保持原令牌，避免把 401 当成 403。匿名入口探针只证明请求被拒绝，不能证明有凭据的授权码判断。

### 第三项的测试源码

| 需求与等价类 | 后端入口 | 前端入口 |
| --- | --- | --- |
| R01 登录成功，R01 凭据错误 | [成功](../backend/src/test/java/com/municipal/rbaccore/r01/R01ManagementLoginHttpTest.java) · [拒绝](../backend/src/test/java/com/municipal/rbaccore/r01/R01ManagementLoginRejectionHttpTest.java) | [R01 登录渲染](../frontend/render-tests/r01-login-render.spec.mjs) · [R01 浏览器](../frontend/e2e/r01-login-retry.spec.mjs) |
| R05 原令牌撤权与恢复 | [人员撤权](../backend/src/test/java/com/municipal/rbaccore/r05/R05PersonnelRevocationHttpTest.java) | [R05 工作流](../frontend/e2e/r05-authorization-refresh.spec.mjs) |
| R26 只核验实际增删，R27 末位保护 | [授撤](../backend/src/test/java/com/municipal/rbaccore/r26/R26PersonnelRoleGrantHttpTest.java) · [维护者](../backend/src/test/java/com/municipal/rbaccore/r27/R27HttpMaintenanceProtectionTest.java) | [R26 锁定项](../frontend/tests/r26-locked-roles.test.mjs) · [R27 拒绝与草稿](../frontend/e2e/r27-last-maintainer.spec.mjs) |
| R25 用户需配套角色，角色需配套权限 | [规则注册、单向依赖和回滚](../backend/src/test/java/com/municipal/rbaccore/r25/R25RoleConstraintHttpTest.java) | [跨应用候选和触发方向](../frontend/render-tests/r25-role-constraints.spec.mjs) · [真实授权冲突与恢复](../frontend/e2e/r25-role-constraints.spec.mjs) |

### 第七项的 Spring 技术核对

下表按 `backend/src/main/java/com/municipal/rbaccore` 下的实际类定位。课程端对照第二项的 SpringSecurityLoginContextGateway.authenticate 和 requireLeader，分别确认全局码装载和课程对象判定。运行证据须绑定当次请求。依赖可解析、Bean 已装配、一次请求实际使用了该组件是三个不同的检查点。

| 依赖 | 装配与调用位置 | 可观察证据 |
| --- | --- | --- |
| starter-web、starter-aop | MVC 的 UserController.replaceRoles 调用公共端口。@Managed 经 [ManagedAspect.authorize](../backend/src/main/java/com/municipal/rbaccore/infrastructure/security/ManagedAspect.java) 校验，LayerLoggingAspect 记录调用 | 记录同一请求的层日志与状态。比较有权、无权和撤权后的请求，不能用按钮隐藏证明服务器鉴权 |
| Spring Security Crypto、OAuth2 JOSE | 使用 BCryptPasswordEncoder 校验密码，[JwtIdentityCodec](../backend/src/main/java/com/municipal/rbaccore/infrastructure/security/JwtIdentityCodec.java) 编解码并验证 JWT。逐请求授权由应用门禁执行 | R01 和 R28 验证登录与跨受众拒绝。R37 另核对 JCA 的 AES-GCM 姓名、手机号密文与 HMAC-SHA256 的资料、人员角色集合及角色权限集合签名 |
| starter-data-jpa、Spring 事务 | 管理写使用 Service 事务、READ_COMMITTED 和可信根锁。锁后重读当前操作者。DDD 和满血通过仓储适配器写回，保留 K17 和约束后才提交 | 查看 [R27 的并发及回滚断言](../backend/src/test/java/com/municipal/rbaccore/r27/R27PersonnelMaintenanceProtectionTest.java)、[等待根锁后重新鉴权](../backend/src/test/java/com/municipal/rbaccore/r27/R27ResourceContractTest.java)和 [R25 约束 HTTP](../backend/src/test/java/com/municipal/rbaccore/r25/R25RoleConstraintHttpTest.java)。列表快照与写锁的隔离选择见[事务设计](backend-design.md#7-事务与一致性) |
| spring-webflux、spring-data-r2dbc、r2dbc-pool、r2dbc-mysql | [FullPowerReactiveConfiguration](../backend/src/main/java/com/municipal/rbaccore/config/FullPowerReactiveConfiguration.java) 默认在满血产品路径启用，外部端点另需身份开关。ReactiveIdentityRouting 只分流两个身份 GET，R2dbcIdentitySource.snapshot 用 TransactionalOperator 在 REPEATABLE_READ 快照读取 | 查 ReactiveIdentityHttp、R2dbcIdentitySource.snapshot 日志，按 path 对比 rbac.fullpower.reactive.requests 的变化并核对 rbac.fullpower.reactive.connections。R41 还对比处理前后 Hibernate 预编译语句计数，要求没有新增 JDBC 查询。结合 [R41](../backend/src/test/java/com/municipal/rbaccore/r41/R41ReactiveIdentityHttpTest.java) 的路由、MVC 目录、超时、取消与归还连接断言。不能由线程名推断整套后端响应式 |
| starter-cache、starter-data-redis | APP_CACHE_ENABLED=true 时 [CacheConfiguration](../backend/src/main/java/com/municipal/rbaccore/infrastructure/cache/CacheConfiguration.java) 装配同步 CacheManager。满血的响应式身份读使用 ReactiveRedisIdentityCache | 观察带 protected 段的键、TTL 和 rbac.cache.requests 标签，按[缓存验证](backend-design.md#75-缓存与授权版本)比较冷暖读和故障回退。缓存关闭或错误回源不能记作命中 |
| starter-data-mongodb | [MongoAuditStore.append](../backend/src/main/java/com/municipal/rbaccore/infrastructure/logging/MongoAuditStore.java) 使用副本集事务与多数派写。请求过滤器和响应式拒绝路径把事件交给审计适配器 | 以请求编号核对 authorization_logs。对照 [R33](../backend/src/test/java/com/municipal/rbaccore/r33/R33AuditRecordingHttpTest.java) 和 [R34](../backend/src/test/java/com/municipal/rbaccore/r34/R34AuditStoreRecoveryTest.java)。写入故障需追查 AuditWriteFailure，健康页不能证明已落库 |

### 现场问答

- **怎样扩展 RBAC2？** 从 [StandardConstraintTypes](../backend/src/main/java/com/municipal/rbaccore/service/ddd/domain/model/constraint/StandardConstraintTypes.java) 的 description、accepts 和 permits 看表单声明、定义合法性与成员判定。基数允许零项，互斥限制最多一项，共现要求触发后具备全部配套项。新规则须在三套各自的规则注册处接入，覆盖直接配置与父链去重、创建规则时的存量冲突和写后回滚。若改变字段或枚举范围，同步契约与页面。
- **为什么有三种保护？** [BCryptPasswordHashing](../backend/src/main/java/com/municipal/rbaccore/infrastructure/security/BCryptPasswordHashing.java) 对口令加盐并用 matches 验证。[PersonnelProtection](../backend/src/main/java/com/municipal/rbaccore/infrastructure/persistence/protection/PersonnelProtection.java) 用 AES-GCM 保护需要解密的字段，用 HMAC 做手机号检索索引及关联完整性校验。用 [R37](../backend/src/test/java/com/municipal/rbaccore/r37/R37RoleMembershipHttpTest.java) 核对被篡改的关系。课堂不改正式数据。
- **为何不等 TTL 到期？** 授权关系与版本在同一 MySQL 事务更新。提交后下一次读改用新版本，回滚则两者都不变。Redis 故障回源，MySQL 无法确认准入时不能凭旧投影放行。用 [R40](../backend/src/test/java/com/municipal/rbaccore/r40/R40CacheRedisUnavailableHttpTest.java) 对照。
- **Swarm 重启后会怎样？** 两端后端单副本，stop-first 期间可能短时不可用。RBAC 进程内会话随重启失效。先查任务与依赖再重新登录。不得将重启描述为高可用切换。

## 验证记录

### 2026-12-24 R25 约束适用范围专项回归

在本机隔离的 MySQL、MongoDB 和 Redis 上，结构化、DDD、满血模型、独立函数式分别通过 81、87、81、63 项相关测试。覆盖范围上限、排除父角色、显式空值、任职资料验签和失败回滚。使用旧版核心表和运行表演练升级，已有规则仍适用于全部主体。

合入角色权限替换改动后，[联合验证版本 127d6e80](https://github.com/minxuanbo/rbac-platform/commit/127d6e807acb4e6b952ae7052db501efcb0f4cc6) 复跑授权约束及角色权限相关测试，三种主工程策略各通过 36 项，独立函数式通过 29 项。复跑与前述结果部分重叠，不累加。

前端通过 73 项单元测试和 123 项渲染测试。Chrome 连接 DDD 后端验证了指定员工触发互斥、范围外员工可以获授、删除规则后可以重新授权。本次仅验证受影响路径，未重新统计全量覆盖率。

### 2026-12-23 应用配置与独立函数式全量复核

[受测版本 5f781ed1](https://github.com/minxuanbo/rbac-platform/commit/5f781ed138aa54b022d6f8560642560d4507f124) 在 JDK 21 和本机隔离的 MySQL、MongoDB 副本集、Redis 上验证。三种主工程策略分别运行，编译后的生产类逐文件校验一致，再合并执行数据。结构化和 DDD 的测试副本与该版主工程 Java 源码仅差满血模型的一行注释。独立工程单独运行 `clean verify`，单独计算覆盖率。

| 验证项 | 通过 | 失败 | 错误 | 跳过 |
| --- | ---: | ---: | ---: | ---: |
| Structured | 669 | 0 | 0 | 7 |
| DDD | 669 | 0 | 0 | 7 |
| FullPower | 676 | 0 | 0 | 0 |
| 独立函数式 | 618 | 0 | 0 | 0 |
| 无 Spring 容器及数据库的单独复跑，已计入独立工程 | 35 | 0 | 0 | 0 |
| 主工程及独立工程的 JAR、Docker 和 Stack 边界检查 | 5 | 0 | 0 | 0 |
| 应用配置初始化脚本离线测试 | 3 | 0 | 0 | 0 |
| 前端单元测试 | 73 | 0 | 0 | 0 |
| 前端浏览器渲染测试 | 119 | 0 | 0 | 0 |

跳过的 7 项为 R41 满血模型专属响应式测试。独立工程运行 75 个专用测试类共 103 项，另有 515 项共享测试。前端测试后仅同步了一条生成类型的接口描述，类型检查再次通过。两份 OpenAPI 逐项一致，61 个操作、48 条路径、109 个 Schema。核对 41 条需求、450 份编号测试文件及 737 个 Java 测试方法，引用问题 0 项。

| JaCoCo 统计范围 | 指令 | 分支 | 行 | 圈复杂度 | 方法 | 类 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 主工程三策略合并 | 61,567 | 4,894 | 11,527 | 5,289 | 2,826 | 579 |
| 独立函数式 | 29,139 | 2,412 | 5,396 | 2,595 | 1,384 | 345 |

表内为覆盖数量，两份报告的六项遗漏均为 0，覆盖率均为 100%。没有调整统计范围或检查门槛。首次回归漏掉 6 个分支，复跑仍有 1 个分支未执行。最后增加 R18 的 HTTP 用例，先验证菜单有子项时转换失败且库中类型不变，再移走最后一个子项，验证可以改为按钮并回读。R19 复现了清空调用方列表后同一草稿重算得到不同授权的问题，修正后对原输入重算并核对完整计划。

**查询开销抽样。** [9988c52c](https://github.com/minxuanbo/rbac-platform/commit/9988c52c607b4a86f82d9c99fb613dc283a39025) 与 [173e65c2](https://github.com/minxuanbo/rbac-platform/commit/173e65c27b686267c7585ee5f8110e2b12df369a) 在新专库各跑同样的 42 项 HTTP 测试，均通过。后一个提交与上方受测版本的生产 Java 代码相同。按测试类统计 Hibernate 日志中的 SELECT、WITH 和写语句，包含夹具、初始化和回读。首组包含万人初始化，不能将其计数当作单次登录成本。

| 样本 | 原查询数 | 本次查询数 | 两版各自写语句数 |
| --- | ---: | ---: | ---: |
| R01ManagementLoginHttpTest | 256 | 256 | 70,875 |
| R09OrganizationDirectoryHttpTest | 126 | 126 | 2 |
| R12DepartmentMaintenanceHttpTest | 1,413 | 1,413 | 22 |
| R15RoleTransferCleanupHttpTest | 912 | 912 | 462 |
| R18PermissionTreeIntegrityHttpTest | 44 | 44 | 0 |
| R19ApplicationConfigurationContractTest | 2,334 | 2,334 | 50 |
| R21RoleMaintenanceHttpTest | 2,603 | 2,603 | 2,623 |
| R26OrganizationRoleGrantHttpTest | 501 | 501 | 12 |

本轮未压测、未进行课程端真实联调或 Swarm 部署，也未迁移旧库。SQL 样本只用于对照查询次数，不代表吞吐量或响应时间。

### 2026-12-23 独立函数式后端决策与写回

[受测源码 b849ead2](https://github.com/minxuanbo/rbac-platform/commit/b849ead260d01d79ee83f020ddacec35d6d013b1) 使用 JDK 21、本机隔离 MySQL 专库、MongoDB 副本集和回环 Redis。完整验证与查询复测的源码、测试、构建及契约文件均与受测版本一致。

| 检查 | 通过 | 失败 | 错误 | 跳过 |
| --- | ---: | ---: | ---: | ---: |
| 函数式独立工程 clean verify | 606 | 0 | 0 | 0 |
| 无 Spring 容器和数据库的单独复跑，已计入上行 | 21 | 0 | 0 | 0 |
| 双 JAR、Docker 构建边界和 Stack 配置 | 5 | 0 | 0 | 0 |

独立工程执行全部 63 个专用测试类，共 91 项，另有 515 项共享测试。JaCoCo 指令 28,518、分支 2,350、行 5,337、圈复杂度 2,533、方法 1,353、类 330，六项遗漏均为 0，覆盖率均为 100%。门槛与统计范围保持原样。41 条需求、438 份编号测试文件、725 个 Java 测试方法，引用问题 0 项。

- 先用失败断言复现授权约束来源随输入变化、授撤依赖预计算结论及重复权限明细被接受。修正后重新执行完整套件。锁后撤权、旧快照、拒绝无部分写入见 R26。双包检查首次的临时副本缺少根目录构建文件，补入同版 Dockerfile 和 .dockerignore 后原样复跑通过。
- 对照 [720f133f](https://github.com/minxuanbo/rbac-platform/commit/720f133f37dd7eb635bb1719b6319d48b3903c9b) 的业务实现，分别在新专库中执行相同 5 项 HTTP 测试。基线已加入两份未参与抽样的 R25、R38 测试修改。按 Hibernate SQL 日志的测试类分段计数，含夹具和回读，排除 JVM 参数行。

| 样本 | 原查询数 | 本次查询数 | 两版各自的写语句数 |
| --- | ---: | ---: | ---: |
| R19OnboardingContractTest 的 R19_SaveWithoutGrantingAccess 与 R19_PublishAndUseDynamicCatalog | 681 | 673 | 27 |
| R26OrganizationRoleGrantHttpTest 全部 3 项 | 501 | 501 | 12 |

这里只统计所选用例的 SELECT 和 WITH 查询，以及 INSERT、UPDATE 和 DELETE 写入。R19 复用已装载的目录，省去 8 次查询。样本不能代表单个请求的成本或大规模目录下的响应时间。未执行主工程三策略完整回归、Vue、课程联调、容器部署或线上验证。主工程仅打包，未生成新的主工程覆盖率。

### 2026-12-23 后端覆盖率复核

[受测提交 1eec76cd](https://github.com/minxuanbo/rbac-platform/commit/1eec76cd570c30dc4bcb94b899f42e510f18d67f) 在本机隔离的 MySQL、MongoDB 和 Redis 上执行。与 [ebc04c03](https://github.com/minxuanbo/rbac-platform/commit/ebc04c03f2f32df6184fb8fa5bdc8ac3e1bf2ce4) 的测试清单逐项比对，主工程每种策略新增 18 项，独立函数式工程新增 16 项。原有用例全部保留。41 条需求对应 438 份编号测试文件、714 个 Java 测试方法，源码引用检查通过。

| 实现 | 通过 | 失败或错误 | 条件跳过 |
| --- | ---: | ---: | ---: |
| Structured | 669 | 0 | 7 |
| DDD | 669 | 0 | 7 |
| FullPower | 676 | 0 | 0 |
| 独立函数式 | 595 | 0 | 0 |

R41 的 7 项响应式接口用例只在 FullPower 执行。三种主工程策略的测试清单和生产字节码一致，合并三份执行数据计算覆盖率。独立函数式工程单独计算。以下为 JaCoCo 0.8.14 的已覆盖数与总数，两份报告均通过各自 POM 的六项零遗漏检查。

| 工程 | 行 | 分支 | 指令 | 圈复杂度 | 方法 | 类 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 主工程三策略合并 | 11512 / 11512 | 4890 / 4890 | 61529 / 61529 | 5285 / 5285 | 2824 / 2824 | 577 / 577 |
| 独立函数式工程 | 5254 / 5254 | 2337 / 2337 | 28067 / 28067 | 2500 / 2500 | 1327 / 1327 | 324 / 324 |

本轮只统计上述提交的本机后端测试。未重新部署，未重跑前端、课程工程、接入脚本或负载测试。

### 2026-12-23 按业务目标重组需求与测试

将 [1e5da64 的 50 条需求](https://github.com/minxuanbo/rbac-platform/blob/1e5da641df29144e97e5a9c05e4720db0e6c13c6/docs/requirements.md)整理为 R01 至 R41。原有测试场景全部保留。两份需求与本文的测试源码链接已逐项核对，435 份编号测试文件和 695 个 Java 测试方法均可追溯。

- 在本机隔离 MySQL、MongoDB 和 Redis 上执行四套后端回归。Structured 和 DDD 各通过 651 项，各跳过 7 项仅适用于 FullPower 的响应式 HTTP 测试。FullPower 通过 658 项，独立函数式通过 579 项。按新旧编号和类名对应关系比对测试报告，四套实现均无漏跑、新增或变更跳过状态的测试。
- 首轮函数式回归发现测试顺序会影响人员数据准备。修正共享夹具后，函数式完整复跑通过，DDD 另复测 97 项，均通过。复测数量不重复计入上面的结果。
- 前端类型检查、构建、73 项单元、119 项渲染、10 项布局、30 项真实浏览器测试及 78 项脚本测试通过。未修改业务行为、重新部署、执行双系统负载测试或生成新覆盖率报告。

### 2026-12-23 应用配置、授权约束、员工导入与受限删除

以下结果对应 OpenAPI 1.21.0 和 R01 至 R50。本机使用 JDK 21、独立 MySQL 专库、MongoDB 副本集和 Redis。四次 Maven 构建的失败数和错误数均为零。

| 实现 | 通过 | 跳过 |
| --- | ---: | ---: |
| Structured | 651 | 7 |
| DDD | 651 | 7 |
| FullPower | 658 | 0 |
| 独立函数式 | 579 | 0 |

Structured 和 DDD 跳过的 7 项是 R50 的响应式 HTTP 测试，已在 FullPower 执行。主工程 JAR 只包含三种主工程实现，独立 JAR 只包含函数式实现。

- 前端通过类型检查和构建，73 项单元、119 项渲染、10 项布局测试通过。对接 Structured 的真实浏览器测试通过 30 项，包含下载模板、预检、导入回读、重复导入拒绝和两类删除。随后调整无接口时的映射提示，重新执行渲染和布局测试。DDD 预览另核对模板下载、授权约束四条路由及互斥冲突回滚。
- 后端工具 19 项、独立工程脚本 5 项、接入与部署脚本 54 项通过。需求追溯检查 50 条需求、435 份编号测试文件和 695 个 Java 测试方法。OpenAPI YAML 与 JSON 内容一致，包含 48 条路径、61 个操作和 109 个 Schema。
- 本次未部署，未对正式数据、课程前后端联调、双系统负载或覆盖率重新验收。下列历史版本的编号和成绩仅对应当时的提交。

### 2026-12-23 统一 SWR 与 Swarm 服务

沿用[原发布版本 36ad9b2](https://github.com/minxuanbo/rbac-platform/commit/36ad9b2d5112cf8ce53cdcba15af95e9a30cb673)的业务镜像，两个后端继续运行 DDD。按[保留数据的版本切换](../deploy/README.md#13-保留数据的版本切换)迁移，未重新初始化，未部署独立函数式工程。

| 检查点 | 实际结果 |
| --- | --- |
| 镜像与服务 | MySQL、Redis、MongoDB 从 SWR 回拉后镜像 ID 与切换前相同。四个节点上共 11 项服务，全部属于 `ooad`，全部按 SWR 摘要运行。10 项单副本和 4 个 node-exporter 任务均在运行，7 个监控目标全部 UP |
| 数据保留 | 核对六处原卷挂载。业务暂停期间，迁移前后均为 10,001 个账号、8 个角色、20,002 条人员角色关系、178 条角色权限关系和 2 个应用。资料与授权关系摘要一致，教师表 192 行、学生表 9,811 行。MongoDB 审计记录数和序号均为 207 |
| 访问与授权 | 从本机直连两个公网首页及其引用的 4 个脚本和样式文件，均返回 200。通过 SSH 隧道执行 29 次接口请求，涵盖管理员、教师、学生登录与退出、身份、工作台、人员、部门、角色和课程权限。管理员退出后原令牌请求返回 401 |
| 日志与缓存 | MongoDB 为 PRIMARY。验证后事件数和序号均为 219，按本轮请求标识匹配到 8 条事件。两套 Redis 均返回 PONG，AOF 最近写入正常，RBAC 受保护缓存键剩余 54 秒。授权摘要再次核对一致 |
| 本机回归 | 含隔离 MySQL 专库的接入与部署脚本 54 项、后端工具 19 项、独立工程 Stack 测试 3 项全部通过。本轮未重跑完整 Java、前端回归或覆盖率统计 |

### 连续编号与四套后端回归

[源码与测试 b1271ef](https://github.com/minxuanbo/rbac-platform/commit/b1271ef831ed219c26b233e773844c025af29434) 使用 JDK 21、本机隔离 MySQL 专库、MongoDB 副本集和 Redis。分别构建并执行四套后端。R47 的响应式 HTTP 用例只在 FullPower 运行，函数式后端仅对共享日志切面执行 R47 检查。

| 实现 | 通过 | 失败或错误 | 跳过 |
| --- | ---: | ---: | ---: |
| Structured | 645 | 0 | 7 |
| DDD | 645 | 0 | 7 |
| FullPower | 652 | 0 | 0 |
| 独立函数式后端 | 568 | 0 | 0 |

- 函数式后端单独执行 clean verify，61 个专用测试类全部执行。JaCoCo 统计 27,054 条指令、2,301 个分支、5,154 行、1,259 个方法和 320 个类，圈复杂度合计 2,413。六项覆盖率均为 100%。本次未合并主工程三套覆盖率。
- 前端类型检查、生产构建、73 项单测和 107 项可控 HTTP 渲染测试通过。独立包与 Stack 静态检查 5 项、接入与部署脚本 54 项、后端工具 16 项通过。真实后端浏览器套件只检查了 32 个用例能否被发现。本次未部署或联调课程系统。
- 47 条需求、427 份编号测试文件、686 个 Java 方法通过追溯校验。另用旧注释、错误包名和两份文档同时错序的样例验证校验器能够拒绝这些错误。

### 历史版本说明

以下历史记录使用各自提交时的需求编号。查阅当时的测试，请打开对应提交中的需求与用例。

### 函数式独立构建

[源码与测试 23505aa](https://github.com/minxuanbo/rbac-platform/commit/23505aaffb1e1875910391271274fb2f8008a9d1) 在本机使用 JDK 21、隔离 MySQL 专库、MongoDB 副本集和 Redis。清空独立工程的构建目录后执行完整验证，568 项 Java 测试全部通过，失败、错误和跳过均为 0。对照 Surefire 报告，45 个需求目录下的 61 个函数式专用测试类全部执行，共 76 项。其余 492 项来自同一仓库的共享测试，也在函数式工程中运行。

- 主工程按改动范围复跑。Structured 通过 11 项，DDD 通过 9 项，FullPower 通过 16 项。三套都包含 R39 新增员工边界，Structured 另测 R34 导入，FullPower 另测 R45 的 7 项响应式 HTTP 请求场景。
- 双包与 Stack 检查 5 项、R26 离线接入测试 18 项、R31 浏览器渲染测试 4 项均通过。浏览器使用可控 HTTP 响应。
- 追溯校验核对 47 条需求、427 份编号测试文件和 686 个 Java 测试方法，未发现引用错误。

JaCoCo 0.8.14 对独立包的六项检查均为 100%，没有合并其他策略的执行记录。

| 指令 | 分支 | 代码行 | 圈复杂度 | 方法 | 类 |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 27,054 / 27,054 | 2,301 / 2,301 | 5,154 / 5,154 | 2,413 / 2,413 | 1,259 / 1,259 | 320 / 320 |

[复现步骤](../functional/README.md#独立验证)仅对应本机独立工程。此次没有部署、联调课程系统或重跑主工程三套完整回归。下方记录对应各自标注的历史版本。

### 三套实现与 RBAC2 共现

[源码与测试 36ad9b2](https://github.com/minxuanbo/rbac-platform/commit/36ad9b2d5112cf8ce53cdcba15af95e9a30cb673) 使用 JDK 21、真实 CloneFactory 0.0.2、MySQL 8.4 隔离实例、本机 MongoDB 副本集和 Redis。三套构建分别执行同一批 649 项用例。R45 的 7 项响应式 HTTP 用例仅在 FullPower 执行，跳过不计为通过。

| 实现 | 后端通过 | 失败或错误 | 条件跳过 | Chrome 真实后端通过 |
| --- | ---: | ---: | ---: | ---: |
| Structured | 642 | 0 | 7 | 27 |
| DDD | 642 | 0 | 7 | 27 |
| FullPower | 649 | 0 | 0 | 27 |

- 三套共通过 1,933 次后端测试。R42-P、Q 分别在两种关系上验证只选 A 被拒、只选 B 通过、选齐通过、撤回 B 回滚、同时撤回成功。R42-G 注入额外规则，验证已有授权流程能执行新规则。
- 前端类型检查和生产构建通过。73 项单测、107 项可控 HTTP 渲染测试通过。另在三套独立虚构数据上各执行 27 项 Chrome 测试，覆盖登录、人员授撤、角色继承和约束维护等。本次未重复 R43 双系统工作量抽样或压测。
- 接入与部署脚本 54 项、后端工具 16 项通过。47 条需求关联 361 份编号测试文件，追溯脚本识别 Java 测试方法 607 个，未发现断链。OpenAPI 校验及 YAML、JSON 同源比对通过，共 58 项操作、46 条路径、115 个 Schema。

**覆盖率**　逐文件比对三份源码、POM 及 701 份生产字节码。JaCoCo 0.8.14 合并三份执行数据，原有 Maven 六项零遗漏检查通过。以下均为 RBAC 后端合并值，不能推算为任一策略单跑、前端、课程系统或线上流量的覆盖率。

| 指令 | 分支 | 代码行 | 圈复杂度 | 方法 | 类 |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 59,823 / 59,823 | 4,772 / 4,772 | 11,396 / 11,396 | 5,109 / 5,109 | 2,708 / 2,708 | 570 / 570 |

**Swarm 与双系统**　两端各三种策略的九种配置均通过静态渲染，两端各自的非法策略均被拒绝。线上保留 DDD / DDD，只更新 RBAC 前后端镜像。校验服务配置与 MySQL 备份后更新，未重做初始化。运行 JAR 与本机发布包摘要相同，公网首页与构建资源一致。

| 检查点 | 本轮观察 |
| --- | --- |
| 集群 | 四个运行节点 Ready，构建机独立。八项 Stack 服务和外部 MongoDB、两项 Redis 均达到期望副本，两个 Java 服务和身份接入健康，七个监控目标全部 UP |
| 入口与鉴权 | 两个公网入口均为 200。Chrome 能进入课程教师、学生工作区并退出。RBAC 核对员工编辑框、两类共现表单与候选，退出后旧令牌返回 401 |
| 缓存与审计 | 发布后观测到本人身份缓存命中 6 次、外部应用身份缓存命中 22 次，抽查键剩余 51 秒。层日志存在，按请求编号核实 MongoDB 中一次登录成功、六次授权通过和一次未认证拒绝，各记录一次 |
| 数据保留 | 更新前后 10,001 名员工、20,002 条人员角色关系、178 条角色权限关系，关系及签名摘要一致。冲突授予与篡改实验只在隔离库进行，线上原有规则数为零 |
| 镜像摘要 | 后端 SHA-256 `2a923cc904f7385434d343592546b4c701c50ee26de9ade1e9e39e601a1ce03c`，前端 SHA-256 `effdea98a5316ac54862e44db2c07267b6d43b991366821c16341592ec054931` |

线上未切换到 Structured 或 FullPower。WebFlux 和 R2DBC 的运行证据来自本机 FullPower 的 R45 回归。课堂现场检查仍须以当时环境为准。

[覆盖率复现](../backend/README.md#7-jacoco-跨策略复现) · [部署检查](../deploy/README.md)

[员工资料编辑的历史实测](https://github.com/minxuanbo/rbac-platform/blob/1d89bb2042d470e9c3a179ae99717e4d25685ce6/docs/backend-test-cases.md#验证记录)仅对应当时的提交。
