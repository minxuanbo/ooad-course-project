import { diagram, javaName, path, rect, save, source, strategies, text } from './uml-svg.mjs'

const accents = ['#296dc6', '#7550b6', '#137c72', '#b76a21']
const centers = [260, 720, 1180, 1640]

// 运行路径和 Java 包依赖分开画。部署时只有一个业务实现接收请求。
async function architecture() {
  let body = ''
  function card(x, y, w, name, detail, accent) {
    body += rect(x - w / 2, y, w, 100, 'white', '#bac7d6', 9) +
      rect(x - w / 2 + 1, y + 12, 5, 76, accent, 'none') +
      text(x, y + 39, name, 22, 'middle', accent, 700) +
      text(x, y + 74, detail, 17, 'middle', '#34465d', 400, w - 30)
  }
  const down = (x, y, end) => { body += path([[x, y], [x, end]], 'filled') }
  card(490, 116, 860, 'RBAC 管理端  /  Vue 3', 'Bearer JWT   ·   /api/*', accents[0])
  card(1410, 116, 860, '课程后端与其他受管应用', '课程后端通过接入服务使用统一身份协议   ·   /auth/*', accents[0])
  for (const x of [490, 1410]) down(x, 216, 270)
  card(950, 270, 1780, 'Controller   →   service.port', '输入校验、用例命令与返回契约共用。启动时由 APP_BACKEND_STRATEGY 选择一种实现。', accents[1])
  body += rect(32, 436, 1836, 342, '#f5f7fa', '#dce3eb', 16)
  body += path([[950, 370], [950, 402]]) + path([[260, 402], [1640, 402]])
  const pairs = [
    ['事务脚本检查范围和授撤资格', 'JPA 托管实体', '逐项修改人员与角色的关联'],
    ['应用服务装配事实，领域返回新状态', '领域仓储与 DDD 适配器', '将新对象映射到持久化实体'],
    ['外壳获取快照，纯函数返回变更计划', '事务外壳', '执行计划中的增删并写入 JPA'],
    ['人员和角色向 RoleCatalog 查询', '领域仓储与 FullPower 适配器', '保存聚合变更或父边变更值'],
  ]
  strategies.forEach((name, i) => {
    const x = centers[i], [logic, store, detail] = pairs[i]
    down(x, 402, 470)
    card(x, 470, 404, name, logic, accents[i])
    down(x, 570, 640)
    card(x, 640, 404, store, detail, accents[i])
    down(x, 740, 830)
  })
  card(950, 830, 1780, '共享基础设施', '持久化、身份校验、缓存与审计各自使用对应的存储。授权写入在数据库事务内完成。', accents[2])
  for (const [i, [name, desc]] of [
    ['MySQL', '业务事实与授权版本在同一事务提交'],
    ['Redis（可选）', '只缓存带版本的加密身份投影'],
    ['MongoDB', 'RBAC 审计记录'],
  ].entries()) {
    const x = 350 + i * 600
    down(x, 930, 990)
    card(x, 990, 540, name, desc, accents[2])
  }
  await save('overall-architecture', 1900, 1130, 'RBAC 后端总体结构',
    '请求从上向下读取。中间四列是实现选项，每次运行只启用一列。', body)
}

async function packages(strategy) {
  const label = javaName(strategy), key = strategy.toLowerCase()
  const rich = ['DDD', 'FullPower'].includes(strategy)
  const prefix = 'service.' + key
  const persistence = 'infrastructure.persistence.'
  const boxes = [], edges = []
  function folder(name, column, row, pkg, type, purpose) {
    const x = 300 + column * 610, y = 208 + row * 285
    const java = source(pkg + '.' + type)
    if (!java.includes('package com.municipal.rbaccore.' + pkg + ';')) throw Error(pkg)
    const color = accents[row]
    const body = rect(x - 250, y - 84, 162, 35, '#edf2f9', '#8696ad') +
      text(x - 234, y - 60, '«package»', 16, 'start', color) +
      rect(x - 250, y - 50, 500, 134, 'white', '#8696ad') +
      rect(x - 250, y - 50, 6, 134, color, 'none') +
      text(x - 230, y - 12, pkg, 20, 'start', '#162740', 700, 460) +
      text(x - 230, y + 25, type, 19, 'start', color, 500) +
      text(x - 230, y + 59, purpose, 17)
    boxes.push({ name, x, y: y + 17, w: 500, h: 134, body, java, type, pkg })
  }
  // 依赖指向被导入的包。实现接口的关系在第 9.3 节类图中展开。
  function uses(from, to) {
    const a = boxes.find(b => b.name === from), b = boxes.find(b => b.name === to)
    const imported = 'import com.municipal.rbaccore.' + b.pkg + '.'
    if (![b.type, '*'].some(t => a.java.includes(imported + t + ';')) || !a.java.includes(b.type))
      throw Error(a.type + ' 未使用 ' + b.type)
    edges.push([from, to])
  }
  folder('api', 0, 0, 'api.user', 'UserController', '接收人员角色替换请求')
  folder('port', 1, 0, 'service.port.user', 'UserManagementUseCase', '定义参数与结果')
  folder('service', 2, 0, prefix + (rich ? '.application' : '') + '.user',
    label + 'UserManagementService', '实现用例，在事务内处理角色变更')
  folder('jpa', rich ? 0 : 1, 1, persistence + 'repository', 'UserJpaRepository', '持久化人员')
  folder('entity', rich ? 0 : 1, 2, persistence + 'entity', 'UserEntity', '保存人员与直接角色的关联')
  uses('api', 'port')
  uses('service', 'port')
  uses('jpa', 'entity')
  if (rich) {
    folder('adapter', 1, 1, persistence + key, (key === 'ddd' ? '' : label) +
      'JpaUserRepositoryAdapter', '实现领域仓储，转换人员与实体')
    folder('repo', 2, 1, prefix + '.domain.repository', 'UserRepository', '只暴露领域签名')
    folder('model', 2, 2, prefix + '.domain.model', 'User', '维护人员与已授角色')
    uses('service', 'repo')
    uses('adapter', 'repo')
    uses('adapter', 'jpa')
    uses('repo', 'model')
    if (key === 'fullpower') {
      folder('catalog', 1, 2, prefix + '.domain.collaboration', 'RoleCatalog', '人员变更时查询角色及继承关系')
      uses('model', 'catalog')
    }
  } else {
    const pure = key === 'functional'
    folder('rules', 2, 1, prefix + (pure ? '.core' : '.security'),
      pure ? 'RoleAssignments' : 'StructuredPersonnelAuthority',
      pure ? '从值计算授撤计划，无 JPA 依赖' : '检查操作者能否管理目标人员')
    uses('service', 'rules')
    uses('service', 'jpa')
  }
  const suffix = { structured: 'structured-current', ddd: 'ddd-design' }[key] || key
  await diagram('package-' + suffix, 1820, 905, strategy + ' 包图  /  人员角色替换',
    '虚线指向被依赖的包。每个包列出本路径的代表类，只展示选取的直接导入。', boxes, edges)
}

// 同一 Tomcat 进程的两个读入口与普通 MVC 请求分别使用各自的连接池。
async function routing() {
  let body = ''
  function step(x, y, title, description, color) {
    body += rect(x - 230, y, 460, 110, 'white', '#a6b6c9', 8) +
      text(x, y + 41, title, 21, 'middle', color, 700, 434) +
      text(x, y + 80, description, 17, 'middle', '#34465d', 400, 434)
  }
  step(850, 110, 'FullPower  /  同一 Tomcat 端口', '按请求方法和路径分流', accents[0])
  body += path([[850, 220], [850, 253], [300, 253], [300, 300]], 'filled') +
    path([[850, 253], [1400, 253], [1400, 300]], 'filled')
  step(300, 300, 'Spring WebFlux 函数式路由', 'GET /api/me  与  GET /auth/me', accents[2])
  step(1400, 300, 'Spring MVC', '其余业务请求', accents[1])
  step(300, 506, 'FullPowerReactiveIdentity', 'R2DBC 专用池 · 同一快照校验授权与版本', accents[2])
  step(1400, 506, 'FullPower 应用服务', 'JPA 连接池 · 查询与业务写事务', accents[1])
  for (const x of [300, 1400]) body += path([[x, 410], [x, 506]], 'filled')
  step(850, 506, 'Redis  /  可选投影缓存', '鉴权后按版本查键，失败回退当前快照', accents[3])
  body += path([[530, 561], [620, 561]], 'filled') + path([[1170, 561], [1080, 561]], 'filled')
  body += rect(70, 724, 1560, 108, '#f1f6fd', '#a6b6c9', 8)
  for (const x of [300, 1400]) body += path([[x, 616], [x, 724]], 'filled')
  body += text(850, 766, '同一 MySQL 业务库', 22, 'middle', accents[0], 700) +
    text(850, 801, '授权关系与版本一起提交或回滚。缓存未命中时从当前快照装配投影。', 18, 'middle')
  await save('fullpower-routing', 1700, 886, 'FullPower 身份读取与普通业务请求',
    '两个身份 GET 复用现有会话索引。图中 Redis 箭头仅表示涉及缓存投影的读取。', body)
}

await architecture()
await routing()
for (const strategy of strategies) await packages(strategy)
