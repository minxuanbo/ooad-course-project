import { diagram, node, rect, source } from './uml-svg.mjs'

const root = 'Aggregate Root', value = 'Value Object', view = 'Read Model'
const service = 'Domain Service', policy = 'Domain Policy'
const person = '- id : Long|- username : String|- enabled : boolean'
const role = '- code : String|- managementLevel : Integer|- enabled : boolean'
const permission = '- code : String|- type : Type|- enabled : boolean'
const system = '- code : String|- enabled : boolean'
const ruleMembers = '- relation : Relation|- type : String|- memberIds : List<Long>|- requiredIds : List<Long>'
const ruleScope = '- scope : Scope|- scopeIds : List<Long>'
const rule = '- name : String|' + ruleMembers + '|- minimum : Integer|- maximum : Integer|' + ruleScope
const departmentFacts = '- userDepartments : Map<Long, Long>|- departmentIds : Set<Long>|- children : Map<Long, Set<Long>>'
const membershipFacts = '- users : Map<Long, Set<Long>>|- roles : Map<Long, Set<Long>>|' + departmentFacts
const membershipMethods = '~ employeesUnder()|+ violation()|+ contributions()'
const route = '- method : String|- path : String'
const link = (a, b, name, count = '1') => [a, b, 'open', name, count]
const board = (w, h) => rect(26, 106, w - 52, h - 132, '#f5f6f8', '#e1e5ea', 22)

// 总图只给出共享概念。配置规则以编号集合校验，不持有人员、角色实例。
await diagram('domain-concepts', 2050, 1120, 'RBAC 领域模型  /  授权关系与应用边界',
  '第一行展示直接授权，第二行展示应用归属。约束先按范围选出员工或角色，再检查其直接配置和继承得到的成员。', [
    node('User', 255, 260, person, '+ level()', root),
    node('Role', 770, 260, role, '+ applicable()', root),
    node('Permission', 1280, 260, permission, '+ replaceApis()', root),
    node('ApiResource', 1795, 260, '- enabled : boolean', '+ changeAvailability()', root),
    node('Department', 255, 575, '- code : String|- type : Type|- deleted : boolean', '', root),
    node('ApplicationConfiguration', 770, 575, '', '+ problems()|+ configure()', value),
    node('ApplicationSystem', 1280, 575, system, '+ isRbac()', root),
    node('ApiResource.Route', 1795, 575, route, '', value),
    node('ConstraintMemberships', 770, 900, membershipFacts, membershipMethods, view),
    node('ConstraintRule', 1280, 900, ruleMembers + '|' + ruleScope, '~ subjects()|+ rejects()', root),
  ], [
    link('User', 'Department', 'department'), link('User', 'Role', 'roles', '0..*'),
    link('Role', 'Permission', 'permissions', '0..*'), link('Permission', 'ApiResource', 'apis', '0..*'),
    link('Permission', 'ApplicationSystem', 'system'), link('ApiResource', 'ApplicationSystem', 'system'),
    link('ApplicationConfiguration', 'ApplicationSystem', 'application'), link('ApiResource', 'ApiResource.Route', 'route'),
    ['ConstraintRule', 'ConstraintMemberships'],
  ], board(2050, 1120))

async function focus(key, title, summary, boxes, edges, height = 765) {
  await diagram('domain-ddd-' + key, 1630, height, 'DDD  /  ' + title, summary, boxes, edges, board(1630, height))
}

await focus('delegation', '人员委派与角色来源', '授权事实记录人员和继承图。委派对象持有目标事实，按实际变化调用策略。', [
  node('UserRoleAssignment', 270, 272, '- editable : boolean', '+ requireEditable()|+ replaceWith()', service),
  node('AuthorizationFacts', 815, 272, '', '+ applicableRoles()|+ roleSources()', view),
  node('User', 1360, 272, person, '~ replaceRoles()', root),
  node('RoleAssignmentPolicy', 270, 590, '', '*+ canManage()|*+ canRemove()', policy),
  node('RoleHierarchy', 815, 590, '', '+ activeSources()|+ replaceParents()', view),
  node('Role', 1360, 590, role, '+ applicable()', root),
], [
  link('UserRoleAssignment', 'AuthorizationFacts', 'target'), link('AuthorizationFacts', 'User', 'user'),
  link('AuthorizationFacts', 'RoleHierarchy', 'hierarchy'), link('RoleHierarchy', 'Role', 'roles', '0..*'),
  link('User', 'Role', 'roles', '0..*'), ['UserRoleAssignment', 'RoleAssignmentPolicy'],
  ['UserRoleAssignment', 'RoleHierarchy'],
])

await focus('resources', '权限目录与路由', '登记应用时生成固定登录资格。权限节点和接口必须属于同一应用，HTTP 方法与路径模板共同标识接口。', [
  node('PermissionTree', 270, 272, '', '~ checkPlacement()', view),
  node('Permission', 815, 272, permission, '+ reviseNode()|+ replaceApis()', root),
  node('ApiResource', 1360, 272, '- enabled : boolean', '+ changeAvailability()', root),
  node('ApplicationConfiguration', 270, 590, '', '*+ register()|+ configure()|+ problems()', value),
  node('ApplicationSystem', 815, 590, system, '+ revise()', root),
  node('ApiResource.Route', 1360, 590, route, '', value),
], [
  link('PermissionTree', 'Permission', 'nodes', '0..*'), link('Permission', 'ApiResource', 'apis', '0..*'),
  link('ApiResource', 'ApiResource.Route', 'route'), link('Permission', 'ApplicationSystem', 'system'),
  link('ApiResource', 'ApplicationSystem', 'system'), link('ApplicationConfiguration', 'ApplicationSystem', 'application'),
])

await focus('governance', '组织维护与授权约束', '上排核对组织位置和部门占用。下排由规则选出适用主体，部门范围包含选中节点及其下级，规则类型只判断成员组合。', [
  node('DepartmentMaintenance', 270, 272, '- manager : boolean', '+ createChild()|+ rename()|+ remove()', service),
  node('OrganizationFacts', 815, 272, '', '', view),
  node('Department', 1360, 272, '- code : String|- type : Type|- deleted : boolean', '', root),
  node('ConstraintMemberships', 270, 640, membershipFacts, membershipMethods, view),
  node('ConstraintRule', 815, 640, rule, '~ subjects()|+ accepts()|+ rejects()', root),
  node('ConstraintRuleType', 1360, 640, '', '+ accepts()|+ permits()', policy),
], [
  link('DepartmentMaintenance', 'OrganizationFacts', 'facts'), link('OrganizationFacts', 'Department', 'departments', '0..*'),
  ['ConstraintRule', 'ConstraintMemberships'], ['ConstraintRule', 'ConstraintRuleType'],
], 910)

// 每张 FullPower 图聚焦一个领域对象。左右只放它直接使用的值、规则或共享对象。
async function detail(name, caption, fields, operations, neighbors, kind = root) {
  const java = source('service.fullpower.domain.model.' + (name === 'ConstraintRule' ? 'constraint.' : '') + name)
  for (const match of operations.matchAll(/(\w+)\(/g)) {
    if (!java.includes(' ' + match[1] + '(')) throw Error(name + '.' + match[1])
  }
  const boxes = [node(name, 820, 430, fields, operations, kind, 456)]
  const edges = []
  neighbors.forEach(([type, attrs, methods, stereotype, field, count], i) => {
    const x = i % 2 ? 252 : 1388
    const paired = neighbors.length > (i % 2) + 2
    const y = paired ? (i < 2 ? 270 : 600) : 430
    boxes.push(node(type, x, y, attrs, methods, stereotype, 354))
    if (field && !java.includes(' ' + field)) throw Error(name + '.' + field)
    edges.push(field ? link(name, type, field, count) : [name, type])
  })
  const usesCatalog = name === 'User' || name === 'Role'
  if (usesCatalog) {
    if (!java.includes('RoleCatalog ')) throw Error(name + ' 未使用角色目录')
    boxes.push(node('RoleCatalog', 820, 794, '', name === 'User'
      ? '+ select()|+ hierarchyFor()' : '+ select()|+ hierarchy()', 'interface'))
    edges.push([name, 'RoleCatalog'])
  }
  const height = usesCatalog ? 956 : 780
  await diagram(name === 'ApplicationConfiguration' ? 'application-configuration' : 'aggregate-' + name.toLowerCase(), 1640, height, 'FullPower ' + name + (kind === root ? ' Aggregate' : ' · 应用配置'),
    caption, boxes, edges, board(1640, height))
}

await detail('User', '人员核对手机号归属后更新资料，核验旧密码后更新哈希。委派对象协助判断授撤资格。',
  person + '|- passwordHash : String|- name : String|- phone : String|- position : String',
  '+ level()|+ canManage()|+ changeRoles()|+ reviseProfile()|+ changePassword()|+ transfer()|+ disable()', [
    ['Role', role, '+ permitsDelegation()', root, 'roles', '0..*'],
    ['Department', '- name : String', '', root, 'department'],
    ['UserRoleAssignment', '- editable : boolean', '~ canAssign()|~ canRemove()', service],
    ['User.RoleChange', '- expected : List<Long>|- requested : List<Long>', '', value],
  ])
await detail('Role', '角色持有直接权限。继承检查通过后，聚合把新父边导出为变更值交给仓储。',
  role + '|- name : String|- type : Type',
  '+ revise()|+ inheritFrom()|+ parentChange()|+ replacePermissions()|+ changeDepartmentAvailability()|+ permitsDelegation()', [
    ['Permission', permission, '', root, 'permissions', '0..*'],
    ['RoleHierarchy', '', '~ reaches()', view],
    ['RoleHierarchy.ParentChange', '- parentIds : Set<Long>', '', value],
    ['Role.Delegation', '- actorLevel : int|- administrator : boolean', '', value],
  ])
await detail('Department', '部门维护名称、类型和软删除标记。跨节点的占用和层级条件来自维护上下文。',
  '- code : String|- name : String|- type : Type|- deleted : boolean',
  '+ openChild()|+ renameTo()|+ retire()', [
    ['DepartmentMaintenance', '', '~ requireChild()|~ requireName()|~ requireRemoval()', service],
    ['OrganizationFacts.Usage', '- hasUsers : boolean|- hasChildren : boolean|- hasRoles : boolean', '', value],
  ])
await detail('Permission', '权限维护节点位置与 API 集合。目录快照只参与校验，映射的路由可以被其他权限复用。',
  permission + '|- name : String', '+ reviseNode()|+ replaceApis()|+ activeIn()|+ changeAvailability()', [
    ['ApiResource', '- enabled : boolean', '', root, 'apis', '0..*'],
    ['PermissionTree', '', '~ checkPlacement()', view],
    ['ApplicationSystem', system, '', root, 'system'],
  ])
await detail('ApiResource', '路由由 HTTP 方法和模板识别。切换启用状态时保留所属应用与路由值。',
  '- id : Long|- enabled : boolean', '+ changeAvailability()', [
    ['ApiResource.Route', route, '', value, 'route'], ['ApplicationSystem', system, '', root, 'system'],
  ])
await detail('ApplicationSystem', '应用以 enabled 表示启停状态。保存资源和角色授权时不改变启停状态。',
  '- id : Long|- name : String|' + system, '+ isRbac()|+ revise()', [])
await detail('ApplicationConfiguration', '登记时创建固定登录资格。保存配置不修改入口、启停状态或员工直接持有的角色。',
  '', '*+ register()|+ problems()|+ configure()|+ requireValidSaved()', [
    ['ApplicationSystem', system, '+ isRbac()', root, 'application'],
    ['Configuration', '- entryUrl : String|- loginPermissionCode : String', '', value, 'configuration'],
    ['RoleOption', '- code : String|- name : String|- enabled : Boolean', '', view, 'roles', '0..*'],
  ], value)
await detail('ConstraintRule', '规则按适用范围检查每个主体的配置。排除某个角色时，其他角色从它继承的权限仍计入约束。冲突时保留主体和授权来源。',
  rule, '~ subjects()|+ accepts()|+ rejects()|+ requireSatisfiedBy()', [
    ['ConstraintRuleType', '', '+ accepts()|+ permits()', policy],
    ['ConstraintMemberships', membershipFacts, membershipMethods, view],
  ])
