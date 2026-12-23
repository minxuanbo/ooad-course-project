import { features, javaName, strategies } from './uml-svg.mjs'
import { sequence } from './uml-sequence.mjs'

const userNotes = {
  Structured: '服务分别判定新增和移除项。校验通过后，移除未保留项并对选中的角色逐一调用 assignRole。',
  DDD: '服务传入已选角色和继承图。委派对象校验差集，由 User 产生新的人员对象。仓储负责保存。',
  FullPower: '人员自行通过目录解析角色并读取继承关系。委派检查通过后，人员替换内部集合，服务保存同一实例。',
}

async function personnel(strategy) {
  const prefix = javaName(strategy)
  const { full, domain } = features(strategy)
  const participants = domain
    ? ['writes: ' + prefix + 'Write', 'assignment: UserRoleAssignment', 'person: User',
      full ? 'catalog: RoleCatalog' : 'roles: RoleRepository', 'users: UserRepository']
    : ['authority: ' + prefix + 'PersonnelAuthority', 'roles: RoleJpaRepository',
      'target: UserEntity', 'users: UserJpaRepository']
  const { call, fragment, exception, draw } = sequence(prefix + 'UserManagementService',
    'replaceRoles(header, id, command)', participants)
  const id = 'sequence-personnel-' + strategy.toLowerCase()
  await draw(id, '人员授权  /  比较旧版本检查、角色选择、差集处理与持久化。红色为旧版本冲突的替代路径。',
    userNotes[strategy], () => {
      if (domain) {
        call(1, 2, 'scoped(header, change)', () => {
          call(2, 1, 'apply(actor)', () => {
            call(1, 1, 'target(actor, organization, id)')
            call(1, 1, 'facts = operator(id)')
            if (full) {
              call(1, 4, 'changeRoles(change, assignment, roles)', () => {
                call(4, 3, 'requireEditable(this)')
                fragment('opt', 'expected != null 且原集合已变化', 0, 4, () => {
                  exception(4, 2, 'DomainRuleViolation')
                  exception(2, 0, 'BusinessException (409)')
                })
                call(4, 5, 'selected = select(selection)')
                call(4, 5, 'sources = hierarchyFor(selection)')
                fragment('loop', '逐个新增项，遇拒绝即停止', 3, 4, () => call(4, 3, 'canAssign(role, sources)'))
                fragment('loop', '逐个撤回项，遇拒绝即停止', 3, 4, () => call(4, 3, 'canRemove(role)'))
              })
              call(1, 6, 'saved = save(person)')
            } else {
              call(1, 3, 'requireEditable()')
              fragment('opt', 'expected != null', 0, 3, () => {
                call(1, 3, 'requireCurrentRoles(expected)', () => {
                  fragment('opt', '现有角色与预期不一致', 0, 3, () => {
                    exception(3, 2, 'DomainRuleViolation')
                    exception(2, 0, 'BusinessException (409)')
                  })
                })
              })
              call(1, 5, 'selected = select(selection)')
              call(1, 5, 'graph = hierarchyFor(selection)')
              call(1, 3, 'next = replaceWith(selected, ids, graph)', () => {
                call(3, 3, 'requireEditable()')
                fragment('loop', '逐个新增项，遇拒绝即停止', 3, 4, () => call(3, 3, 'canAssign(role, additions)'))
                fragment('loop', '逐个撤回项，遇拒绝即停止', 3, 4, () => call(3, 3, 'canRemove(role)'))
                call(3, 4, 'next = replaceRoles(selected)')
              })
              call(1, 6, 'saved = save(next)')
            }
          })
        })
        return
      }
      const target = participants.indexOf('target: UserEntity') + 2
      const users = participants.indexOf('users: UserJpaRepository') + 2
      call(1, 1, 'target = target(actor, id)')
      call(1, 2, 'operator = snapshot(actor)')
      call(1, 2, 'canManage(operator, target)')
      fragment('opt', 'expectedIds != null 且原集合已变化', 0, 2,
        () => exception(1, 0, 'BusinessException (409)'))
      call(1, 3, 'selected = findAllById(wanted)')
      fragment('loop', '通过启用与适用检查的新增项，以及待撤回项', 1, 3,
        () => call(1, 1, 'canRemove(role, operator, …)'))
      fragment('loop', '未保留的原角色', 1, target,
        () => call(1, target, 'removeRole(role)'))
      fragment('loop', '全部选中项', 1, target,
        () => call(1, target, 'assignRole(role)'))
      call(1, users, 'saveAndFlush(target)')
    })
}

const graphNotes = {
  Structured: '逐个从候选父实体向上遍历。可达集合包含子角色时立即拒绝，未执行实体替换。',
  DDD: '图快照基于已装配的角色和父边判断可达性。成功时产出 ParentChange，仓储按变更值保存。',
  FullPower: '子角色先核实操作者和可信根，再主动取候选与全图。通过后才修改内部父编号，并输出 ParentChange。',
}

async function inheritance(strategy) {
  const prefix = javaName(strategy)
  const { full, domain } = features(strategy)
  const participants = domain
    ? ['writes: ' + prefix + 'Write', 'roles: RoleRepository',
      ...(full ? ['org: OrganizationRepository', 'child: Role'] : []), 'graph: RoleHierarchy']
    : ['access: ' + prefix + 'GlobalManagementAccess', 'roles: RoleJpaRepository',
      ': ' + prefix + 'RoleGraph', 'child: RoleEntity']
  const { call, fragment, exception, draw } = sequence(prefix + 'RoleHierarchyService',
    'replaceParents(header, id, ids)', participants)
  const conflict = from => fragment('opt', '可达集合包含子角色', 0, from, () => {
    if (domain) exception(from, 2, 'DomainRuleViolation')
    exception(domain ? 2 : from, 0, 'BusinessException (409)')
  })
  await draw('sequence-role-hierarchy-write-' + strategy.toLowerCase(),
    '角色继承  /  比较候选加载、环路检查与写回。红色路径拒绝请求，后续写入只发生在成功路径。',
    graphNotes[strategy], () => {
      call(1, 2, domain ? 'globalAsActor(header, change)' : 'writeAsActor(header, change)', () => {
        call(2, 1, 'apply(actor)', () => {
          call(1, 1, full ? 'requireAdministrator(operator)' : 'requireAdministrator(actor)')
          if (full) {
            call(1, 3, 'child = findForInheritance(key)')
            call(1, 4, 'root = trustedRoot()')
            call(1, 5, 'inheritFrom(operator, root, ids, roles)', () => {
              call(5, 5, 'requireLoadedParents()')
              call(5, 3, 'candidates = select(selection)')
              call(5, 3, 'graph = hierarchy()')
              fragment('loop', '逐个候选父角色，命中即停止', 5, 6, () => call(5, 6, 'reaches(parent, id)'))
              conflict(5)
            })
            call(1, 5, 'change = parentChange()')
          } else {
            call(1, 1, 'child = role(id)', () => {
              call(1, 3, domain ? 'found = find(key)' : 'found = findById(id)')
            })
            if (domain) {
              call(1, 3, 'graph = hierarchy()')
              call(1, 3, 'parents = select(selection)')
              call(1, 4, 'change = replaceParents(child, ids, parents)', () => {
                fragment('loop', '逐个候选父角色', 0, 4, () => {
                  call(4, 4, 'reachable(parent, all)')
                  conflict(4)
                })
              })
            } else {
              call(1, 3, 'selected = findAllById(ids)')
              fragment('loop', '逐个候选父角色', 0, 4, () => {
                call(1, 4, 'nodes = reachable(parent, all)')
                conflict(1)
              })
              call(1, 5, 'replaceParents(selected)')
              call(1, 3, 'saved = saveAndFlush(child)')
              return
            }
          }
          call(1, 3, 'saveParents(change)')
          call(1, 3, 'updated = hierarchy()')
        })
      })
    })
}

// 选权只展开候选合法性、对象身份与保存。共同写保护见第 7 章。
async function permissionSelection(strategy) {
  const prefix = javaName(strategy), { full, domain } = features(strategy)
  const participants = domain
    ? ['writes: ' + prefix + 'Write', 'permissions: PermissionRepository', 'role: Role',
      'item: Permission', full ? ': Set' : 'next: Role', 'roles: RoleRepository']
    : ['permissions: PermissionJpaRepository', 'item: PermissionEntity',
      'role: RoleEntity', 'roles: RoleJpaRepository']
  const { call, fragment, exception, draw } = sequence(prefix + 'RoleService',
    'replacePermissions(h, id, cmd)', participants)
  const notes = {
    Structured: '服务检查现有权限的应用归属和候选权限状态。校验通过后直接替换托管实体的权限集合。',
    DDD: '校验通过后构造新角色，原角色的权限集合保持不变。应用服务把返回的新对象传给仓储。',
    FullPower: '角色复制传入集合并替换自身的 permissions 字段，返回 this。服务将同一角色实例交给仓储。',
  }
  await draw('sequence-permissions-' + strategy.toLowerCase(), '角色选权  /  对照校验位置，以及仓储最终收到的对象。',
    notes[strategy], () => {
      if (domain) {
        call(1, 2, 'globalAsActor(header, change)', () => call(2, 1, 'apply(actor)', () => {
          call(1, 3, 'items = select(requested)')
          call(1, 4, (full ? 'same' : 'next') + ' = replacePermissions(items, requested, apps)', () => {
            fragment('loop', '候选完整，逐项核实可选性', 4, 5, () => call(4, 5, 'selectableIn(systems)'))
            fragment('opt', '存在不可选的候选权限', 0, 4, () => {
              exception(4, 2, 'DomainRuleViolation')
              exception(2, 0, 'BusinessException (400)')
            })
            if (full) call(4, 6, 'permissions = copyOf(items)')
            else call(4, 6, '«create» Role(…, items, …)')
          })
          call(1, 7, full ? 'saved = save(same)' : 'saved = save(next)')
        }))
      } else {
        call(1, 4, 'existing = getPermissions()')
        fragment('opt', '已有权限所属应用未登记', 0, 1, () => exception(1, 0, 'BusinessException (400)'))
        call(1, 2, 'selected = findAllById(ids)')
        fragment('loop', '数量匹配后逐项检查', 1, 3, () => {
          call(1, 3, 'enabled = isEnabled()')
          fragment('opt', 'enabled', 1, 3, () => call(1, 3, 'system = getSystem()'))
        })
        fragment('opt', '候选不合法', 0, 1, () => exception(1, 0, 'BusinessException (400)'))
        call(1, 4, 'replacePermissions(selected)')
        call(1, 5, 'saveAndFlush(role)')
      }
    })
}

for (const strategy of strategies) {
  await personnel(strategy)
  await inheritance(strategy)
  await permissionSelection(strategy)
}
