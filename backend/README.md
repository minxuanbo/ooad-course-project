# RBAC后端

Java21、Spring Boot3.5.6、Spring Data JPA、MySQL8.4及老师真实CloneFactory。同一工程内提供 Structured、DDD、Functional 和 FullPower。四套实现分别采用事务脚本、领域仓储编排、纯函数核心与副作用外壳、由领域对象驱动的状态变更。完整[后端设计](../docs/backend-design.md)说明共享API、用例、基础设施边界及代码与测试归类。

CloneFactory当前固定0.0.2，源码提交40583ff94764d2e758bcb13be17f5c05ea4d6352；按[本机依赖安装](../deploy/README.md#本机依赖安装)构建老师真实源码，依赖及处理器版本由同一个Maven属性维护。

组员从[完整本地复现](../docs/initialization.md#reproduction)开始，记录实际检出分支及提交。四套实现的依赖方向见[分层包图](../docs/backend-design.md#91-包图)。跟踪一次人员授权时，比较[函数式纯计划](../docs/backend-design.md#9313-functional)与[满血人员聚合](../docs/backend-design.md#9314-fullpower)。

## 1. 目录与构建

```text
backend/
├── pom.xml
├── src/main/java/com/municipal/rbaccore/
│   ├── api/{auth,user,department,role,resource,audit,identity,shared}
│   ├── service/port/{auth,user,department,role,resource,audit,identity,security,importing,bootstrap,error}
│   ├── service/structured/{auth,user,department,role,resource,audit,identity,security,importing,bootstrap}
│   ├── service/fullpower/{application,domain}
│   ├── service/functional/{core,auth,user,role,resource,identity,constraint,...}
│   ├── service/ddd/application/{auth,user,department,role,resource,audit,identity,security,importing,bootstrap,support}
│   ├── service/ddd/domain/{model,model/policy,repository}
│   ├── infrastructure/{persistence,security,web,logging,excel}
│   ├── config
│   └── bootstrap
├── src/test/java/com/municipal/rbaccore/{r01…r38,shared,api,config,infrastructure}
└── scripts/{accept-runtime.py,jacoco-evidence.py,tests,test-backend.ps1}
```

DDD 持久化适配器位于 `infrastructure/persistence/ddd`。测试按现行需求编号组织。例如 `r10` 下的部门维护 HTTP 测试使用隔离 MySQL，领域规则测试直接核对可信根保护、空节点删除和同父名称唯一性。各编号的测试入口见[需求](../docs/requirements.md)。部门规则由 `OrganizationPolicy` 执行，五个基础管理级别的领域常量统一定义在 `Role`，应用服务负责事务与错误翻译。

先按[固定依赖安装](../deploy/README.md#本机依赖安装)准备老师CloneFactory。以下命令在仓库根执行：

```powershell
mvn -f backend/pom.xml clean test-compile
mvn -f backend/pom.xml clean package
python -B -m unittest discover -s backend/scripts/tests -v
```

完整package包含真实MySQL测试，必须先提供对应本机专库及测试账号；不能指向业务库。测试变量/库映射见下节；跨策略覆盖率按第7节合并并执行原六项零遗漏门槛，单策略报告不代表整个工程的合并覆盖率。打包结果为backend/target/rbac0-0.1.0.jar，默认入口com.municipal.rbaccore.bootstrap.RbacApplication。

## 2. 本地回归与隔离

审计 HTTP 回归另需本机 MongoDB 8 副本集 `rbac-audit`。使用独立数据目录和端口，绑定 `127.0.0.1`。先启动 `mongod --replSet rbac-audit --bind_ip 127.0.0.1 --port 27027 --dbpath <本次新建目录>`，再用 `mongosh --host 127.0.0.1 --port 27027` 执行 `rs.initiate({_id:"rbac-audit",members:[{_id:0,host:"127.0.0.1:27027"}]})`，确认 `db.hello().isWritablePrimary`。运行测试时提供 `RBAC_AUDIT_TEST_MONGO_URI=mongodb://127.0.0.1:27027/?replicaSet=rbac-audit&directConnection=true&readConcernLevel=majority`。四个 HTTP profile 固定用 `rbac_audit_t05_test`、`rbac_audit_t07_test`、`rbac_audit_t09_test`、`rbac_audit_t11_test`，测试会清理夹具。并行比较策略时每套使用独立的 MongoDB 与 MySQL 实例。

| 环境变量 | 必须匹配的本机专库 |
| --- | --- |
| RBAC_CORE_TEST_DB_URL | rbac_core_t02_test |
| RBAC_CORE_IMPORT_TEST_DB_URL | rbac_core_t03_test |
| RBAC_CORE_HTTP_TEST_DB_URL | rbac_core_t05_test |
| RBAC_CORE_RESOURCE_TEST_DB_URL | rbac_core_t07_test |
| RBAC_CORE_ROLE_TEST_DB_URL | rbac_core_t09_test |
| RBAC_CORE_USER_TEST_DB_URL | rbac_core_t11_test |

另提供共用RBAC_CORE_TEST_DB_USER/PASSWORD。URL只允许127.0.0.1或localhost及明确端口/专库，建议UTC参数；原profile/库名为兼容既有安全守卫而保留，不再决定测试源码目录。原Excel保留仓库根，可用RBAC_TEST_EXCEL_DIR明确指定原件目录。所有数据源安全守卫先于创建连接执行，不应为跑通测试放宽。

在测试进程环境中设置 `RBAC_PROTECTION_VERSION`（例如 `test-v1`）、`RBAC_PROTECTION_AES_KEY` 和 `RBAC_PROTECTION_HMAC_KEY`。两把密钥各自独立随机生成，由 32 字节 Base64 编码，仅供隔离测试使用。运行 Python 部署校验回归需要 PyYAML。

分别将 `APP_BACKEND_STRATEGY` 设为 `structured`、`ddd`、`functional`、`fullpower`，每种策略使用独立实例及六个同名测试专库运行相同测试。测试需要创建故障注入触发器；MySQL 8.4开启binlog时仅在私有测试实例允许`log_bin_trust_function_creators=ON`。

Windows可使用[scripts/test-backend.ps1](scripts/test-backend.ps1)，其只检查前置并运行Maven，不创建/清空实例。跨平台直接运行上述Maven命令。模型测试只在其专库create-drop；HTTP/导入测试使用正式SQL及事务/清理夹具，不能在业务库执行。

## 3. 新项目本地初始化与运行

RBAC 产品审计独立用 MongoDB 副本集。为实际 JAR 设置 `RBAC_AUDIT_MONGO_URI`，其数据库路径为本次新建的 `rbac_audit`，URI 带 `replicaSet`、多数派读及有限超时。服务在首个审计读写时建立索引和序号。MongoDB 离线时已获授权的审计查询返回 `503 AUDIT_STORAGE_UNAVAILABLE`，RBAC 的 MySQL 业务仍运行；详情、存储与留存见[后端设计](../docs/backend-design.md#53-rbac-审计存储与故障行为)。

先显式准备独立rbac_core及专用账号，依次执行deploy/rbac-core-schema.sql、deploy/rbac-core-runtime.sql；应用启动只validate，不建表。完整来源/五角色/幂等规则见[初始化设计](../docs/initialization.md)。通过秘密环境配置提供RBAC_CORE_DB_URL/USER/PASSWORD、RBAC_CORE_SOURCE_DIR（含三份原Excel的仓库根）、RBAC_CORE_EMPLOYEE_PASSWORD和RBAC_CORE_ADMIN_PASSWORD；可选RBAC_CORE_ADMIN_USERNAME默认admin。不在命令参数、Git或报告填写秘密。

导入、首次授权、课程接入和产品启动须对同一个库使用相同的 `RBAC_PROTECTION_VERSION`、`RBAC_PROTECTION_AES_KEY` 和 `RBAC_PROTECTION_HMAC_KEY`。使用该库专属的两把独立密钥，按[首次部署指南](../deploy/README.md#3-准备发布材料本机)生成并保管。

在仓库根按顺序执行。导入、首次授权和产品均使用 `APP_BACKEND_STRATEGY`。可选 `structured`、`ddd`、`functional` 和 `fullpower`，默认 `structured`，未知值使启动失败。

选择 `fullpower` 时，`GET /api/me` 与已开放的 `GET /auth/me` 默认走同端口 WebFlux。用 `APP_FULLPOWER_REACTIVE_ENABLED=false` 可在重启后切回 MVC，对照时使用同一个 JAR 和数据库。R2DBC 使用现行 JDBC URL 的主机、端口、库名和同一账号，连接池上限由 `APP_FULLPOWER_REACTIVE_POOL_SIZE` 设置，默认 10。身份数据读取及连接获取用 `APP_FULLPOWER_REACTIVE_TIMEOUT`，默认 3 秒。需要指定 R2DBC TLS 模式时，设置 `APP_FULLPOWER_REACTIVE_SSL_MODE`，未设置时沿显式 JDBC `sslMode` 或 MySQL R2DBC 默认 `PREFERRED`。旧 JDBC 的 `useSSL=false` 和公钥检索开关保留在 JDBC。MySQL `caching_sha2_password` 的完整认证需要为 R2DBC 提供 TLS。 [响应式边界](../docs/backend-design.md#34-fullpower-高频身份读取) · [本机负载复跑](https://github.com/minxuanbo/ooad-course-project/blob/5734a49abd37d2c4e5aff021749ccdf01629c4af/docs/testing-acceptance.md#task18-reactive)


```powershell
$env:APP_BACKEND_STRATEGY='structured'
# 导入组织和账号，尚不授角色。
java '-Dloader.main=com.municipal.rbaccore.bootstrap.ImportCommand' -cp backend/target/rbac0-0.1.0.jar org.springframework.boot.loader.launch.PropertiesLauncher
# .local目录须存在，预检CSV必须为新文件；生成后先核对清单。
java '-Dloader.main=com.municipal.rbaccore.bootstrap.BootstrapAuthorizationCommand' -cp backend/target/rbac0-0.1.0.jar org.springframework.boot.loader.launch.PropertiesLauncher --rbac.core.preview-file=.local/initial-role-preview.csv
# 不带preview-file才执行首次批量授权。
java '-Dloader.main=com.municipal.rbaccore.bootstrap.BootstrapAuthorizationCommand' -cp backend/target/rbac0-0.1.0.jar org.springframework.boot.loader.launch.PropertiesLauncher
# 默认产品入口启动；再次启动不导入或重授角色。课程按独立首次配置接入，初始共两应用，不导入其他业务目录。
java -jar backend/target/rbac0-0.1.0.jar
```

HTTP默认8081，前端代理/api不变。后端46项管理操作与8项可选通用应用身份操作的机器契约见[OpenAPI](../api/openapi.yaml)。需要新空库端到端复现时，使用[accept-runtime.py](scripts/accept-runtime.py)并按[验收说明](../docs/backend-test-cases.md#验证记录)提供实际私有datadir、MySQL客户端及JDK21。每次为所选 `APP_BACKEND_STRATEGY` 提供独立空库，报告会记录策略。验收须显式传入本机非默认端口、直连的 `RBAC_AUDIT_MONGO_URI`，路径为 `rbac_audit`，使用专用空审计库。探针拒绝非空 MySQL 库和额外Spring/JVM覆盖，不提供清库开关。若 Windows 上 JDK 报本机套接字 `Invalid argument: connect`，可在当前终端将 `TEMP` 和 `TMP` 指向实际存在、可写的短路径目录，再启动验收。

## 4. 当前部署边界

两个后端在服务器均采用DDD，两个Nginx公开80/8088；Java、MySQL与监控仅内网。RBAC管理端口8082提供Actuator健康与Prometheus。根Dockerfile及构建脚本使用backend目录、固定真实CloneFactory0.0.2。配置与执行见[部署指南](../deploy/README.md)，实际发布和待发布项见[验收](../docs/backend-test-cases.md#验证记录)，不从源码推断线上状态。

## 5. 可选通用应用身份服务

`APP_IDENTITY_ENABLED`默认false；显式开启后提供8项老师要求的完整身份协议，资源目录来自所有已登记应用；teacher/student/课程管理员由配置角色表达，API类型要求非空有效映射。课程业务仍只在老师工程。配置、独立空库夹具及双系统验证脚本见[课程接入](../docs/course-integration.md)，不得向真实员工库导入虚构验收SQL。

课程接入需在原万人导入、五角色授权后，使用独立`scripts/initialize_course_integration.py`预览及apply，为本部员工授teacher、其余授student、合格管理员兼course-admin，并建立课程本地绑定。此工具不进入后端业务装配，不由身份开关自动执行；课程角色与RBAC管理准入仍独立。

操作查询读取数据库api_operations；首次接入脚本显式导入integrations/course/operations.json，后续由向导维护；JWT秘密/签发者、两种本机Origin及分页差异见[完整身份设计](../docs/backend-design.md#83-接入应用与课程系统)。身份协议由RBAC实现，课程业务仍在老师工程。

## 6. 管理与外部应用统一JWT

两类登录通过JwtIdentityStore/JwtIdentityCodec统一签发及校验HS256 JWT；管理aud为rbac，外部aud为单一登记应用，使用Bearer请求头，继续实时读取权限。IDENTITY_JWT_SECRET/IDENTITY_JWT_ISSUER同时用于两类JWT，APP_IDENTITY_ENABLED仅控制外部8项端点。未配秘密时每进程随机；无论密钥是否固定，当前进程内会话索引在重启后丢失，须重新登录。当前测试与证据从[验收入口](../docs/backend-test-cases.md#验证记录)阅读。

## 7. JaCoCo 跨策略复现

历史版本的[完整HTML/XML报告包](https://github.com/minxuanbo/ooad-course-project/blob/5734a49abd37d2c4e5aff021749ccdf01629c4af/docs/reports/jacoco/final-rbac/README.md)可直接下载查看；其来源及边界见[当时的验证记录](https://github.com/minxuanbo/ooad-course-project/blob/5734a49abd37d2c4e5aff021749ccdf01629c4af/docs/history/verification/ui-performance-evidence.md#authorization-loading-performance-20261124)。下面的方法用于重新测试和生成新的报告。

使用独立的真实MySQL测试实例及第2节六个专库，测试会建立和清理夹具、注入故障，不能使用业务库。纯领域、端口边界、文件和密码学测试与真实MySQL契约测试互补，不能将全部测试称为数据库测试。各策略串行运行，避免覆盖同一个 target 或同时清理测试库。完整快照还需提供回环 Redis 的 `RBAC_CACHE_REDIS_PORT`，让 R43 命中场景实际执行。

先安装官方JaCoCo CLI 0.8.14的nodeps JAR，例如通过Maven的`dependency:get`获取`org.jacoco:org.jacoco.cli:0.8.14:jar:nodeps`。下列命令在仓库根执行，Maven使用JDK21，测试数据库环境变量已配置；Maven镜像按本机情况选择。`.local/coverage-run`必须是本次新证据目录。

### 当前四策略全量回归

R45 的 [响应式身份 HTTP 测试](src/test/java/com/municipal/rbaccore/r45/R45ReactiveIdentityHttpTest.java) 只在 FullPower 执行。四套实现分别在全新工作目录中运行 `mvn -f backend/pom.xml clean test`，使用相同的源码、工作簿、编译环境和第 2 节的独立测试库。每次通过 `APP_BACKEND_STRATEGY` 选择实现。保留各目录的 `target`，不要把含环境信息的 Surefire XML 上传到仓库。

合并前逐套核实构建成功、用例清单相同、失败和错误均为零。FullPower 全部执行，其他三套只能跳过上述类中的测试，这些测试必须能在 FullPower 找到同名通过记录。跳过次数单列，不能算作通过。逐文件比较四套源码、POM 和全部生产 `.class` 的 SHA-256，任一不符就停止合并。

仓库的 `jacoco-evidence.py snapshot` 要求单套零跳过，会拒绝另外三套的条件跳过。保留这项检查。当前报告在完成上述核对后，按策略把四份原始 `jacoco.exec` 分别保存到新目录 `.local/coverage-run/<strategy>/`，使用官方 CLI 合并。以下命令在最后一套的仓库根执行，保留该次原始 `backend/target`。

```powershell
$coverageCli="$env:USERPROFILE/.m2/repository/org/jacoco/org.jacoco.cli/0.8.14/org.jacoco.cli-0.8.14-nodeps.jar"
$inputs = foreach ($strategy in 'ddd', 'structured', 'functional', 'fullpower') {
  (Resolve-Path -LiteralPath ".local/coverage-run/$strategy/jacoco.exec" -ErrorAction Stop).Path
}
$out = '.local/coverage-run/combined'
New-Item -ItemType Directory -Path $out -ErrorAction Stop | Out-Null
java -jar $coverageCli merge @inputs --destfile "$out/jacoco.exec"
if ($LASTEXITCODE) { throw '执行数据合并失败' }
java -jar $coverageCli report "$out/jacoco.exec" --classfiles backend/target/classes --sourcefiles backend/src/main/java --encoding UTF-8 --html "$out/html" --xml "$out/jacoco.xml" --csv "$out/jacoco.csv"
if ($LASTEXITCODE) { throw '报告生成失败' }
$report = [xml](Get-Content -LiteralPath "$out/jacoco.xml" -Raw -Encoding utf8)
foreach ($metric in 'INSTRUCTION','BRANCH','LINE','COMPLEXITY','METHOD','CLASS') {
  $counter = @($report.report.counter | Where-Object { $_.type -eq $metric })
  if ($counter.Count -ne 1 -or $counter[0].missed -ne '0' -or [int]$counter[0].covered -le 0) {
    throw "$metric 计数缺失、为空或有遗漏"
  }
}
```

<details>
<summary>仅适用于每套测试均无条件跳过时的严格快照命令</summary>

```powershell
foreach ($strategy in 'ddd', 'structured', 'functional', 'fullpower') {
  $env:APP_BACKEND_STRATEGY=$strategy
  mvn -f backend/pom.xml clean package
  if ($LASTEXITCODE -ne 0) { throw "$strategy 回归失败" }
  python backend/scripts/jacoco-evidence.py snapshot --target backend/target --strategy $strategy --output ".local/coverage-run/$strategy"
  if ($LASTEXITCODE -ne 0) { throw "$strategy 快照失败" }
}
$coverageCli="$env:USERPROFILE/.m2/repository/org/jacoco/org.jacoco.cli/0.8.14/org.jacoco.cli-0.8.14-nodeps.jar"
python backend/scripts/jacoco-evidence.py merge --ddd .local/coverage-run/ddd --structured .local/coverage-run/structured --functional .local/coverage-run/functional --fullpower .local/coverage-run/fullpower --classes backend/target/classes --sources backend/src/main/java --cli $coverageCli --java java --output .local/coverage-run/combined
if ($LASTEXITCODE -ne 0) { throw '覆盖率合并或零遗漏检查失败' }
```

工具保存测试计数、全部生产class的SHA-256及执行数据摘要；不复制可能含环境凭据的Surefire XML，不覆盖旧证据。合并时所有策略快照的生产字节码均须与当前 class 文件一致，使用官方CLI输出HTML/XML，再检查INSTRUCTION、BRANCH、LINE、COMPLEXITY、METHOD、CLASS全部missed=0；没有包排除或降门槛开关。

</details>

### 使用原有 Maven 门槛

最后将同一合并exec交给pom中原有`coverage-check`，不能用单策略exec替代，也不要再执行clean或重编译。以下操作保留并恢复最后一次运行的原始执行数据：

```powershell
Copy-Item backend/target/jacoco.exec .local/coverage-run/last-strategy-original.exec -ErrorAction Stop
try {
  Copy-Item .local/coverage-run/combined/jacoco.exec backend/target/jacoco.exec
  mvn -f backend/pom.xml org.jacoco:jacoco-maven-plugin:0.8.14:check@coverage-check
  if ($LASTEXITCODE -ne 0) { throw 'Maven六项门槛未通过' }
} finally {
  Copy-Item .local/coverage-run/last-strategy-original.exec backend/target/jacoco.exec
}
```

100%表示当前测试执行覆盖全部JaCoCo可测计数，不证明不存在缺陷、完成所有业务场景、已通过压测或线上已发布。每次生产代码变更后须重新取得同字节码的完整跨策略证据；历史报告不能直接沿用。
