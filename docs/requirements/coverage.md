# R01–R45 逐条覆盖核验

每条以 TC-R 编号列出已核对的等价类、实际入口和可观察断言。源码链接以整份文件为目标，正文写明场景或测试方法。各主题用例保留操作前置、输入及预期。 [需求与用例索引](../requirements.md)

这里列出测试要验证的行为。是否执行、在哪一版通过及跳过原因见[验收记录](../testing-acceptance.md)。共享 HTTP 契约分别在四套策略执行。白盒用例可直接构造特定策略对象。R45 的 WebFlux 路由检查只适用于 FullPower。渲染与原型布局测试拦截请求，单独运行的端到端测试访问真实后端。

在仓库根目录运行 [python scripts/verify_requirement_links.py](../../scripts/verify_requirement_links.py) 可核对编号、整份用例入口、同编号测试引用与覆盖说明。引用核对不能替代执行断言。

### 共用夹具与辅助脚本

这些文件负责构造数据或驱动请求，不单独计作某条需求通过。各场景断言见下列编号对应的测试。

| 入口 | 用途 |
| --- | --- |
| [管理入口](../../backend/src/test/java/com/municipal/rbaccore/shared/ManagementHttpFixture.java) · [组织](../../backend/src/test/java/com/municipal/rbaccore/shared/OrganizationManagementHttpFixture.java) · [人员](../../backend/src/test/java/com/municipal/rbaccore/shared/PersonnelManagementHttpFixture.java) | 在隔离 MySQL 准备账号、管理范围、部门及真实会话 |
| [角色](../../backend/src/test/java/com/municipal/rbaccore/shared/RoleManagementHttpFixture.java) · [资源](../../backend/src/test/java/com/municipal/rbaccore/shared/ResourceContractFixture.java) · [接入](../../backend/src/test/java/com/municipal/rbaccore/shared/OnboardingContractFixture.java) | 准备角色、权限和 API 映射，回读关系表 |
| [外部身份](../../backend/src/test/java/com/municipal/rbaccore/shared/ExternalIdentityContractFixture.java) · [MongoDB](../../backend/src/test/java/com/municipal/rbaccore/shared/MongoAuditFixture.java) · [Redis](../../backend/src/test/java/com/municipal/rbaccore/shared/RedisCacheTestFixture.java) | 构造应用受众、读取审计和验证缓存依赖 |
| [页面渲染](../../frontend/render-tests/login-render.fixture.mjs) · [模拟布局](../../frontend/e2e/prototype-alignment.fixture.mjs) · [真实 HTTP 浏览器](../../frontend/e2e/structured.fixture.mjs) | 区分拦截请求和真实会话。真实浏览器夹具的文件名保留 structured，策略由实际启动的后端决定 |
| [虚构员工](../../scripts/ui_acceptance_fixture.py) · [课程数据](../../scripts/course_integration_fixture.py) · [课程联调](../../scripts/verify_course_integration.py) · [负载对照](../../backend/scripts/compare-reactive-identity.py) | 构造独立数据或运行专项检查。联调与性能数据分别记录 |

### R01 · 工号或手机号登录

- **TC-R01 正常**。实际 `POST /api/auth/login` 分别按同一启用账号工号和手机登录，返回 200、相同用户，身份字段与数据库真值一致，原令牌查询本人及权限仍可使用。每次成功登录都按响应标识读回唯一的允许事件，验证 HTTP 200、`OK` 和应用归属 `rbac`。 [R01_DualLoginReturnsSameIdentity](../../backend/src/test/java/com/municipal/rbaccore/r01/R01ManagementLoginHttpTest.java)
- **TC-R01 异常与边界**。无手机号时工号仍可用，原手机号不再匹配。同账号两列同值仍对应一个用户。带前导零时只匹配完整工号，口令空白按原值匹配。前导零省略或口令被裁剪返回 401。会话受众由实际返回 JWT 校验。 [R01_IdentifierBoundaries](../../backend/src/test/java/com/municipal/rbaccore/r01/R01ManagementLoginHttpTest.java) · [管理端 JWT HTTP](../../backend/src/test/java/com/municipal/rbaccore/r04/R04ManagementSessionHttpTest.java)

- 后端补充用例　[R01LoginEntrySourceTest](../../backend/src/test/java/com/municipal/rbaccore/r01/R01LoginEntrySourceTest.java) · [R01UserIdentifierTest](../../backend/src/test/java/com/municipal/rbaccore/r01/R01UserIdentifierTest.java)

### R02 · 拒绝无效凭据

- **TC-R02 凭据异常**。在实际 `POST /api/auth/login` 和 `POST /auth/login` 用未知标识、错误口令、停用账号、两个用户标识碰撞分别验证 401 `LOGIN_FAILED`、无令牌。停用和错误口令分别按工号和手机号请求。 [R02_RejectsUnknownAndAmbiguousAccount、R02_DisabledAndWrongPasswordAreUniform](../../backend/src/test/java/com/municipal/rbaccore/r02/R02ManagementLoginRejectionHttpTest.java) · [R02_RejectsUnknownWrongDisabledAndAmbiguousCredentials](../../backend/src/test/java/com/municipal/rbaccore/r02/R02ExternalIdentityContractTest.java)
- **TC-R02 格式与边界**。两个入口分别覆盖省略、null、空串、非字符串，账号全空白与超长、口令超长返回 400。账号 1/100 和口令 1/200 字符合法边界进入凭据检查，空白非空口令保留原值，未匹配返回 401。两类失败均按响应 ID 读唯一持久化审计，核对状态、稳定码、应用、POST 路径和拒绝结果。 [R02_ValidatesLoginInput](../../backend/src/test/java/com/municipal/rbaccore/r02/R02ManagementLoginRejectionHttpTest.java) · [R02_ValidatesApplicationCredentials](../../backend/src/test/java/com/municipal/rbaccore/r02/R02ExternalIdentityContractTest.java) · [BCrypt 白盒](../../backend/src/test/java/com/municipal/rbaccore/r02/R02PasswordHashingBoundaryTest.java)
- **TC-R02 正常对照**。成功凭据归 R01，浏览器检查失败提示、键盘重试和成功进入工作台。 [真实 Chrome 登录重试](../../frontend/e2e/r02-structured.spec.mjs)

### R03 · 应用准入

- **TC-R03 正常与最小授权**。实际 `POST /api/auth/login` 只授 RBAC 登录可访问本人，业务 GET 仍拒绝，新增一个菜单只开放对应读取。外部 `POST /auth/login` 正确且有已启用应用授权时，`GET /auth/me` 返回同一主体、有效角色和短码。 [R03_LoginOnlyAndSingleMenu](../../backend/src/test/java/com/municipal/rbaccore/r03/R03ApplicationManagementContractTest.java) · [R03_CourseLoginDoesNotBypassManagement](../../backend/src/test/java/com/municipal/rbaccore/r03/R03ExternalIdentityContractTest.java)
- **TC-R03 异常**。无管理登录权、仅外部同路径或仅父菜单均返回管理准入拒绝。正确凭据但缺目标应用资格返回 `APPLICATION_ACCESS_DENIED`。未知应用、停用但已接入、启用但待接入均以正确和错误凭据验证 403、无令牌及按响应 ID 持久化的一条拒绝。 [R03_ManagementAdmissionRequiresPermission、R03_RejectsExternalAndNavigationOnlyRoles](../../backend/src/test/java/com/municipal/rbaccore/r03/R03ManagementAdmissionHttpTest.java) · [R03_ApplicationEligibilityAndUnknownPermission、R03_ApplicationStateRejectsBeforeCredentialCheck](../../backend/src/test/java/com/municipal/rbaccore/r03/R03ExternalIdentityContractTest.java)
- **TC-R03 准入边界**。通过真实外部登录分别提交缺失、null、空数组、多值、空白或超长编码、错误类型以及 `rbac` 编码，逐次核对 400 和同请求的拒绝审计。外部应用关闭后旧会话也会拒绝。显式指定登录项后，分别停用唯一角色、停用登录项，均返回 403 且只记录一条拒绝审计。旧接入未指定短码时，另验有其他有效权限和无任何有效权限的差异。 [R03_RejectsMalformedApplicationSelection、R03_ApplicationEligibilityAndUnknownPermission](../../backend/src/test/java/com/municipal/rbaccore/r03/R03ExternalIdentityContractTest.java)

- 后端补充用例　[R03ManagementIdentityHttpTest](../../backend/src/test/java/com/municipal/rbaccore/r03/R03ManagementIdentityHttpTest.java)
- 页面渲染补充用例　[r03-login-render](../../frontend/render-tests/r03-login-render.spec.mjs)

### R04 · 验证会话与退出

- **TC-R04 正常与边界**。真实管理登录返回标准 JWT 和 `rbac` 受众，管理会话 `GET /api/me` 成功，`POST /api/auth/logout` 返回 200，旧会话再读返回 401。外部退出返回 204，当前令牌失效，其他会话仍有效。撤权后的外部身份仍可退出。 [R04_ManagementHttpUsesJwt](../../backend/src/test/java/com/municipal/rbaccore/r04/R04ManagementSessionHttpTest.java) · [R04_LogoutIsAudienceScoped、R04_LogoutAfterRevocation](../../backend/src/test/java/com/municipal/rbaccore/r04/R04ExternalIdentityContractTest.java)
- **TC-R04 异常和执行边界**。外部 HTTP 拒绝篡改签名、伪造受众和无签名令牌，真实跨应用使用返回 401。到期、错误签发者、缺声明及重启失效通过编解码或会话存储测试控制时钟和进程状态。完整 HTTP 时钟推进与重启联动尚无对应场景。 [R04_TamperedJwtIsRejected](../../backend/src/test/java/com/municipal/rbaccore/r04/R04ExternalIdentityContractTest.java) · [跨受众 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r03/R03ExternalIdentityContractTest.java) · [JWT 约束白盒](../../backend/src/test/java/com/municipal/rbaccore/r04/R04JwtCodecTest.java) · [会话存储白盒](../../backend/src/test/java/com/municipal/rbaccore/r04/R04JwtIdentityStoreTest.java)

- 脚本补充用例　[test_r04_deployment_gateway](../../scripts/tests/test_r04_deployment_gateway.py)

### R05 · 提交后权限生效

- **TC-R05 正常与边界**。`GET /api/users` 在两条有效映射下撤去其中一条仍是 200，撤完变为 403。分别停用和恢复角色、资源和应用，原令牌立即重判。角色权限写入后，外部受控请求使用原令牌反映新授权。 [R05_RecomputesEnabledChainsAndOrMappings](../../backend/src/test/java/com/municipal/rbaccore/r05/R05ManagementAuthorizationHttpTest.java) · [R05_ChangesActualAuthorizationImmediately](../../backend/src/test/java/com/municipal/rbaccore/r05/R05ResourceContractTest.java) · [R05_RevocationUsesCurrentRelations、R05_PersonRoleChangesAreImmediate](../../backend/src/test/java/com/municipal/rbaccore/r05/R05ExternalIdentityContractTest.java)
- **TC-R05 异常**。撤回管理准入后原令牌的本人、菜单权限及人员读取返回拒绝，再次登录也失败。人员通过管理端停用并落库后，原外部令牌下一次访问本人返回 401。非法分页分别用匿名、只有登录和持有读取 API 的身份请求，返回 401、403、400，已识别的 403 审计按响应标识只出现一次。 [R05_PersonnelListChecksAccessBeforeInvalidPagination、R05_UsesCurrentPermissionsRatherThanRoleNames](../../backend/src/test/java/com/municipal/rbaccore/r05/R05ManagementAuthorizationHttpTest.java) · [R05_DisabledUserLosesExternalSessionAccess](../../backend/src/test/java/com/municipal/rbaccore/r05/R05ExternalIdentityContractTest.java)
- **TC-R05 回滚证据**。资源关系写入故障后的原映射由真实 HTTP 与数据库读回验证，根锁期间的撤权拒绝归 TC-R16。R05_RollbackPreservesAccess 用同一令牌对比人员查询。映射改写被数据库拒绝时返回 409，人员仍可读，日志仍拒绝。撤销成功后人员查询返回 403。 [R37_RollsBackDatabaseFailure](../../backend/src/test/java/com/municipal/rbaccore/r37/R37ResourceContractTest.java) · [R16_RechecksPermissionAfterWaitingForLock](../../backend/src/test/java/com/municipal/rbaccore/r16/R16ResourceContractTest.java)

- 后端补充用例　[R05ApplicationManagementContractTest](../../backend/src/test/java/com/municipal/rbaccore/r05/R05ApplicationManagementContractTest.java) · [R05AuthorizationMappingBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r05/R05AuthorizationMappingBoundaryTest.java) · [R05ManagementPreflightTest](../../backend/src/test/java/com/municipal/rbaccore/r05/R05ManagementPreflightTest.java) · [R05PermissionProjectionHttpTest](../../backend/src/test/java/com/municipal/rbaccore/r05/R05PermissionProjectionHttpTest.java) · [R05PersonnelRevocationHttpTest](../../backend/src/test/java/com/municipal/rbaccore/r05/R05PersonnelRevocationHttpTest.java) · [R05RoleAuthorizationBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r05/R05RoleAuthorizationBoundaryTest.java) · [R05RoleAuthorizationHttpTest](../../backend/src/test/java/com/municipal/rbaccore/r05/R05RoleAuthorizationHttpTest.java)

### R06 · 查全部人员及部门

- **TC-R06 正常**。真实 `GET /api/users` 和 `GET /api/departments/tree` 从局部账号读取全组织，核对原父链、直属/含子树和角色、启停、关键词条件，计数与实际 ID 对齐，停用角色仍可依保存关系筛人。 [R06_DepartmentAndRoleMembers、R06_ReadsFullTreeAndPersonDirectory](../../backend/src/test/java/com/municipal/rbaccore/r06/R06PersonnelDirectoryHttpTest.java) · [R06_DirectoryShowsStoredPersonSummary](../../backend/src/test/java/com/municipal/rbaccore/r06/R06OrganizationDirectoryHttpTest.java)
- **TC-R06 异常与边界**。参数非法为 400，未知或墓碑部门 404，未知角色和无匹配关键字为空页，合法上限页码无条目且总数保留。真实 JPA 查询验证递归含自身、起点不存在为空、墓碑阻断父子遍历。目录为读取操作，无业务写入回滚。 [R06_MemberQueryValidation、R06_RejectsInvalidPersonnelFilters](../../backend/src/test/java/com/municipal/rbaccore/r06/R06PersonnelDirectoryHttpTest.java) · [R06_UserSearchRejectsDepartmentTombstone、R06_RecursiveDepartmentQueriesStopAtTombstones](../../backend/src/test/java/com/municipal/rbaccore/r06/R06OrganizationDirectoryHttpTest.java)

- 后端补充用例　[R06PersonnelQueryValidationTest](../../backend/src/test/java/com/municipal/rbaccore/r06/R06PersonnelQueryValidationTest.java)
- 前端单元补充用例　[r06-department-workspace](../../frontend/tests/r06-department-workspace.test.mjs) · [r06-workspaces](../../frontend/tests/r06-workspaces.test.mjs)

### R07 · 个人工作台与公司统计隔离

- **TC-R07-A 至 E**。仅登录、本人隔离、九个外部应用的登录资格、停用和撤回、最近五个不同应用随撤权更新、搜索及分页见[工作台 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r07/R07WorkbenchHttpTest.java)。[首页单元](../../frontend/tests/r07-workspaces.test.mjs)检查请求范围，[多应用渲染](../../frontend/render-tests/r07-workbench.spec.mjs)检查同首字应用的名称、编码和入口、搜索、翻页失败重试、审计不可用提示、普通跳转和窄屏。故障与重试见 [R30](../../frontend/tests/r30-workspaces.test.mjs)。

- **TC-R07 正常与边界**。`GET /api/overview` 使用局部账号核对公司根、全部有效组织和其他分支。读取结果核对启用 4、停用 1、总数 5，以及各直接子树人数和其他分支的写操作标记。独立 `GET /api/departments` 核对空项目为 0，且根的直属与累计人数各自正确。 [R07_OverviewReadsCompany、R07_DirectoryCountsEachPersonOnce](../../backend/src/test/java/com/municipal/rbaccore/r07/R07ScopedOverviewHttpTest.java)
- **TC-R07 异常**。缺可信根、缺本人部门节点通过仓储和投影白盒拒绝。已登录但无总览读取权的请求返回 403 PERMISSION_DENIED，数据为空，MongoDB 中同一请求标识仅有一条拒绝事件。 [缺本人部门](../../backend/src/test/java/com/municipal/rbaccore/r07/R07DepartmentProjectionScopeTest.java) · [缺可信根](../../backend/src/test/java/com/municipal/rbaccore/r07/R07TrustedRootBoundaryTest.java)

- 前端单元补充用例　[r07-workspaces](../../frontend/tests/r07-workspaces.test.mjs)

### R08 · 从部门节点调整角色

- **TC-R08 正常与边界**。真实 `GET/PUT /api/users/{id}/roles` 核对空集、授权后读回、停用角色及范围外仍可读且不可撤回，未知目标 404。真实浏览器从部门节点授撤角色并重开详情，对照锁定项保持及只授候选读权时只读。 [R08_ReadsCurrentRolesAcrossDepartments](../../backend/src/test/java/com/municipal/rbaccore/r08/R08PersonnelRoleMaintenanceHttpTest.java) · [部门节点授撤及候选只读](../../frontend/e2e/r08-structured.spec.mjs)
- **TC-R08 异常**。真实写请求在匿名、未拥有角色替换 API、目标越界和本人调动时，先于参数错误返回 401 或 403。范围拒绝后集合不变归 TC-R11 的持久化断言，候选分页及权限子集归 TC-R12/TC-R15。 [R08_ChecksAccessBeforeInvalidInput](../../backend/src/test/java/com/municipal/rbaccore/r08/R08PersonnelRoleMaintenanceHttpTest.java) · [越界后关系保持](../../backend/src/test/java/com/municipal/rbaccore/r11/R11PersonnelWriteFlagsHttpTest.java)

### R09 · 停用和调动人员

- **Task 4 补项。** 真实 HTTP 核对两个已配置节点间保留角色、调到未配置节点时撤回、回迁保持撤回。原节点已失效的历史关系在调往允许节点时也撤回。 [部门角色调动](../../backend/src/test/java/com/municipal/rbaccore/r09/R09RoleTransferCleanupHttpTest.java)

- **TC-R09 正常**。真实 `PATCH /api/users/{id}/status` 后旧会话访问和再登录为 401，原部门和角色读库保持。真实 `PUT /api/users/{id}/department` 调动至直属或下级并读回相同人员 ID 和最新部门，仅撤去不再适用的部门角色。 [R09_DisableEndsSessionAndLogin、R09_MovesWithinDoubleScope](../../backend/src/test/java/com/municipal/rbaccore/r09/R09PersonnelStatusAndTransferHttpTest.java) · [R09_DepartmentAssignmentAndTransfer](../../backend/src/test/java/com/municipal/rbaccore/r09/R09RoleTransferCleanupHttpTest.java)
- **TC-R09 异常与边界**。重复停用幂等，尝试用此接口启用为 400。源或目标越界拒绝，根管理员操作未知部门为 404，数据库原归属和角色保持。本人、同级和上级受保护。已删除目标不属于有效范围，返回 403 MANAGEMENT_SCOPE_DENIED。原会话读回部门不变，查库核对角色保留。 [R09_MovesWithinDoubleScope、R09_RejectsSelfAndGlobalAdministratorChanges](../../backend/src/test/java/com/municipal/rbaccore/r09/R09PersonnelStatusAndTransferHttpTest.java) · [角色和任职的一次聚合变更](../../backend/src/test/java/com/municipal/rbaccore/r09/R09PersonnelTransferAggregateTest.java) · [调动到墓碑部门白盒](../../backend/src/test/java/com/municipal/rbaccore/r09/R09DddPersonnelTransferBoundaryTest.java)

### R10 · 新增、改名和删除部门

- **TC-R10 正常**。实际 `POST/PATCH/DELETE /api/departments`（修改和删除含 ID）核对父子类型矩阵、根名修改、局部新增、严格下级改删、删除后目录隐藏，以及改名后返回真实人数。 [R10_DepartmentTypeMatrixAndRootRename、R10_DepartmentLifecycle、R10_RenamedDepartmentReportsCurrentUsage](../../backend/src/test/java/com/municipal/rbaccore/r10/R10DepartmentMaintenanceHttpTest.java)
- **TC-R10 异常与边界**。空白名、非法类型及禁止字段返回 400。同父去首尾空格后的重名返回 `DEPARTMENT_NAME_CONFLICT`。匿名 401，局部操作者改本人或上级 403，未知及墓碑 404，有员工、下级或历史角色归属的节点禁删。名称长度 1 和 100 新增成功，101 新增和改名均返回 400，数据库中没有新增行且原名称不变。 [R10_DepartmentBoundaries、R10_ApiPermissionDoesNotReplaceManagerQualification](../../backend/src/test/java/com/municipal/rbaccore/r10/R10DepartmentMaintenanceHttpTest.java) · [有所属角色的部门禁删](../../backend/src/test/java/com/municipal/rbaccore/r10/R10DepartmentRoleDeletionHttpTest.java) · [部门规则白盒](../../backend/src/test/java/com/municipal/rbaccore/r10/R10DepartmentDomainPolicyTest.java)

- 后端补充用例　[R10DepartmentTreeEntityTest](../../backend/src/test/java/com/municipal/rbaccore/r10/R10DepartmentTreeEntityTest.java) · [R10OrganizationHierarchyPolicyTest](../../backend/src/test/java/com/municipal/rbaccore/r10/R10OrganizationHierarchyPolicyTest.java) · [R10StructuredDepartmentPreflightTest](../../backend/src/test/java/com/municipal/rbaccore/r10/R10StructuredDepartmentPreflightTest.java)
- 浏览器补充用例　[r10-prototype-alignment](../../frontend/e2e/r10-prototype-alignment.spec.mjs)

### R11 · 全量读取与写入标记

- **TC-R11 正常与边界**。真实 `GET /api/users` 看见范围外人员且标记只读，本人为只读，范围内低级员工可写。两套部门视图白盒验证全树父链、真实创建/改名/删除路由及项目、可信根、占用、所属角色等标记。 [R11_DirectorySeparatesReadingAndWriting](../../backend/src/test/java/com/municipal/rbaccore/r11/R11PersonnelWriteFlagsHttpTest.java) · [DDD 部门标记](../../backend/src/test/java/com/municipal/rbaccore/r11/R11DddDepartmentWriteFlagsTest.java) · [Structured 部门标记](../../backend/src/test/java/com/municipal/rbaccore/r11/R11StructuredDepartmentWriteFlagsTest.java) · [有角色的空部门禁止删除](../../backend/src/test/java/com/municipal/rbaccore/r11/R11RoleOwnedDepartmentWriteFlagsTest.java)
- **TC-R11 异常**。范围外写角色返回 403 且原集合为空。同级人员的角色、状态及调动写均返回 403。真实 Chrome 在管理范围变化后遇到拒绝并禁用再次提交。部门占用删除由 TC-R10 的 HTTP 用例核对，部门按钮组合仍以白盒为主。 [范围拒绝后关系不变](../../backend/src/test/java/com/municipal/rbaccore/r11/R11PersonnelWriteFlagsHttpTest.java) · [R11_PeerProtection](../../backend/src/test/java/com/municipal/rbaccore/r11/R11ProtectedPersonnelWritesHttpTest.java) · [范围变化浏览器](../../frontend/e2e/r11-structured.spec.mjs)

### R12 · 列表分页契约

- **TC-R12 正常与边界。** 五个 GET 列表分别以 0、1、20、21 条匹配数据验证缺省第 0 页及大小 20、大小 1/100、末页、超末页、int32 最大页码。比较 `total`、条目数、相邻页合并后的 ID 顺序及唯一性。 [R12ManagementPaginationContractTest.validPagesUseSameFilteredTotal](../../backend/src/test/java/com/municipal/rbaccore/r12/R12ManagementPaginationContractTest.java)
- **TC-R12 异常。** 对同五个入口分别提交负数、超 int32、小数、非数字及大小 0/101，逐项得到 400 `INVALID_ARGUMENT`。 [R12ManagementPaginationContractTest.invalidPagesReturnBadRequest](../../backend/src/test/java/com/municipal/rbaccore/r12/R12ManagementPaginationContractTest.java)
- **TC-R12 快照。** 候选取页前由另一真实 HTTP 写启用候选，旧请求的数量和 ID 同属旧快照，后续同令牌请求读到更新结果。角色分页另有并发创建测试。其余三个入口有稳定分页断言，未逐个注入计数与取页之间的并发。 [候选 R12_AssignablePageKeepsCountSnapshot](../../backend/src/test/java/com/municipal/rbaccore/r12/R12AssignableRolesPaginationHttpTest.java) · [角色 R12_KeepsPageSnapshot](../../backend/src/test/java/com/municipal/rbaccore/r12/R12RolePaginationHttpTest.java)

- 后端补充用例　[R12ApplicationManagementContractTest](../../backend/src/test/java/com/municipal/rbaccore/r12/R12ApplicationManagementContractTest.java) · [R12ApplicationQueryBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r12/R12ApplicationQueryBoundaryTest.java) · [R12ResourceContractTest](../../backend/src/test/java/com/municipal/rbaccore/r12/R12ResourceContractTest.java)
- 前端单元补充用例　[r12-workspaces](../../frontend/tests/r12-workspaces.test.mjs)

### R13 · 共享角色与多重授权

- **TC-R13 正常与异常。** `PUT /api/roles/{id}/permissions` 保存同一角色的已登记跨应用权限并查询关系表，清空后确认关系为空。保存及撤回再用原 Bearer 查人员和日志，核对 200、缺实际 API 的 403、缺共同根的 403 以及撤回登录资格后的 403。 [R13SharedRoleHttpTest 两个场景](../../backend/src/test/java/com/municipal/rbaccore/r13/R13SharedRoleHttpTest.java)
- **TC-R13 关联边界。** JPA 重读多角色、零角色、共享实际 API、空权限角色，MySQL 分别拒绝三张关联表的重复行并返回 1062。外部 HTTP 的同一短码多来源和撤回见 TC-R22-B。两人共享 A，一人另持 B。对该员工撤掉 A 后，仅 A 提供的权限消失，重叠权限仍有一份。另一人仍有 A。随后改变 A 并撤去最后一项关联，分别用两人的原令牌验证权限与准入。 [R13JpaRoleRelationshipTest](../../backend/src/test/java/com/municipal/rbaccore/r13/R13JpaRoleRelationshipTest.java)

- 后端补充用例　[R13RoleAssociationEntityTest](../../backend/src/test/java/com/municipal/rbaccore/r13/R13RoleAssociationEntityTest.java)
- 前端单元补充用例　[r13-member-list](../../frontend/tests/r13-member-list.test.mjs)

### R14 · 读取及维护角色

- **TC-R14-A、B、D 正常。** `GET /api/roles` 按所属部门和类型筛选，跨部门只读账号按各自读取权限获取详情。`POST /api/roles` 建立空权限定义，`PATCH` 改名和启停，`PUT/GET /api/roles/{id}/permissions` 保存和读回。既有应用预置角色在 JPA 建立并从目录读回来源。 [R14RoleMaintenanceHttpTest 的 OwnershipAndPresetRoundTrip、RoleLifecycle、ReadsRolesAcrossDepartments](../../backend/src/test/java/com/municipal/rbaccore/r14/R14RoleMaintenanceHttpTest.java)
- **TC-R14-C 异常和边界。** 未知详情 404，缺 API 或范围 403，非法定义、隐式类型、未知及停用权限拒绝且原授权不被部分替换，重复及并发重复编码只有一次创建成功。Structured 和 DDD 白盒分别核对有效五级、墓碑所属节点、锁后一次当前操作鉴权。 [R14RoleMaintenanceHttpTest 的 RejectsInvalidDefinitions、RejectsInvalidPermissionSets、AccessPrecedesValidation、SerializesDuplicateCreation](../../backend/src/test/java/com/municipal/rbaccore/r14/R14RoleMaintenanceHttpTest.java) · [R14RoleMaintenanceBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r14/R14RoleMaintenanceBoundaryTest.java)
- **TC-R14-A～D 浏览器。** 真实浏览器从角色页创建共享角色，分别在工程部、财务部设置同一角色可用，独立移除后回读两个节点。构建渲染覆盖局部领导只读、缺部门/权限树读取权，以及写拒绝保留草稿。课程接入角色与其他自定义角色共用维护入口。 [真实浏览器节点与角色页](../../frontend/e2e/r14-structured.spec.mjs) · [页面渲染及拒绝](../../frontend/render-tests/r14-department-roles.spec.mjs)

- 页面渲染补充用例　[r14-permission-actions](../../frontend/render-tests/r14-permission-actions.spec.mjs)
- 浏览器补充用例　[r14-prototype-alignment](../../frontend/e2e/r14-prototype-alignment.spec.mjs)

### R15 · 按授予级别及权限子集筛选

- **FullPower 领域测试。** 员工先核对快照和全部实际授撤，再改变自身角色集合。拒绝后集合保持。 [满血人员授撤](../../backend/src/test/java/com/municipal/rbaccore/r15/R15FullPowerUserAggregateTest.java)

- **Task 4 补项。** 同一个角色给两处获准部门使用，未配置的子节点拒绝新授。验证新建的默认类型可挂载，部门管理者的候选及提交随可用关系变化。有持有者时拒绝移除关系。保留对历史资格和实际数据库约束的覆盖。 [部门可用政策](../../backend/src/test/java/com/municipal/rbaccore/r15/R15DepartmentAvailableRolesHttpTest.java)

- **TC-R15 正常。** `GET /api/users/{id}/assignable-roles` 仅计启用且计划权限为本人子集的候选，实际 `PUT /api/users/{id}/roles` 重复提交幂等，空集合清除，保存后检查人员关联。对已停用外部应用，补齐当前操作者计划权限后才出现候选并成功落库。 [R15PersonnelRoleGrantHttpTest 的 AssignableRolesAreSubsetOfActor、ReplacesRolesAtomically、PlansPermissionsForStoppedApplications](../../backend/src/test/java/com/municipal/rbaccore/r15/R15PersonnelRoleGrantHttpTest.java)
- **TC-R15 异常与边界。** 同一 API 的其他权限不算本人持有，少一项、外部未登记关联、停用角色及越界均拒绝，重复、未知和非数字 ID 返回 400。移出可信根后，即使五级也不能继续集中分配未挂载的自定义角色。其他合法变化可以保留不可撤项。节点开放只适用于目标任职部门，管理员的管理子树另行校验。 [R15PersonnelRoleGrantHttpTest 的 RejectsDifferentPermissionForSameApi、RejectsExternalRoleGrants、RestrictsCustomRolesToRootLevelFive](../../backend/src/test/java/com/municipal/rbaccore/r15/R15PersonnelRoleGrantHttpTest.java) · [R15OrganizationRoleGrantHttpTest 的 PreservedCustomRoleDoesNotBlockOtherChanges](../../backend/src/test/java/com/municipal/rbaccore/r15/R15OrganizationRoleGrantHttpTest.java) · [R15DepartmentRoleAssignmentBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r15/R15DepartmentRoleAssignmentBoundaryTest.java)
- **TC-R15 核验范围。** 已覆盖关键级别、范围与权限子集代表场景。源码没有逐一枚举五个级别和不同部门配置的全组合，组合矩阵也涉及 R11 的保护与 R16 的维护者条件。

- **Task 9 领域回归。** 用同一个人员角色维护对象取得锁定编号并保存合法差量。拒绝撤销锁定角色或提交与已解析角色不符的 ID，原有人员状态保持。 [R15 人员角色授撤聚合](../../backend/src/test/java/com/municipal/rbaccore/r15/R15UserRoleAssignmentAggregateTest.java)

- 后端补充用例　[R15ExternalIdentityContractTest](../../backend/src/test/java/com/municipal/rbaccore/r15/R15ExternalIdentityContractTest.java) · [R15RoleGrantScopePolicyTest](../../backend/src/test/java/com/municipal/rbaccore/r15/R15RoleGrantScopePolicyTest.java) · [R15StructuredPersonnelRoleBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r15/R15StructuredPersonnelRoleBoundaryTest.java)

### R16 · 根锁与最后维护者

- **TC-R16 唯一维护者、多人拆分与多角色汇总。** 人员停用、移出根和撤回角色，角色停用和清空权限，权限、API 及映射变化分别走真实管理写入口。检查 409 `LAST_ADMIN_REQUIRED`、原状态回滚，以及同一有效根账号拥有完整 K 后的允许结果。 [R16PersonnelMaintenanceProtectionTest](../../backend/src/test/java/com/municipal/rbaccore/r16/R16PersonnelMaintenanceProtectionTest.java) · [R16RoleMaintenanceProtectionTest](../../backend/src/test/java/com/municipal/rbaccore/r16/R16RoleMaintenanceProtectionTest.java) · [R16ResourceContractTest](../../backend/src/test/java/com/municipal/rbaccore/r16/R16ResourceContractTest.java)
- **TC-R16 锁等待与并发边界。** 两次冲突写争用同一根锁，至少一名完整维护者保留。等待期间撤销原令牌的写入权限或把目标调出范围，恢复执行后同一旧请求返回 403，原人员/角色/资源状态保持。领域测试分别排除停用和非根账号，不使用 HTTP，因为它只接收内存领域事实。 [R16_RechecksTargetScopeAfterLockWait](../../backend/src/test/java/com/municipal/rbaccore/r16/R16PersonnelMaintenanceProtectionTest.java) · [R16_RechecksAfterWaiting](../../backend/src/test/java/com/municipal/rbaccore/r16/R16RoleMaintenanceProtectionTest.java) · [R16_RechecksPermissionAfterWaitingForLock](../../backend/src/test/java/com/municipal/rbaccore/r16/R16ResourceContractTest.java) · [R16MaintainerQualificationPolicyTest](../../backend/src/test/java/com/municipal/rbaccore/r16/R16MaintainerQualificationPolicyTest.java)

- 后端补充用例　[R16ApplicationManagementContractTest](../../backend/src/test/java/com/municipal/rbaccore/r16/R16ApplicationManagementContractTest.java) · [R16HttpMaintenanceProtectionTest](../../backend/src/test/java/com/municipal/rbaccore/r16/R16HttpMaintenanceProtectionTest.java) · [R16StructuredGlobalScopeBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r16/R16StructuredGlobalScopeBoundaryTest.java)

### R41 · 角色继承与有效授权

- **FullPower 领域测试。** 角色实例向协作者取得候选与当前图，拒绝成环且保留自身父集合，合法重提更新同一实例。 [满血角色继承](../../backend/src/test/java/com/municipal/rbaccore/r41/R41FullPowerRoleAggregateTest.java)

- **TC-R41 正常。** 通过管理接口建立多层、多父关系。核对继承菜单、按钮、实际 API、本人和员工明细、去重来源及启停时的权限重算。外部身份验证课程 LOGIN、同应用 API、条件角色按应用匹配、统一主体及原 token 的后续结果。 [角色继承 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r41/R41RoleHierarchyHttpTest.java) · [外部会话 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r41/R41InheritedExternalIdentityHttpTest.java)
- **TC-R41 异常与边界。** 非法父集合、自继承、跨层环、反向边并发、部门范围、候选子集及最后维护者保护均使用真实 HTTP 与 MySQL。浏览器验证保存、循环错误提示、草稿保留及回读，并核对原会话刷新后菜单和独立按钮分别撤销。 [角色继承 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r41/R41RoleHierarchyHttpTest.java) · [真实浏览器](../../frontend/e2e/r41-role-hierarchy.spec.mjs)

### R42 · RBAC2 授权约束

- **FullPower 领域测试。** 规则实例从当前闭包判定冲突并保留违规主体标识。 [满血规则判定](../../backend/src/test/java/com/municipal/rbaccore/r42/R42FullPowerConstraintAggregateTest.java)

- **TC-R42-A–G、K–N。** 两类关系各三种规则，覆盖配置与读回、阈值边界、既有冲突、父链、批量原子性、锁内并发、拒绝后重试和新类型注册。 [用例](roles-cases.md) · [HTTP 回归](../../backend/src/test/java/com/municipal/rbaccore/r42/R42RoleConstraintHttpTest.java) · [接入事务](../../backend/src/test/java/com/municipal/rbaccore/r42/R42ConstraintOnboardingHttpTest.java)
- **TC-R42-H–J、O。** 渲染核对局部范围、缺少读取权、390 像素窄屏、草稿和跨应用候选，真实浏览器核对人员授予失败、规则移除后重试和服务器回读。 [渲染](../../frontend/render-tests/r42-role-constraints.spec.mjs) · [浏览器](../../frontend/e2e/r42-role-constraints.spec.mjs)

### R17 · 登记、改名和启停应用

- **TC-R17 正常及边界。** `POST /api/systems` 从两应用登记第三个，返回 201、有效 ID、停用和 PENDING。`PATCH/DELETE /api/systems/{id}` 改名、停用后用数据库读同一行，名称 191、编码 100 能保存，分页筛选把旧混合状态列为停用。 [R17ApplicationManagementContractTest 的 CreateReviseRemoveAndRestore、ValidBoundariesAndCurrentState](../../backend/src/test/java/com/municipal/rbaccore/r17/R17ApplicationManagementContractTest.java)
- **TC-R17 异常。** 无凭据、无权限及未知应用返回 401 或 403，重复编码 409，超限、空白、非法状态及矛盾更新返回 400。未配置启用条件返回 `ONBOARDING_INVALID`，数据库名称、启停和目录保留原值。已有配置的停启、原令牌和保留关系对应 TC-R20。 [R17ApplicationManagementContractTest 的 RejectUnauthorizedAndUnknown、AccessPrecedesInvalidInput、RejectConflictAndInvalidFields](../../backend/src/test/java/com/municipal/rbaccore/r17/R17ApplicationManagementContractTest.java)
- **TC-R17 浏览器和离线边界。** 构建渲染检查新增应用按钮的加号居中和文字间距、单一启停列、按状态筛选、登记后进入配置及启用失败。首次目录只登记 RBAC、课程独立接入另由 TC-R35、TC-R26 验证。 [R17 应用管理页面](../../frontend/render-tests/r17-applications.spec.mjs)

- 后端补充用例　[R17ApplicationPersistenceBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r17/R17ApplicationPersistenceBoundaryTest.java) · [R17ExternalIdentityContractTest](../../backend/src/test/java/com/municipal/rbaccore/r17/R17ExternalIdentityContractTest.java) · [R17ResourceContractTest](../../backend/src/test/java/com/municipal/rbaccore/r17/R17ResourceContractTest.java)
- 脚本补充用例　[test_r17_deployment_bindings](../../scripts/tests/test_r17_deployment_bindings.py)

### R18 · 登记和导入 API

- **TC-R18 正常。** `GET /api/systems/{id}/onboarding` 读目录和指纹，`POST .../import` 的合法 JSON 预览返回 `listDocuments` 且库中 API 数不变。`POST .../complete` 保存手工 API，停止旧路由后保留其 ID，权限关联明确转向不同 ID 的新路由。 [R18OnboardingContractTest 的 SnapshotAndReadOnlyImport、SaveManualRouteAndKeepPreviousIdentity、RevokeMappingAndRetainApi](../../backend/src/test/java/com/municipal/rbaccore/r18/R18OnboardingContractTest.java)
- **TC-R18 异常与边界。** 删除已有路由返回 400 `ONBOARDING_INVALID` 并保留原 API。白盒解析接受有效 YAML 及 1、1000 项，拒绝 0、1001 项、重复键、重复标识、缺字段、外链、坏方法结构与非法路径，解析失败用 `OPENAPI_INVALID` 表示。 [R18OnboardingContractTest](../../backend/src/test/java/com/municipal/rbaccore/r18/R18OnboardingContractTest.java) · [R18OpenApiImportBoundaryTest.R18_OpenApiGrammar](../../backend/src/test/java/com/municipal/rbaccore/r18/R18OpenApiImportBoundaryTest.java)
- **TC-R18 浏览器边界。** 预览后选部分操作、手工登记和停止旧路由通过构建渲染检查，真实浏览器登记后验证草稿保存才获取持久 ID。仍有部分坏规范只在白盒直接解析覆盖，预览空选、全选和同名操作覆盖没有同等的真实浏览器证据。 [R18 配置页渲染](../../frontend/render-tests/r18-onboarding.spec.mjs) · [R18 登记至保存浏览器](../../frontend/e2e/r18-structured.spec.mjs)

### R19 · 权限树和同应用映射

- **FullPower 领域测试。** 权限对象拒绝跨应用映射且保留自身关系，合法重提可恢复当前映射。 [满血映射不变量](../../backend/src/test/java/com/municipal/rbaccore/r19/R19FullPowerPermissionAggregateTest.java)

- **TC-R19 正常及状态。** 应用配置保存后核对原权限编码和 ID。资源入口读取树及映射，`PATCH /api/permissions/{id}` 分别保留未传字段、显式移回根级及停用。`PUT /api/permissions/{id}/apis` 保存、重复提交、清空并读回。 [R19OnboardingContractTest.R19_ConfigurationSaveRetainsPermissionIdentity](../../backend/src/test/java/com/municipal/rbaccore/r19/R19OnboardingContractTest.java) · [R19ResourceContractTest 的 ReadsTreesAndMappings、PersistsNodeAndMappingChanges](../../backend/src/test/java/com/municipal/rbaccore/r19/R19ResourceContractTest.java)
- **TC-R19 异常与边界。** 未知/重复关联、按钮父节点、自指/循环和非法类型拒绝。配置保存不支持启用 API 权限无有效映射，错误后读回原配置。跨应用父引用的损坏数据在读取时返回 409，不返回其他应用节点。实体和领域测试各检查同应用和树规则。 [R19OnboardingContractTest.R19_InvalidConfigurationReferences](../../backend/src/test/java/com/municipal/rbaccore/r19/R19OnboardingContractTest.java) · [R19ResourceContractTest.R19_RejectsInvalidInputAndTrees](../../backend/src/test/java/com/municipal/rbaccore/r19/R19ResourceContractTest.java) · [R19PermissionTreeIntegrityHttpTest](../../backend/src/test/java/com/municipal/rbaccore/r19/R19PermissionTreeIntegrityHttpTest.java) · [R19PermissionTreeEntityTest](../../backend/src/test/java/com/municipal/rbaccore/r19/R19PermissionTreeEntityTest.java) · [R19PermissionTreeAggregateTest](../../backend/src/test/java/com/municipal/rbaccore/r19/R19PermissionTreeAggregateTest.java) · [同应用和完整映射不变量](../../backend/src/test/java/com/municipal/rbaccore/r19/R19PermissionMappingAggregateTest.java)

- 后端补充用例　[R19PermissionCatalogHttpTest](../../backend/src/test/java/com/municipal/rbaccore/r19/R19PermissionCatalogHttpTest.java)
- 前端单元补充用例　[r19-resource-workspace](../../frontend/tests/r19-resource-workspace.test.mjs)
- 浏览器补充用例　[r19-prototype-alignment](../../frontend/e2e/r19-prototype-alignment.spec.mjs)
- 脚本补充用例　[test_r19_course_integration_fixture](../../scripts/tests/test_r19_course_integration_fixture.py) · [test_r19_onboarding_initialization](../../scripts/tests/test_r19_onboarding_initialization.py)

### R20 · 保存配置与校验启用

- **TC-R20 正常。** `POST /api/systems/{id}/onboarding/complete` 使用 `activate=false` 保存而保持停用，补齐登录项和业务映射后 `PATCH` 启用。即使没有授予角色也能启用，但未获资格的员工仍返回 403。授予后可登录，停用后新登录及原令牌权限请求拒绝，再启用以原配置放行。兼容两个确认字段的保存并启用，检查配置、现有角色及人员关联。 [R20OnboardingContractTest 的 SaveBeforeActivationAndOpenExplicitly、CloseLoginAndReopenWithoutChangingConfiguration、PublishAndUseDynamicCatalog](../../backend/src/test/java/com/municipal/rbaccore/r20/R20OnboardingContractTest.java)
- **TC-R20 异常与边界。** 无认证、无 API、缺可信根或非有效五级、缺选权 API 拒绝。指纹过期 409 `ONBOARDING_STALE`，不可用的 LOGIN、受控 API 失去有效映射、错误旧确认或不合规字段返回 400，核对持久状态。直接修改保存前的入参列表时，聚合的配置快照保持原值。诊断无凭据返回待处理，协议响应、网络错误、探测资格及会话清理由对应白盒用例验证。 [R20OnboardingContractTest 的 RejectActivationWithIneffectiveMapping、StaleInactiveAndLevelProtection、StableErrorCodes、PendingProbeAndRootLevel、ServiceConfirmationAndRoleApi](../../backend/src/test/java/com/municipal/rbaccore/r20/R20OnboardingContractTest.java) · [R20OnboardingMetadataBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r20/R20OnboardingMetadataBoundaryTest.java) · [R20IdentityProtocolProbeBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r20/R20IdentityProtocolProbeBoundaryTest.java)
- **TC-R20 浏览器。** 真实浏览器从配置新增角色后继续保存草稿并重读授权。构建渲染分别覆盖缺角色创建资格时编辑已有角色、读取失败重试、并发保留草稿及手动诊断清空凭据。 [R20 真实浏览器](../../frontend/e2e/r20-structured.spec.mjs) · [R20 构建渲染](../../frontend/render-tests/r20-onboarding.spec.mjs)

- 后端补充用例　[R20ExternalIdentityContractTest](../../backend/src/test/java/com/municipal/rbaccore/r20/R20ExternalIdentityContractTest.java)

### R21 · 跨应用隔离及浏览器来源

- **TC-R21 正常及范围。** 同一角色含两个应用的权限，保存当前应用的角色子集并再次读取，核对其他应用及人员角色关系仍在。撤回本应用 LOGIN 后旧令牌拒绝，移除操作目录后操作查询返回 404。 [R21OnboardingContractTest.R21_ReconfigureAndRevokeLogin](../../backend/src/test/java/com/municipal/rbaccore/r21/R21OnboardingContractTest.java)
- **TC-R21 边界。** 真实 `OPTIONS /auth/me` 依次在启用前、启用后、停用后返回 403、200、403，获准时返回精确 Origin。固定来源、不同来源和管理入口 CORS 通过外部 HTTP 测试核对。跨系统关系拒绝并保持原映射。空地址、含凭据或片段、大小写与端口边界另按值对象测试。 [R21_DynamicIdentityOrigin](../../backend/src/test/java/com/municipal/rbaccore/r21/R21OnboardingContractTest.java) · [R21ExternalIdentityContractTest](../../backend/src/test/java/com/municipal/rbaccore/r21/R21ExternalIdentityContractTest.java) · [R21IdentityOriginBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r21/R21IdentityOriginBoundaryTest.java)

- 后端补充用例　[R21ApplicationIdentityBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/infrastructure/persistence/entity/R21ApplicationIdentityBoundaryTest.java) · [R21JpaApplicationIsolationTest](../../backend/src/test/java/com/municipal/rbaccore/r21/R21JpaApplicationIsolationTest.java) · [R21ResourceContractTest](../../backend/src/test/java/com/municipal/rbaccore/r21/R21ResourceContractTest.java)
- 脚本补充用例　[test_r21_deployment_gateway](../../scripts/tests/test_r21_deployment_gateway.py)

### R22 · 返回同应用的有效角色和权限

- **Task 4 补项。** 真实 HTTP 核对当前节点显式允许的共享角色进入外部本人角色编码。据此触发的操作在实际路由权限缺失时拒绝，补授路由后用同一令牌可访问。 [部门角色与实际操作门禁](../../backend/src/test/java/com/municipal/rbaccore/r22/R22ExternalIdentityContractTest.java)

- **TC-R22-A、B 正常。** `GET /auth/me` 返回当前应用、主体与所授有效短码；同码跨应用仅输出本应用路由，重复角色来源只导出一次。改名不改编码，撤一个来源仍为 `allowed=true`，停用最后来源后立即从本人及短码查询中消失。 [R22ExternalIdentityContractTest.R22_ProjectsCurrentApplicationAndDeduplicatesRoleSources](../../backend/src/test/java/com/municipal/rbaccore/r22/R22ExternalIdentityContractTest.java)
- **TC-R22-C、D 异常与边界。** 任意已登记应用按实际数据发令牌及导出角色，撤去其唯一资格后原令牌读本人返回 403。不存在短码和管理端令牌访问外部本人已有 HTTP 检查。权限所属应用停用/待接入有白盒用例。真实 HTTP 另核对历史映射同时关联本应用和跨应用 API 时拒绝短码、管理端回读完整映射、修改启停字段保留原关联，显式修复后同一令牌重新取得资格。人员移出部门角色适用子树的持久关系和管理授权由 TC-R09 核对，当前缺同一场景的外部 `/auth/me` 角色和短码组合断言。 [R22ExternalIdentityContractTest.R22_RegisteredApplicationIsGeneric](../../backend/src/test/java/com/municipal/rbaccore/r22/R22ExternalIdentityContractTest.java) · [R22IdentityBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r22/R22IdentityBoundaryTest.java) · [身份受众和未知短码 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r03/R03ExternalIdentityContractTest.java) · [R09RoleTransferCleanupHttpTest](../../backend/src/test/java/com/municipal/rbaccore/r09/R09RoleTransferCleanupHttpTest.java)

- 脚本补充用例　[test_r22_course_audit_gateway](../../scripts/tests/test_r22_course_audit_gateway.py) · [test_r22_deployment_gateway](../../scripts/tests/test_r22_deployment_gateway.py)

### R23 · 按实际 API 和操作标识鉴权

- **TC-R23-G、H 全局权限集合。** [真实 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r23/R23ExternalIdentityContractTest.java)逐项比对集合、登录资格、受众、停用路由和撤权。[继承投影](../../backend/src/test/java/com/municipal/rbaccore/r41/R41InheritedExternalIdentityHttpTest.java)验证父角色贡献。[接入网关](../../scripts/tests/test_r23_deployment_gateway.py)核对上游缺字段、停用映射、依赖失效和精确路由。

- **TC-R23-A～D 正常和异常。** `GET /auth/api-permissions/{operationId}` 返回登记标识和精确方法、路径匹配结果。停用 API、撤映射、同路径错方法、另一应用同一路由均 `allowed=false`；未知及只登记在他应用返回 404，标识含空格返回 400 `INVALID_ARGUMENT`。条件角色门禁只限制配置中的角色，不受条件约束的对象操作仍允许接到业务鉴权。 [R23ExternalIdentityContractTest 的 ApiAuthorityUsesCurrentMapping、OnlyMatchesApplicationMethodAndTemplate、MixedOperationKeepsObjectBoundary](../../backend/src/test/java/com/municipal/rbaccore/r23/R23ExternalIdentityContractTest.java)
- **TC-R23-E、F 边界。** 一项必要 API 停用后多路由短码不再导出。MySQL 统计一次操作判定只查一次组织祖先。离线目录解析坏字段/坏 JSON 失败关闭，使用文件入口而无 HTTP。课程对象许可另见 TC-R25-H。 [R23ExternalIdentityContractTest 的 CoarseAuthorityFailsClosed、TeacherCreateCoversItsLookupPrerequisite、OperationReadsAuthorizationFactsOnce](../../backend/src/test/java/com/municipal/rbaccore/r23/R23ExternalIdentityContractTest.java) · [R23OperationCatalogBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r23/R23OperationCatalogBoundaryTest.java)

- 脚本补充用例　[test_r23_course_integration_fixture](../../scripts/tests/test_r23_course_integration_fixture.py) · [test_r23_deployment_gateway](../../scripts/tests/test_r23_deployment_gateway.py) · [test_r23_onboarding_initialization](../../scripts/tests/test_r23_onboarding_initialization.py)

### R24 · 外部目录分页

- **TC-R24-A、B 正常。** `GET /auth/departments` 从可信根逐层读取跨部门树，逐项核对根与子节点的精确字段和值。`GET /auth/departments/{departmentId}/users` 仅取实际部门直属人员和约定身份字段，在查询和人员调动后逐项比对结果。 [R24ExternalIdentityContractTest 的 DepartmentDirectoryTraversesOrganizationFromTrustedRoot、DepartmentUsersAreMinimalAndPermissionControlled](../../backend/src/test/java/com/municipal/rbaccore/r24/R24ExternalIdentityContractTest.java)
- **TC-R24-C 分页边界。** 对两个目录分别请求缺省页、`page=1`、`pageSize=1/100`、末页、末页后和 int32 最大页码，核对回显、总数、有序条目和空数组。分别对有效空集、关键词无匹配和单条结果核对 `total` 及 `items`。 [R24ExternalIdentityContractTest 的 DepartmentDirectoryPaginationClasses、DepartmentUsersPaginationClasses](../../backend/src/test/java/com/municipal/rbaccore/r24/R24ExternalIdentityContractTest.java)
- **TC-R24-D、E 异常及权限。** 两条路由各提交非法零值、负值、小数、非数字、int32 溢出、页大小 101 和 101 字符关键词，均返回 400 `INVALID_ARGUMENT`。有效 ID 但部门缺失或已删除返回 404，无令牌 401，只有三个入口中一个能力时另外两项 403。按请求标识从 MongoDB 回读对应的拒绝审计，核对 403 和拒绝标记。查人提供最小字段，超过安全整数上限返回 400。 [R24ExternalIdentityContractTest 的 RejectsInvalidPaginationOnEachDirectory、DirectoryAndUserLookupGrantsAreIndependent、UserLookupIsPermissionControlled、UserIdentityRejectsUnsafeInteger](../../backend/src/test/java/com/municipal/rbaccore/r24/R24ExternalIdentityContractTest.java)

- 脚本补充用例　[test_r24_course_identity_routes](../../scripts/tests/test_r24_course_identity_routes.py) · [test_r24_course_integration_fixture](../../scripts/tests/test_r24_course_integration_fixture.py)

### R25 · 使用课程本地档案登录

- **TC-R25-A 至 H。** [HTTP 探针](../../scripts/r25_course_login_probe.py)分别核对单档案、双档案、无档案、错选入口、错密、无准入、越权和原令牌撤权。[RBAC 身份测试](../../backend/src/test/java/com/municipal/rbaccore/r25/R25ExternalIdentityContractTest.java)核对通用登录资格不产生师生角色。[隔离夹具](../../scripts/tests/test_r25_course_integration_fixture.py)分开设置准入和本地档案。
- **TC-R25-I。** [课程浏览器](../../scripts/verify_course_browser.mjs)在两个原版入口分别验证跳转和拒绝。[导出测试](../../scripts/tests/test_r25_prepare_course_source.py)确认旧补丁不生效。[RBAC 配置提示](../../frontend/render-tests/r25-application-login.spec.mjs)检查本地身份与准入的说明。

### R26 · 首次课程身份分配

- **TC-R26-A/B，分类与合格管理员。** 首次接入走 `initialize_course_integration.py` 的预览和 `--apply`。规划用例 `headquarters_leader_and_ordinary_employee_are_teachers` 与 `branch_leader_is_student_and_same_admin_manages_both` 比较教师、学生和管理员的精确 ID 集合，验证分公司领导仍归学生，管理员与教师使用同一主体。来源缺失、组织不一致、初始管理员降级分别报 `SOURCE_MAPPING_INCOMPLETE`、`SOURCE_ORGANIZATION_MISMATCH`、`INITIAL_ADMIN_INVALID`。 [课程首次接入源码](../../scripts/initialize_course_integration.py) · [Python 规划测试](../../scripts/tests/test_r26_course_initialization.py)
- **TC-R26-C/D/E，绑定冲突、回执和中断重试。** `existing_matching_course_binding_is_preserved` 断言生成 SQL 无插入和更新，异类冲突及教师墓碑均拒绝，`receipt_does_not_reset_runtime_role_or_display_changes` 与 `source_change_invalidates_receipt` 分别断言回执摘要稳定和变化。部署首发另比较工号旧绑定原位转换、冲突和不重写。同名异编号的两库预览前后对照，以及课程库先提交后 RBAC 发布失败的真实故障恢复，需要专门的双库运行证据。脚本为离线入口，HTTP 不适用。 [本机规划与绑定测试](../../scripts/tests/test_r26_course_initialization.py) · [部署绑定测试](../../scripts/tests/test_r26_deployment_bindings.py) · [历史双库证据](../history/verification/implementation-evidence.md)

- 脚本补充用例　[test_r26_course_integration_cleanup](../../scripts/tests/test_r26_course_integration_cleanup.py)

### R27 · 记录认证与鉴权结果

- **TC-R27-A/B/C，登录、未认证、授权与业务结果。** 登录拒绝按 R02 核对。外部登录成功和损坏的 Bearer 各按响应请求 ID 查询唯一审计行，核对状态、事件、原因和身份。真实 `POST /api/roles` 创建返回 201，同一请求只写一条 `AUTHORIZATION`，日志状态为 201 且不含请求体。无令牌及已认证无权在 R28 的 HTTP 断言分别落一条 401 和 403。管理切面白盒把允许后的 400、404、409、500 判作已授权，范围拒绝仍为拒绝。外部身份查询以真实 404 验证允许标记。 [R27_RecordsExternalLoginAndInvalidSessionByRequestId](../../backend/src/test/java/com/municipal/rbaccore/r27/R27ExternalIdentityContractTest.java) · [角色创建 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r27/R27RoleAuditHttpTest.java) · [请求审计 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r28/R28AuditVisibilityHttpTest.java) · [切面边界](../../backend/src/test/java/com/municipal/rbaccore/r27/R27ManagedAuditTest.java) · [身份查询 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r24/R24ExternalIdentityContractTest.java)
- **TC-R27-D，外部核验和审计写故障。** `GET /auth/permissions/{permission}` 与 `GET /auth/api-permissions/{operationId}` 逐项断言已授和未授均为 200、只有对应权限事件，未授记录 `PERMISSION_NOT_GRANTED`。`R27_IsolatesAuditStorageFailure` 在隔离 MongoDB 的审计集合启用校验规则，令真实日志写入失败，HTTP 仍为原 200、403、401 并各产生运维事件，解除故障后恢复持久化。 [外部核验 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r27/R27ExternalIdentityContractTest.java) · [审计故障 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r27/R27AuditRecordingHttpTest.java)

- 后端补充用例　[R27RequestAuditBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/infrastructure/web/R27RequestAuditBoundaryTest.java)
- 浏览器补充用例　[r27-prototype-alignment](../../frontend/e2e/r27-prototype-alignment.spec.mjs)
- 脚本补充用例　[test_r27_course_audit_gateway](../../scripts/tests/test_r27_course_audit_gateway.py) · [test_r27_deployment_gateway](../../scripts/tests/test_r27_deployment_gateway.py)

### R28 · 控制日志可见性并脱敏

- **TC-R28-A，日志入口的交集权限。** `R28_RequiresGlobalScopeAndLogPermission` 通过 `GET /api/authorization-logs` 断言实际日志权与根范围同时成立时返回 200，部门内误授有日志权仍 403，其他账号无权时拒绝且按请求 ID 只记一次。另校验只有日志列表权限的根账号访问同一条日志的详情返回 403 且记录一次拒绝，访问人员也返回 403。日志列表仍提供全部系统目录。仅有登录权的根账号与无日志权的局部账号返回 403。匿名访问日志列表返回 401，每次拒绝按请求标识回读唯一审计。 [权限 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r28/R28AuditVisibilityHttpTest.java) · [应用目录 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r28/R28ExternalIdentityContractTest.java)
- **TC-R28-B/C，来源与脱敏。** `R28_RequestSourceIp` 从登录、允许、匿名和提前拒绝的请求 ID 读库，校验实际回环来源及伪造转发头无效，`R28ClientIpTest` 给出可信代理、单值、多值和非法 IP 的组件分支。真实日志请求验证原始查询串剥离，读库断言不泄漏口令或 JWT。历史空 IP 和后台无请求身份的行为以组件/序列化证据为主。 [可信 IP 边界](../../backend/src/test/java/com/municipal/rbaccore/infrastructure/web/R28ClientIpTest.java) · [写故障及字段脱敏](../../backend/src/test/java/com/municipal/rbaccore/r27/R27AuditRecordingHttpTest.java) · [后台调用边界](../../backend/src/test/java/com/municipal/rbaccore/r28/R28RequestAuditPrivacyTest.java)

- 脚本补充用例　[test_r28_deployment_gateway](../../scripts/tests/test_r28_deployment_gateway.py)

### R29 · 日志筛选与快照游标

- **TC-R29-A/C，分页边界、空集、非法输入。** 在 `GET /api/authorization-logs` 上，`R29_UsesDefaultAndInclusiveBatchLimits` 用 501 条夹具与实际数据库倒序 ID 逐项相比，默认 100、最小 1、最大 500，继续页恰剩 1 条、快照与 total 稳定、无下一页。空筛选返回空数组、总数 0、实际库快照 ID、无下一页且游标为 null。非法零值、501、分数、整型溢出、无效用户或判定、非 UTC 或反向时间一律 400 `INVALID_ARGUMENT`，`data=null`。 [日志查询 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r29/R29AuditSearchHttpTest.java)
- **TC-R29-B/D/E，筛选、游标和并发。** `R29_CombinesAuditFiltersWithHalfOpenTimeBounds` 在单维差异的候选中只保留同时满足用户 ID、用户名、应用、事件、判定和时间的行，时间起点包括、结束排除。HTTP 翻页保持 ID 集合、快照和总数，刷新可见新项。变更筛选或批量、改动服务签发游标签名的一个字符均返回 400 `INVALID_CURSOR`。MongoDB 组件测试延迟较小 ID 的事务提交，并用限时等待核对后续追加与旧快照的隔离。浏览器另走日志页的筛选、续批及重置，课程业务日志分页通过独立审计库验证。 [HTTP 与提交时序](../../backend/src/test/java/com/municipal/rbaccore/r29/R29AuditSearchHttpTest.java) · [游标签名边界](../../backend/src/test/java/com/municipal/rbaccore/r29/R29AuditCursorBoundaryTest.java) · [浏览器用例](../../frontend/e2e/r29-structured.spec.mjs) · [课程日志真实库](../../scripts/tests/test_r29_deployment_gateway.py)

- 前端单元补充用例　[r29-log-race](../../frontend/tests/r29-log-race.test.mjs) · [r29-log-systems](../../frontend/tests/r29-log-systems.test.mjs) · [r29-timezone](../../frontend/tests/r29-timezone.test.mjs)
- 脚本补充用例　[test_r29_course_audit_gateway](../../scripts/tests/test_r29_course_audit_gateway.py)

- **TC-R29-F/G，详情与恢复。** 已授权时按日志 ID 回读详情并核对来源 IP 和北京时间。仅有列表权限时隐藏按钮，直接访问仍返回 403。断连演练检查 401、403、503 和恢复后的读写，模拟不完整恢复的组件测试另验序号缺失。 [详情布局及权限](../../frontend/e2e/r29-prototype-alignment.spec.mjs) · [详情 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r29/R29AuditSearchHttpTest.java) · [不完整恢复](../../backend/src/test/java/com/municipal/rbaccore/r29/R29AuditStoreRecoveryTest.java)

### R30 · 按授权进入页面与使用操作

- **TC-R30，导航准入、只读与撤权。** Vue 实际页面从登录、侧栏和直达路由操作。导航白盒 `导航仅请求一次本人能力，下一导航仍读取最新撤权结果` 断言 `/api/me` 重读和路由重定向。构建渲染模拟资源只读、无映射读权和保存收到 403，分别断言隐藏、无权请求缺席及立即刷新能力。无权写的服务端结果由 R05/R08 HTTP 契约验证。 [导航单测](../../frontend/tests/r30-navigation.test.mjs) · [页面构建渲染](../../frontend/render-tests/r30-permission-actions.spec.mjs) · [管理授权 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r05/R05ManagementAuthorizationHttpTest.java)
- **TC-R30，失败、零项与布局。** 读取失败不会把旧映射或零项当成功，撤权后旧按钮关闭，恢复可重试。独立 Chrome 场景在 390–1280 px 检验管理路由可见及无页面横向溢出，通过真实 `GET/PUT /api/users/{id}/roles` 在模拟失败后回读原授权 `[4]`，重试成功后回读 `[4,8]`。页面提示、布局和浏览器状态需要浏览器断言，后端 HTTP 只验证实际权限和持久状态。 [资源视图单测](../../frontend/tests/r30-resource-workspace.test.mjs) · [浏览器验收](../../frontend/e2e/r30-structured.spec.mjs)

- 后端补充用例　[R30FrontendWorkspaceBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r30/R30FrontendWorkspaceBoundaryTest.java) · [R30RoleWorkbenchHttpTest](../../backend/src/test/java/com/municipal/rbaccore/r30/R30RoleWorkbenchHttpTest.java)
- 前端单元补充用例　[r30-audit](../../frontend/tests/r30-audit.test.mjs) · [r30-department-workspace](../../frontend/tests/r30-department-workspace.test.mjs) · [r30-management](../../frontend/tests/r30-management.test.mjs) · [r30-member-list](../../frontend/tests/r30-member-list.test.mjs) · [r30-role-workspace](../../frontend/tests/r30-role-workspace.test.mjs) · [r30-workspaces](../../frontend/tests/r30-workspaces.test.mjs)
- 页面渲染补充用例　[r30-applications](../../frontend/render-tests/r30-applications.spec.mjs) · [r30-login-render](../../frontend/render-tests/r30-login-render.spec.mjs)
- 浏览器补充用例　[r30-prototype-alignment](../../frontend/e2e/r30-prototype-alignment.spec.mjs)

### R31 · 保留跨应用选权草稿

- **TC-R31，应用切换、摘要和完整集合。** 在角色页配置权限，构建渲染用例验证第一应用显示 1 项、第二应用显示 2 项，过滤候选不改变已选摘要，保留停用的已选项并确认一次整体 PUT `[10,22,23]`。读取中、失败、确实零项分别呈现，重试保持授权，晚响应不覆盖当前系统且提交完整集合。另用相同编码的两个菜单验证跨应用独立移除、搜索无结果保留摘要、撤销前不写入、确认后只提交一次空集合。重新打开后两个应用均显示零项。此处使用真实 Vue 和模拟 HTTP，未连接 MySQL。整体集合服务端行为参见 R14。 [三组渲染用例](../../frontend/render-tests/r31-permission-summary.spec.mjs) · [角色维护 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r14/R14RoleMaintenanceHttpTest.java)

### R32 · 菜单与登录资格选权

- **TC-R32-A/B/C/I。** HTTP 验证新目录登录与业务菜单同级、外部登录编码、未配置登录标记、旧回执复用、角色权限、API 映射和日志详情随菜单读取，人员和部门菜单基础路由、细粒度只读兼容、缺按钮和越界拒绝。回读越界目标的角色集合确认无写入。 [目录、登录和菜单 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r32/R32PermissionNavigationHttpTest.java)
- **TC-R32-D/E/G。** HTTP 验证只读角色摘要的名称、类型及跨应用登录标记。浏览器渲染使用固定响应验证旧课程目录与自定义登录编码均独立置顶、菜单对齐、业务祖先保留、折叠、显式选择、只读兼容、授权刷新和失权数据清除。资源目录和角色选权渲染用例核对基础查看项不重复列出、按查看名称搜索菜单、读取详情往返及只提交人员菜单 ID。平铺目录渲染用例验证操作可展开和搜索，单独勾选操作只添加其原 ID。树与导航单元测试核对六个菜单的顺序、旧平铺目录的六组操作与已有父级保留、失效映射、跨应用显示和实际读取判定。 [角色已选名称 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r32/R32RolePermissionLabelsHttpTest.java) · [权限树渲染](../../frontend/render-tests/r32-permission-tree.spec.mjs) · [导航渲染](../../frontend/render-tests/r32-navigation.spec.mjs) · [树单元](../../frontend/tests/r32-permission-tree.test.mjs) · [导航单元](../../frontend/tests/r32-navigation.test.mjs)
- **TC-R32-F。** 离线测试核对首次 SQL 中 `LOGIN` 与四个业务菜单、两个独立操作均无上级，登录资格没有子项。逐项检查业务父级、角色授予与 API 映射，验证非法父级、环和旧回执复用。不连接数据库。 [课程首次目录](../../scripts/tests/test_r32_course_permission_tree.py)
- **TC-R32-H。** 离线检查虚构验收数据的父级、管理员菜单授权和人员读取映射。真实浏览器用例连接隔离的验收服务，核对后端六个菜单及管理员直接授权，展开人员管理菜单并检查两个读取接口和独立新增按钮。 [验收数据生成](../../scripts/tests/test_r32_course_permission_tree.py) · [真实菜单与读取映射](../../frontend/e2e/r32-structured.spec.mjs)

### R33 · 查本人及人员有效权限

- **TC-R33-A，本人与人员有效权限并集及来源。** `R33EffectivePermissionHttpTest` 在隔离 MySQL 中经 Controller 验证：同一权限多角色时只出现一次并保留两个来源角色；人员详情返回直接权限与来源、已授角色和关联应用状态，并用 `login` 标记登记的登录资格。本人入口使用 `/api/me/permissions`，人员入口使用 `/api/users/{id}/permissions`。 [有效权限 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r33/R33EffectivePermissionHttpTest.java)
- **TC-R33-B，提交后重算与停用。** 同例撤单个来源仍保留权限，撤完全部来源即失效，旧JWT下一请求重算；停用角色仅移除其来源，停用外部应用仅移除该应用权限而保留 RBAC 权限；部门可用角色关系由拒绝改为允许时即时生效。独立人员详情权获授后跨部门可读，撤回后原令牌返回 403。覆盖未知人员 404、无有效权限空集合。前端覆盖跨部门详情、无权隐藏、403、500、已授角色状态和会话失效。 [权限渲染](../../frontend/render-tests/r33-effective-permissions.spec.mjs) · [真实浏览器独立授权验证](../../frontend/e2e/r33-structured.spec.mjs)
- **TC-R33-D，本人权限导航。** Chrome 构建渲染使用模拟 HTTP，验证仅有登录资格时也可从侧栏进入「我的权限」。同时具备人员目录、角色目录及审计读取权时，「个人中心」作为最后一组独立展示，「人员管理」位于「组织管理」。进入后才加载本人权限，支持直接刷新。导航校验失败或详情读取时确认撤回登录资格，均回到登录页。 [本人权限渲染](../../frontend/render-tests/r33-effective-permissions.spec.mjs)
- **验证范围。** 人员详情已在真实浏览器连接隔离后端验证。本人菜单路由和读取失败界面以模拟 HTTP 验证。

### R39 · 新增员工

- **TC-R39-A/B，写入与脱敏。** `R39PersonnelCreateHttpTest` 验证：有权者在管理子树内新增，工号/姓名去空白、部门与可选手机号岗位落库，响应不含口令或手机号，口令只存BCrypt哈希；空白手机号存空值。前后端校验口令上限为 72 个 UTF-8 字节，覆盖未超限和超限的多字节口令。缺新增API返回403 PERMISSION_DENIED；越界部门返回403 MANAGEMENT_SCOPE_DENIED；共同根范围请求未知部门404；工号或手机号冲突、非法输入均整体回滚且用户数不变。前端渲染核对新增入口仅在具备写API时显示，提交归一化字段并刷新列表。渲染及端到端覆盖新增后直接分配初始角色，渲染额外覆盖跳过分配。人员目录回读电话号码。 [新增员工 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r39/R39PersonnelCreateHttpTest.java) · [新增员工渲染](../../frontend/render-tests/r39-create-user.spec.mjs) · [真实浏览器新增及回读](../../frontend/e2e/r39-structured.spec.mjs)
- **未验证：** 并发唯一冲突的独立注入、课程档案同步（课程为独立库，本入口不触碰）。

### R40 · 人员列表管理员前置排序

- **TC-R40-A，管理员置顶与稳定分页。** `R40InitialAdministratorOrderingHttpTest.R40_InitialAdminOrdering` 在真实导入的万人库中按 `import_sources` 的 BOOTSTRAP 来源识别管理员，验证自定义工号仍固定首位、跨页ID无重复、选择不含管理员的部门直属筛选后不插回且其余按 ID 升序。 [管理员排序](../../backend/src/test/java/com/municipal/rbaccore/r40/R40InitialAdministratorOrderingHttpTest.java)
- **TC-R40-B，缺少初始化来源。** `R40_WithoutBootstrapSource` 暂时将来源改为普通员工，通过 HTTP 读取首页两条，与数据库按 ID 升序选取的前两条核对，最后恢复来源。

### R34 · 显式导入账号及组织

- **TC-R34-A/B，真实 MySQL 显式导入。** 隔离空库通过 `ImportUseCase` 读真实工作簿，`importsCompletePopulationIntoMySql` 断言 111 条组织来源、110 个有效部门、10000 名员工和独立管理员、文件摘要与来源行映射。比较 BCrypt 哈希和口令资格，同口令不同盐。 [真实 MySQL](../../backend/src/test/java/com/municipal/rbaccore/r34/R34ImportJpaContractTest.java) · [入口复现](../initialization.md)
- **TC-R34-C/D/E，来源、配置和持久化失败。** 工作簿和输入边界检查前导零、稀疏记录、标识碰撞、缺必填字段、缺父、循环、多根和重名。库测试检查缺口令、排序规则失配、非空无来源和来源漂移。触发员工插入的 1062 后人员、部门与来源均为 0，去除故障后同一来源导入并逐行核对；非唯一约束故障也验证整体回滚。SQL 与 CLI 入口是显式离线操作，无业务 Controller。 [工作簿规划](../../backend/src/test/java/com/municipal/rbaccore/r34/R34WorkbookImportPlannerTest.java) · [输入边界](../../backend/src/test/java/com/municipal/rbaccore/r34/R34ImportInputBoundaryTest.java) · [MySQL 拒绝与重试](../../backend/src/test/java/com/municipal/rbaccore/r34/R34ImportJpaContractTest.java)

- 后端补充用例　[R34ImportPasswordConfigurationTest](../../backend/src/test/java/com/municipal/rbaccore/config/R34ImportPasswordConfigurationTest.java) · [R34WorkbookFileBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/infrastructure/excel/R34WorkbookFileBoundaryTest.java) · [R34BootstrapCredentialsBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r34/R34BootstrapCredentialsBoundaryTest.java) · [R34ExcelImportTest](../../backend/src/test/java/com/municipal/rbaccore/r34/R34ExcelImportTest.java) · [R34ExcelReaderBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r34/R34ExcelReaderBoundaryTest.java) · [R34ExcelSourceTest](../../backend/src/test/java/com/municipal/rbaccore/r34/R34ExcelSourceTest.java) · [R34ImportPolicyBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r34/R34ImportPolicyBoundaryTest.java) · [R34ImportReadBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r34/R34ImportReadBoundaryTest.java) · [R34SourceCellsJsonTest](../../backend/src/test/java/com/municipal/rbaccore/r34/R34SourceCellsJsonTest.java)

### R35 · 预检、首次授权和重复执行

- **TC-R35-A/B，预检与首次授权。** 首次授权由独立命令行显式运行。`R35BootstrapCommandTest` 校验 CSV、已有路径和格式拒绝、输出回执及关闭上下文，依赖通过替身隔离。实际 MySQL 夹具预检只读并核对 1、64、106、72、9758 的角色计划，成功发布后核对 5 角色、10001 条关联、1 个 RBAC 应用和 1 份回执。离线步骤无 Controller。 [命令入口测试](../../backend/src/test/java/com/municipal/rbaccore/r35/R35BootstrapCommandTest.java) · [首次授权数据库断言](../../backend/src/test/java/com/municipal/rbaccore/shared/ManagementHttpFixture.java)
- **TC-R35-C/D/E，合法重跑与失败。** `R35_DoesNotRestoreAdjustedGrants` 调真实库的首次授权用例，检查 `alreadyInitialized=true`、0 个新分配，口令哈希、账号状态、部门、角色及资源均保留调整后的值，回执仍只有一份。`R35_BootstrapPreflightRejectsStoredSourceDrift` 对数据库缺源、摘要、行号、绑定和来源类型损坏返回 `BOOTSTRAP_CONFLICT`。计划边界检查失配回执、已有人工修改，以及无回执的旧目录。实际初始化夹具分别在写人员角色和插入最终回执时注入 MySQL 1062。两次失败均核对应用、API、权限、角色、人员角色、角色权限和回执为空，保留 10001 个账号。解除故障后重试成功。 [真实服务与 MySQL](../../backend/src/test/java/com/municipal/rbaccore/r35/R35BootstrapAuthorizationHttpTest.java) · [回执与边界测试](../../backend/src/test/java/com/municipal/rbaccore/r35/R35InitializationPolicyBoundaryTest.java) · [首次写入故障与重试](../../backend/src/test/java/com/municipal/rbaccore/shared/ManagementHttpFixture.java)

- 后端补充用例　[R35CatalogGranularityTest](../../backend/src/test/java/com/municipal/rbaccore/r35/R35CatalogGranularityTest.java) · [R35InitializationAdapterBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r35/R35InitializationAdapterBoundaryTest.java) · [R35InitializationReadBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r35/R35InitializationReadBoundaryTest.java) · [R35InitialRoleRulesTest](../../backend/src/test/java/com/municipal/rbaccore/r35/R35InitialRoleRulesTest.java) · [R35PlannerProviderFailureTest](../../backend/src/test/java/com/municipal/rbaccore/r35/R35PlannerProviderFailureTest.java)

### R36 · 策略切换、契约与依赖

- **TC-R36-A/B，装配与依赖。** `R36BackendStrategyTest` 分别以 Structured、DDD、Functional、FullPower 和未知配置装配产品、首次授权和离线导入，断言单策略、拒绝错误值。ArchUnit/源码断言核对共享 Controller 只引用端口、DDD 不访问 JPA/实体、领域仓储不引技术模型、公共基础设施与策略隔离、Functional 核心不依赖框架或其他策略，FullPower 聚合和领域仓储不依赖框架，四套实现不互相引用。装配拒绝早于建连，无业务 HTTP。 [策略装配](../../backend/src/test/java/com/municipal/rbaccore/r36/R36BackendStrategyTest.java) · [依赖约束](../../backend/src/test/java/com/municipal/rbaccore/r36/R36ArchitectureDependencyTest.java)
- **TC-R36-C，契约和路由边界。** 比对 YAML/JSON 解析树并对声明的网络错误码做契约断言。真实 Controller 测试以未知路径及错误方法验证 404/405 和稳定错误外壳。各策略共享套件，用同一断言集合评估响应。前端应用只构建一份。 [OpenAPI 语义一致](../../backend/src/test/java/com/municipal/rbaccore/r36/R36OpenApiSourceContractTest.java) · [真实路由错误](../../backend/src/test/java/com/municipal/rbaccore/r36/R36HttpRouteErrorTest.java)

- 后端补充用例　[R36DecimalBindingContractTest](../../backend/src/test/java/com/municipal/rbaccore/r36/R36DecimalBindingContractTest.java) · [R36LegacyArchitectureBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r36/R36LegacyArchitectureBoundaryTest.java) · [R36ManagementErrorSchemaTest](../../backend/src/test/java/com/municipal/rbaccore/r36/R36ManagementErrorSchemaTest.java) · [R36OptionalInputBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r36/R36OptionalInputBoundaryTest.java) · [R36SharedErrorContractTest](../../backend/src/test/java/com/municipal/rbaccore/r36/R36SharedErrorContractTest.java)
- 脚本补充用例　[test_r36_accept_runtime](../../backend/scripts/tests/test_r36_accept_runtime.py)

### R37 · 事务、锁和字段映射

- **TC-R37-A，静态事务对照。** 核对四套 Service 入口的事务注解、作用范围和隔离。日志追加由 MongoAuditStore 独立开启 MongoDB 会话事务。后端设计还列明根锁、锁后权限重读与独立审计写入的传播边界。逐入口 MySQL 会话隔离仍以实际行为证据为限。 [事务与一致性](../backend-design.md#9-事务与一致性)
- **TC-R37-B，实际并发和失败回滚。** 候选总数与条目同快照、并发等待后重新授权分别见 R12、R16。人员、角色、部门、权限 API 和应用配置的真实 HTTP 注入 MySQL 保存失败，断言稳定 409 或 500，配置、角色和绑定不发生部分写入。JPA 测试以真实 1062、1452 和 1048 验证重名、外键与必填引用。 [候选 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r12/R12AssignableRolesPaginationHttpTest.java) · [锁后复核](../../backend/src/test/java/com/municipal/rbaccore/r16/R16PersonnelMaintenanceProtectionTest.java) · [角色回滚](../../backend/src/test/java/com/municipal/rbaccore/r37/R37RoleWriteTransactionHttpTest.java) · [配置回滚](../../backend/src/test/java/com/municipal/rbaccore/r37/R37OnboardingContractTest.java) · [JPA 约束](../../backend/src/test/java/com/municipal/rbaccore/r37/R37JpaTransactionBoundaryTest.java)
- **TC-R37-C，映射边界。** 真实 CloneFactory 生成结果检查五类不可变身份响应完整构造、角色更新保留缺省值、权限父级区分缺省与显式 null，实际人员查询比对数据库工号、姓名、岗位和部门。直接处理器字节码和空值语义使用组件断言。 [CloneFactory 映射](../../backend/src/test/java/com/municipal/rbaccore/r37/R37CloneFactoryMappingTest.java) · [人员回读与回滚](../../backend/src/test/java/com/municipal/rbaccore/r37/R37PersonnelWriteAndMappingHttpTest.java)

- 后端补充用例　[R37ErrorFallbackTest](../../backend/src/test/java/com/municipal/rbaccore/api/shared/error/R37ErrorFallbackTest.java) · [R37WriteErrorTranslationTest](../../backend/src/test/java/com/municipal/rbaccore/infrastructure/persistence/ddd/R37WriteErrorTranslationTest.java) · [R37DepartmentWriteRollbackHttpTest](../../backend/src/test/java/com/municipal/rbaccore/r37/R37DepartmentWriteRollbackHttpTest.java) · [R37EntityMutationBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r37/R37EntityMutationBoundaryTest.java) · [R37GeneratedPatchMappingTest](../../backend/src/test/java/com/municipal/rbaccore/r37/R37GeneratedPatchMappingTest.java) · [R37RequiredEntityFieldsTest](../../backend/src/test/java/com/municipal/rbaccore/r37/R37RequiredEntityFieldsTest.java) · [R37ResourceContractTest](../../backend/src/test/java/com/municipal/rbaccore/r37/R37ResourceContractTest.java)

### R38 · 环境和原资料边界

- **TC-R38-A/B，启动与隔离配置。** 历史双策略产品包曾在空隔离库因缺表拒绝启动，启动后表数仍为零。本轮四策略套件核对配置和模型，不计作四个产品包空库启动实测。配置守卫逐项对照正确库、非本地测试库、错误库名、自动 DDL、旧初始化和凭据。在 Hibernate 模型专库中按名称核对 18 张映射表、核心外键与联合主键。首次建库 SQL 另有授权缓存版本表。Python 验收脚本拒绝试图覆盖数据源的 Spring 或 JVM 配置，敏感参数不输出。另有健康及 Prometheus 的真实 HTTP 断言。 [运行库守卫](../../backend/src/test/java/com/municipal/rbaccore/r38/R38RuntimeDatabaseBoundaryTest.java) · [MySQL 元数据](../../backend/src/test/java/com/municipal/rbaccore/r38/R38JpaSchemaContractTest.java) · [隔离验收脚本](../../backend/scripts/tests/test_r38_accept_runtime.py) · [健康 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r38/R38ManagementHealthHttpTest.java)
- **TC-R38-C，维护资料边界。** 通过原件哈希、课程来源目录与固定提交、证据记录和 Git 差异检查，确认资料可追溯。源码边界测试核对旧产物已移除、构建部署入口存在，真实导入测试比对来源文件摘要；原件留存和课程来源版本属于静态验收，不适用模拟 HTTP。 [工程产物边界](../../backend/src/test/java/com/municipal/rbaccore/r38/R38RuntimeArtifactBoundaryTest.java) · [课程来源](../course-integration.md) · [资料来源](sources.md)

- 后端补充用例　[R38RuntimePasswordConfigurationTest](../../backend/src/test/java/com/municipal/rbaccore/config/R38RuntimePasswordConfigurationTest.java) · [R38ImportConfigurationTest](../../backend/src/test/java/com/municipal/rbaccore/r38/R38ImportConfigurationTest.java) · [R38ModelDatabaseGuardTest](../../backend/src/test/java/com/municipal/rbaccore/r38/R38ModelDatabaseGuardTest.java) · [R38RuntimeCommandBoundaryTest](../../backend/src/test/java/com/municipal/rbaccore/r38/R38RuntimeCommandBoundaryTest.java)
- 脚本补充用例　[test_r38_jacoco_evidence](../../backend/scripts/tests/test_r38_jacoco_evidence.py) · [test_r38_course_initialization](../../scripts/tests/test_r38_course_initialization.py) · [test_r38_deployment_bindings](../../scripts/tests/test_r38_deployment_bindings.py) · [test_r38_deployment_gateway](../../scripts/tests/test_r38_deployment_gateway.py)

### R43 · 高频读缓存

- **TC-R43-A，命中、隔离和 TTL。** 同一版本的重复请求检查 Redis 命中，TTL 到期检查未命中。分别覆盖多个账号、同一账号的两个应用、同版本并行读取和角色继承写入后重算。 [有效权限缓存](../../backend/src/test/java/com/municipal/rbaccore/r43/R43EffectivePermissionCacheHttpTest.java) · [应用身份缓存](../../backend/src/test/java/com/municipal/rbaccore/r43/R43ApplicationIdentityCacheHttpTest.java)
- **TC-R43-B，回滚、并发和故障。** MySQL 同事务的版本读取覆盖并发撤权前后的读快照。暂停 Redis 连接并提交撤权，恢复原 Redis 后立即读到新权限。两个应用实例共享缓存与数据库，写入另一个实例后回读。暖缓存下的 RBAC2 违规写回滚并保留原版本及授权，解除规则后合法提交即时生效。 [有效权限缓存](../../backend/src/test/java/com/municipal/rbaccore/r43/R43EffectivePermissionCacheHttpTest.java) · [Redis 不可用](../../backend/src/test/java/com/municipal/rbaccore/r43/R43CacheRedisUnavailableHttpTest.java)
- **TC-R43-C，外部准入及冷暖基线。** 业务权限撤回、登录资格撤回及应用停用均使用真实管理写入口；覆盖旧令牌和新签发。测量两条管理和三条外部读路径的等量冷暖 HTTP、命中、延迟及 ORM 查询。 [管理读基线](../../backend/src/test/java/com/municipal/rbaccore/r43/R43CacheBaselineHttpTest.java) · [外部应用测试](../../backend/src/test/java/com/municipal/rbaccore/r43/R43ApplicationIdentityCacheHttpTest.java) · [缓存策略](../cache-policy.md)
- **TC-R43-D，业务调用量与选路。** 用真实管理端和课程端完成五类角色工作流。从 RBAC 后端的成功读请求计数识别反复调用的路径，并核对课程网关转发与直接门禁的区别。结合独立冷暖基线选择投影。 [业务工作流](../../frontend/e2e/r43-cache-workload.spec.mjs) · [抽样结果与复跑](../cache-policy.md#业务调用量抽样)

### R44 · 人员数据与授权关系保护

- **TC-R44-01 至 03，口令、密文、索引和配置。** 新增员工使用 BCrypt，工号和手机号登录定位同一身份，姓名按字面匹配。核对 SQL 密文、原始导入行保护和缺失、重复或错误密钥。 [真实 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r44/R44ProtectedHttpTest.java) · [保护组件](../../backend/src/test/java/com/municipal/rbaccore/r44/R44PersonnelProtectionTest.java) · [密钥配置](../../backend/src/test/java/com/municipal/rbaccore/r44/R44ProtectionConfigurationTest.java) · [导入来源](../../backend/src/test/java/com/municipal/rbaccore/r44/R44SourceProtectionTest.java)
- **TC-R44-04 至 07，完整性、审计、回滚及并发。** 管理登录拒绝不可信人员或授权关系，按请求标识回读审计。角色筛选分页和部门角色配置也需校验关联。验证并发新增冲突、RBAC2 写入回滚及成功授权更新与登录并发。 [签名](../../backend/src/test/java/com/municipal/rbaccore/r44/R44FactIntegrityTest.java) · [真实 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r44/R44ProtectedHttpTest.java) · [关联查询与写入](../../backend/src/test/java/com/municipal/rbaccore/r44/R44RoleMembershipHttpTest.java)
- **TC-R44-08，契约与部署。** 真实完整性错误码属于 OpenAPI，YAML 和派生 JSON 语义一致。首次部署生成独立密钥，校验并渲染保护版本。 [真实 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r44/R44ProtectedHttpTest.java) · [契约同源](../../backend/src/test/java/com/municipal/rbaccore/r36/R36OpenApiSourceContractTest.java) · [部署入口](../../backend/scripts/tests/test_r44_swarm_protection.py)

[完整用例及数据边界](personnel-protection-cases.md)

### R45 · 满血版响应式身份

- **TC-R45-A/B，受众、授权与路由。** 以管理和外部 JWT 分别查询本人，核对两条路由计数、R2DBC 分配和 Hibernate 语句数。跨受众返回 401。预热后停用已指定的登录短码，同一令牌下一次请求返回 403。分别检查已登记来源与未知来源。
- **TC-R45-C，等待超时和取消。** 占用人员表使 HTTP 等待超时，核对 500 INTERNAL_ERROR。另取消应用订阅并观察事务取消信号，解除锁后连接归还、请求恢复。代理断连不在这项断言内。
- **TC-R45-D，分页与对照。** 目录继续通过 MVC 核对首批、越界与非法参数。吞吐和延迟单独用[对照脚本](../../backend/scripts/compare-reactive-identity.py)测量，见[对应版本的记录](../testing-acceptance.md#task18-reactive)。

[响应式真实 HTTP 与事务测试](../../backend/src/test/java/com/municipal/rbaccore/r45/R45ReactiveIdentityHttpTest.java)
