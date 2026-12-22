# 函数式后端设计

[工程入口](../README.md) · [主工程三种设计](../../docs/backend-design.md) · [数据结构](../../docs/database-design.md)

## 构建和装配

[独立 POM](../backend/pom.xml)把本工程的源码和指定的公共 Java 源码收集到自身的 target 目录，随后由 javac 和 CloneFactory 一次编译。共享部分包括 Controller、用例端口、JPA、缓存、审计、安全、数据库保护以及两个离线命令。筛选时排除其他三套业务、专用持久化适配器和响应式路径。主工程的 POM 和 Dockerfile 不引用此目录。

[FunctionalApplication](../backend/src/main/java/com/municipal/rbaccore/bootstrap/FunctionalApplication.java)启动共享的 RuntimeConfiguration。两个工程各自在自己的编译范围内提供同名的运行和导入装配类。函数式运行入口扫描 service.functional，导入入口只装配导入服务。两套 JAR 分进程运行，不能同时放在同一个类路径。

## 一次人员授角如何完成

1. [写入编排](../backend/src/main/java/com/municipal/rbaccore/service/functional/security/FunctionalWriteService.java)接收延迟执行的鉴权函数和变更函数，通过独立的[写入保护服务](../backend/src/main/java/com/municipal/rbaccore/service/functional/security/FunctionalMaintenanceGuard.java)获取根锁。[人员服务](../backend/src/main/java/com/municipal/rbaccore/service/functional/user/FunctionalUserManagementService.java)在事务内锁定可信根，重新核对当前身份、路由、部门和同级上级保护。若客户端携带的原有角色与锁内事实不符，返回 409。
2. 外壳装载被选角色和本次撤回的角色，结合目标部门节点、操作者级别、实际权限和父链生成资格值。保留的不可改角色无需重新授予。
3. [RoleAssignments](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/RoleAssignments.java)冻结当前集合、期望集合和资格映射。先检查未知角色，再计算增加和撤回集合，用 `Predicate.and` 组合两类检查。任一失败返回空差量。输入集合被调用者修改也不会影响已建立的快照。
4. 外壳应用通过的差量。在同一个事务内检查最后一名有效维护者及全部 RBAC2 约束，失败整体回滚。授权版本随写入提交。响应、异常翻译和审计沿用共享契约。

## 其余关键决策

| 场景 | 纯计算 | 外壳负责 |
| --- | --- | --- |
| 角色继承 | [RoleInheritance](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/RoleInheritance.java)对父边快照做去重遍历。配置闭包保留停用关系，生效闭包在不适用节点截断 | 锁后取边、拒绝环、写回父关系 |
| 授权约束 | [ConstraintRules](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/ConstraintRules.java)接收规则判定函数，按规则和主体顺序返回首个冲突。共现 A → B 允许只有 B | [注册规则](../backend/src/main/java/com/municipal/rbaccore/service/functional/constraint/FunctionalConstraintTypes.java)，加载用户角色和角色权限关系，翻译为 409 |
| 应用配置 | [OnboardingDecision](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/OnboardingDecision.java)按草稿标识索引并校验映射和授权。[启停决策](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/ApplicationAvailability.java)仅在锁内识别为外部应用后合并新旧字段 | 从已登记应用读事实，在事务内保存变更 |
| 身份与权限 | [RoleAccess](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/RoleAccess.java)按直接角色分别计算可贡献的父链，权限取并集且保留来源 | 校验 JWT、账号和应用准入，按授权版本读取同快照投影，缓存不可用回退 MySQL |
| 修改密码 | [PasswordChange](../backend/src/main/java/com/municipal/rbaccore/service/functional/core/PasswordChange.java)只消费旧密码匹配及新旧相同两个布尔值 | BCrypt 校验与编码、保存和提交后撤销本进程会话 |

核心可以使用调用内的队列与集合，返回值与外部状态隔离。核心包依赖由 [R44 架构测试](../backend/src/test/java/com/municipal/rbaccore/r44/R44FunctionalBoundaryTest.java)约束。HTTP 验收与主工程共用相同输入和结果断言，独立装配再由[路由测试](../backend/src/test/java/com/municipal/rbaccore/r44/R44FunctionalRoutesTest.java)与 OpenAPI 对照。
