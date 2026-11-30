# 测试与验收

Task 1 按 R01–R38 建立需求、等价类用例和源码索引，并按现行编号组织测试。基线为 `cc44c39`。后续任务的验收目标在相应用例中标明。 [需求说明](requirements.md)

2026-11-29 在 Task 1 独立工作树对 `56437d6` 执行了下列回归，各项均无失败、错误或跳过。

| 测试 | 通过数 |
| --- | --- |
| 后端 Maven 完整套件，MySQL 8.4 隔离库 | Structured 387 项，DDD 387 项 |
| RBAC 前端 | 单元 54 项，构建后渲染 25 项，模拟浏览器布局 8 项 |
| 真实 Chrome 浏览器 | Structured 后端与虚构账号夹具，15 项 |
| Python | 接入及审计脚本 46 项，后端工具 9 项 |

验证中修正了迁移后的文件引用、基线读取范围以及浏览器夹具和断言。角色表单覆盖键盘保存、结果持久化和按 Escape 关闭后的焦点恢复。基线的保存刷新期间原按钮可能禁用，焦点不会回到该按钮。本次使用本机隔离数据库，未生成 JaCoCo 报告。

本页按验证目标组织执行入口与证据。设计文字、打包、静态审核、运行测试及老师验收分别记录；旧版本成绩不替代新修改后的实测。

## 1. 当前状态与证据

2026-11-30 对 Task 3 源码提交 `f515c1b` 验证应用登记、API 与权限配置、角色授权及开放登录。JDK 21 连接本机新建的 MySQL 8.4.8 隔离专库，分别执行 `mvn -B -o -f backend/pom.xml -Djacoco.skip=true -DfailIfNoTests=true test`。DDD 和 Structured 各 396 项通过，失败、错误和跳过均为 0。定向 RED 复现了旧入口拒绝显式保存和开放请求，以及开放检查误判部分失效的映射和已保存的登录授权。

RBAC 前端通过 60 项单元、Vite 构建、44 项构建渲染和 8 项布局测试。Chrome 连接实际 Structured 后端及本机虚构数据库的 20 项用例均通过，覆盖登记后直接进入配置、两类 API 草稿仅在保存时写入、登录仍未开放且没有默认角色授权。接入及审计 Python 测试 46 项、后端工具测试 9 项通过。OpenAPI YAML 与 JSON 等价，保留 45 个操作、37 条路径和 94 个模型。 [应用与界面用例](requirements/applications-cases.md)

浏览器实测采用 Structured，DDD 的行为由本机 Maven HTTP 回归验证。本轮未部署，未对线上环境或老师课程业务执行联调，未生成 JaCoCo 报告。

Task 4 确认两个入口均支持新建和维护部门自定义角色。2026-11-29 对 `7c27b19` 复跑，60 项前端单元、Vite 构建、38 项构建渲染、8 项布局均通过。Chrome 连接实际 Structured 后端和本机 MySQL 8.4.8 虚构数据库，19 项用例全部通过。R14 核对从工程部节点新建后到全组织角色页配置同一角色，以及从角色页选择财务部新建后到部门节点读回。同一角色的 ID 和所属部门在两处读回一致。单元与渲染用例另检查目录读取授权、读取失败重试及归属部门消失后的重新选择。

Task 4 经确认增加部门自定义角色的所属节点入口。2026-11-29 对前端修订 `7a5af49` 复跑，56 项单元、Vite 构建、36 项构建渲染及 8 项布局测试通过。使用 Structured 的已验证后端编译产物和本机新建的 MySQL 8.4.8 虚构数据库，18 项真实 Chrome 用例通过。R14 从工程部创建固定归属的角色，在界面配置权限、改名、停用和重新启用，通过部门筛选和全组织目录 API 回读。渲染用例覆盖缺少权限树读取权及写资格撤销时的草稿和拒绝反馈。该修订的后端源码与下述双策略回归一致。

2026-11-29 对 Task 4 提交 `24aaf92` 运行回归。JDK 21 与本机 MySQL 8.4.8 隔离专库下，使用 `mvn -B -o -f backend/pom.xml -Djacoco.skip=true -DfailIfNoTests=true test` 分别运行 Structured 和 DDD。两套各 391 项通过，失败、错误和跳过均为 0。回归检查全组织读取、独立 API 授权、总览和写入范围、根锁后重鉴权及最后维护者保护。

RBAC 前端通过 55 项单元测试，Vite 构建成功。Chrome 通过 31 项构建渲染及 8 项布局测试，两组使用虚构 HTTP 夹具。连接实际 Structured 后端及本机隔离数据库的 17 项 Chrome 用例全部通过，覆盖从部门名单授撤、锁定角色保留、独立候选读取和跨范围只读。DDD 的行为由 Maven HTTP 回归验证。本轮未生成 JaCoCo 报告。

定向 RED 在旧版本上复现局部账号跨部门读取失败及部门名单缺少角色调整入口。复跑前修正了调动后的会话回读、角色详情授权和浏览器权限树夹具。浏览器最终从独立编译产物启动，避免 Maven 复编译影响运行中的验证服务。

Task 2 清除了生产源码中 44 处显式 `readOnly = true`，对齐了两策略的查询快照与根锁写事务。2026-11-29 对 `b330435` 使用 JDK 21 与本机 MySQL 8.4.8 隔离专库，分别为 DDD 和 Structured 执行 `mvn -B -o -f backend/pom.xml -Djacoco.skip=true -DfailIfNoTests=true test`。两套各通过 387 项，失败、错误和跳过均为 0。 [事务与一致性](backend-design.md#9-事务与一致性)

回归覆盖现有的锁后重鉴权、并发最后维护者保护与事务回滚用例。逐入口 MySQL 会话隔离、并发分页的计数与条目快照、JDBC 往返及性能未做专项测量。未生成 JaCoCo 报告。

2026-11-25 的版本已修正角色选权的当前系统摘要。54项单元、25项构建渲染通过，正式9项配套只读HTTP/10项行为检查、19次浏览器API均200，七监控目标UP，见[本轮前端发布](history/verification/release-evidence.md#permission-selection-summary-release-20261125)。仅前端镜像变化，后端及最终JaCoCo未变，本轮不重跑后端回归。

2026-11-24 的版本新增六步接入向导及数据库操作元数据，并将初始受管范围调整为RBAC和课程。两策略各365项、418份class一致、合并六项100%及原门槛通过；前端54单元/22构建渲染、Python46项通过，Apifox1.8.0的45/37/94语义差异0，见[本轮源码证据](history/verification/implementation-evidence.md#application-onboarding-wizard-20261124)。该版正式104项HTTP和12组浏览器通过，39次浏览器API均200，七监控目标UP，见[发布证据](history/verification/release-evidence.md#application-onboarding-release-20261125)。最终报告仅保留[当前JaCoCo](reports/jacoco/final-rbac/README.md)。

原应用管理25fdc21的115项HTTP与11组浏览器成绩仅对应[当时版本](history/verification/release-evidence.md#application-management-release-20261124)。此前性能计时只对应其原环境，见[加载实测](history/verification/ui-performance-evidence.md#authorization-loading-performance-20261124)，不能据此断言本轮响应时间。

各版源码及覆盖率证据见[后端档案](history/verification/implementation-evidence.md)，两系统上线与备份见[部署档案](history/verification/release-evidence.md)，UI与性能见[界面档案](history/verification/ui-performance-evidence.md)。历史成绩不混作当前成绩。

## 2. 验证矩阵

| 对象 | 必须检查的行为 |
| --- | --- |
| 初始化 | 原件摘要、110组织/10001账号、独立BCrypt盐、只读预览、重复保留维护、来源完整及整批回滚；课程绑定与有效身份数分开 |
| 登录/JWT | 工号手机号唯一定位；歧义/停用/错口令拒绝；签名/issuer/受众/必填声明/严格到期，无权限快照，单会话退出，重启失效，普通员工不能凭课程角色进入管理端 |
| 实时授权 | 原JWT在角色、权限、API、应用或人员状态提交后重判；有效链OR不误撤；等待写锁者锁后重鉴权 |
| 人员与组织 | 全组织读取、部门节点定义角色和人员授撤、管理子树、本人/同级/上级保护与管理员例外、角色差集、lockedRoleIds、调动双范围、类型/空节点/人数 |
| 共享定义与并发 | 直接权限集合替换、同应用映射、树不变量、共享根锁、同一人完整K17、并发与故障全回滚 |
| 查询与日志 | 先范围/筛选/计数再分页，最小脱敏、稳定快照total、游标绑定及每批重验；北京时间展示/筛选与UTC存储边界 |
| 外部协议/课程 | 8项直连及经支撑，目录最小字段/范围，operationId配置、204；短码完整映射、业务审计独立、课程对象权限及来源缺口响应 |
| 前端 | 真实Vue、身份切换、窄屏/键盘、读失败禁保存、草稿/取消/晚响应、失权及两个本机Origin |
| 架构与映射 | 双策略独立决策、DDD不依赖JPA/Entity/structured、仓储仅领域类型、真实CloneFactory赋值、record/final构造器映射完整性与返回值、业务组装例外、中文Javadoc及注解独行 |
| 文档与契约 | YAML/JSON一致，45操作/37路径/94模型/K17及独立LOGIN；全部操作及离线入口可追溯，顺序图只画差异，链接与源码锚点有效；Apifox仅在明确授权同步后回读 |
| 部署与监控 | Stack配置可解析、Secrets不泄露、内部端口隔离；promtool校验真实配置/规则及CPU负载、重置、缺样本；线上健康与指标采集另行验证 |

## 3. 需求与测试源码对应

需求表链接整份用例文档和对应测试源码。用例写明前置条件、数据、操作和预期结果。黑盒结合 HTTP、界面及离线入口核对状态、错误码和结果数据。白盒核对领域规则、映射、事务及分层。运行验证以实际执行记录为准。

后续任务交付后，将新增行为的测试与验收结果更新到相应用例。角色操作示例分别检查全组织读取和管理子树写入。

## 4. 执行方法

后端使用JDK21、真实MySQL8.4及固定CloneFactory0.0.2。按[回归专库配置](../backend/README.md#2-本地回归与隔离)为每策略准备6个可丢弃专库，运行`mvn -f backend/pom.xml clean package`，产品万人库与测试库隔离。独立JAR探针见[运行验收器](../backend/scripts/accept-runtime.py)，不以mock数据库、skipTests或旧JAR替代通过。

双策略JaCoCo按[覆盖率复现](../backend/README.md#7-双策略jacoco复现)分别clean完整测试后保存摘要与exec，核对全部生产字节码一致再合并，并将合并数据交给原pom六项零遗漏检查。单元端口故障测试与真实MySQL契约分开说明，不把合并覆盖率替代线上验收。

前端执行 `npm test`、`npm run build`。R09 浏览器验收会停用专用夹具账号，重跑前使用新建或重新装载的隔离夹具。浏览器夹具及显式启用方法见[UI复现](history/verification/ui-performance-evidence.md#structured-ui-acceptance)。两系统HTTP/浏览器验证脚本见scripts目录帮助，含写入的探针只指向明确验收环境。服务器验收和离线监控命令见[部署](../deploy/README.md)及[监控](../deploy/monitoring.md)。纯文档改动无需重跑全部MySQL，配置改动使用实际工具验证。

每份记录注明提交/来源、环境、执行命令、结果及未验证范围；涉及业务代码时记录RED/GREEN。原始日志、截图、凭据、CSV、JAR和数据库保存在忽略目录，只提交脱敏结论。[保留证据索引](history/README.md)说明用途；Git保存已清理旧版本，不保留另一套过期现行规范。

<a id="role-verification-guide"></a>

## 自定义角色操作与验证

应用管理及独立RBAC登录权限已于2026-11-24晚部署；正式验收与备份见[发布记录](history/verification/release-evidence.md#application-management-release-20261124)。用管理员、部门领导、部门普通员工三个独立浏览器会话验证，不共享同一浏览器的登录存储。先记录各账号的部门、基础角色及完整已有角色，保留teacher/student/course-admin等原有关联；本方案不会自动在正式库创建测试角色。

<a id="role-verification-guide-1-选择验证对象"></a>

### 1. 选择验证对象

选择部门A的有效部门经理或其上级领导L，选择A或其下级的普通员工U，以及另一分公司普通员工V。L须有部门目录、人员列表、角色详情、候选及分配人员角色的实际API，U的有效基础级别须低于L。管理员在角色页查看L已有的完整Permission集合，后面部门角色只选其中的有效项；API等价不等于拥有相同Permission。

<a id="role-verification-guide-2-部门自定义角色"></a>

### 2. 部门自定义角色

1. 管理员打开部门A的“部门角色”，新增编码`verify_dept_reader`、名称“部门人员查阅验证”的部门自定义角色。也可从“角色与权限”选择部门自定义和部门A来创建。创建后归属固定为部门A，权限集合为空。
2. 从部门A的“部门角色”或“角色与权限”配置该角色。只选“登录RBAC”和“查询人员”两项，分别对应登录与人员读取。保存前确认这两个Permission均在L当前有效集合内；若L缺少某项，选用其现有权限。保存后从另一入口重读该角色的权限和所属部门。
3. L进入部门管理，从A的“查看员工”定位U，根据U归属选直属或包含下级，查看当前角色并打开“调整角色”。新增测试角色并确认。候选可见，保存成功后名单刷新，U的有效基础级别和管理范围保持原值。
4. U使用独立会话登录，获准按全组织查询人员。无总览、资源、日志等API时不请求这些数据。人员页无权写按钮置灰，直接调用对应写API返回403。
5. L可在名单中查看V、本人、同级或上级的角色，尝试直接请求对应人员的候选或写入时受范围或人员保护拒绝。权限超出L完整权限集合的部门角色不会出现在候选，提交同样拒绝。L缺少角色定义权限时不可改角色定义、归属或权限。
6. L从U撤回该部门角色后，U原JWT下一请求立即按剩余权限判断。若其他角色也授予同一API，访问仍可能成功，这是OR语义；如连LOGIN也无有效链，管理本人读取及再次登录均403。

部门角色的所属范围表示“允许分配给谁”，不会把持有人范围扩展成整个部门A。管理员定义角色，领导只在范围、级别和完整权限子集均满足时分配或撤回。部门调动会在同事务撤下不再适用的部门角色，调回不自动恢复。

<a id="role-verification-guide-3-全局自定义角色"></a>

### 3. 全局自定义角色

1. 管理员在“角色与权限”新建编码`verify_global_reader`、名称“全局人员查阅验证”的全局自定义角色。只选“登录RBAC”和“查询人员”两项权限。
2. 由启用、可信根直属、有效五级管理员给U分配，保留原有角色。U因此取得全组织人员的读取权。该角色没有所属部门，也没有授予额外管理级别或写入范围。
3. L打开U的角色抽屉，这个全局角色应显示为锁定保留项；L可以调整其他获准变化，不能新增或删除这个角色。若人为提交删除应403，不能因U持有它而冻结U全部管理。
4. 管理员撤回该全局角色，U使用原JWT复查。再次确认授权链按当前事实生效，而不是等退出或JWT过期。

<a id="role-verification-guide-4-补充验证登录和单个按钮"></a>

### 4. 补充验证登录和单个按钮

为避免已有基础角色干扰，可由管理员给无RBAC登录资格的普通员工临时分配只含LOGIN的验证角色。第一次登录应进入空工作台。再为该角色加入某个MENU的显式读取映射后，只出现该页入口；该页其他写按钮仍置灰。只授单个按钮而未授父MENU不会自动补父Permission，但若按钮本身明确映射了页面读取API，前端按实际API能力显示入口。

课程三身份不代表RBAC管理权限；课程Teacher/Student绑定、负责班级、课程与小组对象范围继续由课程系统检查。

<a id="role-verification-guide-5-恢复与证据"></a>

### 5. 恢复与证据

完成后由有权人员撤销本次新增的角色关联，再停用验证角色；当前没有角色删除接口。恢复依据最初记录的完整角色集合，不重跑初始化重置所有用户。保留请求ID与真实允许/拒绝日志，不删除历史日志。测试中最后维护者冲突409属于预期保护，不应通过先撤掉自己的关键能力继续操作。

规则位置：[人员、角色和应用需求](requirements.md)、[API契约](api-contract.md)、[领域规则](domain-model.md)。自动化对应：[部门角色授撤与调动](../backend/src/test/java/com/municipal/rbaccore/r09/R09RoleTransferCleanupHttpTest.java)、[全局自定义及锁定项](../backend/src/test/java/com/municipal/rbaccore/r15/R15PersonnelRoleGrantHttpTest.java)、[登录及单菜单](../backend/src/test/java/com/municipal/rbaccore/r03/R03ApplicationManagementContractTest.java)。
