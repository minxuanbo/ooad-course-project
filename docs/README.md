# 统一权限管理系统 · 项目文档

从[需求](requirements.md)选择一个编号，按[测试用例](backend-test-cases.md)复查输入和结果。设计答辩可从[四套实现的边界](backend-design.md#31-四种实现的边界)开始，再对照[全局概念模型](backend-design.md#9221-全局概念模型) · [满血模型八个聚合](backend-design.md#9233-聚合根领域类图)和[五组 API 的四种实现](backend-design.md#93-四种模型差异最大的-api-设计)。

| 主题 | 在哪里查 |
| --- | --- |
| 业务需求 | [需求规格说明书](requirements.md)含 R01 至 R45 的操作条件、验收结果和测试源码 |
| 测试 | [测试用例](backend-test-cases.md)按编号列出场景、断言、脚本和运行边界 |
| 后端 | [后端设计](backend-design.md)含体系结构、策略切换、领域模型、差异顺序图、七项原则和接口索引 |
| 前端 | [页面与交互](frontend-design.md)说明工作台、菜单、选权和失权处理 |
| 存储 | [数据库设计](database-design.md)含概念关系、物理字典和持久化约束 |
| 接口 | [接口语义及页面映射](api-contract.md)与 [OpenAPI](../api/openapi.yaml) 对照使用 |
| 课程系统 | [接入说明](course-integration.md)说明两个独立工程的身份边界和两库恢复 |
| 运行 | [初始化](initialization.md)说明空库、首次授权和重复执行。正式环境见[部署说明](../deploy/README.md) |

[现场检查](backend-test-cases.md#现场检查与实测边界) · [图件维护](backend-design.md#96-图件维护) · [旧版验证与发布档案](https://github.com/minxuanbo/ooad-course-project/blob/5734a49abd37d2c4e5aff021749ccdf01629c4af/docs/history/README.md)。历史报告只适用于各自版本。
