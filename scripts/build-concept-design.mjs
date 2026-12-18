import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { assertGeometry, edge, output, svg, text } from './uml-svg.mjs'

const root = fileURLToPath(new URL('../', import.meta.url))
const domain = 'backend/src/main/java/com/municipal/rbaccore/service'
const boxes = [], links = []
const colors = ['#365cca', '#0f786d', '#9d530d', '#7453aa']
const panels = [
  ['人员与组织', '一名员工只在一个部门任职。可管理范围与角色授予分开判断。'],
  ['角色与权限', '角色可以共享。父链提供权限来源，不改变任职部门或基础管理级别。'],
  ['应用与 API', '应用登记登录资格。权限只能映射到同一应用的 API。'],
  ['继承与约束', '规则检查两类配置集合。停用关系仍计入约束，运行鉴权另查启用状态。'],
]

/** 灰色引用复用其他组的概念及构造型，避免用跨组长线连接同一对象。 */
function concept(id, group, x, y, name, fields, kind = 'Aggregate Root') {
  const ref = !fields.length
  const w = ref ? 212 : 276
  const h = ref ? 72 : 84 + fields.length * 24
  const file = name === 'Route' ? 'ApiResource.java' : (name.startsWith('Constraint') ? 'constraint/' : '') + name + '.java'
  for (const variant of ['ddd', 'fullpower']) {
    const source = readFileSync(resolve(root, domain, variant, 'domain/model', file), 'utf8')
    for (const field of fields) {
      if (!source.includes(field.split(/[:(]/)[0])) throw Error(variant + '/' + name + ' 缺少 ' + field)
    }
  }
  boxes.push({ id, x, y, w, h, name, group, fields, kind, ref })
}

concept('person', 0, 72, 224, 'User', ['id: Long', 'username: String', 'name: String', 'enabled: boolean'])
concept('unit', 0, 556, 224, 'Department', ['id: Long', 'code: String', 'name: String', 'type: Type', 'deleted: boolean'])
concept('assigned', 0, 104, 536, 'Role', [])
concept('role', 1, 972, 224, 'Role', ['id: Long', 'code: String', 'name: String', 'managementLevel: Integer', 'enabled: boolean'])
concept('grant', 1, 1456, 224, 'Permission', ['id: Long', 'code: String', 'name: String', 'type: Type', 'enabled: boolean'])
concept('allowed', 1, 1004, 536, 'Department', [])
concept('appRef', 1, 1488, 536, 'ApplicationSystem', [])
concept('system', 2, 72, 814, 'ApplicationSystem', ['id: Long', 'code: String', 'name: String', 'enabled: boolean', 'connectionStatus: Connection'])
concept('api', 2, 556, 814, 'ApiResource', ['id: Long', 'enabled: boolean'])
concept('permission', 2, 104, 1110, 'Permission', [])
concept('route', 2, 556, 1088, 'Route', ['method: String', 'path: String'], 'Value Object')
concept('rule', 3, 972, 814, 'ConstraintRule', ['id: Long', 'name: String', 'relation: Relation', 'type: String', 'minimum: Integer', 'maximum: Integer'])
concept('members', 3, 1456, 814, 'ConstraintMemberships', ['violation(rule, type)'], 'Read Model')
concept('graph', 3, 972, 1104, 'RoleHierarchy', ['parents(id)'], 'Value Object')
concept('parent', 3, 1488, 1120, 'Role', [])

function connect(from, to, points, role, count, pos) {
  links.push({ from, to, points, kind: role ? 'association' : 'dependency', label: role, count, pos })
}
connect('person', 'unit', [[348, 314], [556, 314]], 'department', '1', [542, 302, 'end'])
connect('person', 'assigned', [[210, 404], [210, 536]], 'roles', '0..*', [210, 519])
connect('role', 'grant', [[1248, 314], [1456, 314]], 'permissions', '0..*', [1442, 302, 'end'])
connect('role', 'allowed', [[1110, 428], [1110, 536]], 'departmentRules', '0..*', [1110, 519])
connect('grant', 'appRef', [[1594, 428], [1594, 536]], 'system', '1', [1594, 519])
connect('api', 'system', [[556, 874], [348, 874]], 'system', '1', [362, 862, 'start'])
connect('permission', 'system', [[210, 1110], [210, 1018]], 'system', '1', [210, 1049])
connect('permission', 'api', [[316, 1146], [454, 1146], [454, 916], [556, 916]], 'apis', '0..*', [542, 904, 'end'])
connect('api', 'route', [[694, 946], [694, 1088]], 'route', '1', [694, 1070])
connect('members', 'rule', [[1456, 875], [1248, 875]])
connect('graph', 'parent', [[1248, 1158], [1488, 1158]], 'roles', '0..*', [1474, 1146, 'end'])
assertGeometry(boxes, links)

let body = panels.map(([title, note], index) => {
  const x = 24 + (index % 2) * 900, y = 98 + Math.floor(index / 2) * 590
  return `<rect x="${x}" y="${y}" width="856" height="560" rx="18" fill="#f8fafc" stroke="#d5dce6"/>
    <rect x="${x + 25}" y="${y + 25}" width="5" height="58" rx="2" fill="${colors[index]}"/>` +
    text(x + 46, y + 46, '0' + (index + 1) + '   ' + title, 23) + text(x + 46, y + 78, note, 17)
}).join('')
for (const { x, y, w, h, name, fields, kind, ref, group } of boxes) {
  body += `<rect x="${x}" y="${y}" width="${w}" height="${h}" rx="8" stroke="#7b8ba1"
    fill="${ref ? '#edf1f6' : 'white'}" stroke-dasharray="${ref ? '6 5' : 'none'}"/>`
  body += text(x + w / 2, y + 25, '«' + kind + '»', 16, 'middle').replace('#223046', colors[group])
  body += text(x + w / 2, y + 53, name, 20, 'middle', w - 16)
  if (!ref) body += `<path d="M${x},${y + 67}h${w}" stroke="#a7b5c7"/>`
  fields.forEach((field, i) => {
    body += text(x + 14, y + 92 + 24 * i, (field.includes(':') ? '- ' : '+ ') + field, 16, 'start', w - 28)
  })
}
for (const link of links) {
  body += edge(link)
  if (!link.label) continue
  const [x, y, side] = link.pos
  body += text(side ? x : x - 12, y, link.label, 17, side || 'end')
  body += text(side ? x : x + 12, side ? y + 36 : y, link.count, 17, side || 'start')
}
body += text(393, 527, '任职部门决定可管理的子树。', 18)
body += text(393, 562, '分配角色不会改变员工的部门。', 18)
body += text(393, 597, '撤回角色也不会删除共享角色。', 18)
body += text(1334, 1012, 'USER_ROLE   员工持有的角色', 17)
body += text(1334, 1048, 'ROLE_PERMISSION   角色持有的权限', 17)
await output(resolve(root, 'docs/design'), 'domain-concepts', svg(1804, 1272,
  'RBAC   ·   领域概念模型', '实线表示关联，箭头指向被引用对象。虚线箭头表示依赖。灰色虚框引用其他分组的同一概念。', body))
