import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { assertGeometry, edge, output, svg, text } from './uml-svg.mjs'

const directory = resolve('docs/design')
const javaRoot = resolve('backend/src/main/java/com/municipal/rbaccore')
const strategies = [
  ['Structured', 'structured-current', '事务脚本', '直接校验并更新托管实体'],
  ['DDD', 'ddd-design', '应用服务与领域对象', '备齐事实，领域返回新状态'],
  ['FullPower', 'fullpower', '应用服务与主动聚合', '对象通过窄接口查询并改变自身'],
  ['Functional', 'functional', '事务外壳与纯函数', '核心返回计划，外壳执行写入'],
]

function usesDomainRepository(strategy) {
  return ['DDD', 'FullPower'].includes(strategy)
}

function rect(x, y, w, h, fill, stroke = 'none', radius = 12) {
  return '<rect x="' + x + '" y="' + y + '" width="' + w + '" height="' + h +
    '" fill="' + fill + '" stroke="' + stroke + '" rx="' + radius + '"/>'
}

// 总体图表示运行关系。跨层箭头沿列对齐，编译依赖单独见包图。
async function architecture() {
  const rows = [
    [100, 115, '#e7f3ff', '01   Vue 3 前端'],
    [235, 130, '#f2ebff', '02   共享接口'],
    [385, 345, '#fff6de', '03   业务实现'],
    [750, 275, '#e8f6ef', '04   基础设施'],
  ]
  let body = rows.map(([y, h, color, label]) =>
    rect(20, y, 1790, h, color) + text(46, y + 42, label, 22)).join('')
  function node(x, y, w, title, caption) {
    body += rect(x, y, w, 78, 'white', '#b7c5d3', 9)
    body += text(x + w / 2, y + 31, title, 21, 'middle', w - 28)
    body += text(x + w / 2, y + 59, caption, 16, 'middle', w - 28)
  }
  function down(x, y, end) {
    body += '<path d="M' + x + ',' + y + 'V' + end +
      '" stroke="#4e617a" stroke-width="1.6" marker-end="url(#filled)"/>'
  }
  node(560, 118, 710, 'Vue 3 · TypeScript · Vue Router', '管理端通过 Bearer JWT 调用 /api/*')
  node(560, 260, 710, 'Controller · DTO / VO · 管理预检', 'API 契约与错误处理共用，外部应用独立调用 /auth/*')
  node(560, 408, 710, 'service.port · 用例接口与输入输出', 'APP_BACKEND_STRATEGY 启动时只装配一套业务实现')
  down(915, 196, 260)
  down(915, 338, 408)
  down(915, 486, 517)
  body += '<path d="M305,517H1520" stroke="#4e617a" stroke-width="1.6"/>'
  strategies.forEach(([name, , title, summary], i) => {
    const x = 125 + i * 405
    const rich = usesDomainRepository(name)
    down(x + 180, 517, 550)
    node(x, 550, 360, name + ' · ' + title, summary)
    body += text(x + 180, 675, rich ? '领域仓储接口' : '直接使用 JPA 仓储', 18, 'middle')
    down(x + 180, 691, 810)
    node(x, 810, 360, rich ? name + ' · JPA 适配器' : 'Spring Data JPA',
      name === 'Functional' ? '只有外壳执行持久化' : '实体与关系写入同一套表')
  })
  node(125, 920, 360, 'MySQL', '组织、授权、配置与版本')
  node(530, 920, 360, 'Redis · 可选', '按版本复用身份投影')
  node(935, 920, 360, 'MongoDB', '独立的 RBAC 审计事件')
  node(1340, 920, 360, 'FullPower · WebFlux / R2DBC', '可选的两个身份 GET 读取 MySQL')
  body += text(46, 1065, '箭头为典型管理写入方向。底行列出共用存储与满血模型的读路径，横向位置不表示各策略独占。', 18)
  await output(directory, 'overall-architecture', svg(1830, 1100, 'RBAC · 总体结构',
    '同一份接口和前端，四种业务实现。图示主路径为人员授权，身份读取与审计的实际数据流见第 17.1 节。', body))
}

// 每张包图追踪同一条人员写入路径，框中列出源码类型，箭头根据实际导入和接口实现绘制。
async function packages([name, file]) {
  const strategy = name.toLowerCase()
  const rich = usesDomainRepository(name)
  const prefix = 'service.' + strategy
  const domain = prefix + '.domain'
  const persistence = 'infrastructure.persistence'
  const label = name === 'DDD' ? 'Ddd' : name
  const layers = ['API', 'SERVICE.PORT', strategy.toUpperCase() + (rich ? ' · APPLICATION' : '')]
  if (rich) layers.push(strategy.toUpperCase() + ' · DOMAIN')
  layers.push('INFRASTRUCTURE')
  const colors = ['#3486ed', '#6254dc', '#dd871b', '#14917e', '#9956d8']
  const column = 450
  const width = layers.length * column + 20
  const boxes = []
  const edges = []
  let body = layers.map((layer, i) => {
    const x = 18 + column * i
    return rect(x, 102, column - 16, 880, '#f8fafd', '#d7dfea') +
      rect(x + 15, 124, 5, 44, colors[i], 'none', 2) +
      text(x + 32, 139, '«layer»', 15) + text(x + 32, 166, layer, 21)
  }).join('')
  function folder(id, col, row, pkg, type, purpose) {
    const x = 43 + col * column
    const y = 212 + row * 193
    const java = readFileSync(resolve(javaRoot, pkg.replaceAll('.', '/'), type + '.java'), 'utf8')
    const qualified = 'com.municipal.rbaccore.' + pkg
    if (!java.includes('package ' + qualified + ';')) throw Error('包名不符 ' + type)
    const item = { id, x, y, w: 384, h: 142, qualified, type, java }
    boxes.push(item)
    body += '<path d="M' + x + ',' + y + 'h128v32h256v110h-384Z" fill="white" stroke="#aabbcd"/>'
    body += rect(x, y + 32, 5, 110, colors[col], 'none', 0) +
      text(x + 13, y + 22, '«package»', 15) +
      text(x + 16, y + 62, pkg, 19, 'start', 352) +
      text(x + 16, y + 94, type, 17, 'start', 352) +
      text(x + 16, y + 122, purpose, 16, 'start', 352)
    return item
  }
  function link(from, to, points, kind = 'dependency') {
    if (![to.type, '*'].some(t => from.java.includes('import ' + to.qualified + '.' + t + ';')) ||
        !from.java.includes(to.type)) throw Error('未找到导入或使用 ' + from.type + ' → ' + to.type)
    if (kind === 'realization' && !from.java.includes('implements ' + to.type))
      throw Error('未找到接口实现 ' + from.type)
    edges.push({ from: from.id, to: to.id, points, kind })
  }
  const api = folder('api', 0, 0, 'api.user', 'UserController', '接收人员角色替换请求')
  const port = folder('port', 1, 0, 'service.port.user', 'UserManagementUseCase', '共享人员管理用例')
  const service = folder('service', 2, 0, prefix + (rich ? '.application' : '') + '.user',
    label + 'UserManagementService', '根锁后重新鉴权并处理角色变更')
  const last = layers.length - 1
  const jpa = folder('jpa', last, 2, persistence + '.repository', 'UserJpaRepository', '查询和持久化人员')
  const entity = folder('entity', last, 3, persistence + '.entity', 'UserEntity', '人员与已授角色关联')
  link(api, port, [[api.x + api.w, 288], [port.x, 288]])
  link(service, port, [[service.x, 288], [port.x + port.w, 288]], 'realization')
  link(jpa, entity, [[jpa.x + 65, 740], [entity.x + 65, 791]])
  if (rich) {
    const model = folder('model', 3, 0, domain + '.model', name === 'DDD' ? 'UserRoleAssignment' : 'User',
      name === 'DDD' ? '依据传入的授权事实判定' : '主动获取角色事实并改变自身')
    const repo = folder('repo', 3, 2, domain + '.repository', 'UserRepository', '保存领域人员')
    const adapter = folder('adapter', last, 1, persistence + '.' + strategy,
      (name === 'DDD' ? '' : 'FullPower') + 'JpaUserRepositoryAdapter', '将领域人员映射到持久化实体')
    link(service, model, [[service.x + service.w, 288], [model.x, 288]])
    link(service, repo, [[service.x + 65, 354], [service.x + 65, 678], [repo.x, 678]])
    link(adapter, repo, [[adapter.x, 485], [adapter.x - 34, 485], [adapter.x - 34, 678], [repo.x + repo.w, 678]], 'realization')
    link(adapter, jpa, [[jpa.x + 65, 547], [jpa.x + 65, 598]])
    if (name === 'FullPower') {
      const catalog = folder('catalog', 3, 1, domain + '.collaboration', 'RoleCatalog', '对聚合只提供角色查询')
      link(model, catalog, [[model.x + 65, 354], [catalog.x + 65, 405]])
    }
  } else {
    const pure = name === 'Functional'
    const rules = folder('rules', 2, 1, prefix + (pure ? '.core' : '.security'),
      pure ? 'RoleAssignments' : 'StructuredPersonnelAuthority',
      pure ? '只依赖输入值，输出授撤计划' : '检查是否有权管理目标人员')
    link(service, rules, [[rules.x + 65, 354], [rules.x + 65, 405]])
    link(service, jpa, [[service.x + service.w, 288], [service.x + 418, 288],
      [service.x + 418, 678], [jpa.x, 678]])
  }
  assertGeometry(boxes, edges)
  body += edges.map(edge).join('')
  body += text(54, 524, '读图说明', 21) +
    text(54, 564, '虚线开口箭头指向被使用的包。', 18) +
    text(54, 598, '空心三角指向框内列出的被实现接口。', 18) +
    text(54, 632, '仅列人员授权的代表类，不展开全部导入。', 18)
  await output(directory, 'package-' + file, svg(width, 1000, name + ' · 人员授权包图',
    'PUT /api/users/{id}/roles   ·   包名均相对于 com.municipal.rbaccore，按编译依赖阅读。', body))
}

await architecture()
for (const strategy of strategies) await packages(strategy)
