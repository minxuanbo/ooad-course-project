# 课程接入组件

对照[接入协议](../../docs/course-integration.md)分别核对集合和单项授权。课程入口使用老师原版客户端，协议差异在本仓库适配。RBAC 使用 Functional 时，网关仍根据受众和实际路由过滤，不按实现名称分支。

系统职责、身份链、首次分配与来源限制统一见[课程接入设计](../../docs/course-integration.md)；服务器步骤见[部署指南](../../deploy/README.md)。本目录维护接入配置和必要的外部依赖支撑，不把课程实体加入RBAC。

| 文件 | 用途 |
| --- | --- |
| [catalog.json](catalog.json) | 应用、角色、权限中文名称及短码路由全集 |
| [operations.json](operations.json) | operationId与方法/模板，独立首次脚本显式导入api_operations |
| [initialization.json](initialization.json) | 本部教师、其他学生、同账号管理员首次分配 |
| [local_identity_gateway.py](local_identity_gateway.py) | 本机联调：实时身份转接、完整短码校验及SQLite业务审计 |
| [deployment_gateway.py](deployment_gateway.py) | 服务器Waitress入口，实时转接与独立MySQL审计 |
| [initialize_deployment.py](../../deploy/initialize_deployment.py) | 新服务器离线首发，预览及显式绑定/授权 |


从老师固定 `64ef8e8` 原样导出新副本。三个旧补丁只属于历史版本，准备脚本不再应用。实际全局码以 `catalog.json` 中的 authorities 为准，菜单按钮与后端码分别对照原版前端常量和 AuthorityCodes。

两种支撑均不缓存权限，不伪造身份，不将业务审计混入RBAC鉴权日志。身份9项由RBAC实现，课程依赖的另2项业务审计由此独立支撑；审计读取仍要求AV全局权限。私有凭据、SQLite、报告及员工明细只留.local。

默认产品启动不执行课程身份初始化。首次脚本顺序、两库中断恢复、重复回执及老师未实现的业务以接入设计为准；原32人夹具仅供历史隔离回归，不能覆盖万人库。
