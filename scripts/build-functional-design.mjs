import { readFileSync } from 'node:fs'
import { diagram, node } from './uml-svg.mjs'
import { sequence } from './uml-sequence.mjs'
import { architecture, packages } from './uml-architecture.mjs'

process.env.UML_OUTPUT_DIR ||= 'functional/docs/design'
await architecture(true)
await packages('Functional')

// 同一业务词汇沿用全局概念模型，独立工程在这里展开真实的决策值。
const role = readFileSync('functional/backend/src/main/java/com/municipal/rbaccore/service/functional/core/RoleAssignments.java', 'utf8')
for (const declaration of ['record Proposal', 'record Eligibility', 'record Plan', 'enum Status', 'Plan decide('])
  if (!role.includes(declaration)) throw Error(declaration)
await diagram('assignment-model', 1540, 718, '人员授角 · 决策模型',
  'Proposal 冻结当前集合、目标集合和每项资格。Plan 只携带实际差量与判定结果。', [
    node('Proposal', 260, 236, 'current : Set<Long>|proposed : Set<Long>', '+ Proposal(current, proposed, eligibility)', 'Value Object', 406),
    node('Eligibility', 260, 578, 'assignable : boolean|revocable : boolean', '+ Eligibility(assignable, revocable)', 'Value Object', 406),
    node('RoleAssignments', 770, 236, '', '*+ decide(Proposal) : Plan|*- difference(Set, Set) : Set<Long>|*- eligible(Set, Predicate) : Predicate', 'Domain Policy', 370),
    node('Plan', 1280, 236, 'added : Set<Long>|removed : Set<Long>', '+ Plan(added, removed, status)', 'Value Object', 406),
    node('Status', 1280, 578, 'ACCEPTED|UNKNOWN_ROLE|OUT_OF_SCOPE', '', 'enumeration', 406),
  ], [['Proposal', 'Eligibility', 'open', 'eligibility', '0..*'], ['RoleAssignments', 'Proposal'],
    ['RoleAssignments', 'Plan'], ['Plan', 'Status', 'open', 'status', '1']])

// 每组只画锁内有差异的决策及写回。接口、字段与方法名在出图前从源文件核对。
async function classes(id, pkg, service, port, method, peers) {
  const src = readFileSync('functional/backend/src/main/java/com/municipal/rbaccore/service/functional/' +
    pkg + '/' + service + '.java', 'utf8')
  if (!src.includes(' ' + method.split('(')[0] + '(')) throw Error(method)
  const boxes = [node(service, 840, 530, '', '+ ' + method, '', 472)], edges = []
  if (port) {
    if (!src.includes('implements ' + port)) throw Error(port)
    boxes.push(node(port, 840, 205, '', '+ ' + method, 'interface', 472))
    edges.push([service, port, 'triangle'])
  }
  for (const [x, y, name, ops, field, type = '', count] of peers) {
    if (!src.includes(name) || (field && !src.includes(' ' + field + ';'))) throw Error(service + ' → ' + name)
    boxes.push(node(name, 840 + 570 * x, 530 + 325 * y, '', ops, type, 424))
    edges.push([service, name, 'open', field, count])
  }
  await diagram('class-' + id, 1680, 1000, service + ' · 类图',
    '实线表示成员关联，虚线表示使用或接口实现。下划线标记静态操作，签名省略部分参数。', boxes, edges)
}
const access = [-1, 0, 'FunctionalGlobalManagementAccess', '+ writeAsActor(header, change)', 'access']
const roles = [1, 0, 'RoleJpaRepository', '+ findAllById(ids)|+ saveAndFlush(role)', 'roles', 'interface']
await classes('personnel', 'user', 'FunctionalUserManagementService', 'UserManagementUseCase',
  'replaceRoles() : UserWithRolesResult', [
    [-1, -1, 'FunctionalPersonnelAuthority', '+ snapshot(actor)|+ canManage(operator, target)', 'authority'],
    [-1, 0, 'FunctionalWriteService', '+ write(authenticate, change)', 'writes'],
    [1, 0, 'UserJpaRepository', '+ save(user)', 'users', 'interface'],
    [1, -1, 'RoleJpaRepository', '+ findAllById(ids)', 'roles', 'interface'],
    [0, 1, 'RoleAssignments', '*+ stale(current, expected) : boolean|*+ decide(Proposal) : Plan'],
    [1, 1, 'UserEntity', '+ removeRole(role)|+ assignRole(role)'],
  ])
await classes('inheritance', 'role', 'FunctionalRoleHierarchyService', 'RoleHierarchyUseCase',
  'replaceParents() : RoleHierarchyResult', [
    access, [-1, -1, 'FunctionalPersonnelAuthority', '+ level(actor) : int', 'authority'], roles,
    [0, 1, 'FunctionalRoleGraph', '*+ configured(repository) : RoleInheritance'],
    [1, 1, 'RoleEntity', '+ replaceParents(selected)'],
  ])
await classes('permissions', 'role', 'FunctionalRoleService', 'RoleUseCase',
  'replacePermissions() : RolePermissionsResult', [
    access, roles, [-1, -1, 'ManagedApplications', '+ codes() : Set<String>', 'applications', 'interface'],
    [1, -1, 'PermissionJpaRepository', '+ findAllById(ids)', 'permissions', 'interface'],
    [-1, 1, 'FunctionalEffectivePermissionService', '*+ permissionFacts(permission)'],
    [0, 1, 'PermissionAssignments', '*+ registered(existing, apps) : boolean|*+ validReplacement(count, facts, apps)'],
    [1, 1, 'RoleEntity', '+ replacePermissions(selected)'],
  ])
await classes('onboarding', 'onboarding', 'FunctionalOnboardingService', 'OnboardingUseCase',
  'save() : OnboardingSnapshot', [
    access, [1, 0, 'RoleJpaRepository', '+ findAll(sort)|+ save(role)', 'roles', 'interface'],
    [1, -1, 'ApplicationSystemJpaRepository', '+ findById(id)', 'systems', 'interface'],
    [-1, 1, 'ManagementAuthorization', '+ allows(userId, method, path)', 'authorization', 'interface'],
    [0, 1, 'OnboardingDecision', '*+ problems() : List<String>|*+ changesGrants(before, after) : boolean'],
    [1, 1, 'OnboardingPlan', '+ loginPermissionCode()|+ entryUrl()|+ roleGrants()'],
  ])
await classes('constraints', 'constraint', 'FunctionalConstraintValidator', null, 'validateCurrent() : void', [
  [0, -1, 'RoleConstraintJpaRepository', '+ findAllByOrderByIdAsc()', 'rules', 'interface'],
  [-1, 0, 'FunctionalConstraintType', '+ decision() : BiPredicate', 'types', '', '0..*'],
  [1, 0, 'ConstraintRelationQueries', '+ roleParents()|+ userRoles()|+ rolePermissions()|+ conflictNames()', 'queries'],
  [0, 1, 'ConstraintRules', '*+ firstViolation() : Optional<Violation>|*- violation() : Violation'],
  [1, 1, 'RoleInheritance', '+ RoleInheritance(edges)|+ configured(roots) : Set<Long>'],
])

// 共同的根锁、鉴权与提交步骤见设计文档第 7 节。异常从实际抛出点直接返回调用者。
{
  const { draw, call, fragment, exception } = sequence('FunctionalUserManagementService',
    'replaceRoles(header, id, command)', ['authority: FunctionalPersonnelAuthority', ': RoleAssignments',
      'roles: RoleJpaRepository', 'target: UserEntity', 'users: UserJpaRepository'])
  await draw('sequence-personnel', '锁内节选 · 先核对预期集合，再计算增授与撤回两组差量。',
    '事务服务装配每个角色的资格。decide 返回不可变计划，拒绝时不会逐项修改人员。', () => {
      call(1, 1, 'target = target(actor, id)')
      call(1, 2, 'operator = snapshot(actor)')
      call(1, 2, 'allowed = canManage(operator, target)')
      call(1, 3, 'changed = stale(current, expected)')
      fragment('opt', '预期集合已过时', 0, 1, () => exception(1, 0, 'BusinessException (409)'))
      call(1, 4, 'selected = findAllById(wanted)')
      call(1, 3, 'plan = decide(proposal)')
      fragment('opt', '计划未通过', 0, 1, () => exception(1, 0, 'BusinessException (403)'))
      fragment('loop', '计划中实际撤回的角色', 1, 5, () => call(1, 5, 'removeRole(role)'))
      fragment('loop', '计划中实际增授的角色', 1, 5, () => call(1, 5, 'assignRole(role)'))
      call(1, 6, 'save(target)')
    })
}
{
  const { draw, call, fragment, exception } = sequence('FunctionalRoleHierarchyService',
    'replaceParents(header, id, ids)', ['roles: RoleJpaRepository', ': FunctionalRoleGraph',
      'graph: RoleInheritance', 'child: RoleEntity'])
  await draw('sequence-inheritance', '锁内节选 · 候选存在时，从父边快照检查子角色能否被反向到达。',
    '读取父边和判定成环分离。wouldCycle 只查询给定图，未通过时不会改动旧父边。', () => {
      call(1, 1, 'requireAdministrator(actor)')
      call(1, 1, 'child = role(id)')
      call(1, 2, 'selected = findAllById(ids)')
      call(1, 3, 'graph = configured(roles)', () => call(3, 2, 'links = parentLinks()'))
      call(1, 4, 'cycle = wouldCycle(id, ids)', () => call(4, 4, 'closure = configured(ids)'))
      fragment('opt', '闭包包含子角色', 0, 1, () => exception(1, 0, 'BusinessException (409)'))
      call(1, 5, 'replaceParents(selected)')
      call(1, 2, 'saved = saveAndFlush(child)')
    })
}
{
  const { draw, call, fragment, exception } = sequence('FunctionalRoleService',
    'replacePermissions(header, id, cmd)', ['applications: ManagedApplications',
      ': PermissionAssignments', 'permissions: PermissionJpaRepository',
      ': FunctionalEffectivePermissionService', 'role: RoleEntity', 'roles: RoleJpaRepository'])
  await draw('sequence-permissions', '锁内节选 · 先核对原授权的应用，再按选中权限的值验证整个集合。',
    '核心函数只接收数量、权限事实和已登记应用。全部通过后，服务一次替换关联。', () => {
      call(1, 1, 'role = role(id)')
      call(1, 1, 'requireDefinition(actor, role)')
      call(1, 2, 'apps = codes()')
      call(1, 3, 'ok = registered(existing, apps)')
      fragment('opt', '原授权包含未登记应用', 0, 1, () => exception(1, 0, 'BusinessException (400)'))
      call(1, 4, 'selected = findAllById(ids)')
      fragment('loop', '每项选中权限', 1, 5, () => call(1, 5, 'fact = permissionFacts(permission)'))
      call(1, 3, 'ok = validReplacement(count, facts, apps)')
      fragment('opt', '新集合不合法', 0, 1, () => exception(1, 0, 'BusinessException (400)'))
      call(1, 6, 'replacePermissions(selected)')
      call(1, 7, 'saveAndFlush(role)')
    })
}
{
  const { draw, call, fragment, exception } = sequence('FunctionalOnboardingService',
    'save(header, id, plan)', [': OnboardingDecision', 'authorization: ManagementAuthorization'])
  await draw('sequence-onboarding', '保存配置节选 · 用锁内快照比对指纹，按草稿差异决定是否追加授权检查。',
    '同一组输入产生相同的问题列表。接入配置与角色授权分开判定，成功后在同一事务保存。', () => {
      call(1, 1, 'system = select(id)')
      call(1, 1, 'before = current(system)')
      call(1, 1, 'match(before.plan(), plan)')
      call(1, 2, 'errors = problems(old, plan, roles)')
      fragment('opt', '计划有误', 0, 1, () => exception(1, 0, 'BusinessException (400)'))
      call(1, 2, 'changed = changesGrants(old, grants)')
      fragment('opt', '角色授权有变化', 0, 3, () => {
        call(1, 3, 'ok = allows(actorId, method, path)')
        fragment('opt', '无选权写权限', 0, 1, () => exception(1, 0, 'BusinessException (403)'))
      })
      call(1, 1, 'persist(system, plan)')
      call(1, 1, 'result = current(system)')
    })
}
{
  const { draw, call, fragment, exception } = sequence('FunctionalConstraintValidator',
    'validateCurrent()', ['rules: RoleConstraintJpaRepository', 'type: FunctionalConstraintType',
      'queries: ConstraintRelationQueries', ': ConstraintRules', 'graph: RoleInheritance'])
  await draw('sequence-constraints', '写后复核 · 只展开规则非空的分支。每条规则先绑定对应的判定函数。',
    '纯函数按规则和主体查找首个冲突并保留来源。校验器仅在冲突时查名称，再抛出业务异常。', () => {
      call(1, 2, 'rows = findAllByOrderByIdAsc()')
      fragment('loop', '每条规则', 1, 3, () =>
        call(1, 1, 'bound = check(row)', () => call(1, 3, 'permits = decision()')))
      call(1, 4, 'edges = roleParents()')
      fragment('opt', '有用户角色规则', 1, 4, () => call(1, 4, 'users = userRoles()'))
      fragment('opt', '有角色权限规则', 1, 4, () => call(1, 4, 'grants = rolePermissions()'))
      call(1, 5, 'hit = firstViolation(rules, g, u, p)', () => {
        fragment('loop', '每个不同的角色编号', 5, 6, () => call(5, 6, 'closure = configured(roots)'))
        fragment('opt', '首个违规主体', 5, 6, () => call(5, 5, 'hit = violation(rule, id, closure, u, p)'))
      })
      fragment('opt', '存在冲突', 0, 4, () =>
        call(1, 1, 'reject(hit)', () => {
          call(1, 4, 'names = conflictNames(rule, id, roles)')
          exception(1, 0, 'ConstraintConflict (409)')
        }))
    })
}
