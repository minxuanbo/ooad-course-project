import { readFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { assertGeometry, box, edge, output, svg, text } from './uml-svg.mjs'

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const directory = resolve(root, 'docs/design')
const java = resolve(root, 'backend/src/main/java/com/municipal/rbaccore')

const types = {
  service: ['service/functional/role/FunctionalRoleHierarchyService.java', 'FunctionalRoleHierarchyService'],
  port: ['service/port/role/RoleHierarchyUseCase.java', 'RoleHierarchyUseCase'],
  loader: ['service/functional/role/FunctionalRoleGraph.java', 'FunctionalRoleGraph'],
  repository: ['infrastructure/persistence/repository/RoleJpaRepository.java', 'RoleJpaRepository'],
  graph: ['service/functional/core/RoleInheritance.java', 'RoleInheritance'],
}

const messages = [
  { from: 'caller', to: 'service', method: 'replaceParents', label: 'replaceParents(header, id, ids)' },
  { from: 'service', to: 'loader', method: 'configured', label: 'graph = configured(roles)' },
  { from: 'loader', to: 'repository', method: 'parentLinks', label: 'links = parentLinks()' },
  { from: 'service', to: 'graph', method: 'wouldCycle', label: 'cycle = wouldCycle(id, proposedParents)' },
]
for (const { to, method } of messages) {
  const [file, name] = types[to]
  if (!readFileSync(resolve(java, file), 'utf8').includes(method + '(')) {
    throw Error('图中方法未在对应源码中找到：' + name + '.' + method)
  }
}

const boxes = [
  { id: 'port', x: 603, y: 106, w: 410, h: 170, title: '«interface» RoleHierarchyUseCase',
    methods: ['+ replaceParents(header, id, ids): RoleHierarchyResult'] },
  { id: 'service', x: 555, y: 336, w: 506, h: 185, center: true,
    title: types.service[1], fields: ['- roles: RoleJpaRepository'],
    methods: ['+ replaceParents(header, id, ids): RoleHierarchyResult'] },
  { id: 'repository', x: 35, y: 337, w: 400, h: 171, title: '«interface» RoleJpaRepository',
    methods: ['+ parentLinks(): List<ParentLink>'] },
  { id: 'loader', x: 1180, y: 337, w: 400, h: 171, title: types.loader[1],
    methods: ['+ configured(repository): RoleInheritance {static}'] },
  { id: 'graph', x: 585, y: 612, w: 446, h: 180, title: types.graph[1],
    fields: ['- edges: Map<Long, Set<Long>>'],
    methods: ['+ wouldCycle(child, proposedParents): boolean'] },
]
const edges = [
  { from: 'service', to: 'port', kind: 'realization', points: [[808, 336], [808, 276]] },
  { from: 'service', to: 'repository', kind: 'association',
    points: [[555, 419], [435, 419]], role: [489, 409, 'roles', 16, 'middle'] },
  { from: 'service', to: 'loader', kind: 'dependency', points: [[1061, 411], [1180, 411]] },
  { from: 'service', to: 'graph', kind: 'dependency', points: [[808, 521], [808, 612]] },
  { from: 'loader', to: 'graph', kind: 'dependency', points: [[1380, 508], [1380, 700], [1031, 700]] },
]
assertGeometry(boxes, edges)
await output(directory, 'class-functional-role-hierarchy',
  svg(1616, 824, 'Functional · 角色继承类图', '事务服务居中。持久关系读取与不可变编号图分别承担副作用与防环判断。',
    edges.map(edge).join('') + boxes.map(box).join('')))

const participants = [
  { id: 'caller', x: 111, title: 'obj: 调用者', width: 176 },
  { id: 'service', x: 430, title: 'service: ' + types.service[1], width: 312 },
  { id: 'loader', x: 755, title: ': ' + types.loader[1], width: 268, meta: true },
  { id: 'repository', x: 1070, title: 'roles: ' + types.repository[1], width: 248 },
  { id: 'graph', x: 1370, title: 'graph: ' + types.graph[1], width: 248 },
]
const width = 1520
const end = 572
const byId = new Map(participants.map(participant => [participant.id, participant]))
const frames = [
  { who: 'caller', top: 200, bottom: 545 },
  { who: 'service', top: 225, bottom: 527 },
  { who: 'loader', top: 303, bottom: 431 },
  { who: 'repository', top: 368, bottom: 412 },
  { who: 'graph', top: 472, bottom: 516 },
]
const lifelines = participants.map(({ x, title, width: w, meta }) => {
  const head = '<rect x="' + (x - w / 2) + '" y="105" width="' + w +
    '" height="62" fill="white" stroke="#223046"/>'
  const name = meta
    ? text(x, 131, '«MetaClass»', 17, 'middle') + text(x, 154, title, 18, 'middle', w - 16)
    : text(x, 143, title, 18, 'middle', w - 16)
  return '<path d="M' + x + ',167V' + end + '" stroke="#9aa7b7" stroke-dasharray="7 6"/>' + head + name
}).join('')
const activations = frames.map(({ who, top, bottom }) =>
  '<rect x="' + (byId.get(who).x - 7) + '" y="' + top + '" width="14" height="' +
  (bottom - top) + '" fill="white" stroke="#223046"/>').join('')
const arrows = messages.map((message, index) => {
  const receiver = frames.find(frame => frame.who === message.to)
  const sender = frames.find(frame =>
    frame.who === message.from && frame.top <= receiver.top && receiver.bottom <= frame.bottom)
  if (!sender) throw Error('同步调用缺少覆盖接收方的外层执行条：' + message.label)
  const y = receiver.top
  const x1 = byId.get(message.from).x + 7
  const x2 = byId.get(message.to).x - 7
  return '<path d="M' + x1 + ',' + y + 'H' + x2 +
    '" stroke="#223046" marker-end="url(#filled)"/>'
    + text(x1 + 13, y - 14, (index + 1) + ' ' + message.label, 16, 'start', x2 - x1 - 26)
}).join('')
await output(directory, 'sequence-role-hierarchy-write-functional',
  svg(width, end + 40, 'Functional · 角色继承写入差异',
    '仅展示根锁内的编号图读取与纯防环判断。共同 HTTP、鉴权、写入、回滚及异常翻译见正文。',
    lifelines + activations + arrows))
