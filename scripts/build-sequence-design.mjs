import { features, javaName, measure, path, rect, save, strategies, text } from './uml-svg.mjs'

const red = '#c12a35'
const half = 7
const gap = 86
const caller = 'obj: 调用者'

// 回调和嵌套调用共用执行栈。短条的顶边就是同步消息的终点。
function sequence(service, signature, participants) {
  const names = [caller, 'service: ' + service, ...participants]
  let width = 0, y = 218, number = 0, headers = '', frames = '', bars = '', arrows = ''
  const centers = names.map((s, i) => {
    const meta = s.startsWith(': ')
    const w = Math.max(i ? 296 : 224, Math.ceil(measure(s) * 17) + 42)
    const x = width + w / 2 + 22
    width += w + 44
    headers += rect(x - w / 2, 108, w, 70, 'white', '#485465', 3)
    if (meta) headers += text(x, 133, '«MetaClass»', 15, 'middle')
    headers += text(x, meta ? 160 : 150, s, 17, 'middle', '#13233b', 700, w - 20)
    return x
  })
  // 最右侧对象也可能自调用，预留回折和消息标签的位置。
  width += 128
  let depth = 0
  const active = names.map(() => [])
  function current(i) {
    const bar = active[i].at(-1)
    if (!bar) throw Error('没有激活的执行条 ' + names[i])
    return bar.x
  }
  function open(i) {
    const x = centers[i] + active[i].length * half
    active[i].push({ x, y })
    return x
  }
  function close(i, bottom) {
    const bar = active[i].pop()
    if (bottom <= bar.y) throw Error('无效执行区间')
    // 先关闭的内层执行条在视觉上覆盖父条的一半。
    bars = rect(bar.x - half, bar.y, 2 * half, bottom - bar.y) + bars
  }
  function labelBetween(a, b, message, color, size) {
    // 让标签避开穿越中的执行条，优先利用接收方一侧的空隙。
    const lo = Math.min(a, b), hi = Math.max(a, b)
    const stops = [lo, ...active.flat().map(bar => bar.x).filter(x => x > lo && x < hi), hi]
      .sort((u, v) => u - v)
    const gaps = stops.slice(1).map((end, i) => ({ start: stops[i], end, width: end - stops[i] }))
    const slot = gaps.sort((u, v) => v.width - u.width)[0]
    return text((slot.start + slot.end) / 2, y - 12, message, size, 'middle', color, 400, slot.width - 34)
  }
  function call(from, to, label, nested) {
    const a = current(from), self = from === to
    if (self) y += 36
    const b = open(to)
    const sign = b > a ? 1 : -1
    const message = ++number + '. ' + label
    const start = a + half * sign
    if (self) {
      arrows += path([[start, y - 36], [start + 100, y - 36], [start + 100, y], [b + half, y]], 'filled')
      arrows += text(start + 12, y - 48, message, 16)
    } else {
      arrows += path([[start, y], [b - sign * half, y]], 'filled')
      arrows += labelBetween(a, b, message, '#26405d', 17)
    }
    y += gap
    if (nested) nested()
    close(to, y - (nested ? 22 : 44))
    if (nested) y += 14
  }
  function exception(from, to, name) {
    const a = current(from), b = current(to)
    arrows += path([[a - half, y], [b + half, y]], 'exception', true, red) +
      labelBetween(a, b, '«exception» ' + name, red, 16)
    y += gap
  }
  function fragment(kind, guard, first, last, body) {
    const left = centers[first] - 110 + 14 * depth, right = Math.min(width - 22, centers[last] + 272) - depth * 24
    const top = y - 32
    y += 56
    depth++
    body()
    depth--
    const bottom = y - 12
    frames += rect(left, top, right - left, bottom - top, 'none', '#828d9c') +
      path([[left, top + 36], [left + 44, top + 36], [left + 62, top + 20], [left + 62, top]]) +
      text(left + 10, top + 24, kind, 16, 'start', '#172235', 700) +
      text(centers[first] + 35, top + 25, '[' + guard + ']', 16, 'start', '#344d6b')
    y += 44
  }
  async function draw(id, summary, note, action) {
    open(0)
    call(0, 1, signature, action)
    close(0, y)
    const lifelines = centers.map(x => path([[x, 178], [x, y + 16]], '', true, '#b9c5d3')).join('')
    const caption = rect(42, y + 40, width - 84, 90, 'white', '#b2bfce', 7) +
      text(64, y + 73, '设计差异', 18, 'start', '#152033', 700) + text(64, y + 108, note)
    await save(id, width, y + 160, service + '.' + signature.split('(')[0] + ' Sequence Diagram',
      summary, headers + lifelines + frames + bars + arrows + caption)
  }
  return { draw, call, exception, fragment }
}

const userNotes = {
  Structured: '服务分别判定新增和移除项。校验通过后，移除未保留项并对选中的角色逐一调用 assignRole。',
  DDD: '服务传入已选角色和继承图。委派对象校验差集，由 User 产生新的人员对象。仓储负责保存。',
  Functional: '外壳为新增与撤回准备资格快照。纯函数返回计划，外壳只对计划中的角色执行增删。',
  FullPower: '人员自行通过目录解析角色并读取继承关系。委派检查通过后，人员替换内部集合，服务保存同一实例。',
}

async function personnel(strategy) {
  const prefix = javaName(strategy)
  const { full, domain, pure } = features(strategy)
  const participants = domain
    ? ['writes: ' + prefix + 'Write', 'assignment: UserRoleAssignment', 'person: User',
      full ? 'catalog: RoleCatalog' : 'roles: RoleRepository', 'users: UserRepository']
    : ['authority: ' + prefix + 'PersonnelAuthority', 'roles: RoleJpaRepository',
      ...(pure ? [': RoleAssignments'] : []), 'target: UserEntity', 'users: UserJpaRepository']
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
      if (pure) call(1, 4, 'stale = stale(existingIds, expected)')
      fragment('opt', pure ? 'stale' : 'expectedIds != null 且原集合已变化', 0, 2,
        () => exception(1, 0, 'BusinessException (409)'))
      call(1, 3, 'selected = findAllById(wanted)')
      if (pure) {
        call(1, 4, 'changed = difference(existingIds, wanted)')
        fragment('loop', '需核实授撤资格的角色', 1, 4, () => {
          call(1, 1, 'canChange(role, delegation, ownIds, systems)', () => {
            call(1, 4, 'permitsDelegation(delegation, level, custom, scope)')
          })
        })
        call(1, 4, 'plan = plan(existingIds, wanted, eligibility)')
        fragment('opt', 'plan.status() != ACCEPTED', 0, 2, () => exception(1, 0, 'BusinessException (403)'))
      } else {
        fragment('loop', '通过启用与适用检查的新增项，以及待撤回项', 1, 3,
          () => call(1, 1, 'canRemove(role, operator, …)'))
      }
      fragment('loop', pure ? 'plan.removed() 中的角色' : '未保留的原角色', 1, target,
        () => call(1, target, 'removeRole(role)'))
      fragment('loop', pure ? 'plan.added() 中的角色' : '全部选中项', 1, target,
        () => call(1, target, 'assignRole(role)'))
      call(1, users, 'saveAndFlush(target)')
    })
}

const graphNotes = {
  Structured: '逐个从候选父实体向上遍历。可达集合包含子角色时立即拒绝，未执行实体替换。',
  DDD: '图快照基于已装配的角色和父边判断可达性。成功时产出 ParentChange，仓储按变更值保存。',
  Functional: '外壳把父边投影转成编号图。纯函数对所有候选父编号求闭包，服务把布尔结果转为冲突或写入。',
  FullPower: '子角色先核实操作者和可信根，再主动取候选与全图。通过后才修改内部父编号，并输出 ParentChange。',
}

async function inheritance(strategy) {
  const prefix = javaName(strategy)
  const { full, domain, pure } = features(strategy)
  const participants = domain
    ? ['writes: ' + prefix + 'Write', 'roles: RoleRepository',
      ...(full ? ['org: OrganizationRepository', 'child: Role'] : []), 'graph: RoleHierarchy']
    : ['access: ' + prefix + 'GlobalManagementAccess', 'roles: RoleJpaRepository',
      ': ' + prefix + 'RoleGraph', ...(pure ? ['graph: RoleInheritance'] : []), 'child: RoleEntity']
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
              if (pure) {
                call(1, 4, 'graph = configured(roles)', () => call(4, 3, 'links = parentLinks()'))
                call(1, 5, 'cycle = wouldCycle(id, proposedParents)', () => call(5, 5, 'configured(proposedParents)'))
                conflict(1)
              } else {
                fragment('loop', '逐个候选父角色', 0, 4, () => {
                  call(1, 4, 'nodes = reachable(parent, all)')
                  conflict(1)
                })
              }
              call(1, pure ? 6 : 5, 'replaceParents(selected)')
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

for (const strategy of strategies) {
  await personnel(strategy)
  await inheritance(strategy)
}

// 选权只展开候选合法性、对象身份与保存。共同写保护见第 7 章。
async function permissionSelection(strategy) {
  const prefix = javaName(strategy), { full, domain, pure } = features(strategy)
  const participants = domain
    ? ['writes: ' + prefix + 'Write', 'permissions: PermissionRepository', 'role: Role',
      'item: Permission', full ? ': Set' : 'next: Role', 'roles: RoleRepository']
    : ['permissions: PermissionJpaRepository', pure ? ': PermissionAssignments' : 'item: PermissionEntity',
      'role: RoleEntity', 'roles: RoleJpaRepository']
  const { call, fragment, exception, draw } = sequence(prefix + 'RoleService',
    'replacePermissions(h, id, cmd)', participants)
  const notes = {
    Structured: '服务检查现有权限的应用归属和候选权限状态。校验通过后直接替换托管实体的权限集合。',
    Functional: '外壳将实体转为权限事实。两个纯函数分别检查已有应用和完整候选，写入只发生在外壳。',
    DDD: '校验通过后构造新角色，原角色的权限集合保持不变。应用服务把返回的新对象传给仓储。',
    FullPower: '角色复制传入集合并替换自身的 permissions 字段，返回 this。服务将同一角色实例交给仓储。',
  }
  await draw('sequence-permissions-' + strategy.toLowerCase(), '角色选权  /  对照校验位置，以及仓储最终收到的对象。',
    notes[strategy], () => {
      if (domain) {
        call(1, 2, 'globalAsActor(header, change)', () => call(2, 1, 'apply(actor)', () => {
          call(1, 3, 'items = select(ids)')
          call(1, 4, (full ? 'same' : 'next') + ' = replacePermissions(items, ids, apps)', () => {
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
        if (pure) call(1, 3, 'ok = registered(existing, systems)')
        else call(1, 4, 'existing = getPermissions()')
        call(1, 2, 'selected = findAllById(ids)')
        if (pure) call(1, 3, 'ok = validReplacement(size, facts, systems)')
        else fragment('loop', '数量匹配后逐项检查', 1, 3, () => {
          call(1, 3, 'enabled = isEnabled()')
          fragment('opt', 'enabled', 1, 3, () => call(1, 3, 'system = getSystem()'))
        })
        fragment('opt', '候选不合法', 0, 1, () => exception(1, 0, 'BusinessException (400)'))
        call(1, 4, 'replacePermissions(selected)')
        call(1, 5, 'saveAndFlush(role)')
      }
    })
}

// 固定为有效配置，仅展示授权集合变化引出的二次鉴权。
async function onboarding(strategy) {
  const prefix = javaName(strategy), { full, domain, pure } = features(strategy)
  const participants = domain
    ? ['writes: ' + prefix + 'Write', 'current: ApplicationOnboarding',
      ...(full ? ['check: BooleanSupplier'] : []), 'authorization: ManagementAuthorization', 'repository: OnboardingRepository']
    : ['systems: ApplicationSystemJpaRepository', ...(pure ? [': OnboardingDecision'] : []),
      'authorization: ManagementAuthorization', 'permissions: PermissionJpaRepository']
  const { call, fragment, exception, draw } = sequence(prefix + 'OnboardingService',
    'save(header, id, plan, activate)', participants)
  const notes = {
    Structured: '服务自己判断配置问题与授予变化，只有确实改变授权时才检查角色选权权限。persist 按应用写回配置。',
    Functional: '纯函数报告问题与授予变化，不直接发起鉴权或保存。外壳根据结果决定是否检查权限。',
    DDD: '应用服务比较旧配置与新请求。即使 configure 已生成新对象，未通过附加授权也不会保存。',
    FullPower: '接入聚合发现授予变化才调用传入的授权函数。拒绝时尚未替换内部配置，写保护组件负责错误翻译。',
  }
  await draw('sequence-onboarding-' + strategy.toLowerCase(),
    '应用接入配置  /  选择指纹一致、配置有效的请求，聚焦角色授权变更。', notes[strategy], () => {
      if (domain) {
        call(1, 2, 'globalAsActor(header, change)', () => call(2, 1, 'apply(actor)', () => {
          call(1, 1, 'current = select(id)')
          if (full) {
            call(1, 3, 'configure(desired, activate, check)', () => {
              call(3, 3, 'errors = problems(desired, activate)')
              call(3, 3, 'changed = changesGrants(desired)')
              fragment('opt', 'changed', 0, 5, () => {
                call(3, 4, 'allowed = getAsBoolean()', () => call(4, 5, 'allows(actorId, method, route)'))
                fragment('opt', '!allowed', 0, 3, () => {
                  exception(3, 2, 'DomainRuleViolation')
                  exception(2, 0, 'BusinessException (403)')
                })
              })
            })
            call(1, 6, 'save(current)')
          } else {
            call(1, 3, 'updated = configure(desired, activate)', () => call(3, 3, 'errors = problems(desired, activate)'))
            call(1, 1, 'changed = grantsChanged(before, desired)')
            fragment('opt', 'changed', 0, 4, () => {
              call(1, 4, 'allowed = allows(actorId, method, route)')
              fragment('opt', '!allowed', 0, 1, () => exception(1, 0, 'BusinessException (403)'))
            })
            call(1, 5, 'save(updated)')
          }
        }))
      } else {
        const auth = pure ? 4 : 3
        call(1, 1, 'system = select(id)', () => call(1, 2, 'row = findById(id)'))
        call(1, 1, 'before = current(system)')
        if (pure) {
          call(1, 3, 'errors = problems(plan, desired, roles, activate)')
          call(1, 3, 'changed = changesGrants(oldGrants, newGrants)')
        } else {
          call(1, 1, 'errors = problems(before, desired, activate)')
          call(1, 1, 'changed = grantsChanged(plan, desired)')
        }
        fragment('opt', 'changed', 0, auth, () => {
          call(1, auth, 'allowed = allows(actorId, method, route)')
          fragment('opt', '!allowed', 0, 1, () => exception(1, 0, 'BusinessException (403)'))
        })
        call(1, 1, 'persist(system, desired, activate)', () => {
          fragment('loop', '待保存权限节点，节选', 1, auth + 1, () => call(1, auth + 1, 'save(row)'))
          call(1, 2, 'saveAndFlush(system)')
        })
      }
    })
}

// 初次写入与替换共用 retainOne 内的校验片段。此处调用者是同策略的维护保护组件。
async function constraints(strategy) {
  const prefix = javaName(strategy), { full, domain, pure } = features(strategy)
  const validator = prefix + 'ConstraintValidator'
  const participants = domain
    ? ['rules: ConstraintRuleRepository', 'queries: ConstraintMembershipGateway', 'rule: ConstraintRule',
      'facts: ConstraintMemberships']
    : ['rules: RoleConstraintJpaRepository', 'queries: ConstraintRelationQueries',
      ...(pure ? [': ConstraintRules', ': FunctionalConstraintValidator'] : ['type: StructuredConstraintType'])]
  const { call, fragment, exception, draw } = sequence(validator, 'validateCurrent()', participants)
  const notes = {
    Structured: '校验器按关系惰性装载配置，逐规则、逐主体判断。发现首个冲突立即抛出业务异常。',
    Functional: '核心只返回首个冲突值。外壳将该值交给静态 reject 方法，抛出业务异常并回滚。',
    DDD: '成员快照返回第一个违规主体的编号，由校验器将编号和规则名称转换为业务异常。',
    FullPower: '规则向快照询问违规主体并主动抛出领域异常。校验器捕获后翻译为 HTTP 409 对应的业务异常。',
  }
  await draw('sequence-constraints-' + strategy.toLowerCase(),
    '授权约束  /  ' + prefix + 'MaintenanceGuard.retainOne 调用下列片段。以已有员工与角色约束为例。', notes[strategy], () => {
      call(1, 2, domain ? 'configured = all()' : 'rows = findAllByOrderByIdAsc()')
      if (!domain) call(1, 3, 'parents = roleParents()')
      if (domain || pure) {
        call(1, 3, 'members = userRoles()')
        if (domain) call(1, 3, 'parents = roleParents()')
      }
      if (pure) {
        call(1, 4, 'conflict = firstViolation(checks, graph, users, roles)')
        fragment('opt', '存在冲突', 0, 5, () => call(1, 5, 'reject(violation)', () => exception(5, 0, 'BusinessException (409)')))
        return
      }
      fragment('loop', '逐条规则，首个冲突终止', 0, domain ? 5 : 4, () => {
        if (full) {
          call(1, 4, 'requireSatisfiedBy(facts, type)', () => {
            call(4, 5, 'id = violation(this, type)')
            fragment('opt', '存在违规主体', 0, 4, () => {
              exception(4, 1, 'DomainRuleViolation')
              exception(1, 0, 'BusinessException (409)')
            })
          })
        } else if (domain) {
          call(1, 5, 'id = violation(rule, type)', () => {
            fragment('loop', '逐个主体，首个违规即停止', 4, 5, () => call(5, 4, 'rejects(type, members)'))
          })
          fragment('opt', '存在违规主体', 0, 1, () => exception(1, 0, 'BusinessException (409)'))
        } else {
          fragment('opt', '首次遇到该关系', 1, 3, () => call(1, 3, 'members = userRoles()'))
          fragment('loop', '逐个主体', 0, 4, () => {
            call(1, 4, 'ok = permits(rule, members)')
            fragment('opt', '!ok', 0, 1, () => exception(1, 0, 'BusinessException (409)'))
          })
        }
      })
    })
}

for (const strategy of strategies) {
  await permissionSelection(strategy)
  await onboarding(strategy)
  await constraints(strategy)
}
