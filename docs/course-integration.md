# 课程系统接入设计

[总体结构图](backend-design.md#2-总体结构)展示 RBAC 内部三种实现。课程原版的三种策略独立选择。

RBAC与上游课程工程是两个独立业务系统。RBAC提供通用授权目录和身份协议；课程系统保留教师/学生业务身份、user_id绑定、课程对象规则及生产Vue。本文说明接入职责与执行边界；实测版本和成绩见[测试与验收](backend-test-cases.md#验证记录)。

课程来源固定为上游提交 `64ef8e8176729e7110f42c532095c1172f90e4ff`。准备脚本校验提交和干净工作树后导出原版。课程 Java、Vue、构建文件和迁移脚本均保持原样。适配在 RBAC 与独立接入层完成。

RBAC 员工编辑保留工号，不同步改写课程系统已有的教师或学生档案。课程入口继续按照本地工号或学号定位档案。

## 1. 系统与配置边界

| 归属 | 责任 |
| --- | --- |
| RBAC | 用户凭据、数据库登记的Application/Role/Permission/ApiResource、JWT、实时授权与自身鉴权日志 |
| 课程系统 | Teacher/Student、课程/教学班/里程碑/作业等业务对象及权限、文件内容、生产页面 |
| 独立接入支撑 | 实时身份转接、课程短码完整路由投影、独立业务审计及必要的只读对象上下文 |
| 接入初始化 | 核对员工来源与组织事实，创建课程绑定，再发布通用角色目录及授权回执 |

课程身份留在课程系统。RBAC 按登记的应用、角色和权限数据提供身份投影，角色可跨应用拥有权限，Permission 和 ApiResource 必须同应用。默认万人初始化只登记 RBAC，课程应用和角色由独立的首次接入流程登记与分配。

| 文件 | 设计用途 |
| --- | --- |
| [catalog.json](../integrations/course/catalog.json) | 应用、角色、中文权限名、短码与全部必要路由 |
| [initialization.json](../integrations/course/initialization.json) | `roles` 定义两个接入角色 `course-user` 和 `course-admin`，`admissionPermission` 定义课程应用准入短码 `LOGIN`。`permissionParents` 仅登记业务菜单与下级操作。首次接入时 LOGIN 与课程、学期、教师、日志四个菜单及 IDR、IDU 同级。旧回执不触发重写。 |

## 2. 身份与授权链

RBAC实现9项统一身份鉴权，清单和字段见[OpenAPI](../api/openapi.yaml)及[业务契约](api-contract.md)。管理`/api/auth/login`与外部`/auth/login`均签发HS256身份JWT，仅含sub/aud/iss/iat/exp/jti。Bearer是HTTP携带方式；管理aud=rbac，课程aud为登记的课程应用编码，不能交叉使用。签名秘密外置，无固定默认值。

每次请求按当前User→Role→Permission→ApiResource及应用状态重算，JWT不缓存角色权限。原JWT在授撤权提交后的下一请求立即体现变化；退出只撤当前会话，RBAC重启须重新登录。课程角色不自动提供RBAC登录资格。管理端另要求有效RBAC登录权限，只授登录进入个人工作台，业务读取与操作仍分别授权。

`/auth/me`返回subject、roles、permissions、system、permissionApis。API类型权限必须有非空且全部同应用启用的映射才导出短码；菜单/按钮可表达无API的展示资格。接入层再按catalog核查上游同一粗粒度短码所需的路由全集，任一必要映射缺失即关闭整个短码，防止部分撤权后借其他路由继续放行。

目录接口遵循page从1、pageSize默认20最多100。拥有当前应用相应的实际API权限时，可从可信组织根展开各分支、按指定有效部门查询直属人员。协议参数 operationId 表示当前应用的 API 权限短码，未知短码返回 404。全局门禁通过后，课程Service仍检查授课、选课、分组、课程状态等对象条件。

当前课程目录含24项真实API、26条短码映射。CTM覆盖课程组长、教学班教师、教学班读取及建班四条路由；`createClasses`对课程管理员执行该全局门禁，普通教师继续由课程对象规则判断。首次目录及现有库均须保留`POST /courses/{courseId}/classes`与CTM的映射，只有短码所需的全部接口均在本应用中启用且授权有效，才允许相应访问。

### 课程统一登录与工作区

教师和学生在课程页面选端。课程 `POST /login` 按工号或学号先查本地档案，缺档案返回 404。随后以凭据和单个应用编码调用 RBAC。课程接入网关在返回令牌前按相同工号或学号只读核对已有非空主体。与认证主体不一致时撤销新令牌并返回 403，避免原版课程在后续步骤覆盖既有绑定。统一认证请求不含入口类型，故同号师生档案必须属于同一主体。该检查与课程自身写入分属独立事务，不能防止核对后发生的并发改绑。本机网关需配置 --mysql-config 指向课程只读账号。登录资格来自任意有效角色或其父链。课程登录参数 `role` 表示入口，RBAC 不校验是否持有同名角色。两类档案都存在时分别登录，缺档案不影响 RBAC 自身对该应用的准入判断。

| 课程调用 | 接入处理与结果 |
| --- | --- |
| POST /auth/login、POST /auth/logout | 校验唯一课程受众后签发身份令牌。退出 204，旧令牌后续查询 401。 |
| GET /auth/me、GET /auth/permissions/{permission} | 返回 subject、roles、permissions，按配置核对必要路由。页面使用 4 个菜单和 12 个按钮码。 |
| GET /auth/api-permissions | 教师登录读取 `operationIds`。接入层按 AuthorityCodes 的 17 个全局码和完整路由取交集，排除 LOGIN、组织目录 IDR/IDU 和 UI 码。无授权返回空数组。格式错误或连接失败时拒绝，不能据此签发全局权限。 |
| GET /auth/api-permissions/{operationId} | 参数为权限码，例如 CV。回显 operationId 与布尔 allowed。课程客户端核对回显值。课程网关对目录外名称返回 404。 |
| GET /auth/departments、GET /auth/departments/{departmentId}/users、GET /auth/users/{userId} | 分别核对目录、直属员工和最小身份的实际路由。分页从 1 开始。无权 403，授权后目标不存在 404。 |
| POST /auth/audit-logs、GET /auth/audit-logs | 由独立网关按已认证主体写入和按 AV 查询课程审计，课程对象过滤归课程系统。 |

教师登录通过 `SpringSecurityLoginContextGateway.authenticate` 写入本次安全上下文。学生入口不调用集合接口。后续请求由原版 `BearerAuthenticationFilter` 重新取得身份，`ApiPermissionInterceptor` 和业务授权按需再单查。JWT 不存权限。CRS 对应退回申请状态，课程状态是否允许退回仍由课程服务判断。详见[用例](backend-test-cases.md)和[上游契约](https://s.apifox.cn/775094d6-9f5f-4b75-9600-2332c43948d3)。

### 身份日志与课程业务日志

RBAC 的 `/auth/login` 记录凭据校验和应用准入的结果，日志归属 `course-project-management`。“鉴权日志”选择课程系统和身份认证事件后重新查询。查看课程 `/login` 或 `/me` 的本地档案 ID，可确认会话能进入哪些工作区。

上游后端主要通过/auth/me读取当前短码后自行执行课程对象规则，并不为每次功能调用都请求/auth/api-permissions。RBAC能记录实际收到的权限查询和门禁，无法从一次身份投影推断未上报的业务操作或最终结果。PERMISSION_CHECK为查询真假结果，课程业务审计仍由独立支撑持久化，课程日志页展示；不把两类日志混入同一数据表。

## 3. 为什么需要course-integration服务

Swarm中的`ooad_course-integration`运行[deployment_gateway.py](../integrations/course/deployment_gateway.py)，由Waitress承载。它不是第三套业务系统，也不是mock；当前课程配置依赖它完成以下工作：

1. 实时转接真实RBAC的9项身份接口，保持204空退出和上游错误状态，不缓存授权。
2. 将通用权限事实按课程配置收敛为完整短码，限制当前应用受众。
3. 提供课程依赖的`/auth/audit-logs`追加/查询，持久存储于独立course_audit库，不混入RBAC鉴权日志。

业务审计主体来自真实身份，服务端决定时间；同应用requestId由唯一键保证幂等，不同内容重放拒绝。查询在数据库计数/分页，仍要求AV全局权限；course_context账号只读课程归属，不扩展普通教师对象日志范围。

课程浏览器经RBAC Nginx的`/course-identity/`挂载访问支撑；课程后端用`http://course-integration:8085`。公共`/auth/*`直接到RBAC，继续服务其他登记应用。挂载前缀是部署路由，不是新增RBAC业务Controller。当前直接删除此服务会破坏课程身份投影和业务审计链；未来替换须同时调整外部依赖及地址。

本机[local_identity_gateway.py](../integrations/course/local_identity_gateway.py)使用SQLite审计及本地HTTP服务，仅用于隔离联调；不能当作服务器方案。两种支撑实现均不把课程对象投影加入RBAC业务服务。

## 4. 首次身份分配与恢复

课程库按组织来源创建档案。总公司本部含根直属领导、本部职能部门和项目，建立教师档案。分公司及其下属员工建立学生档案。教师和学生是课程入口及档案类型，RBAC 不按这两个名称建角色，也不要求两者互斥。

| 首次接入角色 | 分配对象 | 直接权限 |
| --- | --- | --- |
| 课程系统用户（`course-user`） | 除合格管理员之外的接入人员，包括教师和学生 | 仅 `LOGIN` |
| 课程管理员（`course-admin`） | 启用、直属可信根且具有效五级资格的管理员 | `LOGIN` 和全部课程业务权限 |

每人首次只分配其中一个角色。此后可独立授撤，也可使用其他自定义角色授予登录资格。课程管理员无须叠加普通角色。首次只为课程管理员建立教师档案，因此管理员从教师端登录，选择学生端会因缺少学生档案被拒绝。管理权限不会自动建立任课或课程组长关系。

当前原件首次核对为191教师（190员工+admin）、9810学生、1名同账号课程管理员。上游dump另有1教师和1学生演示对象，保留但不自动授RBAC角色，物理表可为192/9811。人数是首次核对值，不能作为运行期强制恢复目标。

先完成RBAC导入与五角色授权，再显式预览/执行：

| 场景 | 工具与限制 |
| --- | --- |
| 独立全新本机库 | [initialize_course_integration.py](../scripts/initialize_course_integration.py)，客户端必须显式指向loopback及端口；默认预览，--apply才写入 |
| 新服务器首发 | [initialize_deployment.py](../deploy/initialize_deployment.py)，离线维护窗口执行；新空库导入上游dump后首次校正工号user_id为数字subject，保留课程业务主键 |

本机示例（凭据ini与新报告放.local）：

```powershell
python scripts/initialize_course_integration.py --mysql <mysql.exe绝对路径> --rbac-client <RBAC客户端ini> --course-client <课程客户端ini> --report .local/your-run/course-preview.json
python scripts/initialize_course_integration.py --mysql <mysql.exe绝对路径> --rbac-client <RBAC客户端ini> --course-client <课程客户端ini> --apply --report .local/your-run/course-applied.json
```

工具同时核对原员工“分公司”列及组织父链，不把所有根子树算教师、不按岗位推权。课程库先事务建立唯一user_id绑定；匹配的既有绑定保留，冲突或已删除教师拒绝覆盖。随后RBAC在根锁事务发布目录、角色、权限、人员关联及独立seed_key回执；固定管理员角色得到课程完整权限子集以便合法授撤。

两库分别提交。课程已成功而RBAC失败时尚无相应新应用授权，可在核对后重试，匹配绑定不重复插入；不宣称分布式原子事务。完成回执匹配时重跑跳过，不恢复后来撤回的角色/权限或改动的身份资料。来源、账号全集或配置变化拒绝自动覆盖；此流程不是旧库升级，也不做运行期组织调动自动同步。

## 5. 来源与运行

[准备脚本](../scripts/prepare_course_source.py)仅导出已核验提交，拒绝非空目标和脏来源。旧补丁保留为历史资料，不再应用。课程原版契约见其 `api/openapi.yaml`。RBAC 的 9 项统一身份操作见[本仓库契约](../api/openapi.yaml)。课程后端另需 Redis，服务器配置待本次部署核对。

服务器两个后端均DDD，课程公开80、RBAC公开8088，支撑8085及数据库/Actuator/Prometheus留内网。容器DNS、业务端口与内部管理端口不同，精确路由以[Stack](../deploy/stack.yml)和[部署步骤](../deploy/README.md)为准。CloneFactory固定真实0.0.2来源，见[依赖安装](../deploy/README.md#本机依赖安装)。

RBAC 支持三策略，原版课程后端支持 Structured、DDD 和 FullPower，但不得同时写同一验收库；课程源码使用上述准备脚本，初始化命令见第4节。RBAC开启APP_IDENTITY_ENABLED，首次脚本按权限短码登记同应用接口映射；后续在应用配置中维护。课程Vue关闭mock，分别设置课程API和身份支撑地址。运行配置和检查见[本地复现](initialization.md#reproduction-6-课程系统本地联调)。

RBAC1 允许从适用的父角色取得课程 LOGIN。课程接口仍用统一主体查找课程库中的教师和学生绑定。RBAC 返回直接持有且为课程应用贡献有效权限的角色编码。校验 API 权限短码时会计入有效父链贡献的课程权限，其他应用的同名短码不生效。[角色继承接口](api-contract.md#25-角色继承)

复现 R32 时，用 `UI_FIXTURE_PASSWORD` 提供虚构账号口令。先在 `.local` 的新目录生成 R32 专用 SQL，再分别导入新建的本机 RBAC 和课程专库。连通课程、RBAC 和本机身份支撑后，运行 `--r32-only`。各策略组合使用新夹具，便于核对应用准入、档案分流及原绑定。R32 专用夹具的 course-login-only 通过父角色获得课程 LOGIN，同一个角色供教师与学生档案分别验证入口。另有账号仅获授直接课程 LOGIN 且无师生档案，用于核对 RBAC 准入成功且两端因缺档案拒绝。 [夹具生成](../scripts/course_integration_fixture.py) · [HTTP 联调入口](../scripts/verify_course_integration.py)

```powershell
python scripts/course_integration_fixture.py --r32 --output-dir .local/r32-ddd
python scripts/verify_course_integration.py --fixture --r32-only --rbac http://127.0.0.1:8081 --course http://127.0.0.1:8080 --report .local/r32-ddd/http.json
```

课程前端构建并启动后，使用同一套 R32 专用夹具运行 `node scripts/verify_course_browser.mjs --r32-only`，核对选端请求、工作台跳转和缺档案提示。前端或 API 使用其他本机地址时，通过 `COURSE_WEB_URL` 和 `COURSE_API_URL` 指定浏览器实际访问的地址。 [课程浏览器验证](../scripts/verify_course_browser.mjs)

运行完整联调时，日志和人员查询直接访问身份网关。用 `--gateway` 指定与课程后端 `IDENTITY_BASE_URL` 一致的本机地址，默认值为 `http://127.0.0.1:8085`。联调脚本只接受无凭据的本机 HTTP 地址，不经代理或重定向。

### 本机浏览器入口与跨域配置

`http://localhost:5174`与`http://127.0.0.1:5174`是不同Origin。课程后端CORS_ALLOWED_ORIGINS、RBAC的IDENTITY_ALLOWED_ORIGINS及本机支撑--origin须显式允许实际入口；不要用通配掩盖配置错误。更改后需相应进程重新读取配置，不必重导身份。原19fbd1a/32人夹具只供历史隔离回归，不能混入万人正式初始化，旧库与日志保留。

## 6. 验证范围

旧版缺少的五个操作已在新版 OpenAPI 中登记。课程接口包括退回申请、修改课程描述、查询小组、个人口试记录和评语摘要。仅退回申请增加全局权限 CRS。其余操作有各自的课程对象限制。登记操作不代表业务全流程已经验收。原版课程的教师里程碑列表拒绝学生访问，学生可使用本人选课入口。历史补丁和运行结果见[验收记录](backend-test-cases.md#验证记录)。
