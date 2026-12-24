# 统一权限管理平台 · 项目文档

[离线演示](../prototype/README.md) · [本地启动](initialization.md#reproduction) · [应用接入](api-contract.md) · [部署与运维](../deploy/README.md)

从[需求](requirements.md)选择一个编号，按[测试用例](backend-test-cases.md)复查输入和结果。了解架构可从[三套实现的边界](backend-design.md#31-三种实现的边界)开始，再对照[全局概念模型](backend-design.md#9221-全局概念模型) · [满血模型七个聚合与应用配置](backend-design.md#9233-聚合根领域类图)和[三组 API 的三种实现](backend-design.md#93-三种模型差异最大的-api-设计)。

| 主题 | 在哪里查 |
| --- | --- |
| 业务需求 | [需求规格说明书](requirements.md)含 R01 至 R41 的操作条件、验收标准和测试源码 |
| 测试 | [测试用例](backend-test-cases.md)按编号列出场景、断言、脚本和运行边界 |
| 后端 | [后端设计](backend-design.md) · [共享用例契约](backend-design.md#4-共享用例契约) · [关键模块与用例](backend-design.md#5-关键模块与用例) · [三套实现对照](backend-design.md#93-三种模型差异最大的-api-设计) · [接口索引](backend-design.md#95-接口索引) |
| 独立函数式后端 | [独立需求](../functional/docs/requirements.md) · [构建与测试](../functional/README.md) · [函数式核心与事务边界](../functional/docs/backend-design.md) |
| 前端 | [页面与交互](frontend-design.md)说明个人工作台、应用地址、授权约束菜单、选权和失权处理 |
| 存储 | [数据库设计](database-design.md)含概念关系、物理字典和持久化约束 |
| 接口 | [接口语义及页面映射](api-contract.md)与 [OpenAPI](../api/openapi.yaml) 对照使用 |
| 外部应用示例 | [接入说明](course-integration.md)说明两个独立工程的身份边界和两库恢复 |
| 运行 | [初始化](initialization.md)说明空库、首次授权和重复执行。正式环境见[部署说明](../deploy/README.md) |

[现场检查](backend-test-cases.md#现场检查与实测边界) · [图件维护](backend-design.md#96-图件维护) · [最新验证与覆盖率](backend-test-cases.md#验证记录)
