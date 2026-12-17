import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { assertGeometry, box, edge, output, svg, text } from './uml-svg.mjs'

const directory = resolve('docs/design')
const base = 'backend/src/main/java/com/municipal/rbaccore/service/'
function verify(file, names) {
  const source = readFileSync(base + file + '.java', 'utf8')
  for (const name of names) {
    if (!source.includes(name)) throw Error(file + ' 缺少 ' + name)
  }
}

// 以人员授权为切面，画跨聚合引用，不把共享角色画成人员的组成部分。
function model(id, x, y, type, title, fields, methods) {
  return { id, x, y, w: 380, h: 180, title: '«' + type + '» ' + title,
    fields, methods, center: id === 'user' }
}
function association(from, to, points, name, count) {
  const [x, y] = points.at(-1)
  const [a, b] = points.at(-2)
  const vertical = a === x
  const offset = Math.sign(b - y) * 31 + 5
  const anchor = a < x ? 'end' : 'start'
  const labelX = x + Math.sign(a - x) * 22
  return {
    from, to, kind: 'association', points,
    role: vertical ? [x - 12, y + offset, name, 16, 'end'] : [labelX, y - 10, name, 16, anchor],
    count: vertical ? text(x + 12, y + offset, count, 16) : text(labelX, y + 23, count, 16, anchor),
  }
}
async function draw(name, title, boxes, edges) {
  assertGeometry(boxes, edges)
  const body = edges.map(e => edge(e) + (e.count ?? '')).join('') + boxes.map(box).join('')
  await output(directory, name, svg(1580, 920, title,
    '实线标注引用名和目标端数量，虚线表示方法依赖。仅列本用例涉及的成员。', body))
}
for (const kind of ['ddd', 'fullpower']) {
  const full = kind === 'fullpower'
  const prefix = full ? 'FullPower' : 'DDD'
  const path = kind + '/domain/model/'
  const boxes = [
    model('policy', 30, 108, 'Domain Policy', 'UserRoleAssignment', ['- editable: boolean'],
      full ? ['~ requireEditable(user): void', '~ canAssign(role, additions): boolean']
        : ['+ requireEditable(): void', '+ replaceWith(selected, ids, additions): User']),
    model('facts', 600, 108, 'Read Model', 'AuthorizationFacts', [],
      ['+ applicableRoles(): Stream<Role>']),
    model('graph', 1170, 108, 'Value Object', 'RoleHierarchy', [],
      ['+ withinPermissionSubset(role, ids, systems): boolean']),
    model('department', 30, 406, 'Aggregate Root', 'Department', ['- id: Long', '- deleted: boolean'], []),
    model('user', 600, 406, 'Aggregate Root', 'User', ['- id: Long'],
      ['+ level(): int', full ? '+ changeRoles(change, delegation, catalog): User' : '~ replaceRoles(selected): User']),
    model('role', 1170, 406, 'Aggregate Root', 'Role', ['- enabled: boolean'],
      ['+ applicable(departmentId, ancestors): boolean',
        ...(full ? ['+ permitsDelegation(delegation, hierarchy): boolean'] : [])]),
    model('api', 30, 704, 'Aggregate Root', 'ApiResource', ['- enabled: boolean'],
      ['+ changeAvailability(value): ApiResource']),
    model('system', 600, 704, 'Aggregate Root', 'ApplicationSystem', ['- code: String'], ['+ connected(): boolean']),
    model('permission', 1170, 704, 'Aggregate Root', 'Permission', ['- enabled: boolean'],
      ['+ replaceApis(selected, requested): Permission']),
  ]
  for (const item of boxes) {
    verify(path + item.title.split(' ').at(-1), item.methods.map(m => m.slice(2, m.indexOf('(') + 1)))
  }
  const edges = [
    association('policy', 'facts', [[410, 200], [600, 200]], 'target', '1'),
    association('facts', 'graph', [[980, 200], [1170, 200]], 'hierarchy', '1'),
    association('facts', 'user', [[790, 288], [790, 406]], 'user', '1'),
    association('graph', 'role', [[1360, 288], [1360, 406]], 'roles', '0..*'),
    association('user', 'role', [[980, 485], [1170, 485]], 'roles', '0..*'),
    association('user', 'department', [[600, 485], [410, 485]], 'department', '1'),
    association('role', 'permission', [[1360, 586], [1360, 704]], 'permissions', '0..*'),
    association('permission', 'system', [[1170, 800], [980, 800]], 'system', '1'),
    association('api', 'system', [[410, 800], [600, 800]], 'system', '1'),
    association('permission', 'api', [[1190, 704], [1190, 650], [340, 650], [340, 704]], 'apis', '0..*'),
    { from: full ? 'user' : 'policy', to: full ? 'policy' : 'user', kind: 'dependency',
      points: full ? [[635, 406], [635, 342], [360, 342], [360, 288]]
        : [[360, 288], [360, 342], [635, 342], [635, 406]] },
  ]
  await draw('domain-' + kind, prefix + ' · 人员授权的聚合与协作', boxes, edges)
}

for (const full of [true, false]) {
  const kind = full ? 'fullpower' : 'functional'
  const prefix = full ? 'FullPower' : 'Functional'
  const service = prefix + 'UserManagementService'
  const source = kind + (full ? '/application' : '') + '/user/' + service
  verify(source, ['replaceRoles(', ...(full ? ['person.changeRoles(', 'users.save(']
    : ['RoleAssignments.plan(', 'users.saveAndFlush('])])
  if (full) verify('fullpower/domain/model/User', ['catalog.select(', 'catalog.hierarchyFor('])
  else verify('functional/core/RoleAssignments', ['stale(', 'difference(', 'plan('])
  const boxes = [
    { id: 'port', x: 600, y: 110, w: 380, h: 160, title: '«interface» UserManagementUseCase',
      methods: ['+ replaceRoles(header, id, command)'] },
    { id: 'service', x: 552, y: 360, w: 476, h: 180, center: true, title: service,
      methods: ['+ replaceRoles(header, id, command)'] },
    { id: 'users', x: 30, y: 360, w: 340, h: 180,
      title: '«interface» ' + (full ? 'UserRepository' : 'UserJpaRepository'),
      methods: [full ? '+ save(user): User' : '+ saveAndFlush(entity)'] },
    { id: 'roles', x: 1210, y: 360, w: 340, h: 180,
      title: '«interface» ' + (full ? 'RoleRepository' : 'RoleJpaRepository'),
      methods: full ? ['+ select(selection)', '+ hierarchyFor(selection)'] : ['+ findAllById(ids)'] },
    { id: 'decision', x: 552, y: 687, w: 476, h: 180, title: full ? 'User' : 'RoleAssignments',
      methods: full ? ['+ changeRoles(change, delegation, catalog): User']
        : ['+ stale(current, expected): boolean {static}', '+ plan(current, wanted, eligibility): Plan {static}'] },
  ]
  const edges = [
    { from: 'service', to: 'port', kind: 'realization', points: [[790, 360], [790, 270]] },
    association('service', 'users', [[552, 455], [370, 455]], 'users', '1'),
    association('service', 'roles', [[1028, 455], [1210, 455]], 'roles', '1'),
    { from: 'service', to: 'decision', kind: 'dependency', points: [[790, 540], [790, 687]] },
  ]
  if (full) {
    boxes.push({ id: 'catalog', x: 1210, y: 687, w: 340, h: 180, title: '«interface» RoleCatalog',
      methods: ['+ select(selection)', '+ hierarchyFor(selection)'] })
    edges.push({ from: 'decision', to: 'catalog', kind: 'dependency', points: [[1028, 770], [1210, 770]] },
      { from: 'roles', to: 'catalog', kind: 'generalization', points: [[1380, 540], [1380, 687]] })
  }
  await draw('class-' + kind + '-personnel', prefix + ' · 人员角色替换', boxes, edges)

  // 只绘制成功分支的差异，时间区间由每次调用各自声明。
  const heads = ['obj: 调用者', 'service: ' + service, full ? 'person: User' : ': RoleAssignments',
    full ? 'roles: RoleRepository' : 'roles: RoleJpaRepository',
    full ? 'users: UserRepository' : 'users: UserJpaRepository']
  const positions = [125, 467, 880, 1250, 1620]
  const calls = full ? [
    [0, 1, 235, 770, 'replaceRoles(header, id, command)'],
    [1, 2, 318, 617, 'changeRoles(change, delegation, roles)'],
    [2, 3, 404, 460, 'selected = select(selection)'],
    [2, 3, 516, 566, 'sources = hierarchyFor(selection)'],
    [1, 4, 690, 735, 'saved = save(person)'],
  ] : [
    [0, 1, 235, 770, 'replaceRoles(header, id, command)'],
    [1, 2, 311, 350, 'stale(existingIds, expected)'],
    [1, 3, 400, 438, 'selected = findAllById(wanted)'],
    [1, 2, 491, 530, 'changed = difference(existingIds, wanted)'],
    [1, 2, 589, 625, 'plan = plan(existingIds, wanted, eligibility)'],
    [1, 4, 690, 735, 'saveAndFlush(target)'],
  ]
  const receivers = [null, source, full ? 'fullpower/domain/model/User' : 'functional/core/RoleAssignments',
    full ? 'fullpower/domain/repository/RoleRepository' : '../infrastructure/persistence/repository/RoleJpaRepository',
    full ? 'fullpower/domain/repository/UserRepository' : '../infrastructure/persistence/repository/UserJpaRepository']
  const widths = [196, 438, 280, 320, 320]
  for (const [from, to, , , label] of calls) {
    const method = label.match(/(?:^|= )(\w+)\(/)?.[1]
    const receiver = receivers[to]
    if (!method || !receiver.endsWith('/' + heads[to].split(': ')[1])) throw Error(label)
    if (from) verify(receivers[from], [method + '('])
    const java = readFileSync(base + receiver + '.java', 'utf8')
    if (java.includes('extends JpaRepository<') &&
        ['findAllById', 'saveAndFlush'].includes(method)) continue
    const owner = java.includes('extends RoleCatalog') ? 'fullpower/domain/collaboration/RoleCatalog' : receiver
    const declaration = readFileSync(base + owner + '.java', 'utf8').split(/\r?\n/)
      .find(line => line.startsWith('  ') && !line.startsWith('   ') && line.includes(' ' + method + '('))
    if (!declaration || declaration.includes(' static ') !== heads[to].startsWith(': ')) throw Error(label)
  }
  const bars = [[0, 194, 799]]
  const lifelines = heads.map((head, i) => {
    const x = positions[i]
    const w = widths[i]
    if (i && x - w / 2 <= positions[i - 1] + widths[i - 1] / 2) throw Error(head)
    const meta = head.startsWith(': ')
    return '<path d="M' + x + ',166V820" stroke="#95a5bc" stroke-dasharray="6 5"/>' +
      '<rect x="' + (x - w / 2) + '" y="98" width="' + w + '" height="68" fill="#eef5ff" stroke="#223046"/>' +
      (meta ? text(x, 125, '«MetaClass»', 16, 'middle') : '') +
      text(x, meta ? 150 : 139, head, 18, 'middle', w - 22)
  }).join('')
  const messages = calls.map(([from, to, top, end, label], i) => {
    if (!bars.some(([id, a, b]) => id === from && a < top && end < b) ||
        bars.some(([id, a, b]) => id === to && a < end && top < b)) throw Error(label)
    bars.push([to, top, end])
    const left = positions[from] + 7
    const right = positions[to] - 7
    return '<path d="M' + left + ',' + top + 'H' + right + '" stroke="#223046" marker-end="url(#filled)"/>' +
      text(left + 11, top - 12, (i + 1) + ' ' + label, 17, 'start', right - left - 22)
  }).join('')
  const activations = bars.map(([id, start, end]) =>
    '<rect x="' + (positions[id] - 7) + '" y="' + start + '" width="14" height="' + (end - start) +
      '" fill="white" stroke="#223046"/>').join('')
  await output(directory, 'sequence-personnel-' + kind, svg(1810, 849, prefix + ' · 人员角色替换差异',
    full ? '授权范围已复核。人员自行向角色目录取得候选和继承图，改变自身后由应用层保存。'
      : '外壳准备资格事实。纯函数返回差集计划，外壳应用计划并写回。省略共同的锁、保护与事务结束。',
    lifelines + activations + messages))
}

// 人员授权切面。以实际 import 校验箭头方向，避免将装配关系当成包依赖。
function packageNode(id, x, y, name, type) {
  const qualified = 'com.municipal.rbaccore.' + name
  const file = resolve('backend/src/main/java', qualified.replaceAll('.', '/'), type + '.java')
  return { id, x, y, name, type, qualified, java: readFileSync(file, 'utf8'), w: 420, h: 135 }
}

async function packageView(kind, name, boxes, connections) {
  const byId = new Map(boxes.map(item => [item.id, item]))
  const edges = connections.map(([from, to, points]) => {
    const target = byId.get(to)
    const source = byId.get(from)
    if (![target.type, '*'].some(type => source.java.includes('import ' + target.qualified + '.' + type + ';')))
      throw Error('缺少包依赖 ' + from + ' → ' + to)
    return { from, to, points, kind: 'dependency' }
  })
  assertGeometry(boxes, edges)
  const folders = boxes.map(({x, y, name, type, id}) =>
    '<path d="M' + x + ',' + (y + 42) + 'v-42h154v42h266v93h-420Z" stroke="#223046" fill="' +
      (id === 'service' ? '#eef5ff' : 'white') + '"/>' + text(x + 15, y + 28, '«package»', 18) +
      text(x + 15, y + 78, name, 19, 'start', 390) + text(x + 15, y + 111, type, 16, 'start', 390)).join('')
  await output(directory, 'package-' + kind, svg(1530, 810, name + ' · 人员授权包依赖',
    '从人员角色替换用例选取代表类。虚线箭头从使用方指向其导入的包，仅展示此路径的依赖。',
    folders + edges.map(edge).join('')))
}

const port = packageNode('port', 555, 110, 'service.port.user', 'UserManagementUseCase')
await packageView('functional', 'Functional', [
  port,
  packageNode('service', 555, 355, 'service.functional.user', 'FunctionalUserManagementService'),
  packageNode('core', 555, 615, 'service.functional.core', 'RoleAssignments'),
  packageNode('entity', 30, 355, 'infrastructure.persistence.entity', 'UserEntity'),
  packageNode('repository', 1080, 355, 'infrastructure.persistence.repository', 'RoleJpaRepository'),
], [
  ['service', 'port', [[630, 355], [630, 245]]],
  ['service', 'entity', [[555, 442], [450, 442]]],
  ['service', 'repository', [[975, 442], [1080, 442]]],
  ['service', 'core', [[630, 490], [630, 615]]],
])
await packageView('fullpower', 'FullPower', [
  port,
  packageNode('service', 555, 355, 'service.fullpower.application.user', 'FullPowerUserManagementService'),
  packageNode('model', 1080, 355, 'service.fullpower.domain.model', 'User'),
  packageNode('collaboration', 1080, 615, 'service.fullpower.domain.collaboration', 'RoleCatalog'),
  packageNode('repository', 555, 615, 'service.fullpower.domain.repository', 'RoleRepository'),
  packageNode('adapter', 30, 615, 'infrastructure.persistence.fullpower', 'FullPowerJpaRoleRepositoryAdapter'),
  packageNode('entity', 30, 355, 'infrastructure.persistence.entity', 'RoleEntity'),
], [
  ['service', 'port', [[630, 355], [630, 245]]],
  ['service', 'model', [[975, 442], [1080, 442]]],
  ['service', 'repository', [[630, 490], [630, 615]]],
  ['repository', 'collaboration', [[975, 708], [1080, 708]]],
  ['model', 'collaboration', [[1140, 490], [1140, 615]]],
  ['adapter', 'repository', [[450, 708], [555, 708]]],
  ['adapter', 'entity', [[100, 615], [100, 490]]],
])
