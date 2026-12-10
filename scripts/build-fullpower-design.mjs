import { readFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { assertGeometry, box, edge, output, svg, text } from './uml-svg.mjs'

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const directory = resolve(root, 'docs/design')
const java = resolve(root, 'backend/src/main/java/com/municipal/rbaccore/service/fullpower')

const types = {
  service: ['application/role/FullPowerRoleHierarchyService.java', 'FullPowerRoleHierarchyService'],
  repository: ['domain/repository/RoleRepository.java', 'RoleRepository'],
  catalog: ['domain/collaboration/RoleCatalog.java', 'RoleCatalog'],
  role: ['domain/model/Role.java', 'Role'],
  graph: ['domain/model/RoleHierarchy.java', 'RoleHierarchy'],
}
const calls = [
  { from: 'caller', to: 'service', at: 222, method: 'replaceParents', label: 'replaceParents(header, id, ids)' },
  { from: 'service', to: 'repository', at: 304, method: 'findForInheritance', label: 'role = findForInheritance(key)' },
  { from: 'service', to: 'role', at: 396, method: 'inheritFrom', label: 'inheritFrom(operator, root, ids, roles)' },
  { from: 'role', to: 'repository', at: 468, owner: 'catalog', method: 'select', label: 'candidates = select(selection)' },
  { from: 'role', to: 'repository', at: 548, owner: 'catalog', method: 'hierarchy', label: 'graph = hierarchy()' },
  { from: 'role', to: 'graph', at: 692, method: 'reaches', label: 'cycle = reaches(parent, roleId)' },
]
for (const { to, owner = to, method } of calls) {
  const [file, name] = types[owner]
  if (!readFileSync(resolve(java, file), 'utf8').includes(method + '(')) {
    throw Error('图中调用在源码中没有定义：' + name + '.' + method)
  }
}

const boxes = [
  { id: 'port', x: 609, y: 105, w: 438, h: 172, title: '«interface» RoleHierarchyUseCase',
    methods: ['+ replaceParents(header, id, ids): RoleHierarchyResult'] },
  { id: 'service', x: 558, y: 345, w: 540, h: 174, center: true,
    title: types.service[1], fields: ['- roles: RoleRepository'],
    methods: ['+ replaceParents(header, id, ids): RoleHierarchyResult'] },
  { id: 'repository', x: 30, y: 345, w: 435, h: 190, title: '«interface» RoleRepository',
    methods: ['+ findForInheritance(key): Optional<Role>', '+ saveParents(change): void'] },
  { id: 'role', x: 1216, y: 297, w: 455, h: 239, title: types.role[1],
    fields: ['- id: Long', '- directParentIds: Set<Long>'],
    methods: ['+ inheritFrom(actor, root, ids, catalog): Role', '+ parentChange(): ParentChange'] },
  { id: 'graph', x: 560, y: 660, w: 495, h: 171, title: types.graph[1],
    fields: ['- links: Map<Long, Set<Long>>'], methods: ['~ reaches(parent, roleId): boolean'] },
  { id: 'catalog', x: 1216, y: 660, w: 455, h: 190, title: '«interface» RoleCatalog',
    methods: ['+ select(selection): Set<Role>', '+ hierarchy(): RoleHierarchy'] },
]
const edges = [
  { from: 'service', to: 'port', kind: 'realization', points: [[828, 345], [828, 277]] },
  { from: 'service', to: 'repository', kind: 'association',
    points: [[558, 429], [465, 429]], role: [504, 420, 'roles', 16, 'middle'] },
  { from: 'service', to: 'role', kind: 'dependency', points: [[1098, 418], [1216, 418]] },
  { from: 'role', to: 'catalog', kind: 'dependency', points: [[1440, 536], [1440, 660]] },
  { from: 'role', to: 'graph', kind: 'dependency', points: [[1216, 496], [1157, 496], [1157, 751], [1055, 751]] },
]
assertGeometry(boxes, edges)
await output(directory, 'class-fullpower-role-hierarchy',
  svg(1705, 882, 'FullPower · 角色继承类图', '角色实例拥有父边及变更规则，仓储和应用服务左右分布。',
    edges.map(edge).join('') + boxes.map(box).join('')))

const participants = [
  { id: 'caller', x: 111, width: 175, title: 'obj: 调用者' },
  { id: 'service', x: 446, width: 342, title: 'service: ' + types.service[1] },
  { id: 'role', x: 821, width: 260, title: 'role: Role' },
  { id: 'repository', x: 1170, width: 292, title: 'roles: RoleRepository' },
  { id: 'graph', x: 1505, width: 292, title: 'graph: RoleHierarchy' },
]
const width = 1680
const end = 863
const byId = new Map(participants.map(participant => [participant.id, participant]))
const activations = [
  { who: 'caller', top: 197, bottom: 838 },
  { who: 'service', top: 222, bottom: 820 },
  { who: 'repository', top: 304, bottom: 350 },
  { who: 'role', top: 396, bottom: 778 },
  { who: 'repository', top: 468, bottom: 512 },
  { who: 'repository', top: 548, bottom: 592 },
  { who: 'graph', top: 692, bottom: 744 },
]
const loop = { top: 634, bottom: 764 }
const graphFrame = activations.find(activation => activation.who === 'graph')
if (graphFrame.top <= loop.top || graphFrame.bottom >= loop.bottom) {
  throw Error('防环循环没有完整覆盖被调用方执行条')
}
const loopFrame = '<rect x="41" y="' + loop.top + '" width="1598" height="' +
  (loop.bottom - loop.top) + '" fill="#f8fafc" stroke="#91a2b7"/>' +
  '<path d="M41,' + (loop.top + 29) + 'h73v-29" fill="none" stroke="#91a2b7"/>' +
  text(56, loop.top + 21, 'loop', 17) + text(136, loop.top + 21, '[候选父角色，直到发现一条成环路径]', 16)
const lifelines = participants.map(({ x, title, width: w }) =>
  '<path d="M' + x + ',167V' + end + '" stroke="#9aa7b7" stroke-dasharray="7 6"/>' +
  '<rect x="' + (x - w / 2) + '" y="105" width="' + w + '" height="62" fill="white" stroke="#223046"/>' +
  text(x, 142, title, 19, 'middle', w - 19)).join('')
const bars = activations.map(({ who, top, bottom }) =>
  '<rect x="' + (byId.get(who).x - 7) + '" y="' + top + '" width="14" height="' +
  (bottom - top) + '" fill="white" stroke="#223046"/>').join('')
const arrows = calls.map(({ from, to, at, label }, index) => {
  const receiver = activations.find(item => item.who === to && item.top === at)
  const sender = activations.find(item =>
    item.who === from && item.top <= at && receiver && receiver.bottom <= item.bottom)
  if (!sender) throw Error('接收执行条超出当前发起调用：' + label)
  const right = byId.get(to).x > byId.get(from).x
  const x1 = byId.get(from).x + (right ? 7 : -7)
  const x2 = byId.get(to).x + (right ? -7 : 7)
  return '<path d="M' + x1 + ',' + at + 'H' + x2 + '" stroke="#223046" marker-end="url(#filled)"/>' +
    text(Math.min(x1, x2) + 12, at - 13, (index + 1) + ' ' + label, 17, 'start', Math.abs(x2 - x1) - 24)
}).join('')
await output(directory, 'sequence-role-hierarchy-write-fullpower',
  svg(width, end + 40, 'FullPower · 角色继承写入差异',
    '仅展示根锁后加载聚合、角色自行查询协作者及执行防环。共同鉴权、写回、提交和异常翻译见正文。',
    loopFrame + lifelines + bars + arrows))
