# 角色授权用例

多个输入类别各自执行，记录实际响应和数据状态。 [回归结果](../testing-acceptance.md)

## TC-R13 · 共享角色与多重授权

- 前置与等价类。U 和 V，角色 A 和 B。A 与 B 各有独立权限及一项重叠权限。
- 操作。分配 U 的 A、B 和 V 的 A，撤 U 的 A；随后全局调整 A。
- 预期。U 只失去唯一经 A 授予的权限，V 的角色不被撤。更改角色权限后各持有者按最新状态重算。

## TC-R14 · 读取及维护角色

- 前置与等价类。准备不同部门、只读、无权限及根有效五级主体，合法和重复编码、非法分类、未知角色、未知或停用权限。
- 操作。查询目录和详情，创建、修改、停用、恢复及替换。
- 预期。有对应读取权可以按条件浏览其他部门、全局及应用角色，并读取已选权限。未知详情 404，无权 403。合法修改保留稳定编码和关联；无效整体替换不产生部分更新。

## TC-R15 · 按授予级别及权限子集筛选

- 前置与等价类。五个基础级别、四类角色、完全权限子集或差一项、停用项、外部应用待配置项；目标本部门、下级、外部及同级。
- 操作。列候选、提交合法及非法差集、新增重复项、未知 ID 和锁定项保留或撤回。
- 预期。三级至四级只能授自身级别及以下，二级同理；全局自定义及应用预置只由启用根五级增删。部门角色需要管理范围与适用子树同时成立。不可撤项可保留。

## TC-R16 · 根锁与最后维护者

- 前置与等价类。状态含唯一维护者、两名维护者、两人分别覆盖部分 K。尝试两笔互相撤权，并在等待锁时改变操作者或目标。
- 操作。对人员、角色、资源分别尝试更新。
- 预期。失去最后一名完整维护者返回 409 LAST_ADMIN_REQUIRED 并回滚；等待后当前资格不足的请求拒绝。

## 已有覆盖与缺口

测试分别检查全组织角色读取、共享角色、管理范围与权限子集、最后维护者以及根锁并发。

[R13 共享角色 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r13/R13SharedRoleHttpTest.java) · [R14 角色维护 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r14/R14RoleMaintenanceHttpTest.java) · [R15 可授候选与范围](../../backend/src/test/java/com/municipal/rbaccore/r15/R15PersonnelRoleGrantHttpTest.java) · [R16 角色维护者保护](../../backend/src/test/java/com/municipal/rbaccore/r16/R16RoleMaintenanceProtectionTest.java)
