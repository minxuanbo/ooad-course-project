# 项目文档

先看[四层总体结构图](backend-design.md#2-总体结构)，再按[包依赖](backend-design.md#171-运行架构与包图)、[领域模型](backend-design.md#172-领域模型)和[同一 API 的四种实现](backend-design.md#173-同一-api-的四种实现)阅读。课程项目提供三种设计参照。RBAC 还实现了[函数式核心与事务外壳](backend-design.md#42-functional-的核心与副作用边界)。

现行文档按职责维护，字段与报文以OpenAPI为准；版本、环境、成绩及限制集中在验收证据，历史成绩只对应当时源码。

| 阅读目的 | 入口 |
| --- | --- |
| 业务要求与来源 | [需求、用例及测试源码](requirements.md)、[资料来源](requirements/sources.md) |
| 领域与数据库 | [领域模型](domain-model.md)、[概念模型及完整物理字典](database-design.md) |
| 策略与页面 | [后端架构与包图](backend-design.md#171-运行架构与包图)、[人员授权与角色继承的四套实现](backend-design.md#173-同一-api-的四种实现)、[七项设计原则](backend-design.md#174-七项设计原则)、[其他模块的类图与差异](backend-design.md#175-其他模块的类图与差异)、[函数式调用路径](backend-design.md#42-functional-的核心与副作用边界)、[满血模型调用路径](backend-design.md#43-fullpower-的聚合与领域协作)、[Structured 与 DDD API 对照](backend-design.md#20-双策略-api-对照与演示)、[前端设计](frontend-design.md)、[可编辑图件](design/README.md) |
| 接口与接入 | [业务契约及全部页面API对照](api-contract.md)、[OpenAPI](../api/openapi.yaml)、[课程接入边界](course-integration.md) |
| 初始化与运行 | [首次初始化及完整本地复现](initialization.md)、[服务器部署](../deploy/README.md)、[监控](../deploy/monitoring.md) |
| 验证与操作 | [现场五站检查和 Spring 核对](testing-acceptance.md#现场检查与实测边界)、 [测试方法、当前状态及自定义角色操作方案](testing-acceptance.md)、[高频读缓存策略与基线](cache-policy.md)、[最终JaCoCo](reports/jacoco/final-rbac/README.md) |

仓库契约 1.18.0 含 56 项操作、44 条路径及 113 个模型，其中 47 项操作用于管理，9 项用于外部应用身份。权限树标记应用登记的登录资格，完整维护集合仍为 K17。Structured、DDD、Functional 与 FullPower 共用 HTTP 契约、SQL 和 Vue SPA。 [验收与运行版本](testing-acceptance.md)

接口对照已并入业务契约，复现并入初始化，角色演示并入测试与验收，物理字典并入数据库设计；不再维护重复入口。独有历史证据合为[三份主题档案](history/README.md)，原型确认及老师纪要仍保留。旧文件可由Git历史恢复，原Excel、桌面原件、旧库/卷和原始日志不属于文档清理范围。
