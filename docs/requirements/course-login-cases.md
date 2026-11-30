# 课程教师与学生登录用例

教师入口提交工号，学生入口提交学号。课程 `POST /login` 先查询对应名单，再调用 RBAC `POST /auth/login` 校验凭据和应用准入，随后检查 `GET /auth/me` 返回的角色编码，最后按入口处理课程档案的 `user_id`。`LOGIN` 是课程应用准入权限，`teacher` 和 `student` 是入口要求的角色编码，档案主键用于课程业务。 [课程身份与排查](../course-integration.md)

各失败场景核对课程 `/login` 无 `accessToken`，名单与绑定保持原值。需要核对绑定的场景再用 `/me` 读取档案和主体。状态码及业务码分别按课程入口和 RBAC 记录核对。

| 用例 | 前置与操作 | 教师入口预期 | 学生入口预期 | 诊断依据 |
| --- | --- | --- | --- | --- |
| TC-R25-A 已绑定登录成功 | 名单、口令、应用准入和入口编码均有效，`user_id` 已等于当前主体。登录后读取 `/me`。 | 200，响应含原 `teacherId`、工号、统一 `userId` 及 `teacher`。原绑定保留。 | 200，响应含原 `studentId`、学号、统一 `userId` 及 `student`。原绑定保留。 | RBAC `/auth/login` 成功。课程 `/login`、`/me` 返回同一主体和档案。 |
| TC-R25-B 对应名单缺失 | 分别提交两种名单均无的编号、仅出现在另一个入口名单的编号。教师按未删除档案匹配。 | 404 `LOGIN_ACCOUNT_NOT_FOUND`。 | 404 `LOGIN_ACCOUNT_NOT_FOUND`。 | 名单查询在先，此次请求尚未调用 RBAC 登录。 |
| TC-R25-C 凭据无效 | 对应课程档案存在。分别使用错误口令、找不到对应 RBAC 账号、RBAC 账号停用或无法唯一匹配的账号。 | 401 `UNAUTHORIZED`，提示账号或密码错误。 | 401 `UNAUTHORIZED`，提示账号或密码错误。 | RBAC `/auth/login` 返回 401 `LOGIN_FAILED`。 |
| TC-R25-D 课程应用准入失败 | 名单和凭据正确，分别让课程应用停用或使员工失去有效课程 `LOGIN`，从对应入口提交。 | 403 `FORBIDDEN`。 | 403 `FORBIDDEN`。 | RBAC `/auth/login` 返回 403 `APPLICATION_ACCESS_DENIED`。查看应用状态和该员工当前有效授权。 |
| TC-R25-E 通过应用准入但缺入口编码 | 名单和 `LOGIN` 有效。分别仅授含 `LOGIN` 的自定义角色、具有相反入口编码、创建显示名称相同但编码不同的角色，或使期望角色停用或失去有效的同应用权限。 | 缺 `teacher` 时返回 401 `UNAUTHORIZED`，提示统一身份角色与登录入口不匹配。 | 缺 `student` 时返回 401 `UNAUTHORIZED`，提示统一身份角色与登录入口不匹配。 | RBAC 登录成功。查当前课程身份的 `roles`，其编码数组缺少当前入口所需值。 |
| TC-R25-F 已绑定另一主体 | 账号可通过名单、RBAC 准入和当前入口角色检查，本地档案已绑定到其他主体。教师分为目标 `user_id` 空闲或被另一教师档案占用。 | 目标空闲时返回 200，同一 `teacherId` 的绑定更新为当前主体。目标被占用时两个原绑定保留，DDD 返回 409 `TEACHER_ALREADY_EXISTS`，Structured 返回 500 `DATABASE_ERROR`。 | 返回 401 `UNAUTHORIZED`，提示学号与统一身份账号不匹配，保留原绑定。 | RBAC 登录成功。通过课程 `/me` 核对旧、新主体能读取的档案。教师目标重复由课程库唯一约束拒绝。 |
| TC-R25-G 首次绑定与再次登录 | 教师已有工号档案且 `user_id` 为空串，学生已有学号档案且 `user_id` 为 `NULL` 或空串。其余登录条件齐全，连续登录两次并读取 `/me`。 | 两次均 200。首次写入当前主体，再次沿用同一个 `teacherId` 和 `user_id`。 | 两次均 200。首次写入当前主体，再次沿用同一个 `studentId` 和 `user_id`。 | 核对首次登录后、再次登录后的 `/me`，档案主键保持不变。 |
| TC-R25-H 课程管理员经教师入口 | 已有正确教师档案和 `LOGIN`。分别使用有课程管理员编码但缺教师编码的账号、具备两种编码及全局课程读取权限的账号，以及无全局课程读取权限的普通教师。 | 缺 `teacher` 时 401 `UNAUTHORIZED`。后两类账号均可登录，访问 `/admin/courses` 分别得到 200 和 403。 | 仍需要有效 `student` 和学生档案，课程管理员编码不改变学生入口条件。 | 核对课程登录响应中的教师身份与角色编码，再调用同一个管理功能。 |
| TC-R25-I 管理端登录资格说明 | 打开应用配置的「菜单与权限」和「角色授权」，查看独立登录资格与当前配置角色附近的说明。 | 界面说明登录资格的用途、分配角色的入口和稳定编码的作用，以及本地档案、账号绑定和业务访问范围由应用维护。 | 同一配置说明适用于学生入口及其他外部应用。 | 可访问描述和可见文字符合预期，阅读说明不写入配置。 |

同一套 HTTP 探针供课程 Structured 和 DDD 使用。探针请求本机隔离的课程与 RBAC 实例，夹具测试核对名单、角色和绑定数据。RBAC HTTP 测试验证登录资格和角色编码的投影。管理端渲染测试核对提示内容。 [HTTP 探针](../../scripts/r25_course_login_probe.py) · [联调入口](../../scripts/verify_course_integration.py) · [夹具测试](../../scripts/tests/test_r25_course_integration_fixture.py) · [RBAC HTTP 测试](../../backend/src/test/java/com/municipal/rbaccore/r25/R25ExternalIdentityContractTest.java) · [管理端渲染测试](../../frontend/render-tests/r25-application-login.spec.mjs)

角色继承引入后，继续用本矩阵复核外部身份返回的角色编码、应用准入和课程入口结果。 [RBAC1 角色层级任务](https://github.com/minxuanbo/ooad-course-project/issues/69)
