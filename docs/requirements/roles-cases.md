# 角色授权用例

多个输入类别各自执行，记录实际响应和数据状态。 [回归结果](../testing-acceptance.md)

## TC-R13 · 共享角色与多重授权

- 前置与等价类。U 和 V，角色 A 和 B，两个角色在目标部门均可用。A 与 B 各有独立权限及重叠权限，授予权限跨 RBAC 和课程应用。
- 操作。分配 U 的 A、B 和 V 的 A，撤 U 的 A；随后全局调整 A。
- 预期。U 只失去唯一经 A 授予的权限，V 的角色不被撤。更改角色权限后持有者按最新状态重算。一个应用中的重复权限只出现一次，各应用分别检查登录和同应用 API 映射。

## TC-R14 · 读取及维护角色

| 用例 | 数据与操作 | 可核对结果 |
| --- | --- | --- |
| TC-R14-A | 在角色页创建一个无所属部门的共享角色，再从两个兄弟部门分别选择同一角色。打开第三个部门及其子节点查看。 | 全组织目录保留同一角色 ID。两个获准节点可读，未配置节点和未配置的子节点仅在待配置列表可见。 |
| TC-R14-B | 有权管理员从部门节点选入角色，从部门和全组织角色页维护名称、状态及权限。再尝试有持有者时移除关系。 | 两处读取相同定义及权限。仍有持有者时返回 409，显式撤权后可移除该节点关系，其他节点不受影响。 |
| TC-R14-C | 分别用只读、缺对应写API、局部管理者和可信根有效五级主体检查两个入口。另验证缺部门目录读取权、重复编码、无效分类、未知角色及提交未知或已停用权限。 | 两个入口使用相同的写入资格。角色页新建共享定义无需预读部门目录；已有部门角色按同一写资格维护。缺操作权限时拒绝，未知角色详情返回404。整体替换失败保留原关系。 |
| TC-R14-D | 在“角色与权限”选择全局类型创建角色，再查看部门节点。 | 全局自定义角色显示在全组织目录，所属部门为空。管理员专用角色不出现在部门的配置候选。 |

白盒用例执行部门角色创建、修改和权限替换，核对取得根锁后每次写入只执行一次当前操作鉴权。创建时不查询历史所属部门。实际 HTTP 核对新建请求携带历史归属时返回 400，既有历史归属仍可按字段筛选。 [角色维护边界测试](../../backend/src/test/java/com/municipal/rbaccore/r14/R14RoleMaintenanceBoundaryTest.java)

## TC-R15 · 按授予级别及权限子集筛选

- 前置与等价类。五个基础级别、四类角色、完全权限子集或差一项、停用的权限节点、已登记停用外部应用的启用权限。目标分别为本部门、下级、外部及同级人员。
- 操作。列候选、提交合法及非法差集、新增重复项、未知 ID 和锁定项保留或撤回。
- 预期。三级至四级只能授自身级别及以下，二级同理。全局自定义及应用预置只由启用根五级增删。目标任职节点的可用配置、操作者管理范围和权限子集必须同时成立。没有配置的部门不能新授；历史兼容范围继续受原所属部门的管理保护。停用外部应用的启用权限按计划授权纳入子集，授予成功后保留关系，应用启用前访问拒绝。不可撤项可保留。

## TC-R16 · 根锁与最后维护者

- 前置与等价类。状态含唯一维护者、两名维护者、两人分别覆盖部分 K。尝试两笔互相撤权，并在等待锁时改变操作者或目标。
- 操作。对人员、角色、资源分别尝试更新。
- 预期。失去最后一名完整维护者返回 409 LAST_ADMIN_REQUIRED 并回滚；等待后当前资格不足的请求拒绝。

## 已有覆盖与缺口

测试分别检查全组织角色读取、创建共享角色、节点独立配置和双入口维护角色定义、共享角色、管理范围与权限子集、最后维护者以及根锁并发。

[R13 共享角色 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r13/R13SharedRoleHttpTest.java) · [R14 角色维护 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r14/R14RoleMaintenanceHttpTest.java) · [R14 部门角色界面](../../frontend/render-tests/r14-department-roles.spec.mjs) · [R14 真实浏览器部门角色配置](../../frontend/e2e/r14-structured.spec.mjs) · [R15 可授候选与范围](../../backend/src/test/java/com/municipal/rbaccore/r15/R15PersonnelRoleGrantHttpTest.java) · [R16 角色维护者保护](../../backend/src/test/java/com/municipal/rbaccore/r16/R16RoleMaintenanceProtectionTest.java)

[多应用权限并集与撤权](../../backend/src/test/java/com/municipal/rbaccore/r13/R13DepartmentRolePermissionUnionHttpTest.java) · [部门可用角色 HTTP](../../backend/src/test/java/com/municipal/rbaccore/r15/R15DepartmentAvailableRolesHttpTest.java)
