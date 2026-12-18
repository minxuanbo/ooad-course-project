# RBAC API文档

四套实现共用本目录的 HTTP 契约。按方法和路径在[接口索引](../docs/backend-design.md#95-接口索引)定位用例，再查看[页面与 API 对照](../docs/api-contract.md#api-map)。页面入口样式变化不改变 HTTP 契约。

| 文件 | 职责 |
| --- | --- |
| [openapi.yaml](openapi.yaml) | OpenAPI3.1主文件；57 个操作、45 条路径、114 个 Schema |
| [openapi.json](openapi.json) | 同一规范的JSON派生文件，不独立手改 |
| [业务约束](../docs/api-contract.md) | 共享授权、范围、错误顺序、完整K、原子性及日志快照 |
| [页面对照](../docs/api-contract.md#api-map) | 48 项管理操作及9项统一身份鉴权操作索引 |

机器契约与业务说明分开维护；身份协议由RBAC实现，课程业务由课程系统实现。规范覆盖四种实现共同遵守的HTTP行为；x-initial-permission-code仅说明初始映射，不要求固定权限code才能调用API；x-maintenance-member标出17项K。

YAML为唯一机器规范。使用PyYAML时可在仓库根重新导出JSON：

```bash
python -c "import json,pathlib,yaml; p=pathlib.Path('api'); d=yaml.safe_load((p/'openapi.yaml').read_text(encoding='utf-8')); (p/'openapi.json').write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')"
```

导出后核对YAML/JSON语义相等、57 项操作、17项K、所有引用可解析，使用OpenAPI3.1校验器检查。类型/长度静态约束不能替代跨字段、归一化、状态、数据库、授权或范围验证。

仓库契约 1.19.0 含 57 项操作、45 条路径和 114 个模型。新增本人改密 `PUT /api/me/password`，提交后撤销本人的已有会话。人员管理目录按列表读取权返回电话号码。RBAC2 规则分页查看及新增、修改、移除分别授权。角色继承读写独立授权，权限来源字段区分直接与继承。权限树的 `login` 字段标记该应用登记的登录资格。全组织读取按操作的 `x-management-scope` 和实际 API 判断。初始目录为 RBAC 和课程。新应用默认停用，保存配置后可通过 PATCH 启用。旧配置接口的 `activate=true` 继续支持保存并校验启用。Apifox 项目 9042431 最近回读版本为 1.8.0。 [业务契约](../docs/api-contract.md) · [验收记录](../docs/backend-test-cases.md#验证记录)

## Apifox真实服务器调试

选择“服务器验收（真实RBAC）”（环境ID50398304），Base URL为http://114.116.254.25:8088，默认服务及模块8887289均使用此地址。接口路径已包含/api或/auth，不再额外拼/api。环境原有参数保留，不保存共享明文密码、RBAC JWT或课程JWT；本地Mock/云端Mock仅用于显式示例，不能作为真实授权或数据库测试。

管理操作先调用/api/auth/login取得data.token，身份九项先调用/auth/login取得accessToken；两类JWT通过Bearer携带但受众不同，按各自鉴权配置填写，不混用。课程业务API仍在老师项目，本项目环境指向RBAC，不能改成课程80端口。日志systems目录、权限查询事件和clientIp随现行服务读取。外部应用通行要求当前处于启用和CONNECTED状态，并通过当前请求的授权检查。

同步OpenAPI时只导入契约资源，环境通过environment命令单独维护，避免每次导入相对servers地址生成重复环境。保留现有Mock环境不代表默认使用Mock；客户端选择环境属于个人界面状态，执行前核对环境名称和最终请求URL。

公共Error.code包含30项；状态与语义见[业务约束](../docs/api-contract.md)。实际导航只读取GET /me的当前路由与范围，权限明细接口仍保留。
