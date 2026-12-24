# 双系统 Swarm 部署与首次初始化

本指南说明首次初始化及后续发布。[验证记录](../docs/backend-test-cases.md#验证记录)区分业务版本和部署复核。主栈统一管理应用、MySQL、Redis、MongoDB 和监控，数据服务只使用私网。

## 1. 五节点及访问入口

| 节点 | 当前硬件 | 部署职责 |
| --- | --- | --- |
| A course-build | 2核、约1.8GiB可见内存、40GB | 串行构建与JMeter；首发已将原结果异机归档并释放空间，原data保留 |
| B course-worker-mysql | 同上 | MySQL8.4，rbac_core/course_project/course_audit三库、独立应用账号；限1GiB |
| C course-manager | 同上 | Swarm manager、两个 64 MiB Nginx、两个 128 MiB Redis、320 MiB Prometheus及node-exporter全局任务 |
| D course-worker-app | 同上 | 课程后端，限896MiB |
| E course-worker-log | 同上 | RBAC 后端限640MiB，独立 Waitress 接入/审计服务限 128 MiB、MongoDB 限 600 MiB |

仅C使用host模式发布TCP80和8088：课程http://114.116.254.25/等同于http://114.116.254.25:80/；RBAC为http://114.116.254.25:8088/。华为云安全组允许这两个入站端口，保留SSH22。MySQL3306、两个Java业务端口、Actuator及Prometheus9090都不公开。Swarm2377/tcp、7946/tcp+udp、4789/udp只允许节点内网互通，已有共享overlay为javaee-proxy。

课程Nginx将/api去前缀转发course-backend:8080；RBAC的/api与通用/auth保持前缀转发rbac-backend:8081，继续服务数据库登记的任意应用；/course-identity去挂载前缀转发course-integration:8085。课程前端编译时VITE_IDENTITY_BASE_URL使用http://114.116.254.25:8088/course-identity；课程后端运行时APP_IDENTITY_BASE_URL使用接入服务内网名。精确Origin使用不带尾斜杠和:80的课程入口，不填容器DNS给浏览器。长期使用可在两个入口接域名及HTTPS，须同步重新构建课程前端和更新Origin/issuer。

当前 JWT 会话索引在 RBAC 进程内，准入后可缓存带授权版本的只读投影；重启后重新登录。APP_REPLICAS只允许0或1，更新采用stop-first。默认两端 DDD。RBAC_BACKEND_STRATEGY 可选 structured、ddd、fullpower，COURSE_BACKEND_STRATEGY 独立选择同样的三种策略。切换时仅更新目标服务，等待健康后重新登录。RBAC 的首次导入和授权也读取该策略变量。离线任务没有 Servlet 容器，显式关闭响应式 HTTP 装配。FullPower 默认将两个身份 GET 交给 WebFlux，R2DBC 独立连接池从同一 JDBC URL 和账号派生，需为两池预留连接数。

### 1.1 如何读懂 Swarm 服务清单

A 负责构建，B、C、D、E 加入 Swarm。C 用 [stack.yml](stack.yml) 发布统一的 `ooad` 栈，数据服务和业务服务通过 `javaee-proxy` 通信。`docker stack services ooad` 列出 11 项，`docker service ls` 还会列出集群中其他栈或临时任务。独立函数式工程使用自己的 [Stack](../functional/deploy/stack.yml)，不随主栈启动。

| 服务 | 节点 | 用途与依赖 |
| --- | --- | --- |
| `ooad_course-frontend` | C | 课程页面及 Nginx 反向代理，对外端口 80 |
| `ooad_course-backend` | D | 处理课程、教学班、小组等业务，通过接入服务核验外部身份 |
| `ooad_course-integration` | E | 转接身份协议、核对课程操作短码、读写课程审计。保持课程源码原样时需要这层适配 |
| `ooad_rbac-frontend` | C | 权限管理页面及 Nginx 反向代理，对外端口 8088 |
| `ooad_rbac-backend` | E | 认证、逐请求鉴权、组织与授权管理，向接入服务提供统一身份协议 |
| `ooad_mysql` | B | 一个实例分库保存 RBAC、课程业务和课程审计，使用独立账号 |
| `ooad_course-redis` | C | 课程的学期、课程与教学班缓存及分布式锁 |
| `ooad_rbac-redis` | C | 缓存通过鉴权后的只读投影。失联时回退 MySQL，现场验证缓存需要 Redis 正常工作 |
| `ooad_rbac-mongo` | E | RBAC 审计事件与提交序号。单成员副本集支持事务，无法提供节点故障切换 |
| `ooad_prometheus` | C | 抓取两个后端和宿主机的监控指标并计算规则 |
| `ooad_node-exporter` | B、C、D、E | 全局模式，每个运行节点一个任务，提供 CPU、内存、磁盘等宿主机指标 |

两个 Redis 使用相同镜像摘要，服务地址、口令和数据卷独立，避免缓存清理、资源竞争或锁键冲突影响另一系统。监控服务不参与登录和授权。该次清单中 10 项单副本服务加 4 个全局任务，共 14 个运行任务。副本数只表示调度结果，服务健康与实际调用仍需按[验收步骤](#6-老师验收与日志)核实。

### 1.2 镜像仓库与服务归属

服务名的 `ooad_` 前缀表示主栈归属。所有运行服务使用华为云 SWR，两个 Redis 共享同一份镜像。发布时用仓库返回的 `@sha256` 摘要固定镜像，核对拉取后的本地镜像 ID，不能将旧仓库地址直接替换成新域名并沿用旧摘要。

| SWR 命名空间 | 镜像 | 服务数 |
| --- | --- | ---: |
| 项目 `javaee_xmu` | 课程与 RBAC 的前后端、课程接入服务 | 5 |
| 项目 `javaee_xmu` | `ooad-mysql`、`ooad-redis`、`ooad-mongo` | 4 |
| 课程提供的 `oomall-javaee` | Prometheus、node-exporter | 2 |

### 1.3 保留数据的版本切换

1. 从正在运行的服务核对镜像摘要与 ID、节点约束、卷名、Secret 引用、MongoDB 副本集成员名和授权版本。保留上一份发布清单，备份 MySQL 三库、MongoDB 审计库与 Redis 快照。先在目标节点验证新镜像可拉取。
2. `MYSQL_VOLUME` 和 `PROMETHEUS_VOLUME` 必须对应原卷。两个 Redis 和 MongoDB 的数据卷及配置卷用外部卷名绑定。具名卷由各自节点管理，同名卷换到另一台机器可能为空。上线前在原节点执行 `docker volume inspect`，检查卷挂载及数据，切勿对已有环境运行初始化流程。
3. 旧的独立数据服务迁入主栈时，先暂停两个入口和三个应用服务，复核账号、授权关系、资料签名、课程档案和审计顺序号。旧数据服务停止且释放原卷后再切换。禁止同时启动两个写入同一个卷的进程。旧 MongoDB 的成员名由 `MONGO_MEMBER_HOST` 保留为内网别名，须与既有副本集配置和连接 URI 一致，不必重新初始化副本集。
4. 用 `APP_REPLICAS=0` 发布数据服务和监控，检查两套 Redis 认证、MongoDB 主节点与审计序号、MySQL 数据和关系摘要。确认一致后用 `APP_REPLICAS=1` 重新发布，验证 11 项服务、14 个任务、两个业务入口和 7 个监控目标。切换后用户须重新登录。
5. 如需回退，先停止新写入，确保卷已释放，再用原清单与原 Secret 恢复服务。镜像回退不会恢复数据库。需要恢复数据时使用已经验证的备份并保留原卷。

## 2. 来源与构建

老师来源固定 `64ef8e8176729e7110f42c532095c1172f90e4ff`。准备脚本只导出原版，课程前后端及其依赖、迁移文件保持原样。新版课程使用主栈内独立的课程 Redis。

[deployment_gateway.py](../integrations/course/deployment_gateway.py)由Waitress运行，身份九项实时访问真实RBAC、校验配置短码所需路由全集、不缓存授权。业务审计两项独立写course_audit；course_context账号只读课程归属。审计不是RBAC九项身份协议的一部分，也不写RBAC鉴权日志。读取仍要求AV全局权限，未扩展普通教师的对象日志范围。PyMySQL包含RSA依赖以支持MySQL8.4首次caching_sha2_password认证；不依赖认证缓存。

接入服务`/healthz`检查审计数据库连通性及`RBAC_HEALTH_BASE_URL`指定的内网`/actuator/health`。运维探测不调用身份接口，避免无令牌的健康检查反复产生匿名401鉴权日志；未配置探针、依赖异常或健康状态非UP均返回503。业务身份和权限请求仍逐次访问RBAC并正常留痕。

课程文件实际存于file_object.content的MySQL LONGBLOB中，随数据库备份，不虚设未被代码使用的上传目录。RBAC 审计连接独立的 MongoDB 副本集。课程文件及课程审计继续使用 MySQL。

## 3. 准备发布材料（本机）

本机使用Python3.12；check-config另需PyYAML。服务器A的构建使用容器化Java21/Maven3.9.9/Node24，辅助命令不要求升级服务器系统Python。先在本机准备：

```powershell
python scripts/prepare_course_source.py --source ../course-project-mgt --target .local/course-release
Copy-Item deploy/swarm.env.example .local/swarm.env
python deploy/create-secrets.py --directory .local/swarm-secrets-v1
# 先按下文替换占位值，再运行检查
python deploy/check-config.py --env .local/swarm.env
```

编辑 `.local/swarm.env` 中的 SWR 命名空间、固定镜像标签及 `RELEASE_ID`，替换所有 `CHANGE_ME`。监控镜像按示例设置 `PROMETHEUS_IMAGE` 和 `NODE_EXPORTER_IMAGE`，规则文件随 deploy 一并传输。填写 `RBAC_PROTECTION_VERSION`，首次安装可用示例值 `v1`。将版本和保护密钥随该数据库的备份独立保管，初始化、服务启动和后续恢复使用同一组配置。

生成的十份秘密包括 MySQL root 密码、四个业务或只读账号的密码、JWT 密钥、两项初始密码和两个各自随机生成的 32 字节 Base64 保护密钥。初始员工及管理员密码可通过 `RBAC_CORE_EMPLOYEE_PASSWORD` 和 `RBAC_CORE_ADMIN_PASSWORD` 提供。生成脚本只在私有忽略目录写入文件。安全传输后在 C 将文件导入 Docker Secrets。秘密文件须避开 VITE 变量、镜像层、Git 和普通 env 文件。

A先归档旧实验数据和压测结果，再清理已核对的旧镜像缓存和轮转日志；不使用volume prune，不把/opt/javaee-exp4/data当缓存。原数据库、历史日志保留。拷贝源码发布材料及已生成的课程副本到A，不携带凭据。将[部门和员工工作簿](../docs/initialization.md#source-files)从受控目录单独只读放到 E 的 /opt/ooad/sources；两目录归UID/GID10001、权限700，原Excel文件600。/opt/ooad/private-preview由UID10001写入，预检CSV不得提交。

## 4. 构建及发布前检查（A）

```bash
set -a
. .local/swarm.env
set +a
export COURSE_SOURCE="$PWD/.local/course-release"
bash deploy/build-images.sh
```

构建脚本串行生成两个Java、两个前端、一个接入服务镜像；不会推送或发布。镜像打包显式跳过测试，必须另有当前源码的完整回归。A可用deploy/test-backend.sh配合ooad-java-build:clonefactory-0.0.2设置 `RBAC_TEST_MYSQL_IMAGE` 与 `RBAC_TEST_MONGO_IMAGE` 后执行隔离 MySQL/MongoDB 测试，默认 DDD；该脚本执行test及JaCoCo报告。三套实现的覆盖率复现与六项门槛检查按[后端复现第 7 节](../backend/README.md#7-jacoco-跨策略复现)执行，各版本是否通过以[验收记录](../docs/backend-test-cases.md#验证记录)为准；不能将单策略报告或跳过测试的打包结果称为整个工程100%。不要同时构建和压测。

登录有写权限的SWR后分别推送五个镜像，将生产env改成回读得到的RepoDigest；将deploy 和非秘密 env传到C同一发布根。数据库/监控镜像也记录实际摘要。每次变更使用新RELEASE_ID，保留上一版配置及镜像摘要用于回滚。

## 5. 离线首次安装与身份绑定

以下为全新环境首发步骤，当前首发已实际执行；不要对已运行的正式库重复建库/导入。旧服务备份核对后才清退，不覆盖原有exp4数据卷。Stack统一命名ooad，新MySQL卷ooad_mysql_v1与旧卷分离，固定B节点。首次导入期间五个产品服务副本均保持0。

首次安装在 C 为 `RBAC_REDIS_VOLUME`、`COURSE_REDIS_VOLUME` 分别创建独立外部卷，在 E 为 `MONGO_VOLUME`、`MONGO_CONFIG_VOLUME` 创建独立外部卷。已有实例只核对既有卷，切勿重建。Redis 默认地址为 `rbac-redis:6379` 和 `course-redis:6379`，口令通过各自的 Docker Secret 提供，后端以 `spring.data.redis.password` 读取。两个实例均启用 AOF，不开放公网。

授权版本触发器核实后，设置 APP_CACHE_ENABLED=true、演练专用 APP_CACHE_NAMESPACE 和正整数 APP_CACHE_TTL_SECONDS，再进行命中演示。RBAC 缓存故障回退 MySQL，恢复时复核版本和新键，禁止清库。课程 Redis 故障单独按课程服务日志处理。MongoDB 须为可达副本集，备份包含事件与序号，不能指向开发库。配置检查只验证渲染，不连接任何依赖。

除 `create-secrets.py` 生成的十份文件外，首次安装还要在同一私密目录中准备两份 Redis 口令、`mongo_key`、`mongo_admin`、`mongo_app` 和 `rbac_audit_mongo_uri`。口令采用无空格且无换行的随机值。成员密钥使用 MongoDB 认可的 keyFile 格式。URI 指向 `MONGO_MEMBER_HOST:27017`，使用 `rbac_audit` 专用读写账号、`rbac-audit` 副本集、多数派读取和有限超时。旧环境沿用现有密钥、口令和连接串。

在C同样登录具有镜像读取权限的SWR，再加载非秘密env、安全导入秘密文件并启动数据库阶段。Stack和新建初始化任务均传递registry auth；不能假定A的登录凭据自动出现在C：

```bash
set -a
. .local/swarm.env
set +a
# private目录来自安全传输，目录700、文件600；只输出Docker secret ID。
for name in mysql_root_password rbac_db_password course_db_password audit_db_password course_read_password jwt_secret employee_password admin_password rbac_protection_aes_key rbac_protection_hmac_key rbac_redis_password course_redis_password mongo_key mongo_admin mongo_app; do
  docker secret create "${SECRET_PREFIX}_$name" ".local/swarm-secrets-v1/$name"
done
# 连接串只在私密文件中保存，命令仅打印 Docker secret ID。
docker secret create "${SECRET_PREFIX}_rbac_audit_mongo_uri" ".local/swarm-secrets-v1/rbac_audit_mongo_uri"
export APP_REPLICAS=0
docker stack deploy --with-registry-auth -c deploy/stack.yml ooad
```

仅在 MongoDB 数据卷全新且没有副本集配置时，在 E 的 MongoDB 容器内通过本机连接初始化单成员 `rbac-audit`，成员地址使用 `MONGO_MEMBER_HOST:27017`。等到 PRIMARY 后，用挂载的 `admin` 与 `app` 文件分别建立管理账号和 `rbac_audit` 库的专用读写账号。已有库只检查主节点和认证，严禁重建账号或重新初始化。

当前服务器Docker20的stack deploy不支持--detach选项，以上命令默认异步返回；不得把命令返回当作全部服务已健康。课程Java运行镜像另含Fontconfig、DejaVu及文泉驿中文字体，供POI计算Excel列宽；非root运行也需要这些依赖。

MySQL新卷首启通过mysql-init.sh建立三库及账号、RBAC两份首次SQL与独立审计首次SQL。产品不自动导入万人或重授角色。MySQL健康后，在B把老师原始dump安全放到新输入目录，核对摘要，执行COURSE_DUMP=/绝对路径/原始dump.sql bash deploy/load-course-dump.sh；脚本拒绝非空course_project库，保留原SQL不改写。dump已含Flyway历史，课程随后正常validate/migrate；不伪造baseline或关闭校验。

在C逐项运行，每项必须等任务Complete、核对退出码0和保留日志后再执行下一项：

```bash
bash deploy/initialize-jobs.sh import
bash deploy/initialize-jobs.sh base-preview
bash deploy/initialize-jobs.sh base-apply
bash deploy/initialize-jobs.sh course-preview
bash deploy/initialize-jobs.sh course-apply
```

import建立10000员工+独立admin，各账号独立BCrypt盐；base-preview只读生成私有CSV，base-apply执行五角色首次授权。course-preview按真实来源核对工号、所属范围、当前绑定和账号状态；course-apply才在新部署库将旧工号user_id改成RBAC数字subject，保留老师teacher/student主键与业务关联，补建admin教师绑定后发布配置角色。任一冲突失败停止，不猜测合并人员，不重置运行期授权。

Java离线任务使用tasks.mysql直达唯一MySQL任务，避免万人BCrypt计算期间超过Swarm VIP的空闲连接时限；不能通过降低BCrypt强度或放弃整批事务来加快首次导入。任务失败先核对日志、退出码和数据库事务结果，保留原任务；确需重试同一阶段时，可仅对该次命令指定新名称，例如`RELEASE_ID="${RELEASE_ID}-import2" bash deploy/initialize-jobs.sh import`。后续阶段仍使用原发布配置，不重新建库或删除失败记录。

新服务器须从当前提交重新构建课程接入镜像（`deploy/integration.Dockerfile`），并把 `INTEGRATION_IMAGE` 指向新镜像的摘要。首次初始化脚本和角色配置随此镜像发布。只替换 RBAC 后端镜像不会更新首次接入逻辑。

按原始名单，首次接入后应有 10,000 人持有 `course-user`（仅 LOGIN），1 人持有 `course-admin`（LOGIN 及全部课程业务权限）。在 RBAC 的角色列表核对这两个接入角色，并分别用教师、学生账号和管理员账号验证对应入口。此人数仅用于核对全新部署，不能据此重置已有环境的授权。

有效身份应为190名本部员工+admin共191名教师、9810名学生、同一admin兼1名课程管理员。老师dump另有1教师和1学生演示记录，保留但不自动授RBAC角色；因此物理表行为192教师、9811学生，不能用物理人数冒充有效授权人数。相同回执重跑保留后续维护；课程绑定先成功但RBAC提交中断时可安全重试，两个数据库不伪装成分布式原子事务。

**首次开放前核对权限目录**

正式环境只使用本节的 `base-apply` 和 `course-apply` 初始化授权。禁止导入 `scripts/ui_acceptance_fixture.py` 或 `scripts/course_integration_fixture.py` 生成的虚构演示数据。两次初始化完成后，在 RBAC 库执行以下只读查询，按编码检查实际授权，不能只看前端能否展开。

```sql
SELECT s.code AS app, p.code, p.type, p.enabled+0 AS enabled, p.parent_id,
       (SELECT COUNT(*) FROM permissions c WHERE c.parent_id=p.id) AS children,
       EXISTS (SELECT 1 FROM role_permissions rp JOIN roles r ON r.id=rp.role_id
               WHERE rp.permission_id=p.id AND r.code='system-admin' AND r.enabled=1) AS admin_grant,
       (SELECT GROUP_CONCAT(CONCAT(a.http_method,' ',a.path_template) ORDER BY a.path_template)
        FROM permission_apis pa JOIN api_resources a ON a.id=pa.api_id
        WHERE pa.permission_id=p.id AND a.enabled=1 AND a.system_id=p.system_id) AS routes
FROM permissions p JOIN systems s ON s.id=p.system_id
WHERE s.code IN ('rbac','course-project-management')
  AND (p.parent_id IS NULL OR p.type='MENU')
ORDER BY s.code,p.code;
```

- 两个应用的登录资格 `rbac.login` 和 `LOGIN` 与各自业务菜单同级，均启用，`parent_id` 为空且 `children=0`。
- RBAC 的七个一级业务菜单均启用，系统管理员直接持有全部七项（`admin_grant=1`）。按 [RbacCatalog.menuRoutes](../backend/src/main/java/com/municipal/rbaccore/service/port/security/RbacCatalog.java) 核对十三条 GET 映射。人员管理 `rbac.workspace` 只含 `GET /api/users` 和 `GET /api/departments/tree`。新增员工、查看员工有效权限等仍须单独授权。
- 核对授权约束菜单 `rbac.roles.constraints.menu` 映射 `GET /api/role-constraints`，新增、编辑和移除分别授权。角色与权限、资源与 API、鉴权日志菜单分别核对 `GET /api/roles/{id}/permissions`、`GET /api/permissions/{id}/apis`、`GET /api/authorization-logs/{id}`。复用旧库时先审查各菜单已有持有人，补齐映射会使他们取得对应详情读取权。不得覆盖历史授权。
- 检查各外接应用登记的浏览器入口地址，不能用容器内网地址替代。首次开放后用仅有登录资格的员工核验首页，确认不会加载组织统计、人员及全局日志。为两个外部应用分别授权，检查搜索、翻页、普通跳转和撤权。未配置地址的应用不应出现可点击链接。
- 课程的 `MCO`、`MTR`、`MTE`、`MLG` 分别有 11、8、9、1 个直接子项，`IDR`、`IDU` 为独立根节点。课程角色按[课程接入配置](../integrations/course/initialization.json)核对，不套用 RBAC 系统管理员的判据。

结果不符时先暂停开放，核对初始化版本、回执和授权。复用旧库时先备份，另行比对已有菜单、接口映射、角色授权及签名。已有回执会保留原目录，重放首次初始化无法修复缺项。不要直接改写角色关联表绕过签名维护。

仅在全新环境首发且获发布授权时，确认预览和apply结果后，在C设置APP_REPLICAS=1重新stack deploy。数据库首次脚本只对全新卷执行，不把此流程作为旧库升级工具。

Docker20以restart-condition=none的普通Swarm服务承载一次性任务，完成后仍显示0/1；须查看任务Complete/Failed与退出码区分结果。验收后先归档服务Spec、任务详情和日志并核验，再按明确名称删除终态临时服务，保留正式服务、卷、Secrets及初始化结果。

## 6. 老师验收与日志

### 6.1 集群、网关与回退

下列命令供已获授权的演练使用。先记录 Git 提交、课程源提交、私有发布配置版本、镜像摘要、备份校验及恢复演练结果。发布前冻结同一版制品，保留上次可用配置、镜像、Secrets 和卷。服务名以默认栈 ooad 为例。

```bash
docker node ls
docker service ls
docker stack services ooad
docker service ps --no-trunc ooad_rbac-backend
docker service ps --no-trunc ooad_course-backend
docker service inspect ooad_rbac-backend ooad_course-backend --format '{{.Spec.Name}} {{.Spec.TaskTemplate.ContainerSpec.Image}}'
# 在各任务所在节点核对容器健康
docker ps --filter label=com.docker.stack.namespace=ooad --format '{{.Names}} {{.Status}}'
```

对照实际副本、节点、失败原因和健康检查。在内部网络核对两端 Actuator health、Redis PING、MongoDB 副本集主节点与多数派可用性。RBAC 关闭 Redis 和 MongoDB 的通用健康指示器，单看 UP 无法证明依赖工作。外部入口检查含直连及课程网关的权限集合与单项 CV，无凭据均应为 401。再用真实演示会话核对授权结果，详见[课程接入](../docs/course-integration.md)。若返回 404，先核对代理前缀、课程目录和身份开关。若后端任务反复退出，先检查 Secret 目标、库结构、资源限制和内网解析。滚动更新失败时核查 rollback 状态，需要恢复配置时使用已核对的旧清单及对应镜像，重新登录验证。服务回退不能撤销数据库写入，禁止以重建卷代替恢复。

### 6.2 用同一员工关联三个观察点

1. 使用专用演示账号，保留登录资格和一个可撤销的菜单授权。另开有权管理员会话。在界面重复读取本人身份，保存登录成功的 X-Request-Id。确认两次请求到达应用，记录同一时间段的层日志。
2. 在 RBAC 的 Redis 私网只读客户端，以本次 APP_CACHE_NAMESPACE 和虚构员工号对应的数字 ID 限定键。用内网 Prometheus 对比操作前后 `rbac_cache_requests_total{cache="rbac-identity",result="hit"}` 增量。只有存在键或 TTL 递减不能证明命中。演练窗口隔离其他流量，避免把全局计数归给某个请求。
3. 管理员撤销唯一菜单来源，保留登录。员工用原令牌访问原菜单 API，预期 403，取响应的 X-Request-Id。再读取本人身份，对照 MySQL `SELECT version FROM authorization_cache_state WHERE id=1` 和新键。旧键可保留到过期。恢复演示授权后再核对。课程端另用有本地档案的账号核验登录、全量目录与逐码判断，缺档案应在课程端拒绝。
4. 在已认证的只读 mongosh 会话切换到 URI 指定的审计库，替换两个请求编号，仅投影演示字段。核对成功与拒绝，课程业务审计另查 course_audit。MongoDB 中无记录时先查写入失败事件、时间和请求编号，不凭业务响应断言审计成功。

```bash
# 在私网运维终端用已认证的只读账号，禁止展示密码或读取值
redis-cli -h "$REDIS_HOST" -p "$REDIS_PORT" --scan --pattern "${APP_CACHE_NAMESPACE}:cache:rbac-identity:protected:*:u${DEMO_USER_ID}"
redis-cli -h "$REDIS_HOST" -p "$REDIS_PORT" TTL "$DEMO_KEY"
```

```javascript
db.authorization_logs.find(
  {request_id: {$in: ["登录成功的请求编号", "撤权后拒绝的请求编号"]}},
  {_id: 0, request_id: 1, event_type: 1, allowed: 1, http_status: 1, occurred_at: 1}
).limit(4)
```

### 6.3 双端入口和运行日志

```bash
python deploy/verify-deployment.py
# C：另开一个终端，显示实际Java Logback日志。
docker service logs --follow --since 2m ooad_rbac-backend
```

Stack为两个Java服务显式设置LOGGING_PATTERN_DATEFORMAT，时间格式包含Asia/Shanghai及+08:00，例如2026-11-23T12:37:29.205+08:00；线上已实测生效。不依赖JVM或容器默认时区，不改变数据库/JWT的UTC语义。docker service logs --timestamps额外添加的Docker原始采集时间戳仍为UTC，不能通过Logback修改；普通课堂查看使用以上不带--timestamps的命令，取证归档继续保留UTC采集时间。接入支撑Python技术日志仍为UTC，不扩大两Java日志的北京时间承诺。

在RBAC浏览器依次切换个人工作台、应用管理、部门管理、人员管理、角色与权限、资源与API、鉴权日志。核对每次实际/api请求成功，以及对应Controller/Service的开始、完成、耗时日志；不能以Nginx访问日志或数据库鉴权日志代替。无需在前端新增“日志控制台”，页面正常加载及后端日志同步出现即可。Stack明确配置三层DEBUG、根INFO；日志不含密码、JWT、Authorization、完整参数或响应。Docker每容器10MB×5轮转，退出/更新前将验收时间段导出到受控归档目录。

在内网核对两个 Java 服务、四个节点及 Prometheus 自身的采集状态。详见[监控](monitoring.md)。9090 和 9100 不公开。

### 6.4 已初始化的环境如何启用员工编辑

先备份数据库、原镜像摘要及运行配置。新库随首次授权登记编辑操作。已有回执的环境保留人员和授权，不重跑首次导入。核对 RBAC 下的 `PUT /api/users/{id}/profile` 和人员管理菜单 `rbac.workspace` 下的“编辑员工”按钮 `rbac.users.profile.write`。缺少时单独登记并关联两者，再通过角色授权为系统管理员追加该按钮，保留已有权限。由应用校验约束并维护关系签名，禁止手工覆盖角色权限表。

先更新 RBAC 后端，健康检查通过后再更新前端。后端单副本重启会使原会话失效。重新登录，核对行内编辑按钮、无权访问的拒绝结果和原有人员角色关系。真实姓名、电话变更及冲突测试只在隔离库执行。覆盖率按[后端复现说明](../backend/README.md#7-jacoco-跨策略复现)单独生成。

### 6.5 应用登记及授权检查

在隔离环境登记一个没有地址和 API 的应用，确认它默认启用且不自动授予角色。仅为一个验证角色分配 `LOGIN`，核对获授权与未获授权员工的登录结果。登记业务接口时可以分步保存，未获授权前访问应被拒绝。课程网关继续核对 17 个短码和各自的必要路由。

首次建库使用当前 SQL。已有环境先核对应用启停值、登录资格、授权关系、菜单映射和数据库结构，保留数据卷与原回执，不重跑首次初始化。前后端、网关及数据库结构需配套发布。已有库不会随镜像更新自动补齐权限。发布前在备份副本上核对以下项目。

- 应用启停由 `enabled` 决定，逐项核对固定登录资格和角色授权。核对授权约束菜单的读取映射及其写操作，移除已下线的公司统计和接入诊断映射。
- 对照 [RBAC 权限目录](../backend/src/main/java/com/municipal/rbaccore/service/port/security/RbacCatalog.java) 核对 47 个 API 和 52 项权限。批量导入员工绑定下载模板、预检、确认三个接口。删除应用和删除角色各绑定一个独立接口。逐项确认授权对象，保留原有授权关系和签名校验，不以停用权限代替删除权限。
- 发布后重新登录，核对工作台入口、配置回读、授权约束列表和冲突提示。用隔离账号验证模板下拉范围、错误文件预检及无权删除时的拒绝结果。导入文件上限为 2 MiB，网关为包含表单字段的请求预留 3 MiB。

## 7. 备份与回滚

MySQL三库统一进行受控逻辑备份（包含file_object文件内容及course_audit），归档到另一节点或本机并核对可恢复；保留原始dump、原Excel、旧库、旧实验数据及历史验收日志。镜像更新失败由stop-first/rollback恢复上个Spec；涉及数据初始化的失败不靠回滚镜像恢复数据库，使用已验证备份或另建新卷。不得用docker system prune --volumes、删除原卷或drop旧库来处理故障。恢复后重新登录，验证旧JWT失效及业务数据回读。MongoDB 备份在同一一致性边界保存事件及序号两个集合；恢复后先核对序号存在且不小于集合最大 ID，再启用审计写入。

## 本机依赖安装

使用JDK21、Maven及Git。使用用户提供的老师本地spring-fundamentals真实`cn.edu.xmu:clonefactory:0.0.2`；源码固定提交`40583ff94764d2e758bcb13be17f5c05ea4d6352`，不是将旧构件改名。来源为[老师spring-fundamentals](https://gitee.com/mingqcn/spring-fundamentals/tree/40583ff94764d2e758bcb13be17f5c05ea4d6352/clonefactory)，源码工作树已核对干净。CopyProcessor.java在原Windows CRLF检出下的SHA-256为`161253932c623301e3f90726548e8821c87d9928ee518a47ee7b6f51ec6e3fd8`，Linux LF及去CR后的统一摘要为`60ee8327a248a96e1a9541cba4b9005f7f411d03c4f6f3af370c7df44285e831`；容器按后者校验，不改写源码。来源仓库许可为Apache-2.0，源码与jar只放忽略目录及本机Maven仓库。

以下PowerShell命令在仓库根执行，使用新的本地忽略目录；目录已存在时先核对所属及提交，不覆盖。编译器proc=full使老师处理器源码可在Java21正确编译，不改老师源码，也不连带升级本项目Boot、JDK或Lombok。镜像构建使用java-build.Dockerfile安装同一固定版本；原老师目录不修改。

```powershell
git clone --no-checkout https://gitee.com/mingqcn/spring-fundamentals.git .local/teacher-clonefactory-build
git -C .local/teacher-clonefactory-build checkout --detach 40583ff94764d2e758bcb13be17f5c05ea4d6352
git -C .local/teacher-clonefactory-build rev-parse HEAD
Push-Location .local/teacher-clonefactory-build/clonefactory
mvn -B -ntp '-Dmaven.compiler.proc=full' clean install
Pop-Location
```

确认安装BUILD SUCCESS且提交完全一致，再构建本工程。完整功能回归需先准备对应隔离MySQL专库，见[后端回归配置](../backend/README.md#2-本地回归与隔离)；只打包时可以显式跳过测试，但不得把该构建结果表述为回归通过。首次依赖下载需要Gitee/Maven网络。密码、token、生成报告和老师源码留在忽略目录，不提交Git。


本机组织账号导入、五角色预检/首次授权及默认JAR仍按[后端说明](../backend/README.md#3-新项目本地初始化与运行)和[复现指南](../docs/initialization.md#reproduction)执行。默认初始化仅登记RBAC；课程配置独立显式接入，不由产品启动自动触发。用户桌面设计交付与实际发布资料按明确修订任务同步；老师原目录保持不变。

## 请求来源IP

RBAC与正式接入服务默认不信任任何转发头。下次发布前分别核对实际Nginx/接入服务的对端地址及专用内网，设置RBAC_AUDIT_TRUSTED_PROXIES和INTEGRATION_AUDIT_TRUSTED_PROXIES；值为逗号分隔的IPv4/IPv6 CIDR，仅包含可信代理，不配置公网、整个云内网或0/0。Stack分别传入AUDIT_TRUSTED_PROXIES，RBAC禁用框架自动解析转发头，以免绕过此边界。

Nginx在/api/、/auth/与/course-identity/均使用X-Forwarded-For=$remote_addr覆盖公网输入。接入服务仅信任已配置对端，按请求隔离来源后传给真实RBAC；多值、重复或非法转发头均回退实际连接地址。课程后端调用接入服务若没有可信原始用户地址，就记录服务调用地址；不修改老师前端来让浏览器自报IP。若新增前置负载均衡，应先重新设计可信链，不直接采用外部任意地址链。

日志详情显示请求来源IP，旧日志为空并显示未采集。client_ip为新库首次结构；旧库不会自动增加列，不交付升级SQL。现行发布在服务器内部备份后，以首次SQL建立新结构副本，复制并核对原数据，再离线原子换表，旧表完整另存；无自动JPA升级或清空重建。实际可信对端、数据保留及管理/接入来源防伪造结果见本次发布记录，后续代理或网络变更必须重新核对。

正式Waitress入口使用--no-clear-untrusted-proxy-headers保留原始头，同时保持trusted_proxy=None，不由运行器改写REMOTE_ADDR。是否采用来源头仅由Gateway的实际连接方CIDR与单值IP校验决定；默认空信任配置仍忽略所有转发头。测试从Docker CMD解析实际Waitress参数并经过其中间件，防止运行器提前清头导致来源退化为Nginx地址。
