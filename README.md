# RBAC Platform · 统一权限管理平台

RBAC Platform 集中管理多个应用的账号、角色和访问权限。管理员定义哪些角色可以进入应用、看到菜单或调用接口，部门负责人在授权范围内为员工授撤角色。员工可以在个人工作台打开已获授权的应用，也可以查看每项权限来自哪个角色。

**Java 21 · Spring Boot 3.5 · Vue 3 · MySQL 8.4 · Redis · MongoDB**

[快速体验](#快速体验) · [本地运行](#本地运行) · [API 契约](api/README.md) · [架构设计](docs/backend-design.md) · [部署指南](deploy/README.md) · [文档索引](docs/README.md)

[![个人工作台展示员工可访问的应用、最近使用记录和账号安全信息，截图使用虚构数据](docs/screenshots/workbench.png)](docs/frontend-design.md)

## 快速体验

克隆项目后，用浏览器打开 `prototype/index.html`，使用演示账号 `admin` 和口令 `Demo@2026` 登录。试着给员工分配角色，再切换身份查看可用操作。这个[离线演示](prototype/README.md)使用虚构数据，刷新即可重置。它保留了早期的总览和权限目录，当前功能以 [Vue 管理端](frontend/)和[功能说明](docs/requirements.md)为准。

```bash
git clone https://github.com/minxuanbo/rbac-platform.git
cd rbac-platform
```

## 从授权到撤权

假设项目部新来一位人事专员，需要查询全公司员工，暂时不能编辑人员资料。

1. 管理员创建“人员查询员”角色，授予 RBAC 登录资格和人员管理菜单，再把这个角色设为项目部可用。
2. 符合授予条件的部门负责人给专员分配角色。专员登录后能搜索全公司员工，在“我的权限”里可以查看授权来源。
3. 专员没有资料编辑权限，页面隐藏编辑按钮。直接调用编辑 API 也会被拒绝。即使后来获授编辑权限，写入仍需通过管理范围和人员保护检查。
4. 负责人撤回这个角色后，如果没有其他角色提供相同权限，专员用原令牌再次请求时就无法继续查询。审计人员可以按请求标识核对授权判定。

## 核心能力

| 场景 | 系统如何处理 |
| --- | --- |
| 多应用接入 | 登记应用时自动启用并创建登录资格。管理员可选填入口地址、手工登记或导入 API，再按业务需要配置菜单、按钮、接口权限和角色。员工只可登录获授权的应用。 |
| 批量入职 | 在人员管理中下载带部门下拉框的 Excel 模板。每批最多 500 人，先预检，再设置初始密码并确认。任一行有误，整批不写入。新员工默认没有角色。 |
| 误建与离职 | 有相应删除权限的根部门五级管理员可删除未使用的外部应用和自定义角色。员工离职时停用账号，保留人员资料与审计记录。 |
| 组织与委派 | 部门节点维护可用角色。读取权限与写入范围分开判断，授撤角色时复核部门、级别、权限子集和最后一名有效维护者。 |
| 继承与约束 | 合并直接角色及适用父链的权限，保留来源并拒绝继承环。在用户与角色、角色与权限两类关系上支持基数、互斥和有方向的共现。 |
| 资料保护 | BCrypt 保存密码摘要，AES 保护姓名和手机号，HMAC 校验用户资料及两类授权关系。 |
| 实时鉴权与审计 | Bearer JWT 标识身份和目标应用。每次请求重新判断准入，Redis 可按授权版本复用只读结果，MongoDB 单独记录审计事件。 |

## 应用如何接入

1. 在应用管理中登记应用。平台自动创建 `LOGIN` 登录资格，管理员按需登记接口、配置权限并分配角色。
2. 应用通过[身份接口](docs/api-contract.md)校验登录，使用 Bearer JWT 发起请求。令牌标识身份和目标应用，服务端逐次检查账号、应用和有效权限。
3. 业务系统继续检查对象归属。例如，[课程系统](docs/course-integration.md)先确认教师或学生档案，再决定当前用户能否操作具体教学班。

## 后端架构

四种实现共用 Vue 管理端、[61 个 HTTP 操作](api/README.md)和[数据库结构](docs/database-design.md)。主工程在启动时通过 `APP_BACKEND_STRATEGY` 三选一，函数式工程独立构建和发布。

| 实现 | 在哪里选择 | 以给员工调整角色为例 |
| --- | --- | --- |
| 结构化 Structured | 主工程 `structured`，默认 | 服务查询仓储、判断实际增删，逐项更新托管实体。 |
| 领域驱动 DDD | 主工程 `ddd` | 应用服务准备事实，领域对象验证后产生新状态，由领域仓储保存。 |
| 满血模型 FullPower | 主工程 `fullpower` | 人员对象向角色目录查询，校验后修改自身。两条本人查询另走 WebFlux 和 R2DBC。 |
| [函数式 Functional](functional/docs/backend-design.md) | 独立 Maven 工程、JAR、镜像和 Stack | 服务把数据整理成不可变输入，纯函数返回增授与撤回计划，事务服务执行计划。 |

[![主工程总体结构，点击查看三套实现的三组 API 设计](docs/design/overall-architecture.png)](docs/backend-design.md#93-三种模型差异最大的-api-设计)

## 本地运行

**新环境可以直接生成演示数据。** 仓库不分发原始工作簿。下面的命令在本地生成 10,000 名虚构员工和 110 个目标部门，验证导入计划后写入 `.local/demo`。它不会连接数据库或覆盖已有目录。

先准备 JDK 21、Maven 和[固定版本的 CloneFactory](deploy/README.md#本机依赖安装)，在仓库根执行以下命令。

```bash
mvn -f backend/pom.xml "-Dtest=R35DemoWorkbookTest" "-Drbac.exportDemo=true" test
```

1. 按[初始化指南](docs/initialization.md#reproduction)准备隔离的新库、密钥和初始口令。将 `RBAC_CORE_SOURCE_DIR` 指向刚生成的目录，依次执行首次 SQL、导入、授权预览和首次授权。已有数据时直接使用原有配置。
2. 按[启动说明](backend/README.md#3-新项目本地初始化与运行)启动主后端，默认端口 `8081`。也可单独启动[函数式后端](functional/README.md)，并在启动前端前将 `API_TARGET` 设为 `http://127.0.0.1:8082`。
3. 在另一个终端启动管理端，使用 Node.js 22.12 或以上版本。

```bash
cd frontend
npm ci
npm run dev
```

打开 [localhost:5173](http://localhost:5173/)，使用首次初始化的管理员账号和自行设置的口令登录。离线演示口令仅适用于原型。

**运行限制**　会话索引保存在签发进程内。每个入口由一个后端实例承接流量，切换或重启后需要重新登录。

## 测试与贡献

- `npm --prefix frontend test` 运行前端单元测试，`npm --prefix frontend run test:render` 使用本机 Chrome 验证页面交互。
- `node --test prototype/tests/*.test.cjs` 验证离线演示，无需数据库。
- 后端完整回归需准备[隔离测试环境](backend/README.md#2-本地回归与隔离)和[私有工作簿](docs/initialization.md#source-files)。各版本的验证范围见[测试记录](docs/backend-test-cases.md#验证记录)。

提交改动前请阅读[贡献指南](CONTRIBUTING.md)。
