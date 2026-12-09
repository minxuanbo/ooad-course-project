# 课程统一登录用例

课程 `POST /login` 用 `account` 和 `password` 请求 RBAC 凭据校验及课程应用准入。准入成功后，课程按 RBAC 返回的 `subject` 读取本地 `user_id` 绑定。`POST /login` 的 `user` 与课程 `GET /me` 返回可用的 `teacherId`、`studentId` 和统一 `userId`。页面据此进入工作区或提示身份待分配。 [课程身份与排查](../course-integration.md)

| 用例 | 前置与操作 | 预期结果 |
| --- | --- | --- |
| TC-R25-A 只有一种本地身份 | 分别用仅绑定教师、仅绑定学生的账号，经统一表单登录，再读取课程 `/me`。分别使用匹配该 RBAC 账号的工号或手机号。 | 登录与 `/me` 均返回 200，两者指向同一统一主体。教师仅返回 `teacherId`，学生仅返回 `studentId`。页面直接进入对应工作区。 |
| TC-R25-B 没有身份或同时拥有两种身份 | 账号凭据与课程 `LOGIN` 均有效。准备一个仅获授课程 LOGIN 且无 RBAC 师生角色及本地档案的员工，再准备同时绑定教师和学生的主体。分别登录并读取本人信息。 | 两类账号均可登录。无档案时两个本地 ID 为空，页面显示“已登录”并提示联系课程管理员核对绑定。两档案均匹配时返回两个 ID，显示“选择工作台”，可从工作区返回入口选择另一种身份。 |
| TC-R25-C 凭据无效 | 分别输入错误口令、找不到的 RBAC 账号、已停用账号或无法唯一匹配的账号。 | RBAC 返回 401 `LOGIN_FAILED`。课程返回 401 `UNAUTHORIZED`，提示账号或密码错误，响应中没有 `accessToken`。 |
| TC-R25-D 课程应用准入失败 | 凭据有效。分别停用课程应用、使用户失去有效课程 `LOGIN`，再请求登录。 | RBAC 返回 403 `APPLICATION_ACCESS_DENIED`，课程返回 403 `FORBIDDEN`，响应中没有 `accessToken`。 |
| TC-R25-E 本地身份独立于角色编码与旧字段 | 对仍有课程 `LOGIN` 的账号，分别使用通用登录角色、与档案类型不同的角色编码、缺少同类型角色的授权。另向课程 `/login` 发送旧客户端的 `teacher` 或 `student` 值。 | 可用工作区由当前主体的课程档案决定。RBAC 外部身份仍按授权返回实际角色编码。同一主体使用不同旧 `role` 值时返回相同档案 ID。 |
| TC-R25-F 与其他主体的绑定冲突 | 让登录账号的输入编号与某一教师或学生档案编号相同，但该档案已绑定至另一主体。用有效凭据与 `LOGIN` 登录，两主体分别读取 `/me`。 | 登录继续成功，按当前主体自己的绑定返回可用工作区。候选档案仍关联原主体，另一主体的档案从未出现在当前主体响应中。 |
| TC-R25-G 空绑定与重复登录 | 为登录账号准备同编号教师档案的空字符串 `user_id`，以及学生档案的 `NULL` 或空字符串 `user_id`。`NULL` 代表学生名册新增或导入后的初始状态。重复登录，并用已有绑定的账号作对照。 | 两类账号均可登录。空绑定保持原值，对应本地 ID 为空。已有绑定始终返回同一个本地档案 ID。 |
| TC-R25-H 业务授权独立于应用准入 | 分别以仅有 `LOGIN` 的普通教师、具有 `CV` 权限的课程管理员，以及已登录但无该业务身份的人员访问相应资源。 | 具有 `CV` 的管理员可读全局课程列表。其他课程资源依照操作权限、任课或选课等对象规则判断。 |
| TC-R25-I 管理端提示和课程页面分流 | 检查 RBAC 应用配置的登录资格说明。用无身份、单一身份及双身份账号登录课程，并访问对应或缺少档案的工作区路由。 | RBAC 说明登录资格的应用准入用途及授权入口。课程表单接收工号或手机号及密码。页面按本地档案分流，直接访问工作区也校验档案，管理页面继续按权限放行。 |

课程 HTTP 探针可连接本机隔离的 Structured 或 DDD 实例。夹具测试核对账号、角色及绑定数据。课程补丁内的 `R42LoginContractTest`、`EntryView.test.ts` 和 `router.auth.test.ts` 验证课程契约、工作台分流与路由。课程浏览器探针通过真实请求执行页面分流。RBAC HTTP 测试验证应用准入与角色投影，管理端渲染测试核对提示内容。 [HTTP 探针](../../scripts/r25_course_login_probe.py) · [联调入口](../../scripts/verify_course_integration.py) · [夹具测试](../../scripts/tests/test_r25_course_integration_fixture.py) · [课程测试补丁](../../integrations/course/course-unified-login.patch) · [课程浏览器验证](../../scripts/verify_course_browser.mjs) · [RBAC HTTP 测试](../../backend/src/test/java/com/municipal/rbaccore/r25/R25ExternalIdentityContractTest.java) · [管理端渲染测试](../../frontend/render-tests/r25-application-login.spec.mjs)

源码准备测试在独立的 Git 工作树中验证三份课程补丁依次应用。 [源码准备测试](../../scripts/tests/test_r25_prepare_course_source.py)

首次接入建立初始名单的可信绑定。TC-R25-G 验证登录如何处理未绑定学生档案。后续新增或导入时新建的学生档案初始未绑定，目前没有在线建立学生绑定的课程功能。 [课程档案与工作台](../course-integration.md#课程统一登录与工作区)

角色继承引入后，继续核对外部身份的角色编码、有效 `LOGIN` 与课程本地档案分流。 [RBAC1 角色层级任务](https://github.com/minxuanbo/ooad-course-project/issues/69)
