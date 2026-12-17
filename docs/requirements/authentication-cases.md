# 认证与会话用例

多个输入类别各自执行，记录实际响应和数据状态。执行结果见[测试与验收](../testing-acceptance.md)。

## TC-R01 · 工号或手机号登录

- 前置与等价类。同一启用账号的正确工号、绑定手机号、两字段同值及带前导零的工号；另准备无手机号的账号。
- 操作。分别登录和查询本人。
- 预期。合法凭据返回 200 和受众为 `rbac` 的令牌。同一账号得到相同用户 ID，保留工号前导零，无手机号仍可用工号。以 `requestId` 查到一条 `LOGIN_SUCCESS`，判定为允许，HTTP 200，原因 `OK`，归属 `rbac`。

## TC-R02 · 拒绝无效凭据

分别向管理端和已启用应用的登录接口提交请求。每次只改变下表所列条件，核对 HTTP 状态、错误码、响应中的令牌字段和审计结果。

| 输入类别 | 预期 |
| --- | --- |
| 标识未登记、同一标识命中两个用户、账号停用、密码不匹配 | 均返回 401 `LOGIN_FAILED`。响应不揭示账号的具体状态，审计记录凭据失败。 |
| 已知账号提交只含空白的非空口令，且该口令与所设口令不同 | 口令按原字符串校验，返回 401 `LOGIN_FAILED`。 |
| 账号标识省略、为 null、空字符串、全空白或超过 100 字符 | 返回 400。 |
| 口令省略、为 null、空字符串或超过 200 字符 | 返回 400。 |
| 账号标识或口令为数字、布尔值、数组或对象 | 返回 400。 |
| 账号标识分别为 1、100 字符，口令分别为 1、200 字符，格式合法但未匹配正确凭据 | 进入凭据校验，返回 401 `LOGIN_FAILED`。 |

每类失败均无令牌，且响应体与 `X-Request-Id` 的标识一致。以各响应的 `requestId` 查询日志，均应有一条 `LOGIN_FAILED` 且判定为拒绝。凭据失败记录 HTTP 401 和原因 `LOGIN_FAILED`。格式错误记录 HTTP 400 和原因 `INVALID_ARGUMENT`。管理端和格式错误归属 `rbac`，已启用外部应用的凭据失败归属目标应用。 [管理端登录拒绝 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r02/R02ManagementLoginRejectionHttpTest.java) · [外部应用登录拒绝 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r02/R02ExternalIdentityContractTest.java)

## TC-R03 · 应用准入

| 前置与操作 | 预期 |
| --- | --- |
| 凭据正确，仅有 RBAC 登录权。登录管理端，再访问本人和未授予的业务 API。 | 登录返回 200，JWT 受众为 `rbac`。本人查询成功，未授权业务请求返回 403。 |
| 凭据正确，无 RBAC 登录权。分别使用空角色、仅外部应用权限、仅管理菜单权限的账号登录管理端。 | 返回 403 `MANAGEMENT_ACCESS_DENIED`。 |
| 外部应用已登记且启用，凭据正确且有该应用有效登录权。登录后使用令牌查询外部本人。 | 登录及本人查询返回 200。JWT 受众及本人查询中的应用编码均为目标应用。 |
| 外部应用未知、已停用或为历史混合状态。分别以正确和错误凭据登录。 | 均在校验凭据前返回 403 `APPLICATION_ACCESS_DENIED`。 |
| 外部应用已登记、已启用且指定了登录短码，凭据正确。账号无该应用登录权限，或仅有其他应用、停用角色或停用资格提供的登录权限。 | 返回 403 `APPLICATION_ACCESS_DENIED`。同一已启用应用使用错误口令时，按 TC-R02 返回 401。 |
| 旧接入未指定登录短码，分别保留一项有效业务权限、停用全部权限。 | 前者可登录，后者返回 403。不能从一个权限的名称推断该应用指定了登录项。 |
| `systems` 缺失、为 null、为空数组、含多个值，单个元素为空白、超过 100 字符或类型不符，或把管理端 `rbac` 作为外部登录目标。 | 返回 400 `INVALID_ARGUMENT`，按响应请求标识核对唯一拒绝日志。 |

每次登录按 `requestId` 核对一条日志。成功签发令牌对应 `LOGIN_SUCCESS`、允许、HTTP 200、原因 `OK`。准入失败无令牌，记录 `LOGIN_FAILED`、拒绝、HTTP 403，原因与响应错误码一致。非法 `systems` 记录 `LOGIN_FAILED`、拒绝、HTTP 400、原因 `INVALID_ARGUMENT`。管理端及登记、启用检查前拒绝的外部请求归属 `rbac`。通过这些检查后，登录和拒绝均归属目标应用。

## TC-R04 · 验证会话与退出

- 前置与等价类。有效、缺失、非 Bearer、篡改、过期、错误签发者、错误受众和撤销令牌；同一账号同时有两个会话。
- 操作。访问本人和受控接口，随后退出、重复退出、再次访问。
- 预期。匹配且有权才允许；其他拒绝。只撤销本会话。JWT 包含身份与会话字段，角色和权限从当前数据取得。

## TC-R05 · 提交后权限生效

对照[有效 API 计算](../backend-design.md#有效api计算authorization)。保留同一令牌，分别在变更提交后和回滚后重新请求，记录实际响应，避免重新登录掩盖旧令牌上的授权变化。

- 前置与等价类。同一操作有零、一、两条有效路径。分别准备角色、权限、API、账号、应用停用，以及撤权回滚。
- 操作。按类别修改后立即用原令牌访问。
- 预期。仅当仍有有效路径且主体有效才允许。停用账号立刻拒绝；回滚后权限保持。

- 入口与参数顺序。使用未认证、仅有管理登录资格及具备人员读取 API 的会话提交非法人员分页。对应返回 401、403 和 400。已认证的实际 API 拒绝按该响应的请求标识只记录一次。 [管理授权 HTTP 测试](../../backend/src/test/java/com/municipal/rbaccore/r05/R05ManagementAuthorizationHttpTest.java)

## 已有覆盖与缺口

已有工号与手机号、无效凭据、应用准入、JWT 会话和权限重判的测试。TC-R02 的账号和口令类别分别由两个真实 HTTP 入口验证，并逐次按请求标识读回审计。其余类别及缺口见[验收结果](../testing-acceptance.md)。

[R01 工号和手机号 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r01/R01ManagementLoginHttpTest.java) · [R03 管理准入 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r03/R03ManagementAdmissionHttpTest.java) · [R03 外部准入 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r03/R03ExternalIdentityContractTest.java) · [R04 退出 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r04/R04ManagementSessionHttpTest.java)
