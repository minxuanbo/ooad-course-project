import { diagram, features, javaName, node, source, strategies } from './uml-svg.mjs'

const root = 'Aggregate Root'
const service = 'Domain Service'
const view = 'Read Model'
const value = 'Value Object'
const port = 'interface'
const userFields = '- id : Long|- username : String|- enabled : boolean'
const roleFields = '- code : String|- managementLevel : Integer|- enabled : boolean'
const userOps = '+ removeRole(RoleEntity)|+ assignRole(RoleEntity)'
const roleOps = '+ replaceParents(Collection<RoleEntity>)'

// 以具体服务为中心。外围只展开此用例执行所需的类型和持久化路径。
async function classes(strategy, personnel) {
  const prefix = javaName(strategy), key = strategy.toLowerCase()
  const { full, domain, pure } = features(strategy)
  const subject = personnel ? 'UserManagement' : 'RoleHierarchy'
  const center = prefix + subject + 'Service'
  const method = personnel ? 'replaceRoles' : 'replaceParents'
  const pkg = 'service.' + key + (domain ? '.application' : '') + (personnel ? '.user.' : '.role.')
  const java = source(pkg + center)
  const width = domain || (pure && personnel) ? 2580 : 1560
  const boxes = [], edges = []
  function add(name, col, row, attrs, ops, type = '') {
    boxes.push(node(name, width / 2 + col * 530, 610 + row * 365, attrs, ops, type, col === 0 ? 442 : 390))
  }
  function use(name, col, row, attrs, ops, type = '', field) {
    add(name, col, row, attrs, ops, type)
    if (field && !java.includes(name + ' ' + field + ';')) throw Error(center + ' 缺少 ' + field)
    edges.push([center, name, 'open', field])
  }
  const useCase = subject + 'UseCase'
  if (!java.includes('implements ' + useCase) || !java.includes(' ' + method + '(')) throw Error(center)
  const result = personnel ? 'UserWithRolesResult' : 'RoleHierarchyResult'
  const signature = '+' + method + '() : ' + result
  add(center, 0, 0, '', signature + (personnel
    ? '|- target()' + (domain ? '|- operator()' : '|- write()|- ' + (pure ? 'canChange()' : 'canRemove()'))
    : '|- requireAdministrator()|- result()'))
  add(useCase, 0, -1, '', signature, port)
  edges.push([center, useCase, 'triangle'])
  use(result, -1, full ? -1.08 : -1, personnel
    ? '- username : String|- enabled : Boolean|- roleIds : List<Long>'
    : '- roleId : Long', '')
  if (personnel) {
    use('ReplaceUserRolesCommand', 1, -1, '- expectedIds : List<Long>|- ids : List<Long>', '')
  } else if (domain) {
    use('UserRepository', 1, -1, '', '+ find(User.Key) : Optional<User>', port, 'users')
  } else {
    use(prefix + 'PersonnelAuthority', 1, -1, '', '+ level(CurrentIdentity) : int', '', 'authority')
  }

  if (domain) {
    const write = prefix + 'Write'
    use(write, full ? -2 : 0, full ? -1.07 : 1, '', (personnel ? '+ scoped()' : '+ globalAsActor()') + '|- execute()', '', 'writes')
    const model = personnel ? 'User' : 'Role'
    const repo = model + 'Repository', jpa = model + 'JpaRepository'
    const adapter = (full ? prefix : '') + 'Jpa' + model + 'RepositoryAdapter'
    const persist = personnel ? '+ save(User) : User' : '+ saveParents(ParentChange)'
    const lookup = full ? '+ findForInheritance()' : '+ find()|+ hierarchy()|+ select()'
    use(repo, 1, 0, '', (personnel ? '+ find()' : lookup) + '|' + persist, port, personnel ? 'users' : 'roles')
    add(adapter, 2, 0, '', persist)
    add(jpa, 2, 1, '', '+ findById()|+ saveAndFlush(' + model + 'Entity)', port)
    add(model + 'Entity', 2, -1, personnel ? userFields : roleFields, personnel ? userOps : roleOps)
    edges.push([adapter, repo, 'triangle'], [adapter, jpa, 'open', 'rows'], [adapter, model + 'Entity'])
    if (full) {
      if (!source('service.fullpower.domain.repository.RoleRepository').includes('extends RoleCatalog'))
        throw Error('角色仓储未扩展目录接口')
      add('RoleCatalog', 0, 1, '', personnel ? '+ select()|+ hierarchyFor()' : '+ select()|+ hierarchy()', port)
      edges.push(['RoleRepository', 'RoleCatalog', 'extends'], [model, 'RoleCatalog'])
    }
    if (personnel) {
      use('RoleRepository', 1, 1, '', '+ select()|+ hierarchyFor()', port, 'roles')
      use('UserRoleAssignment', -1, 0, '- editable : boolean', full
        ? '~ requireEditable()|~ canAssign()|~ canRemove()'
        : '+ requireEditable()|+ requireCurrentRoles()|+ replaceWith() : User', service)
      use('User', -1, 1, userFields, full ? '+ changeRoles() : User' : '~ replaceRoles() : User', root)
      add('AuthorizationFacts', -2, 0, '', '+ applicableRoles()|+ roleSources()', view)
      edges.push(['UserRoleAssignment', 'AuthorizationFacts', 'open', 'target'],
        ['AuthorizationFacts', 'User', 'open', 'user'])
      if (full) {
        edges.push(['User', 'UserRoleAssignment'])
      } else {
        add('RoleHierarchy', -2, 1, '', '+ withinPermissionSubset()', view)
        edges.push(['AuthorizationFacts', 'RoleHierarchy', 'open', 'hierarchy'], ['UserRoleAssignment', 'RoleHierarchy'])
        add('RoleAssignmentPolicy', -2, -1, '', '*+ canManage()|*+ canRemove()', 'Domain Policy')
        edges.push(['UserRoleAssignment', 'RoleAssignmentPolicy'], ['UserRoleAssignment', 'User'])
      }
    } else {
      use('Role', -1, 0, roleFields, full ? '+ inheritFrom()|+ parentChange()' : '+ applicable()', root)
      use('RoleHierarchy', -1, 1, '', full ? '~ reaches()|+ ancestors()' :
        '+ replaceParents() : ParentChange|- reachable()|+ ancestors()', view)
      add('RoleHierarchy.ParentChange', -2, 0, '- roleId : Long|- parentIds : Set<Long>', '', value)
      edges.push([full ? 'Role' : 'RoleHierarchy', 'RoleHierarchy.ParentChange'])
      if (full) {
        use('OrganizationRepository', 1, 1, '', '+ trustedRoot()', port, 'organizations')
        add('User', -2, 1, '- enabled : boolean', '+ canAdministerRoles()', root)
        edges.push(['Role', 'User'], ['Role', 'RoleHierarchy'])
      } else {
        edges.push(['RoleHierarchy', 'Role', 'open', 'roles'])
      }
    }
  } else {
    use('RoleJpaRepository', 1, 0, '', '+ findAllById()' + (personnel ? '' :
      '|+ findById()|+ saveAndFlush(RoleEntity)' + (pure ? '|+ parentLinks()' : '')), port, 'roles')
    if (personnel) {
      use('UserJpaRepository', 1, 1, '', '+ findById()|+ saveAndFlush(UserEntity)', port, 'users')
      use(prefix + 'PersonnelAuthority', -1, 0, '', '+ snapshot()|+ canManage()', '', 'authority')
      use('UserEntity', 0, 1, userFields, userOps)
      use('RoleEntity', -1, 1, roleFields, '+ isEnabled()')
      edges.push(['UserEntity', 'RoleEntity', 'open', 'roles', '0..*'])
      if (pure) {
        use('FunctionalMaintenanceGuard', 2, -1, '', '+ lock()|+ retainOne()', '', 'guard')
        add('FunctionalConstraintValidator', 2, 0, '', '+ validateCurrent()')
        edges.push(['FunctionalMaintenanceGuard', 'FunctionalConstraintValidator', 'open', 'constraints'])
        add('RoleAssignments', -2, 1, '', '*+ stale()|*+ difference()|*+ permitsDelegation()|*+ plan() : Plan')
        add('RoleAssignments.Plan', -2, 0, '- added : Set<Long>|- removed : Set<Long>|- status : Status', '', value)
        edges.push(['RoleAssignments', 'RoleAssignments.Plan'], [center, 'RoleAssignments'])
      }
    } else {
      use(prefix + 'GlobalManagementAccess', -1, 0, '', '+ writeAsActor()|+ require()', '', 'access')
      use('RoleEntity', 1, 1, roleFields, roleOps)
      use(prefix + 'RoleGraph', 0, 1, '', pure ? '*+ configured() : RoleInheritance' : '*+ reachable() : Set<RoleEntity>')
      if (pure) {
        use('RoleInheritance', -1, 1, '- edges : Map<Long, Set<Long>>', '+ wouldCycle()|+ configured()|- walk()', value)
        edges.push(['FunctionalRoleGraph', 'RoleInheritance'], ['FunctionalRoleGraph', 'RoleJpaRepository'])
      } else edges.push(['StructuredRoleGraph', 'RoleEntity'])
    }
  }
  const feature = personnel ? 'personnel' : 'role-hierarchy'
  const title = strategy + (personnel ? ' 人员授权类图' : ' 角色继承类图')
  await diagram('class-' + key + '-' + feature, width, 1220, title,
    center + '.' + method + '  /  实线标出持有的对象，虚线表示使用，空心三角指向实现的接口。', boxes, edges)
}

for (const strategy of strategies) {
  await classes(strategy, true)
  await classes(strategy, false)
}

// 每个服务显示一层直接依赖。底部展开负责决策的对象，右侧展开持久化或权限端口。
async function comparison(strategy, topic) {
  const prefix = javaName(strategy), key = strategy.toLowerCase()
  const { domain, full, pure } = features(strategy)
  const [title, folder, subject, contract, operation] = {
    permissions: ['角色选权', 'role', 'Role', 'RoleUseCase', 'replacePermissions'],
    onboarding: ['应用接入配置', 'onboarding', 'Onboarding', 'OnboardingUseCase', 'save'],
    constraints: ['授权约束', domain ? 'role' : 'constraint', 'Constraint', 'RoleConstraintUseCase', 'save'],
  }[topic]
  const cls = prefix + subject + 'Service'
  const pkg = 'service.' + key + (domain ? '.application.' : '.') + folder + '.'
  const java = source(pkg + cls)
  if (!java.includes('implements ' + contract) || !java.includes(' ' + operation + '(')) throw Error(cls)
  const boxes = [], edges = [[cls, contract, 'triangle']]
  function place(name, x, y, fields, methods, type = '', from, field, count) {
    boxes.push(node(name, 900 + x * 606, 595 + y * 350, fields, methods, type, 432))
    if (from) edges.push([from, name, 'open', field, count])
    if (from === cls && field && !java.includes(name + ' ' + field + ';')) throw Error(cls + '.' + field)
  }
  function member(name, x, y, field, methods, type = port) {
    place(name, x, y, '', methods, type, cls, field)
  }
  const method = '+' + operation + '()'
  place(contract, 0, -1, '', method, port)
  if (topic === 'permissions') {
    place(cls, 0, 0, '', method + '|- requireDefinition()|- role()')
    place('ReplaceRolePermissionsCommand', -1, -1, '- ids : List<Long>', '', '', cls)
    place('RolePermissionsResult', 1, -1, '- roleId : Long', '', '', cls)
    member(domain ? 'RoleRepository' : 'RoleJpaRepository', 1, 0, 'roles',
      domain ? '+ save(Role) : Role' : '+ saveAndFlush(RoleEntity)')
    member(domain ? 'PermissionRepository' : 'PermissionJpaRepository', -1, 0, 'permissions',
      domain ? '+ select() : Set<Permission>' : '+ findAllById()')
    const role = domain ? 'Role' : 'RoleEntity'
    place(role, 0, 1, roleFields, method + (domain ? ' : Role' : ''), domain ? root : '', cls)
    place(domain ? 'Permission' : 'PermissionEntity', 1, 1, '- enabled : boolean',
      domain ? '+ selectableIn()' : '+ isEnabled()', domain ? root : '', role, 'permissions', '0..*')
    if (pure) place('PermissionAssignments', -1, 1, '', '*+ registered()|*+ validReplacement()', '', cls)
    else if (domain) member(prefix + 'Write', -1, 1, 'writes', '+ globalAsActor()', '')
    else member('ManagedApplications', -1, 1, 'applications', '+ codes()')
  } else if (topic === 'onboarding') {
    const checks = full || pure ? '' : '|- grantsChanged()'
    place(cls, 0, 0, '', method + '|- publish()|- match()' + checks + (domain ? '' : '|- persist()') +
      (domain || pure ? '' : '|- problems()'))
    place('OnboardingPlan', -1, -1, '- baseFingerprint : String|- entryUrl : String|- loginPermissionCode : String', '', '', cls)
    place('OnboardingSnapshot', 1, -1, '', '', '', cls)
    member('ManagementAuthorization', 1, 0, 'authorization', '+ allows() : boolean')
    if (domain) {
      member('OnboardingRepository', -1, 0, 'repository', '+ find()|+ save(ApplicationOnboarding)')
      member(prefix + 'Write', -1, 1, 'writes', '+ globalAsActor()', '')
      place('ApplicationOnboarding', 0, 1, '', '+ configure()|+ problems()' + (full ? '|- changesGrants()' : ''), root, cls)
      place(full ? 'BooleanSupplier' : 'ApplicationOnboarding.Configuration', 1, 1,
        full ? '' : '- entryUrl : String', full ? '+ getAsBoolean()' : '', full ? port : value,
        'ApplicationOnboarding', full ? undefined : 'configuration')
    } else {
      member('ApplicationSystemJpaRepository', -1, 0, 'systems', '+ findById()')
      member('ApiResourceJpaRepository', -1, 1, 'apis', '+ findBySystemIdOrderByIdAsc()')
      member('PermissionJpaRepository', 0, 1, 'permissions', '+ save()')
      if (pure) place('OnboardingDecision', 1, 1, '', '*+ problems()|*+ changesGrants()', '', cls)
      else member('RoleJpaRepository', 1, 1, 'roles', '+ findById()')
    }
  } else {
    const validator = prefix + 'ConstraintValidator'
    const guard = prefix + 'MaintenanceGuard'
    const rule = domain ? 'ConstraintRule' : 'RoleConstraintEntity'
    const repo = domain ? 'ConstraintRuleRepository' : 'RoleConstraintJpaRepository'
    place(cls, 0, 0, '', method + '|- existing()')
    place('RoleConstraintUseCase.Definition', -1, -1, '- name : String|- type : String|- minimum : Integer|- maximum : Integer', '', '', cls)
    member(repo, 1, 0, 'rules', domain ? '+ membersExist()|+ save()|+ all()' : '+ save()|+ findAllByOrderByIdAsc()')
    place(rule, 1, -1, '- name : String|- type : String', domain ? '+ rejects()' +
      (full ? '|+ requireSatisfiedBy()' : '') : '+ replace()', domain ? root : '', cls)
    member(validator, 0, 1, 'validator', '~ validateDefinition()|+ validateCurrent()', '')
    place(guard, -1, 0, '', '+ retainOne()')
    edges.push([guard, validator, 'open', 'constraints'], [validator, repo, 'open', 'rules'])
    place(domain ? 'ConstraintMembershipGateway' : 'ConstraintRelationQueries', -1, 1, '',
      '+ roleParents()|+ userRoles()|+ rolePermissions()', domain ? port : '', validator, 'queries')
    if (domain) {
      place('ConstraintMemberships', 1, 1, '', '+ violation()', view, validator)
    } else if (pure) {
      place('ConstraintRules', 1, 1, '', '*+ firstViolation()', '', validator)
    } else {
      place('StructuredConstraintType', 1, 1, '', '+ permits()', port, validator, 'types', '0..*')
    }
  }
  await diagram('class-' + key + '-' + topic, 1800, 1190, strategy + ' ' + title + '类图',
    cls + '.' + operation + '  /  ' + (topic === 'constraints'
      ? '规则定义由服务校验。维护者保护组件在提交前再次调用校验器。'
      : '实线标注持有的对象，虚线表示使用，空心三角指向用例接口。'), boxes, edges)
}

for (const strategy of strategies) {
  for (const topic of ['permissions', 'onboarding', 'constraints']) await comparison(strategy, topic)
}
