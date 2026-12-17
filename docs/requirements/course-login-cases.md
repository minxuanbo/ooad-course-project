# R25 课程登录与本地档案

分开记录 RBAC 策略和课程策略。RBAC 可选 Functional，老师原版课程端没有该选项。用同一账号核对应用准入及本地档案匹配，不能从登录成功推断可以访问具体课程。

使用[独立夹具](../../scripts/course_integration_fixture.py)和老师原版 `64ef8e8`。课程入口 `POST /login` 接收 `role`、`account`、`password`。校验顺序与 [RBAC 自身应用准入](authentication-cases.md)分开。

| 编号 | 前置和操作 | 可观察结果 |
| --- | --- | --- |
| TC-R25-A | 18 号员工只通过父角色获得 LOGIN，以工号选教师。 | 登录 200，teacherId 为 18，studentId 为空。能读取本人任课课程，读全部课程返回 403。 |
| TC-R25-B | 19 号员工通过同一角色获得 LOGIN，以学号选学生。 | 登录 200，studentId 为 19，teacherId 为空。本人选课只有课程 1，教师里程碑入口返回 403。 |
| TC-R25-C | 分别给有效教师传错误密码、给入口传 admin。 | 分别返回 401、400，均无 accessToken。 |
| TC-R25-D | 教师 7、学生 11 有本地档案且无有效 LOGIN。 | 两入口均拒绝，返回 403。另用 14 号教师、16 号学生的不同主体绑定，网关返回 403，原绑定不变。 |
| TC-R25-E | 33 号员工直接获授 LOGIN 且无档案。先向 RBAC 登录，再分别请求课程两入口。 | RBAC 签发应用令牌，后端授权数组为空。两次课程登录均为 404 LOGIN_ACCOUNT_NOT_FOUND。 |
| TC-R25-F | 31 号员工分别选择教师和学生。 | 两次均成功，分别返回教师档案 31、学生档案 33，统一主体均为 31。 |
| TC-R25-G | 教师 18 选学生、学生 19 选教师。 | 均为 404 LOGIN_ACCOUNT_NOT_FOUND，不能通过选择入口取得另一种身份。 |
| TC-R25-H | 具备全局查询权限的教师 23 登录。保留 LOGIN，撤销管理员授权后再恢复。 | 初始可查看全局目录，原令牌撤权后 403，恢复后 200。退出后授权集合返回 401。 |
| TC-R25-I | 用原版课程网页分别登录单档案、双档案与无档案账号。 | 成功时进入对应工作台。缺少档案时出现错误提示。网络请求携带选定入口。 |

[真实 HTTP 探针](../../scripts/r25_course_login_probe.py) · [浏览器](../../scripts/verify_course_browser.mjs) · [源码导出测试](../../scripts/tests/test_r25_prepare_course_source.py) · [接入配置](../course-integration.md)
