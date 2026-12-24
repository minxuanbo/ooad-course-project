/** 由 npm run generate:types 从 OpenAPI 生成。 */

export interface paths {
    "/api/auth/login": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * 工号或手机号登录
         * @description 工号或手机号定位同一启用账号，验证口令后必须拥有本RBAC登录API的当前有效映射；无登录资格403 MANAGEMENT_ACCESS_DENIED。仅有登录资格时可进入个人工作台和我的权限，业务菜单及写操作需另行授权；每项业务仍独立授权。HS256身份JWT通过Bearer携带，无角色权限快照。
         */
        post: operations["login"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/auth/logout": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * 退出当前身份
         * @description Authorization可选；撤销所带Bearer，重复/未知/失效/缺失/非Bearer沿既有行为成功空操作。撤销后本人请求401。无必填body。
         */
        post: operations["logout"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 本人身份
         * @description 只要求有效身份，不以users.read作为前置；不能指定他人id。 当前RBAC登录权限被撤销时返回403；仅返回实际有效权限，不自动补授菜单祖先。
         */
        get: operations["getMe"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/workbench": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 本人工作台
         * @description 只要求有效 RBAC 登录。按本人有效角色及继承所得的登录资格筛选已启用的应用，含 RBAC 自身。最近五个不同应用按本人成功登录倒序，仍受当前授权限制，独立于搜索和分页。上次管理登录仅返回时间和掩码 IP。审计不可用仍返回应用页。
         */
        get: operations["getMyWorkbench"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/password": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * 验证旧密码并修改本人密码
         * @description 仅接受当前 RBAC 管理会话。旧密码正确且两次新密码相同、新旧不同才更新。提交后撤销本人在所有应用的已签发会话。
         */
        put: operations["changeMyPassword"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/me/permissions": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 本人跨应用有效权限
         * @description 返回本人跨应用直接有效权限及关联应用和已授角色状态。RBAC登录资格撤销返回403。
         */
        get: operations["getMyPermissions"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/departments/tree": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 全组织部门树
         * @description 获准后返回可信组织树的有效节点和真实父子关系。操作标记按管理范围、实际API及节点条件计算。
         */
        get: operations["listDepartments"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/users/import/template": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 下载员工导入模板
         * @description 按当前管理范围生成 Excel 部门下拉框。部门路径带编号，同名部门可区分。
         */
        get: operations["employeeImportTemplate"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/users/import/preview": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * 预检员工导入表
         * @description 校验 1 至 500 名员工、可管理部门及登录标识，按表格行号返回错误，不写入员工。
         */
        post: operations["employeeImportPreview"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/users/import/confirm": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * 确认导入员工
         * @description 使用管理员指定的初始密码。锁后重新鉴权并检查整批；任何一行失败则全部回滚。新员工无角色，不创建课程档案。
         */
        post: operations["employeeImportConfirm"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/users": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 人员组合查询与分页
         * @description 获准后查询全组织，列表行返回完整电话号码，未登记时为空。q匹配姓名或工号。departmentScope默认SUBTREE（含下级），DIRECT仅查指定departmentId的直属员工且必须同时提供departmentId。未知或已删除部门404。roleId按已保存角色关联筛选，包含停用角色的成员，未知角色返回空页。数据库以AND组合条件计数并按id升序分页。越末页items=[]，total保持。
         */
        get: operations["listUsers"];
        put?: never;
        /**
         * 新增员工
         * @description 录入工号、姓名、所属部门和初始口令，手机号与岗位沿用人员字段。锁后校验实际写入API、目标部门在本人管理子树内、部门未删除及工号/手机号跨用户唯一。口令只保存BCrypt哈希，响应与日志不含口令或手机号。课程档案独立维护，本入口不触碰课程身份。
         */
        post: operations["createUser"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    [path: `/api/users/${number}/roles`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 当前完整角色
         * @description 获准后可查看全组织的指定人员，返回完整已保存角色、停用项和不可改项。未知人员404。候选和授撤继续校验管理范围和人员保护。
         */
        get: operations["getUserRoles"];
        /**
         * 整体替换人员角色
         * @description 锁后读取当前角色集合，只对新增与删除项检查授予级别及完整计划权限子集。已登记停用外部应用的启用权限也纳入子集。无权改变的现有项可以原样保留，非法变化整次回滚。可信根有效五级可集中授撤无固定管理级别的角色，包括课程接入角色。部门管理者须按目标任职节点的可用配置、组织管理范围及完整计划权限子集授撤自定义角色。人员停用或调动按原级别和部门范围判断。提供 expectedIds 时在锁后核对已保存的完整角色集合，不一致返回 409 USER_ROLES_CHANGED 且保留现有角色。
         */
        put: operations["replaceUserRoles"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    [path: `/api/users/${number}/permissions`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 查看人员有效权限
         * @description 具有独立详情读取权限时可查询全组织员工的直接有效权限、已授角色和关联应用状态。缺权限返回403，未知人员返回404。
         */
        get: operations["getUserPermissions"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    [path: `/api/users/${number}/assignable-roles`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 受限候选角色分页
         * @description q匹配角色名称或编码。候选须启用，全部计划权限ID须属于本人集合，包含已登记停用外部应用的启用权限。先过滤再计数分页。非管理员不能修改本人、同级或上级。可信根直属有效五级管理员有人员保护例外，仍需实际API、范围及完整K。无固定管理级别的角色可由可信根有效五级集中授撤。通过节点可用配置委派后，部门管理者可在人员管理范围内授撤，包括课程接入角色。角色变更按锁后差集校验，原有不可改项可保留。
         */
        get: operations["listAssignableRoles"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    [path: `/api/users/${number}/status`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        /**
         * 停用人员
         * @description 仅接受enabled:false；保留角色和部门。停用后旧身份401，再登录401 LOGIN_FAILED；共根锁及完整K保护。 非管理员不能修改本人、同级或上级；可信根直属有效五级管理员有人员保护例外，仍需实际API、范围及完整K。自定义角色不冻结人员，仍按人员保护规则处理。
         */
        patch: operations["disableUser"];
        trace?: never;
    };
    [path: `/api/users/${number}/profile`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * 编辑员工资料
         * @description 仅替换姓名、手机号和岗位。需要独立编辑权限，锁后复核部门范围和人员保护。手机号可与本人原号码或工号相同，不能与他人手机号或工号相同。保留工号、密码、角色、部门和账号状态。
         */
        put: operations["updateUserProfile"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    [path: `/api/users/${number}/department`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * 跨部门调动
         * @description 原/目标部门都须在本人子树，保持同一用户，同事务撤下目的节点不再适用的历史部门角色，调回不自动恢复，后续范围随归属变化；非管理员本人/同级/上级保护及双范围校验，根锁后重验。 非管理员不能修改本人、同级或上级；可信根直属有效五级管理员有人员保护例外，仍需实际API、范围及完整K。自定义角色不冻结人员，仍按人员保护规则处理。
         */
        put: operations["moveUser"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/roles": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 角色组合查询
         * @description 获准后查询全组织角色。角色类型、历史归属、部门可用状态、启停及名称或编码组合过滤，在数据库计数与分页。
         */
        get: operations["listRoles"];
        put?: never;
        /**
         * 新建空权限角色
         * @description 默认启用且无权限；编码按真实列排序规则判重，重复409 DATA_CONFLICT；编码创建后不可改。
         */
        post: operations["createRole"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    [path: `/api/roles/${number}`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /**
         * 删除角色
         * @description 可信根有效五级管理员可删除误建且未被引用的角色。系统内置和应用预置角色受保护。有关联人员、权限、部门、继承或约束时拒绝。
         */
        delete: operations["deleteRole"];
        options?: never;
        head?: never;
        /**
         * 改名或启停角色
         * @description 至少一个字段，缺省保留/显式null拒绝；停用保留关联。根锁、最新权限及完整K保护。
         */
        patch: operations["patchRole"];
        trace?: never;
    };
    [path: `/api/roles/${number}/permissions`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 完整直接权限集合
         * @description 获准后可查看任意角色的已保存权限集合，未知角色404。权限选择为直接关系。
         */
        get: operations["getRolePermissions"];
        /**
         * 整体替换角色权限
         * @description 仅已登记系统的启用权限（包括停用应用的规划权限），[]清空；整组校验，不静默保留/去重；修改后完整K至少保留一人。
         */
        put: operations["replaceRolePermissions"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    [path: `/api/roles/${number}/parents`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 查看角色继承
         * @description 返回直接父角色及去重后的可达祖先，保留停用角色定义。
         */
        get: operations["getRoleParents"];
        /**
         * 替换直接父角色
         * @description 须为可信根直属有效五级。提交完整 ID 集合，空集清除配置。自继承或成环返回 ROLE_INHERITANCE_CYCLE，失败回滚。
         */
        put: operations["replaceRoleParents"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/role-constraints": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 查看授权约束
         * @description 返回当前规则分页和注册的可用规则类型。
         */
        get: operations["listRoleConstraints"];
        put?: never;
        /**
         * 新增授权约束
         * @description 根锁后重验授权。规则需符合当前完整配置。
         */
        post: operations["createRoleConstraint"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    [path: `/api/role-constraints/${number}`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * 整体替换授权约束
         * @description 冲突时保留当前规则。
         */
        put: operations["replaceRoleConstraint"];
        post?: never;
        /**
         * 移除授权约束
         * @description 保留已有的员工角色、角色权限和继承关系。
         */
        delete: operations["deleteRoleConstraint"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/systems": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 本轮系统目录
         * @description 返回全部已登记应用及稳定ID，含停用项供资源选择器维护；应用管理表格使用独立分页接口。目录来自数据库，无应用代码白名单。
         */
        get: operations["listSystems"];
        put?: never;
        /**
         * 新增受管应用
         * @description 可信根直属的有效五级管理员须同时具有新增和修改应用权限。新应用默认启用，自动创建独立 LOGIN 权限，不向任何角色授予权限。可选填应用地址。编码重复返回 409 APPLICATION_CODE_CONFLICT。
         */
        post: operations["createApplication"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/permissions/tree": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 权限树目录
         * @description 返回已保存的父子关系和停用节点。login 标记当前应用登记的准入节点，供界面组织权限树；授权按显式选中的权限及实际 API 映射判断。
         */
        get: operations["getPermissionTree"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/api-resources": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * API候选分页
         * @description q匹配method/path；过滤后id升序及同条件total；method/path只读。
         */
        get: operations["listApiResources"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    [path: `/api/permissions/${number}`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        /**
         * 维护权限父级类型状态
         * @description parentId省略不改，显式null清父；type/enabled不能null。父子同系统/无环、BUTTON无子节点；系统/编码/名称不可改。
         */
        patch: operations["patchPermission"];
        trace?: never;
    };
    [path: `/api/api-resources/${number}`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        /**
         * 启停API资源
         * @description 仅enabled；保留映射，影响所有引用；实际完整K保护，不编辑method/path/system。
         */
        patch: operations["patchApiResource"];
        trace?: never;
    };
    [path: `/api/permissions/${number}/apis`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 完整已保存API映射
         * @description ids为真值，items供状态/模板展示；含停用映射，不受候选分页截断。
         */
        get: operations["getPermissionApis"];
        /**
         * 整体替换权限API映射
         * @description 只同系统API，可保存停用API但不贡献有效授权；未登记系统目标403、已获准目标的跨系统关联400。根锁及完整K保护。
         */
        put: operations["replacePermissionApis"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/authorization-logs": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 最小鉴权日志快照查询
         * @description 日志API+共同根，不要求完整K。部门即误授该API也403。ID降序快照/游标，total是同筛选快照总数；筛选或limit改变须清cursor，否则400 INVALID_CURSOR；无归档/导出。
         */
        get: operations["listAuthorizationLogs"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    [path: `/api/authorization-logs/${number}`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 读取审计日志详情
         * @description 可信根并具有当前详情 API 权限时，读取 MongoDB 中指定 ID 的已提交事件。
         */
        get: operations["getAuthorizationLog"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/api/departments": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 全组织部门目录
         * @description 获准后返回可信组织树的有效节点、真实父子关系以及直属和累计人数。树按父节点及整棵子树连续排列。操作标记按管理范围、实际API及节点条件计算。
         */
        get: operations["listDepartmentDirectory"];
        put?: never;
        /**
         * 新增下级部门
         * @description 父级仅本人或下级。总公司建分公司/部门/项目，分公司建部门/项目，部门仅建项目，项目叶子；可信总公司不按名称认定，不允许第二个总公司。同父名称trim后重名409 DEPARTMENT_NAME_CONFLICT；类型不合法400 DEPARTMENT_TYPE_INVALID。
         */
        post: operations["createDepartment"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    [path: `/api/departments/${number}`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /**
         * 删除空部门
         * @description 根节点409 DEPARTMENT_ROOT_REQUIRED；有人员（含停用）、有效子节点或作为历史角色归属时返回 409 DEPARTMENT_NOT_EMPTY。被授权约束直接指定为适用范围的部门返回 409 CONSTRAINT_SCOPE_IN_USE。空节点删除清理当前节点的角色配置，保留全局角色与其他节点配置。
         */
        delete: operations["deleteDepartment"];
        options?: never;
        head?: never;
        /**
         * 修改部门名称或配置一项可用角色
         * @description 改名沿用严格下级规则。可信根有效五级管理员可配置当前节点使用一个部门可用角色。修改在共同根锁后重新鉴权，已有持有者的适用状态不得隐式变更。
         */
        patch: operations["renameDepartment"];
        trace?: never;
    };
    "/auth/login": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * 外部应用身份登录
         * @description 外部登录要求应用和账号启用，且账号具有该应用的有效登录资格。停用应用拒绝登录及后续访问。JWT 不含角色权限快照。
         */
        post: operations["applicationIdentityLogin"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/auth/me": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 当前应用实时身份与权限
         * @description 按令牌受众实时返回角色编码、权限编码和system；角色须启用且贡献本应用有效权限。MENU/BUTTON可无API映射直接导出；API类型必须至少一条映射；存在映射时须全部同系统且启用。
         */
        get: operations["applicationIdentityMe"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    [path: `/auth/permissions/${string}`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 应用权限短码检查
         * @description 检查当前应用实时有效权限，不补父菜单、不按角色名称或职位推断。
         */
        get: operations["applicationIdentityPermission"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    [path: `/auth/users/${string}`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 查询统一身份用户
         * @description 先验证当前应用身份及GET /auth/users/{userId}对应的有效API映射，再返回最小用户信息。
         */
        get: operations["applicationIdentityUser"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/auth/logout": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * 退出当前外部应用
         * @description 使当前外部应用JWT立即失效；不撤销其他令牌。即使业务授权已撤回仍可退出，管理端受众不能使用此入口。
         */
        post: operations["logoutApplication"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/auth/departments": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 逐层查询统一身份部门
         * @description 需要当前应用对此API的有效映射授权。省略parentId返回可信组织根，未建立有效可信组织根时返回403。指定有效parentId仅查询该节点的直接子部门，未知或已删除父节点返回404。keyword按名称或编码搜索。
         */
        get: operations["listApplicationDepartments"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    [path: `/auth/departments/${number}/users`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 查询统一身份部门直属用户
         * @description 需要当前应用对此API的有效映射授权。查询全组织中指定有效部门的直属人员，未知或已删除部门返回404。keyword按工号或姓名匹配。每条返回userId、no、name、departmentId和departmentName。
         */
        get: operations["listApplicationDepartmentUsers"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/auth/api-permissions": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 查询当前应用全部有效的全局 API 权限码
         * @description 按 Bearer 令牌受众和当前授权返回去重升序短码。排除登录资格、菜单和按钮。仅有登录资格时返回空数组。业务对象另行鉴权。
         */
        get: operations["listApiAuthorities"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    [path: `/auth/api-permissions/${string}`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 查询当前用户的全局API门禁
         * @description operationId 为当前应用 API 权限短码。按当前实际授权返回 allowed 并回显短码。已登记但停用或未获授权返回 200 和 false，未知短码返回 404 API_OPERATION_NOT_FOUND。接入系统负责业务对象鉴权。
         */
        get: operations["checkApplicationApiAuthority"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    [path: `/api/systems/${number}/registration`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /**
         * 删除应用
         * @description 可信根有效五级管理员可删除误建且未被引用的应用。自动生成的 LOGIN 和入口资料一并删除。已有接口、其他权限、角色或授权引用时拒绝。
         */
        delete: operations["deleteApplicationRegistration"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    [path: `/api/systems/${number}`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /**
         * 停用应用
         * @description 逐请求读取当前有效授权。维护须可信根及对应实际API，写入先锁共同根再重新鉴权。停用外部应用写入enabled=false，保留编号、目录、权限映射、角色授权和历史日志。提交后新登录与原令牌的下一次受控请求均拒绝，后续可经PATCH enabled=true重新校验并启用。未知目录返回403，停用RBAC导致无完整维护者则返回409 LAST_ADMIN_REQUIRED并回滚。
         */
        delete: operations["removeApplication"];
        options?: never;
        head?: never;
        /**
         * 改名或启停应用
         * @description 可信根与实际操作权限决定范围，锁后重新鉴权。支持 name、entryUrl 和 enabled，至少提供一项。启用外部应用或修改地址须为有效五级。无需业务接口或预先授予角色。停用后保留配置与授权。RBAC 自身仍受最后维护者保护。
         */
        patch: operations["updateApplication"];
        trace?: never;
    };
    "/api/systems/page": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 分页查询受管应用
         * @description 按名称或编码包含匹配，百分号和下划线按字面处理。enabled 省略时查询全部。越末页 items 为空，total 仍返回匹配总数。
         */
        get: operations["searchApplications"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    [path: `/api/systems/${number}/configuration`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 读取应用配置
         * @description 仅可信根直属、有效五级且拥有该实际API的管理员。RBAC自身拒绝409 APPLICATION_CONFIGURATION_RBAC_RESERVED；未知应用按范围拒绝。返回当前完整应用配置及指纹，角色选项不包含人员。
         */
        get: operations["getApplicationConfiguration"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    [path: `/api/systems/${number}/configuration/import`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * 预览导入OpenAPI
         * @description 仅可信根直属、有效五级且拥有该实际API的管理员。RBAC自身拒绝409 APPLICATION_CONFIGURATION_RBAC_RESERVED；未知应用按范围拒绝。只读解析，不访问远端URL或写库。只提取 HTTP 方法与路径，按路由去重预览，不改变已登记接口状态。
         */
        post: operations["previewApplicationConfigurationOpenApi"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    [path: `/api/systems/${number}/configuration/save`]: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * 保存应用配置
         * @description 仅可信根直属的有效五级管理员持对应权限可操作。校验指纹后原子保存，不改变应用启停状态。可先登记接口再关联权限，未映射的接口不授予访问。登录资格和入口地址按原值回传，不可在此变更。角色授权有变化时另需选权权限。
         */
        post: operations["saveApplicationConfiguration"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
}
export type webhooks = Record<string, never>;
export interface components {
    schemas: {
        EmployeeImportPreviewResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: {
                total: number;
                valid: number;
                errors: {
                    row: number;
                    username: string;
                    message: string;
                }[];
            };
            requestId: string;
        };
        EmployeeImportResultResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: {
                created: number;
            };
            requestId: string;
        };
        SystemCreateDTO: {
            code: string;
            name: string;
            /** @description 可选的 HTTP(S) 地址，不允许凭据或片段。修改时省略表示保留，空字符串表示清除。 */
            entryUrl?: string;
        };
        SystemPatchDTO: {
            name?: string;
            enabled?: boolean;
            /** @description 可选的 HTTP(S) 地址，不允许凭据或片段。修改时省略表示保留，空字符串表示清除。 */
            entryUrl?: string;
        };
        SystemPageVO: {
            items: components["schemas"]["SystemVO"][];
            total: number;
            page: number;
            size: number;
        };
        SystemPageVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["SystemPageVO"];
            requestId: string;
        };
        IdentityVO: {
            id: number;
            /** @description 工号，保留前导零；不另返回独立员工编号或手机号 */
            username: string;
            name: string;
            departmentId: number;
            enabled: boolean;
            departmentName: string;
            managementLevel: number;
            /** @description 当前身份直属经来源核实且覆盖有效组织树的共同根 */
            globalScope: boolean;
            routes: components["schemas"]["ManagementRouteVO"][];
        };
        LoginVO: {
            /** @description 标准HS256身份JWT，仅含sub、aud、iss、iat、exp、jti，不含角色或权限快照。管理受众为rbac，外部受众为单一登记应用。 */
            token: string;
            user: components["schemas"]["IdentityVO"];
            expiresIn: number;
        };
        MeVO: {
            user: components["schemas"]["IdentityVO"];
        };
        UserVO: {
            id: number;
            username: string;
            name: string;
            departmentId: number;
            departmentName: string;
            enabled: boolean;
            /** @description 电话号码，未登记时为空。随人员列表读取权限返回。 */
            phone: string | null;
            /** @description 当前岗位，可通过员工资料编辑操作修改，不参与鉴权 */
            position: string | null;
            /** @description 当前保存角色摘要，包含停用角色 */
            roles: components["schemas"]["RoleVO"][];
            /** @description 目标是否在管理范围内且符合人员保护规则。各写操作另验对应实际API权限。 */
            writable: boolean;
        };
        DepartmentVO: {
            id: number;
            /** @description 组织目录保留真实父节点ID，根节点为null。 */
            parentId: number | null;
            name: string;
            /** @enum {string} */
            type: "HEADQUARTERS" | "COMPANY" | "DEPARTMENT" | "PROJECT";
            directUsers: number;
            /** @description 含全部后代及停用账号；直属人数加各直接子节点总人数 */
            totalUsers: number;
            canCreate: boolean;
            canEdit: boolean;
            /** @description 查询时满足范围、级别、实际API且节点为空；提交仍须重验 */
            canDelete: boolean;
        };
        PermissionVO: {
            id: number;
            systemId: number;
            systemCode: string;
            systemName: string;
            systemEnabled: boolean;
            parentId: number | null;
            /** @enum {string} */
            type: "MENU" | "BUTTON" | "API";
            code: string;
            name: string;
            /** @description 当前应用登记的登录资格 */
            login: boolean;
            /** @description 旧 RBAC 基础读取实际匹配的菜单编码，仅在映射启用且目标账号符合页面范围时返回。 */
            navigationMenu?: string;
            sources: components["schemas"]["PermissionSourceVO"][];
        };
        PermissionSourceVO: {
            roleId: number;
            roleCode: string;
            roleName: string;
            roleEnabled: boolean;
            assignedRoleId: number;
            assignedRoleName: string;
            inherited: boolean;
        };
        ResourcePermissionVO: {
            id: number;
            systemId: number;
            parentId: number | null;
            /** @enum {string} */
            type: "MENU" | "BUTTON" | "API";
            code: string;
            name: string;
            enabled: boolean;
        };
        PermissionTreeVO: {
            id: number;
            systemId: number;
            parentId: number | null;
            /** @enum {string} */
            type: "MENU" | "BUTTON" | "API";
            code: string;
            name: string;
            enabled: boolean;
            /** @description 是否为当前应用登记的登录资格。标记不表示该节点已启用或调用者已获授权。 */
            login: boolean;
            /** @description 是否为已被父菜单的实际映射完整覆盖的 RBAC 基础读取项。角色选权可收起该项的新增选择，已选和技术维护保持可见。 */
            includedInMenu: boolean;
            children: components["schemas"]["PermissionTreeVO"][];
        };
        SystemVO: {
            id: number;
            code: string;
            name: string;
            enabled: boolean;
            entryUrl?: string | null;
        };
        ApiVO: {
            id: number;
            systemId: number;
            method: string;
            path: string;
            enabled: boolean;
        };
        RoleVO: {
            id: number;
            code: string;
            name: string;
            enabled: boolean;
            /** @description 固定基础角色级别5/4/3/2/1，自定义为null；不可由HTTP编辑 */
            managementLevel: number | null;
            type: components["schemas"]["RoleType"];
            /** @description 仅角色目录提供。表示自定义角色是否存在显式部门可用配置，用于对齐角色定义维护资格。 */
            departmentAvailabilityConfigured?: boolean;
            ownerDepartmentId: number | null;
            applicationId: number | null;
            ownerDepartmentName: string | null;
            applicationName: string | null;
        };
        UserWithRolesVO: {
            id: number;
            /** @description 工号，保留前导零；不另返回独立员工编号或手机号 */
            username: string;
            name: string;
            departmentId: number;
            enabled: boolean;
            roleIds: number[];
        };
        UserRolesVO: {
            user: components["schemas"]["UserWithRolesVO"];
            roles: components["schemas"]["RoleVO"][];
            /** @description 当前已授角色中，因管理范围、人员保护或角色撤销资格而锁定的ID。替换API权限独立判断。保存时在根锁后重新校验。 */
            lockedRoleIds: number[];
        };
        RolePermissionsVO: {
            roleId: number;
            ids: number[];
            /** @description 已保存权限的业务标签，与 ids 对应并保持相同顺序。 */
            items: {
                id: number;
                systemId: number;
                name: string;
                /** @enum {string} */
                type: "MENU" | "BUTTON" | "API";
                /** @description 是否为所属应用已登记的登录资格。 */
                login: boolean;
            }[];
        };
        PermissionApisVO: {
            ids: number[];
            items: components["schemas"]["ApiVO"][];
        };
        UserPageVO: {
            items: components["schemas"]["UserVO"][];
            total: number;
            page: number;
            size: number;
        };
        RolePageVO: {
            items: components["schemas"]["RoleVO"][];
            total: number;
            page: number;
            size: number;
        };
        AssignableRolePageVO: {
            items: components["schemas"]["RoleVO"][];
            total: number;
            page: number;
            size: number;
        };
        ApiPageVO: {
            items: components["schemas"]["ApiVO"][];
            total: number;
            page: number;
            size: number;
        };
        LogEntryVO: {
            /** @description 服务端采集的请求来源IPv4/IPv6；仅显式可信代理可转交单个来源。服务间调用可能是服务地址，不宣称为最终用户公网IP；历史未采集为null。 */
            clientIp: string | null;
            id: number;
            /**
             * Format: date-time
             * @description UTC ISO-8601
             */
            occurredAt: string;
            userId: number | null;
            username: string | null;
            appCode: string;
            permissionCode: string | null;
            allowed: boolean;
            requestId: string;
            reason: string;
            /** @description LOGIN_SUCCESS/LOGIN_FAILED为RBAC身份认证及应用准入；AUTHORIZATION为实际门禁；PERMISSION_CHECK为权限查询真假结果（HTTP可为200），均不表示课程业务执行结果。 */
            eventType: string;
            httpMethod: string;
            requestPath: string;
            httpStatus: number;
        };
        LogPageVO: {
            items: components["schemas"]["LogEntryVO"][];
            /** @description 日志筛选可用的全部已登记应用，包含停用项；随日志读取权限提供，不要求资源目录权限。此目录不受本次日志筛选条件限制。 */
            systems: components["schemas"]["SystemVO"][];
            nextCursor: string | null;
            hasMore: boolean;
            snapshotId: number;
            total: number;
        };
        ChangePasswordDTO: {
            /** @description 当前密码，保留首尾空白 */
            oldPassword: string;
            /** @description 新密码不能与旧密码相同，最多 72 个 UTF-8 字节 */
            newPassword: string;
            /** @description 必须与新密码逐字符相同 */
            confirmPassword: string;
        };
        LoginDTO: {
            /** @description 一个工号或手机号输入；按字符串匹配，忽略首尾空白；输入上限100字符 */
            account: string;
            /** @description 口令不trim，不回显、不记录 */
            password: string;
        };
        IdsDTO: {
            /** @description 明确完整集合；[]清空，重复/null/未知/越权项拒绝，整体成功或回滚 */
            ids: number[];
        };
        UserRolesDTO: {
            /** @description 完整目标角色集合，空数组清空关联 */
            ids: number[];
            /** @description 可选的完整已读角色集合，空数组表示当时无角色，缺省时按常规整体替换 */
            expectedIds?: number[];
        };
        /** @description 省略类型时创建默认自定义角色 GLOBAL_CUSTOM，兼容显式指定 DEPARTMENT_CUSTOM。所有无固定管理级别的角色均可由可信根有效五级配置部门可用关系。历史归属字段用于既有角色的读取和筛选。 */
        RoleCreateDTO: {
            /** @description 先去首尾空白，再校验非空及1—100字符；编码创建后不可改 */
            code: string;
            /** @description 先去首尾空白，再校验非空及1—100字符 */
            name: string;
            /**
             * @default GLOBAL_CUSTOM
             * @enum {unknown}
             */
            type?: components["schemas"]["RoleType"];
        };
        RolePatchDTO: {
            /** @description 提供时先去首尾空白，再校验非空及1—100字符 */
            name: string;
            enabled?: boolean;
        } | {
            /** @description 提供时先去首尾空白，再校验非空及1—100字符 */
            name?: string;
            enabled: boolean;
        };
        PermissionPatchDTO: {
            parentId: number | null;
            /** @enum {string} */
            type?: "MENU" | "BUTTON" | "API";
            enabled?: boolean;
        } | {
            parentId?: number | null;
            /** @enum {string} */
            type: "MENU" | "BUTTON" | "API";
            enabled?: boolean;
        } | {
            parentId?: number | null;
            /** @enum {string} */
            type?: "MENU" | "BUTTON" | "API";
            enabled: boolean;
        };
        ApiPatchDTO: {
            enabled: boolean;
        };
        UserDisableDTO: {
            /**
             * @description 当前仅停用，不提供恢复
             * @constant
             */
            enabled: false;
        };
        UserDepartmentDTO: {
            departmentId: number;
        };
        UserProfileDTO: {
            /** @description 姓名，去除首尾空白后不能为空 */
            name: string;
            /** @description 手机号保留前导零，null 或空白表示清除 */
            phone: string | null;
            /** @description 岗位，null 或空白表示清除 */
            position: string | null;
        };
        UserCreateDTO: {
            /** @description 工号，去首尾空白后参与登录与唯一性检查 */
            username: string;
            /** @description 姓名，去首尾空白 */
            name: string;
            departmentId: number;
            /** @description 初始口令按 UTF-8 计最多 72 字节，保持原值，不回显、不记录，服务端只保存哈希 */
            password: string;
            /** @description 手机号可选，空白不参与唯一性检查 */
            phone?: string;
            position?: string;
        };
        RoleParentsDTO: {
            /** @description 全部直接父角色编号，允许空集合 */
            ids: number[];
        };
        RoleHierarchyParentVO: {
            id: number;
            code: string;
            name: string;
            enabled: boolean;
        };
        RoleHierarchyVO: {
            roleId: number;
            parents: components["schemas"]["RoleHierarchyParentVO"][];
            ancestors: components["schemas"]["RoleHierarchyParentVO"][];
        };
        RoleHierarchyVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["RoleHierarchyVO"];
            requestId: string;
        };
        RoleConstraintDTO: {
            name: string;
            /** @enum {string} */
            relation: "USER_ROLE" | "ROLE_PERMISSION";
            /** @description 当前内置 CARDINALITY、MUTEX 和 COREQUISITE，类型可注册扩展。 */
            type: string;
            /**
             * @description 新增时省略表示全部主体。指定或排除按员工或角色编号匹配，部门仅用于员工，含全部下级。编辑已限定范围的规则必须显式提交。
             * @enum {string}
             */
            scope?: "ALL" | "INCLUDE" | "EXCLUDE" | "DEPARTMENT";
            /** @description 全部主体时省略或传空数组，其他范围传 1 至 64 个主体编号。独立于规则成员和必需成员。 */
            scopeIds?: number[];
            memberIds: number[];
            requiredIds?: number[];
            minimum?: number | null;
            maximum?: number | null;
        };
        RoleConstraintVO: {
            /** Format: int64 */
            id: number;
            definition: components["schemas"]["RoleConstraintDTO"];
            /** @description 以实际成员名称说明约束条件。 */
            description: string;
            /** @description 从规则成员编号到名称的映射，包含共现所需成员。 */
            memberLabels: {
                [key: string]: string;
            };
            /** @description 适用角色的编号到名称映射。员工和部门名称按各自的目录权限查询。 */
            scopeLabels?: {
                [key: string]: string;
            };
        };
        RoleConstraintTypeVO: {
            /** @description 当前内置 CARDINALITY、MUTEX 和 COREQUISITE，类型可注册扩展。 */
            code: string;
            name: string;
            bounds: boolean;
            prerequisites: boolean;
        };
        RoleConstraintPageVO: {
            items: components["schemas"]["RoleConstraintVO"][];
            types: components["schemas"]["RoleConstraintTypeVO"][];
            /** Format: int64 */
            total: number;
        };
        RoleConstraintVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["RoleConstraintVO"];
            requestId: string;
        };
        RoleConstraintPageVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["RoleConstraintPageVO"];
            requestId: string;
        };
        Error: {
            /** @enum {string} */
            code: "INVALID_ARGUMENT" | "INVALID_CURSOR" | "LOGIN_FAILED" | "AUTHENTICATION_REQUIRED" | "SESSION_INVALID" | "MANAGEMENT_ACCESS_DENIED" | "PERMISSION_DENIED" | "MANAGEMENT_SCOPE_DENIED" | "RESOURCE_NOT_FOUND" | "ENDPOINT_NOT_FOUND" | "METHOD_NOT_ALLOWED" | "DEPARTMENT_TYPE_INVALID" | "DEPARTMENT_ROOT_REQUIRED" | "DEPARTMENT_NOT_EMPTY" | "CONSTRAINT_SCOPE_IN_USE" | "ROLE_AVAILABILITY_IN_USE" | "ROLE_INHERITANCE_CYCLE" | "RBAC_CONSTRAINT_VIOLATION" | "USER_ROLES_CHANGED" | "DEPARTMENT_NAME_CONFLICT" | "APPLICATION_CODE_CONFLICT" | "APPLICATION_PROTECTED" | "APPLICATION_IN_USE" | "ROLE_PROTECTED" | "ROLE_IN_USE" | "DATA_CONFLICT" | "LAST_ADMIN_REQUIRED" | "INTERNAL_ERROR" | "PERSONNEL_DATA_INVALID" | "AUDIT_LOG_NOT_FOUND" | "AUDIT_STORAGE_UNAVAILABLE" | "APPLICATION_ACCESS_DENIED" | "IDENTITY_USER_NOT_FOUND" | "IDENTITY_DEPARTMENT_NOT_FOUND" | "API_OPERATION_NOT_FOUND" | "OPENAPI_INVALID" | "APPLICATION_CONFIGURATION_RBAC_RESERVED" | "APPLICATION_CONFIGURATION_STALE" | "APPLICATION_CONFIGURATION_INVALID";
            /** @description 安全的中文业务提示，不回显内部异常或秘密 */
            message: string;
            /** @description 授权约束冲突时返回冲突关系和相关成员编号，其他错误为 null。 */
            data: {
                /** @enum {string} */
                relation: "USER_ROLE" | "ROLE_PERMISSION";
                conflictIds: number[];
            } | null;
            requestId: string;
        };
        IdentityVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["IdentityVO"];
            requestId: string;
        };
        LoginVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["LoginVO"];
            requestId: string;
        };
        WorkbenchEntryVO: {
            code: string;
            name: string;
            entryUrl?: string | null;
        };
        WorkbenchVisitVO: {
            code: string;
            name: string;
            entryUrl?: string | null;
            /** Format: date-time */
            occurredAt: string;
        };
        WorkbenchPreviousVO: {
            /** Format: date-time */
            occurredAt: string;
            maskedIp?: string | null;
        };
        WorkbenchVO: {
            position?: string | null;
            applications: components["schemas"]["WorkbenchEntryVO"][];
            /** Format: int64 */
            total: number;
            page: number;
            size: number;
            recent: components["schemas"]["WorkbenchVisitVO"][];
            previousLogin?: components["schemas"]["WorkbenchPreviousVO"] | null;
            historyAvailable: boolean;
        };
        WorkbenchVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["WorkbenchVO"];
            requestId: string;
        };
        MeVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["MeVO"];
            requestId: string;
        };
        UserVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["UserVO"];
            requestId: string;
        };
        DepartmentVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["DepartmentVO"];
            requestId: string;
        };
        PermissionVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["PermissionVO"];
            requestId: string;
        };
        ResourcePermissionVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["ResourcePermissionVO"];
            requestId: string;
        };
        PermissionTreeVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["PermissionTreeVO"];
            requestId: string;
        };
        SystemVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["SystemVO"];
            requestId: string;
        };
        ApiVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["ApiVO"];
            requestId: string;
        };
        RoleVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["RoleVO"];
            requestId: string;
        };
        UserWithRolesVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["UserWithRolesVO"];
            requestId: string;
        };
        UserRolesVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["UserRolesVO"];
            requestId: string;
        };
        RolePermissionsVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["RolePermissionsVO"];
            requestId: string;
        };
        PermissionApisVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["PermissionApisVO"];
            requestId: string;
        };
        UserPageVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["UserPageVO"];
            requestId: string;
        };
        RolePageVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["RolePageVO"];
            requestId: string;
        };
        AssignableRolePageVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["AssignableRolePageVO"];
            requestId: string;
        };
        ApiPageVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["ApiPageVO"];
            requestId: string;
        };
        LogPageVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["LogPageVO"];
            requestId: string;
        };
        LogEntryVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["LogEntryVO"];
            requestId: string;
        };
        PermissionListResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: {
                /** @description 去重后的直接有效权限 */
                permissions: components["schemas"]["PermissionVO"][];
                /** @description 已分配角色及其当前启停状态 */
                roles: components["schemas"]["PermissionSourceVO"][];
                /** @description 已分配角色关联的应用及当前状态，包含停用项 */
                applications: components["schemas"]["SystemVO"][];
            };
            requestId: string;
        };
        DepartmentListResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["DepartmentVO"][];
            requestId: string;
        };
        SystemListResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["SystemVO"][];
            requestId: string;
        };
        PermissionTreeResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["PermissionTreeVO"][];
            requestId: string;
        };
        EmptyResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: null;
            requestId: string;
        };
        ManagementRouteVO: {
            method: string;
            /** @description 含/api的服务端路径模板，非客户端传入路径 */
            path: string;
        };
        DepartmentCreateDTO: {
            parentId: number;
            /** @description 先trim再验证 */
            name: string;
            /**
             * @description 总公司类型不可新建，由服务层拒绝
             * @enum {string}
             */
            type: "HEADQUARTERS" | "COMPANY" | "DEPARTMENT" | "PROJECT";
        };
        DepartmentRenameDTO: {
            /** @description 去首尾空白后验证 */
            name: string;
            roleId?: never;
            roleAllowed?: never;
        } | {
            name?: never;
            roleId: number;
            /** @description true 设为可用，false 移除可用关系，只作用于当前节点 */
            roleAllowed: boolean;
        };
        ApplicationLoginDTO: {
            /** @description 课程系统通过工号登录，RBAC 兼容入口支持工号或手机号 */
            username: string;
            password: string;
            /** @description 单个已登记应用编码，不允许客户端自报角色。 */
            systems: string[];
        };
        ApplicationLoginVO: {
            /** @description 标准HS256身份JWT，仅含sub、aud、iss、iat、exp、jti，不含角色或权限快照。管理受众为rbac，外部受众为单一登记应用。 */
            accessToken: string;
            /** @constant */
            tokenType: "Bearer";
            /**
             * Format: int64
             * @constant
             */
            expiresIn: 43200;
        };
        /** @description 实时应用身份。API类型权限必须具有至少一个映射且全部同系统启用；菜单、按钮可无API独立控制展示或资格。 */
        ApplicationIdentityVO: {
            /** @description 按上游协议将用户主键转换为字符串 */
            subject: string;
            /** @description 已配置并实际授予的启用角色编码，不固定teacher或student。 */
            roles: string[];
            /** @description 当前有效短码，不导出COURSE_TEACHER身份标记；不是令牌快照 */
            permissions: string[];
            /** @description 服务端核实的令牌受众应用编码 */
            system: string;
            /** @description 按权限编码投影当前有效API映射事实；接入适配器可据自身协议配置核实粗粒度权限的全部必要路由。 */
            permissionApis: {
                [key: string]: {
                    method: string;
                    path: string;
                }[];
            };
        };
        ApplicationPermissionVO: {
            allowed: boolean;
        };
        ApplicationUserVO: {
            userId: string;
            no: string;
            name: string;
        };
        ApplicationDepartmentVO: {
            id: number;
            code: string;
            name: string;
            parentId?: number | null;
            hasChildren: boolean;
        };
        ApplicationDepartmentUserVO: {
            userId: string;
            no: string;
            name: string;
            departmentId: number;
            departmentName: string;
        };
        ApplicationApiAuthoritiesVO: {
            /**
             * @example [
             *       "CR",
             *       "CV"
             *     ]
             * @example []
             */
            operationIds: string[];
        };
        ApplicationApiAuthorityVO: {
            operationId: string;
            allowed: boolean;
        };
        ApplicationDepartmentPageVO: {
            items: components["schemas"]["ApplicationDepartmentVO"][];
            /** Format: int64 */
            total: number;
            page: number;
            pageSize: number;
        };
        ApplicationDepartmentUserPageVO: {
            items: components["schemas"]["ApplicationDepartmentUserVO"][];
            /** Format: int64 */
            total: number;
            page: number;
            pageSize: number;
        };
        /**
         * @description 技术来源元数据。仅五个系统内置角色有固定级别，其他角色统一按自定义角色授权
         * @enum {string}
         */
        RoleType: "SYSTEM_BUILTIN" | "APPLICATION_PRESET" | "DEPARTMENT_CUSTOM" | "GLOBAL_CUSTOM";
        ApplicationConfigurationApi: {
            /** @enum {string} */
            method: "GET" | "POST" | "PUT" | "PATCH" | "DELETE" | "HEAD" | "OPTIONS";
            path: string;
            enabled: boolean;
        };
        ApplicationConfigurationPermission: {
            code: string;
            name: string;
            /** @enum {string} */
            type: "MENU" | "BUTTON" | "API";
            parentCode?: string | null;
            enabled: boolean;
            apiKeys: string[];
        };
        ApplicationConfigurationGrant: {
            /** Format: int64 */
            roleId: number;
            permissionCodes: string[];
        };
        /** @description 入口为空或合法HTTP(S)且无userinfo/fragment，用于展示及动态身份Origin。保存须包含有效独立登录项及最新指纹。已有API方法和路径、权限编码和ID为稳定引用。更换路由时添加新记录，明确调整权限映射，再停用旧记录。角色只更新明确提交的本应用权限子集，其他应用和人员角色关联保持原值。 */
        ApplicationConfigurationPlanDTO: {
            baseFingerprint: string;
            entryUrl?: string | null;
            loginPermissionCode: string;
            apis: components["schemas"]["ApplicationConfigurationApi"][];
            permissions: components["schemas"]["ApplicationConfigurationPermission"][];
            roleGrants: components["schemas"]["ApplicationConfigurationGrant"][];
        };
        ApplicationConfigurationPlanVO: {
            baseFingerprint: string;
            entryUrl: string | null;
            loginPermissionCode: string | null;
            apis: components["schemas"]["ApplicationConfigurationApi"][];
            permissions: components["schemas"]["ApplicationConfigurationPermission"][];
            roleGrants: components["schemas"]["ApplicationConfigurationGrant"][];
        };
        ApplicationConfigurationRoleVO: {
            /** Format: int64 */
            id: number;
            code: string;
            name: string;
            /** @enum {string} */
            type: "SYSTEM_BUILTIN" | "APPLICATION_PRESET" | "DEPARTMENT_CUSTOM" | "GLOBAL_CUSTOM";
            enabled: boolean;
        };
        ApplicationConfigurationSnapshotVO: {
            system: components["schemas"]["SystemVO"];
            plan: components["schemas"]["ApplicationConfigurationPlanVO"];
            roles: components["schemas"]["ApplicationConfigurationRoleVO"][];
        };
        ApplicationConfigurationImportDTO: {
            /** @description 内联OpenAPI3 JSON或YAML文本。拒绝重复键、集合别名、深度超限、路径外部引用、重复路由，最多1000项。 */
            document: string;
        };
        ApplicationConfigurationImportVO: {
            apis: components["schemas"]["ApplicationConfigurationApi"][];
        };
        SaveApplicationConfigurationDTO: {
            plan: components["schemas"]["ApplicationConfigurationPlanDTO"];
        };
        ApplicationConfigurationSnapshotVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["ApplicationConfigurationSnapshotVO"];
            requestId: string;
        };
        ApplicationConfigurationImportVOResponse: {
            /** @constant */
            code: "OK";
            message: string;
            data: components["schemas"]["ApplicationConfigurationImportVO"];
            requestId: string;
        };
    };
    responses: never;
    parameters: {
        /** @description SUBTREE包含指定部门及下级，DIRECT仅含直属且必须同时传departmentId。省略departmentId时默认查询全组织。 */
        DepartmentScope: "DIRECT" | "SUBTREE";
        /** @description 按已保存角色关联筛选，包含停用角色，未知ID返回空页。 */
        RoleId: number;
        /** @description 正安全整数；范围外与不存在的错误顺序见业务约束 */
        Id: number;
        Page: number;
        Size: number;
        /** @description 按接口指定的姓名/工号、名称/编码或方法/路径作不区分大小写的包含搜索；先去首尾空白，处理后长度上限100 */
        Q: string;
        /** @description 省略表示全部；只接收字面true/false */
        Enabled: "true" | "false";
        /** @description 省略时查询全组织，指定有效部门时按departmentScope选择直属或子树员工 */
        DepartmentId: number;
        /** @description 省略时使用 RBAC 应用编号。允许维护已登记的停用应用，运行时仍检查启用状态及授权。 */
        SystemId: number;
        /** @description 正用户ID */
        LogUserId: number;
        /** @description 工号精确匹配 */
        LogUsername: string;
        /** @description 系统编码精确匹配 */
        LogAppCode: string;
        /** @description 允许/拒绝 */
        LogAllowed: "true" | "false";
        /** @description 事件类型精确匹配 */
        LogEvent: string;
        /** @description UTC起点，含；同时提供to时必须from<to */
        LogFrom: string;
        /** @description UTC终点，不含；不接受时区偏移替代Z */
        LogTo: string;
        /** @description 服务端不透明游标；筛选/limit绑定，变更后清空重查 */
        Cursor: string;
        /** @description 日志每批条数 */
        Limit: number;
    };
    requestBodies: never;
    headers: never;
    pathItems: never;
}
export type $defs = Record<string, never>;
export interface operations {
    login: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["LoginDTO"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["LoginVOResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 缺少实际操作权限、登录资格或可信根范围 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    logout: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["EmptyResponse"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    getMe: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["MeVOResponse"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 缺少实际操作权限、登录资格或可信根范围 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    getMyWorkbench: {
        parameters: {
            query?: {
                /** @description 按应用名称或编码字面匹配 */
                q?: string;
                page?: number;
                size?: number;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["WorkbenchVOResponse"];
                };
            };
            /** @description 搜索词或页码、页大小越界 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 缺少实际操作权限、登录资格或可信根范围 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    changeMyPassword: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ChangePasswordDTO"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["EmptyResponse"];
                };
            };
            /** @description 字段不合法、旧密码错误或新旧密码相同 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 缺少实际操作权限、登录资格或可信根范围 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    getMyPermissions: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["PermissionListResponse"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 缺少实际操作权限、登录资格或可信根范围 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    listDepartments: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["DepartmentListResponse"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 当前管理准入或实际读取授权不足 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    employeeImportTemplate: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Excel 模板 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet": string;
                };
            };
            /** @description 输入格式/字段长度或标识约束错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    employeeImportPreview: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "multipart/form-data": {
                    /**
                     * Format: binary
                     * @description 已填写的 .xlsx 工作簿，最多 2 MiB
                     */
                    file: string;
                };
            };
        };
        responses: {
            /** @description 预检结果 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["EmployeeImportPreviewResponse"];
                };
            };
            /** @description 输入格式/字段长度或标识约束错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    employeeImportConfirm: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "multipart/form-data": {
                    /**
                     * Format: binary
                     * @description 已填写的 .xlsx 工作簿，最多 2 MiB
                     */
                    file: string;
                    /**
                     * Format: password
                     * @description 不允许空白，最多 72 个 UTF-8 字节
                     */
                    initialPassword: string;
                };
            };
        };
        responses: {
            /** @description 整批创建成功 */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["EmployeeImportResultResponse"];
                };
            };
            /** @description 输入格式/字段长度或标识约束错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 工号或手机号冲突；全回滚 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    listUsers: {
        parameters: {
            query?: {
                /** @description 按接口指定的姓名/工号、名称/编码或方法/路径作不区分大小写的包含搜索；先去首尾空白，处理后长度上限100 */
                q?: components["parameters"]["Q"];
                /** @description 省略时查询全组织，指定有效部门时按departmentScope选择直属或子树员工 */
                departmentId?: components["parameters"]["DepartmentId"];
                /** @description SUBTREE包含指定部门及下级，DIRECT仅含直属且必须同时传departmentId。省略departmentId时默认查询全组织。 */
                departmentScope?: components["parameters"]["DepartmentScope"];
                /** @description 按已保存角色关联筛选，包含停用角色，未知ID返回空页。 */
                roleId?: components["parameters"]["RoleId"];
                /** @description 省略表示全部；只接收字面true/false */
                enabled?: components["parameters"]["Enabled"];
                page?: components["parameters"]["Page"];
                size?: components["parameters"]["Size"];
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["UserPageVOResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 当前管理准入或实际读取授权不足 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 指定部门不存在或已删除 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    createUser: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UserCreateDTO"];
            };
        };
        responses: {
            /** @description 创建成功 */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["UserWithRolesVOResponse"];
                };
            };
            /** @description 输入格式/字段长度或标识约束错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 目标部门不存在或已删除 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 工号或手机号冲突；全回滚 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    getUserRoles: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description 正安全整数；范围外与不存在的错误顺序见业务约束 */
                id: components["parameters"]["Id"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["UserRolesVOResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 当前管理准入或实际读取授权不足 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 指定人员不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    replaceUserRoles: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description 正安全整数；范围外与不存在的错误顺序见业务约束 */
                id: components["parameters"]["Id"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UserRolesDTO"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["UserWithRolesVOResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 已获可见范围内目标不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 数据冲突或写后失去最后完整维护者；全回滚。违反已保存授权规则时返回 RBAC_CONSTRAINT_VIOLATION。已读角色集合发生变化时返回 USER_ROLES_CHANGED。 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    getUserPermissions: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description 正安全整数；范围外与不存在的错误顺序见业务约束 */
                id: components["parameters"]["Id"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["PermissionListResponse"];
                };
            };
            /** @description 输入格式错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 当前管理准入或实际读取授权不足 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 指定人员不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    listAssignableRoles: {
        parameters: {
            query?: {
                /** @description 按接口指定的姓名/工号、名称/编码或方法/路径作不区分大小写的包含搜索；先去首尾空白，处理后长度上限100 */
                q?: components["parameters"]["Q"];
                page?: components["parameters"]["Page"];
                size?: components["parameters"]["Size"];
            };
            header?: never;
            path: {
                /** @description 正安全整数；范围外与不存在的错误顺序见业务约束 */
                id: components["parameters"]["Id"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["AssignableRolePageVOResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 已获可见范围内目标不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    disableUser: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description 正安全整数；范围外与不存在的错误顺序见业务约束 */
                id: components["parameters"]["Id"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UserDisableDTO"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["UserWithRolesVOResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 已获可见范围内目标不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 数据冲突或写后失去最后完整维护者；全回滚 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    updateUserProfile: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description 正安全整数；范围外与不存在的错误顺序见业务约束 */
                id: components["parameters"]["Id"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UserProfileDTO"];
            };
        };
        responses: {
            /** @description 已保存，无响应体。按原查询条件刷新人员列表。 */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 已获可见范围内目标不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 数据冲突或写后失去最后完整维护者；全回滚 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    moveUser: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description 正安全整数；范围外与不存在的错误顺序见业务约束 */
                id: components["parameters"]["Id"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["UserDepartmentDTO"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["UserWithRolesVOResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 已获可见范围内目标不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 数据冲突或写后失去最后完整维护者；全回滚 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    listRoles: {
        parameters: {
            query?: {
                /** @description 按接口指定的姓名/工号、名称/编码或方法/路径作不区分大小写的包含搜索；先去首尾空白，处理后长度上限100 */
                q?: components["parameters"]["Q"];
                /** @description 省略表示全部；只接收字面true/false */
                enabled?: components["parameters"]["Enabled"];
                page?: components["parameters"]["Page"];
                size?: components["parameters"]["Size"];
                type?: components["schemas"]["RoleType"];
                /**
                 * @deprecated
                 * @description 旧角色历史归属字段筛选
                 */
                ownerDepartmentId?: number;
                /** @description 目标部门，查询可配置的无固定级别角色，包括应用接入角色 */
                availableToDepartmentId?: number;
                /** @description 指定部门时，true 查该部门可用角色，false 查尚不可用角色。缺省为 true */
                policyAllowed?: boolean;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["RolePageVOResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 当前管理准入或实际读取授权不足 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 指定的目标部门不存在或已删除 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    createRole: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["RoleCreateDTO"];
            };
        };
        responses: {
            /** @description 创建成功 */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["RoleVOResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 数据冲突或写后失去最后完整维护者；全回滚 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    deleteRole: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description 正安全整数；范围外与不存在的错误顺序见业务约束 */
                id: components["parameters"]["Id"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 已移除 */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description 标识超出允许范围 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 可信身份无效 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际接口权限不足或不具备可信根有效五级 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 角色不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description ROLE_PROTECTED 或 ROLE_IN_USE */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，可按 requestId 追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    patchRole: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description 正安全整数；范围外与不存在的错误顺序见业务约束 */
                id: components["parameters"]["Id"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["RolePatchDTO"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["RoleVOResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 已获可见范围内目标不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 数据冲突或写后失去最后完整维护者；全回滚 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    getRolePermissions: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description 正安全整数；范围外与不存在的错误顺序见业务约束 */
                id: components["parameters"]["Id"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["RolePermissionsVOResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 当前管理准入或实际读取授权不足 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 已获可见范围内目标不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    replaceRolePermissions: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description 正安全整数；范围外与不存在的错误顺序见业务约束 */
                id: components["parameters"]["Id"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["IdsDTO"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["RolePermissionsVOResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 已获可见范围内目标不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 数据冲突或写后失去最后完整维护者；全回滚。违反已保存授权规则时返回 RBAC_CONSTRAINT_VIOLATION。 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    getRoleParents: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description 正安全整数；范围外与不存在的错误顺序见业务约束 */
                id: components["parameters"]["Id"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["RoleHierarchyVOResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 当前管理准入或实际读取授权不足 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 已获可见范围内目标不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    replaceRoleParents: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description 正安全整数；范围外与不存在的错误顺序见业务约束 */
                id: components["parameters"]["Id"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["RoleParentsDTO"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["RoleHierarchyVOResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 已获可见范围内目标不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 数据冲突或写后失去最后完整维护者；全回滚。违反已保存授权规则时返回 RBAC_CONSTRAINT_VIOLATION。 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    listRoleConstraints: {
        parameters: {
            query?: {
                page?: number;
                size?: number;
                keyword?: string;
                relation?: "USER_ROLE" | "ROLE_PERMISSION";
                type?: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["RoleConstraintPageVOResponse"];
                };
            };
            /** @description 输入无效或规则成员不匹配 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 可信身份无效 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际接口权限不足或不具备可信根有效五级 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，可按 requestId 追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    createRoleConstraint: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["RoleConstraintDTO"];
            };
        };
        responses: {
            /** @description 已创建 */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["RoleConstraintVOResponse"];
                };
            };
            /** @description 输入无效或规则成员不匹配 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 可信身份无效 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际接口权限不足或不具备可信根有效五级 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 授权约束冲突 RBAC_CONSTRAINT_VIOLATION，或写后失去最后维护者，事务回滚 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，可按 requestId 追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    replaceRoleConstraint: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description 正安全整数；范围外与不存在的错误顺序见业务约束 */
                id: components["parameters"]["Id"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["RoleConstraintDTO"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["RoleConstraintVOResponse"];
                };
            };
            /** @description 输入无效或规则成员不匹配 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 可信身份无效 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际接口权限不足或不具备可信根有效五级 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 规则不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 授权约束冲突 RBAC_CONSTRAINT_VIOLATION，或写后失去最后维护者，事务回滚 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，可按 requestId 追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    deleteRoleConstraint: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description 正安全整数；范围外与不存在的错误顺序见业务约束 */
                id: components["parameters"]["Id"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 已移除 */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description 输入无效或规则成员不匹配 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 可信身份无效 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际接口权限不足或不具备可信根有效五级 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 规则不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 授权约束冲突 RBAC_CONSTRAINT_VIOLATION，或写后失去最后维护者，事务回滚 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，可按 requestId 追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    listSystems: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["SystemListResponse"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    createApplication: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SystemCreateDTO"];
            };
        };
        responses: {
            /** @description 成功 */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["SystemVOResponse"];
                };
            };
            /** @description 请求字段、枚举、分页或ID越界 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 缺少或失效身份 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 缺少实际操作权限、登录资格或可信根范围 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 编码冲突或最后维护者保护，整次事务回滚 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，保留requestId */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    getPermissionTree: {
        parameters: {
            query?: {
                /** @description 省略时使用 RBAC 应用编号。允许维护已登记的停用应用，运行时仍检查启用状态及授权。 */
                systemId?: components["parameters"]["SystemId"];
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["PermissionTreeResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    listApiResources: {
        parameters: {
            query?: {
                /** @description 省略时使用 RBAC 应用编号。允许维护已登记的停用应用，运行时仍检查启用状态及授权。 */
                systemId?: components["parameters"]["SystemId"];
                /** @description 按接口指定的姓名/工号、名称/编码或方法/路径作不区分大小写的包含搜索；先去首尾空白，处理后长度上限100 */
                q?: components["parameters"]["Q"];
                page?: components["parameters"]["Page"];
                size?: components["parameters"]["Size"];
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiPageVOResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    patchPermission: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description 正安全整数；范围外与不存在的错误顺序见业务约束 */
                id: components["parameters"]["Id"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PermissionPatchDTO"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ResourcePermissionVOResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 已获可见范围内目标不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 数据冲突或写后失去最后完整维护者；全回滚 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    patchApiResource: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description 正安全整数；范围外与不存在的错误顺序见业务约束 */
                id: components["parameters"]["Id"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ApiPatchDTO"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiVOResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 已获可见范围内目标不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 数据冲突或写后失去最后完整维护者；全回滚 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    getPermissionApis: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description 正安全整数；范围外与不存在的错误顺序见业务约束 */
                id: components["parameters"]["Id"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["PermissionApisVOResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 已获可见范围内目标不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    replacePermissionApis: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description 正安全整数；范围外与不存在的错误顺序见业务约束 */
                id: components["parameters"]["Id"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["IdsDTO"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["PermissionApisVOResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 已获可见范围内目标不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 数据冲突或写后失去最后完整维护者；全回滚 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    listAuthorizationLogs: {
        parameters: {
            query?: {
                /** @description 正用户ID */
                userId?: components["parameters"]["LogUserId"];
                /** @description 工号精确匹配 */
                username?: components["parameters"]["LogUsername"];
                /** @description 系统编码精确匹配 */
                appCode?: components["parameters"]["LogAppCode"];
                /** @description 允许/拒绝 */
                allowed?: components["parameters"]["LogAllowed"];
                /** @description 事件类型精确匹配 */
                event?: components["parameters"]["LogEvent"];
                /** @description UTC起点，含；同时提供to时必须from<to */
                from?: components["parameters"]["LogFrom"];
                /** @description UTC终点，不含；不接受时区偏移替代Z */
                to?: components["parameters"]["LogTo"];
                /** @description 服务端不透明游标；筛选/limit绑定，变更后清空重查 */
                cursor?: components["parameters"]["Cursor"];
                /** @description 日志每批条数 */
                limit?: components["parameters"]["Limit"];
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["LogPageVOResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description AUDIT_STORAGE_UNAVAILABLE */
            503: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    getAuthorizationLog: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["LogEntryVOResponse"];
                };
            };
            /** @description INVALID_ARGUMENT */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 身份认证失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际 API 权限或可信根范围不足 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description AUDIT_LOG_NOT_FOUND */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 人员或授权完整性校验失败等内部错误，requestId 可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description AUDIT_STORAGE_UNAVAILABLE */
            503: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    listDepartmentDirectory: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["DepartmentListResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 当前管理准入或实际读取授权不足 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 已获可见范围内目标不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 数据冲突或写后失去最后完整维护者；全回滚 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    createDepartment: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["DepartmentCreateDTO"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["DepartmentVOResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 已获可见范围内目标不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 数据冲突或写后失去最后完整维护者；全回滚 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    deleteDepartment: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description 正安全整数；范围外与不存在的错误顺序见业务约束 */
                id: components["parameters"]["Id"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["EmptyResponse"];
                };
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 已获可见范围内目标不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 数据冲突或写后失去最后完整维护者；全回滚 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    renameDepartment: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description 正安全整数；范围外与不存在的错误顺序见业务约束 */
                id: components["parameters"]["Id"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["DepartmentRenameDTO"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["DepartmentVOResponse"];
                };
            };
            /** @description 部门可用关系已保存，无响应体 */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description 输入格式/关联/树或日志游标错误；无部分写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号/口令或可信身份失败 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际API权限/部门范围/管理准入拒绝 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 已获可见范围内目标不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 名称或数据冲突、已有角色持有者阻止变更 ROLE_AVAILABILITY_IN_USE，或最后完整维护者保护；全回滚 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，requestId可追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    applicationIdentityLogin: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ApplicationLoginDTO"];
            };
        };
        responses: {
            /** @description 按上游协议直接返回响应体，不嵌套 data 字段 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApplicationLoginVO"];
                };
            };
            /** @description 参数格式或取值不合法 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 账号、口令或账号状态不正确 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 当前应用准入、API授权或部门范围不足 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 端点未启用或目标身份、部门、API操作不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 内部故障，失败关闭 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    applicationIdentityMe: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 按上游协议直接返回响应体，不嵌套 data 字段 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApplicationIdentityVO"];
                };
            };
            /** @description 参数格式或取值不合法 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 未提供有效的当前应用JWT，或令牌已过期、已撤销 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 当前应用准入、API授权或部门范围不足 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 端点未启用或目标身份、部门、API操作不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 内部故障，失败关闭 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    applicationIdentityPermission: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                permission: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 按上游协议直接返回响应体，不嵌套 data 字段 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApplicationPermissionVO"];
                };
            };
            /** @description 参数格式或取值不合法 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 未提供有效的当前应用JWT，或令牌已过期、已撤销 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 当前应用准入、API授权或部门范围不足 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 端点未启用或目标身份、部门、API操作不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 内部故障，失败关闭 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    applicationIdentityUser: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description 统一身份用户标识；本RBAC签发正安全整数的字符串，其他不存在身份返回404。 */
                userId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 按上游协议直接返回响应体，不嵌套 data 字段 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApplicationUserVO"];
                };
            };
            /** @description 参数格式或取值不合法 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 未提供有效的当前应用JWT，或令牌已过期、已撤销 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 当前应用准入、API授权或部门范围不足 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 端点未启用或目标身份、部门、API操作不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 内部故障，失败关闭 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    logoutApplication: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 当前访问令牌已撤销 */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description 未提供有效的当前应用JWT，或令牌已过期、已撤销 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    listApplicationDepartments: {
        parameters: {
            query?: {
                parentId?: number;
                page?: number;
                pageSize?: number;
                keyword?: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 查询结果 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApplicationDepartmentPageVO"];
                };
            };
            /** @description 参数格式或取值不合法 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 未提供有效的当前应用JWT，或令牌已过期、已撤销 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 当前应用准入或API授权不足；根列表要求有效可信组织根 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 端点未启用或目标身份、部门、API操作不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    listApplicationDepartmentUsers: {
        parameters: {
            query?: {
                page?: number;
                pageSize?: number;
                keyword?: string;
            };
            header?: never;
            path: {
                departmentId: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 查询结果 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApplicationDepartmentUserPageVO"];
                };
            };
            /** @description 参数格式或取值不合法 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 未提供有效的当前应用JWT，或令牌已过期、已撤销 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 当前应用准入或API授权不足 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 端点未启用或目标身份、部门、API操作不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    listApiAuthorities: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 当前应用的后端权限码 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApplicationApiAuthoritiesVO"];
                };
            };
            /** @description 令牌无效或管理端受众 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 应用停用或准入资格失效 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 统一身份协议未开启 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    checkApplicationApiAuthority: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                operationId: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 查询结果 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApplicationApiAuthorityVO"];
                };
            };
            /** @description 参数格式或取值不合法 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 未提供有效的当前应用JWT，或令牌已过期、已撤销 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 当前应用准入、API授权或部门范围不足 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 端点未启用或目标身份、部门、API操作不存在 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    deleteApplicationRegistration: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description 正安全整数；范围外与不存在的错误顺序见业务约束 */
                id: components["parameters"]["Id"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 已移除 */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description 标识超出允许范围 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 可信身份无效 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 实际接口权限不足或不具备可信根有效五级 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description APPLICATION_PROTECTED 或 APPLICATION_IN_USE */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，可按 requestId 追踪 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    removeApplication: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["SystemVOResponse"];
                };
            };
            /** @description 请求字段、枚举、分页或ID越界 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 缺少或失效身份 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 缺少实际操作权限、登录资格或可信根范围 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 编码冲突或最后维护者保护，整次事务回滚 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，保留requestId */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    updateApplication: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: number;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SystemPatchDTO"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["SystemVOResponse"];
                };
            };
            /** @description 请求字段、枚举或ID无效，外部应用状态字段矛盾，或已保存配置不满足启用条件 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 缺少或失效身份 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 缺少实际操作权限、登录资格、可信根范围或启用外部应用所需的有效五级 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 编码冲突或最后维护者保护，整次事务回滚 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，保留requestId */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    searchApplications: {
        parameters: {
            query?: {
                page?: components["parameters"]["Page"];
                size?: components["parameters"]["Size"];
                /** @description 按接口指定的姓名/工号、名称/编码或方法/路径作不区分大小写的包含搜索；先去首尾空白，处理后长度上限100 */
                q?: components["parameters"]["Q"];
                /** @description 省略表示全部；只接收字面true/false */
                enabled?: components["parameters"]["Enabled"];
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["SystemPageVOResponse"];
                };
            };
            /** @description 请求字段、枚举、分页或ID越界 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 缺少或失效身份 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 缺少实际操作权限、登录资格或可信根范围 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 编码冲突或最后维护者保护，整次事务回滚 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，保留requestId */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    getApplicationConfiguration: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApplicationConfigurationSnapshotVOResponse"];
                };
            };
            /** @description 请求字段、枚举、分页或ID越界 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 缺少或失效身份 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 缺少实际操作权限、登录资格或可信根范围 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 编码冲突或最后维护者保护，整次事务回滚 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，保留requestId */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    previewApplicationConfigurationOpenApi: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: number;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ApplicationConfigurationImportDTO"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApplicationConfigurationImportVOResponse"];
                };
            };
            /** @description 请求字段、枚举、分页或ID越界 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 缺少或失效身份 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 缺少实际操作权限、登录资格或可信根范围 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 编码冲突或最后维护者保护，整次事务回滚 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，保留requestId */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
    saveApplicationConfiguration: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                id: number;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SaveApplicationConfigurationDTO"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApplicationConfigurationSnapshotVOResponse"];
                };
            };
            /** @description 请求字段、枚举、分页或ID越界 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 缺少或失效身份 */
            401: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 缺少实际操作权限、登录资格或可信根范围 */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 编码冲突或最后维护者保护，整次事务回滚。违反已保存授权规则时返回 RBAC_CONSTRAINT_VIOLATION。 */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
            /** @description 安全内部错误，保留requestId */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Error"];
                };
            };
        };
    };
}
