# 独立函数式后端

[业务需求](../docs/requirements.md) · [函数式设计](docs/backend-design.md) · [共用 OpenAPI](../api/openapi.yaml) · [测试用例](../docs/backend-test-cases.md)

本工程在同一仓库独立发布。现有 Vue 页面、58 个 HTTP 操作、导入和首次授权的输入输出保持一致。主工程继续通过 `structured|ddd|fullpower` 选择策略。函数式进程固定使用 Spring MVC、JPA 和函数式业务实现，直接启动自己的 JAR。

## 从仓库根构建

准备 JDK 21、Maven 和[真实 CloneFactory 0.0.2](../deploy/java-build.Dockerfile)。不需要先安装或打包主工程。构建时需要同一提交中的共享源码和测试资源，请保留完整仓库。

```sh
mvn -f functional/backend/pom.xml clean package -Dmaven.test.skip=true
java -jar functional/backend/target/rbac-functional-0.1.0.jar
```

启动前按[运行配置](backend/src/main/resources/application-core-runtime.yml)提供现有 RBAC 的数据库连接、审计库、Redis、数据保护密钥、登录签名密钥和本入口的 issuer。移除继承自主工程的 `APP_BACKEND_STRATEGY`，显式设置时只接受 `functional`。本地 HTTP 默认 8082。外部身份入口由 `APP_IDENTITY_ENABLED=true` 开启。仅使用已初始化完成的 `rbac_core`，不自动建表、导入或授权。

## 独立验证

1. 按[隔离配置](../backend/README.md#2-本地回归与隔离)准备单独的 MySQL 六个专库、MongoDB 单节点副本集和临时保护密钥。设置 `RBAC_CACHE_REDIS_PORT` 指向本次测试的回环 Redis。三份源工作簿在仓库根或 `RBAC_TEST_EXCEL_DIR`。测试会重建夹具，严禁连接业务实例。
2. 执行下列命令。第一个命令运行含数据库和 HTTP 的完整函数式套件，第二个命令仅构建用于核对隔离性的主 JAR。最后一步需要 Python 3 和 PyYAML。

```sh
mvn -f functional/backend/pom.xml clean verify
mvn -f backend/pom.xml package -Dmaven.test.skip=true
python -m unittest discover functional/tests
python scripts/verify_requirement_links.py
```

Surefire 以仓库的 `backend/` 为工作目录，用于解析共用测试配置中的相对 SQL 路径。函数式编译、测试结果和 JaCoCo 分别位于 `functional/backend/target/` 下的 `classes/`、`surefire-reports/` 和 `site/jacoco/index.html`。每次变更源码清单后执行 clean。该报告只对应本工程，不参与主工程三套策略的覆盖率合并。R45 属于 FullPower。共享的 R43 在这里走 MVC、Redis 和 JPA。

## 独立容器与数据边界

使用支持 Dockerfile 专属忽略规则的 BuildKit，从仓库根执行。构建基础镜像固定了 CloneFactory 来源，生产镜像只复制独立 JAR。

```sh
docker build -f deploy/java-build.Dockerfile -t ooad-java-build:clonefactory-0.0.2 .
docker build -f functional/Dockerfile -t "$FUNCTIONAL_BACKEND_IMAGE" .
docker stack config -c functional/deploy/stack.yml
```

[独立 Stack](deploy/stack.yml) 使用独立名称，例如 `rbac-functional`。部署前确保目标节点可拉取这两个镜像，已有 `javaee-proxy`、外部密钥和数据服务可用。按[主环境配置](../deploy/swarm.env.example)复用 `SECRET_PREFIX`、`RBAC_PROTECTION_VERSION`、Redis 地址、缓存命名空间和 `RBAC_FRONTEND_IMAGE`。另设 `FUNCTIONAL_BACKEND_IMAGE`、`FUNCTIONAL_PUBLIC_ORIGIN`（含 8089 端口）、`RELEASE_ID` 和允许跨域的 `COURSE_PUBLIC_ORIGIN`。检查反向代理可信地址后再发布。

| 服务 | 访问边界 |
| --- | --- |
| functional-ui | 复用 Vue 镜像，在管理节点发布 8089，独立 Nginx 将 /api/ 和 /auth/ 转发至 functional-api |
| functional-api | 单副本，业务端口 8082、健康检查 8083 仅在内部使用，更新先停后启 |
| 存储 | 复用 MySQL、MongoDB 和 Redis，无新数据卷、建库命令或初始化任务 |

**共享业务库的两个后端应轮换承接真实流量。** 工号、角色、规则和密码等写入会直接影响同一份数据。JWT 会话索引及改密撤销记录仅在签发进程内有效，另一进程无法即时撤销已签发会话。切换时先停止旧入口及其后端，再启用新入口，客户端重新登录。请勿让两个后端轮询接收同一入口的请求。独立 Stack 不改课程系统的转接地址，课程联调须另行核对转接配置。需要并行测试时采用各自的隔离库。

离线命令保留在 JAR 中，类名分别为 `com.municipal.rbaccore.bootstrap.ImportCommand` 和 `com.municipal.rbaccore.bootstrap.BootstrapAuthorizationCommand`。它们只用于[空库初始化流程](../docs/initialization.md)，已有共享业务数据时跳过。
