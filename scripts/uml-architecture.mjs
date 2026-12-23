import { readFileSync } from 'node:fs'
import { diagram, javaName, path, rect, save, source, text } from './uml-svg.mjs'

const colors = ['#2364ad', '#6546ac', '#9c5913', '#107366', '#35557e', '#495b70']

// 与课程工程采用相同的四层视图。实线跟随调用，虚线从具体实现指向接口。
export async function architecture(functional = false) {
  let body = ''
  function layer(y, height, name, fill) {
    body += rect(16, y, 2068, height, fill, 'none', 18) +
      text(48, y + 40, name, 24, 'start', '#18283e', 700)
  }
  function box(x, y, w, title, note = '') {
    body += rect(x - w / 2, y, w, 72, '#ffffff', '#aebaca', 12) +
      text(x, y + (note ? 30 : 43), title, 19, 'middle', '#152033', 700, w - 32)
    if (note) body += text(x, y + 55, note, 16, 'middle', '#405b7d', 400, w - 24)
  }
  function link(points, label, x, y, realization = false) {
    body += path(points, realization ? 'triangle' : 'filled', realization)
    const w = 14 + [...label].length * 15
    body += rect(x - w / 2, y - 15, w, 21, '#ffffff', 'none', 3) +
      text(x, y + 1, label, 15, 'middle', '#39547a')
  }
  const down = (x, a, b, label) => link([[x, a], [x, b]], label, x, (a + b) / 2)
  const up = (x, a, b) => link([[x, a], [x, b]], '实现', x, (a + b) / 2 + 10, true)
  layer(96, 120, 'Vue 3 前端', '#e7f3ff')
  layer(224, 120, '共享 API 层', '#f2ebff')
  layer(352, 504, '服务层', '#fff7df')
  layer(864, 314, '共享基础设施', '#e8f6ed')
  box(1050, 120, 430, 'Vue 3 管理端')
  box(1050, 248, 610, 'Controller · DTO · VO')
  down(1050, 192, 248, 'HTTP')
  box(1050, 376, 730, '用例接口 · Command · Query · Result', 'service.port')
  down(1050, 320, 376, '委托')
  if (functional) {
    box(1050, 520, 540, '函数式事务服务', 'FunctionalUserManagementService 等')
    up(1050, 520, 448)
    box(340, 520, 450, '计算核心 · service.functional.core', 'RoleAssignments · RoleInheritance')
    link([[780, 556], [565, 556]], '事实 → 决策计划', 670, 539)
    box(792, 706, 416, 'FunctionalWriteService', '根锁内重新鉴权、执行变更、复核写后状态')
    link([[890, 592], [890, 656], [792, 656], [792, 706]], '委托写入', 842, 641)
    box(900, 906, 440, '共享 JPA 仓储与实体')
    link([[1130, 592], [1130, 836], [900, 836], [900, 906]], '读取事实、写回计划', 1130, 717)
    box(260, 706, 370, '维护者与授权约束检查', 'FunctionalMaintenanceGuard')
    link([[584, 742], [445, 742]], '取锁、复核', 515, 725)
    link([[260, 778], [260, 836], [780, 836], [780, 906]], '读取当前配置', 520, 820)
  } else {
    box(268, 554, 410, 'Structured 事务服务', 'service.structured')
    link([[268, 554], [268, 412], [685, 412]], '实现', 476, 397, true)
    box(745, 520, 410, 'DDD 应用服务')
    up(745, 520, 448)
    box(745, 640, 410, 'DDD 领域模型', '校验并产生新状态')
    box(745, 760, 410, 'DDD 领域仓储接口')
    down(745, 592, 640, '调用')
    link([[540, 556], [506, 556], [506, 796], [540, 796]], '读写', 506, 678)
    box(1230, 520, 410, 'FullPower 应用服务')
    up(1230, 520, 448)
    box(1230, 640, 410, 'FullPower 领域模型', '聚合按需取得事实并修改自身')
    box(1230, 760, 410, 'FullPower 领域仓储与协作接口', 'RoleRepository 继承 RoleCatalog')
    down(1230, 592, 640, '调用')
    down(1230, 712, 760, '查目录')
    link([[1025, 556], [988, 556], [988, 796], [1025, 796]], '读写', 988, 678)
    box(745, 906, 410, 'DDD 持久化适配器')
    box(1230, 906, 410, 'FullPower 持久化适配器')
    up(745, 906, 832)
    up(1230, 906, 832)
    box(950, 1062, 1050, '共享 JPA 仓储与实体', 'MySQL · 业务数据和授权版本')
    link([[268, 626], [268, 1020], [504, 1020], [504, 1062]], '直接使用 JPA', 384, 1004)
    down(745, 978, 1062, '读写')
    down(1230, 978, 1062, '读写')
  }
  box(1780, 760, 548, '共享安全与审计端口', 'IdentityTokenStore · AuditWriter')
  box(1635, 906, 262, 'JwtIdentityStore')
  box(1925, 906, 262, 'MongoAuditWriter')
  up(1635, 906, 832)
  up(1925, 906, 832)
  box(1635, 1062, 262, '进程内会话索引')
  box(1925, 1062, 262, 'MongoDB 审计集合')
  down(1635, 978, 1062, '维护会话')
  down(1925, 978, 1062, '写入事件')
  if (functional) {
    box(900, 1062, 440, 'MySQL · 业务数据和授权版本')
    down(900, 978, 1062, '读写')
  }
  await save('overall-architecture', 2100, 1194, functional ? '独立函数式后端总体结构' : '主工程后端总体结构',
    '管理端 MVC 主路径。实线表示调用或使用，虚线空心三角指向所实现的接口。' +
    (functional ? '以人员授角为例。' : '启动时只选择一种业务实现。'), body)
}

// 一个包可按业务行多次出现，每条边由对应类的实际导入和类型引用验证。
export async function packages(strategy) {
  const label = javaName(strategy), key = strategy.toLowerCase()
  const rich = ['DDD', 'FullPower'].includes(strategy), functional = key === 'functional'
  const prefix = 'service.' + key, persistence = 'infrastructure.persistence.'
  const height = rich ? 1244 : 1044
  const headings = [
    ['API', 'HTTP 入口与数据转换'], ['SERVICE.PORT', '用例接口与契约'],
    [prefix.toUpperCase() + (rich ? '.APPLICATION' : ''), rich ? '应用服务' : '事务服务与规则'],
    ...(rich ? [[prefix.toUpperCase() + '.DOMAIN', '领域仓储与模型']] : []),
    ['INFRASTRUCTURE', rich ? '持久化适配器、JPA 仓储与实体' : 'JPA 仓储与实体'],
  ]
  const boxes = [], edges = []
  let backdrop = ''
  headings.forEach(([heading, note], i) => {
    const x = 20 + i * 430
    const width = rich && i === headings.length - 1 ? 840 : 410
    backdrop += rect(x, 105, width, height - 126, '#f8f9fb', '#dce3eb', 12) +
      rect(x + 20, 125, 6, 58, colors[i], 'none') +
      text(x + 40, 140, '«layer»', 14, 'start', '#465872') +
      text(x + 40, 165, heading, 20, 'start', '#142336', 700, width - 58) +
      text(x + 40, 190, note, 16, 'start', '#465872')
  })
  const last = rich ? 5 : 3
  function folder(name, column, row, pkg, type, purpose) {
    const x = 225 + column * 430, y = 300 + row * 200
    const full = pkg + '.' + type
    const java = pkg.startsWith('service.functional.')
      ? readFileSync('functional/backend/src/main/java/com/municipal/rbaccore/' +
        full.replaceAll('.', '/') + '.java', 'utf8') : source(full)
    if (!java.includes('package com.municipal.rbaccore.' + pkg + ';')) throw Error(pkg)
    const color = colors[Math.min(column, headings.length - 1)]
    const body = rect(x - 180, y - 84, 132, 30, '#edf2f9', '#96a8bd') +
      text(x - 167, y - 63, '«package»', 15, 'start', color) +
      rect(x - 180, y - 54, 360, 128, 'white', '#96a8bd') +
      rect(x - 180, y - 54, 5, 128, color, 'none') +
      text(x - 162, y - 19, pkg, 17, 'start', '#172c45', 700, 330) +
      (type.length > 43 && type.endsWith('RepositoryAdapter')
        ? text(x - 162, y + 6, type.slice(0, -17), 16, 'start', '#24364a', 500, 330) +
          text(x - 162, y + 26, 'RepositoryAdapter', 16, 'start', '#24364a', 500, 330)
        : text(x - 162, y + 18, type, 17, 'start', '#24364a', 500, 330)) +
      text(x - 162, y + 52, purpose, 16, 'start', '#475d76')
    boxes.push({ name, x, y: y + 10, w: 360, h: 128, body, java, type, pkg })
  }
  function uses(from, to) {
    const a = boxes.find(b => b.name === from), b = boxes.find(b => b.name === to)
    const imported = 'import com.municipal.rbaccore.' + b.pkg + '.'
    if (![b.type, '*'].some(t => a.java.includes(imported + t + ';')) || !a.java.includes(b.type))
      throw Error(a.type + ' 未使用 ' + b.type)
    // 从应用服务的底边折向模型左侧，绕开包名标签。
    if (a.x < b.x && a.y < b.y) {
      backdrop += path([[a.x, a.y + a.h / 2], [a.x, b.y], [b.x - b.w / 2, b.y]], 'open', true)
      return
    }
    const realizes = a.java.includes('implements ' + b.type)
    edges.push([from, to, realizes ? 'triangle' : 'open'])
  }
  const rows = [
    ['configuration', 'ApplicationConfiguration', 'ApplicationConfiguration', '应用配置', 'ApplicationSystem'],
    ['role', 'Role', 'Role', '角色选权', 'Role'],
    ['user', 'User', 'UserManagement', '人员授角', 'User'],
  ]
  rows.forEach(([pkg, type, service, title, entity], i) => {
    folder('api' + i, 0, i, 'api.' + pkg, type + 'Controller', title)
    folder('port' + i, 1, i, 'service.port.' + pkg, service + 'UseCase', '定义输入与结果')
    folder('service' + i, 2, i, prefix + (rich ? '.application.' : '.') + pkg,
      label + service + 'Service', '执行' + title + '用例')
    folder('jpa' + i, last, i, persistence + 'repository', entity + 'JpaRepository', '读写' + entity + 'Entity')
    uses('api' + i, 'port' + i)
    uses('service' + i, 'port' + i)
    if (rich) {
      folder('repo' + i, 3, i, prefix + '.domain.repository', type + 'Repository', '定义领域持久化契约')
      folder('adapter' + i, 4, i, persistence + key, (key === 'ddd' ? '' : label) +
        'Jpa' + type + 'RepositoryAdapter', '在领域与实体之间转换')
      uses('service' + i, 'repo' + i)
      uses('adapter' + i, 'repo' + i)
      uses('adapter' + i, 'jpa' + i)
    } else uses('service' + i, 'jpa' + i)
  })
  folder('entity', last, 3, persistence + 'entity', 'UserEntity', '人员及已授角色')
  uses('jpa2', 'entity')
  if (rich) {
    const full = key === 'fullpower'
    folder('model', 3, 3, prefix + '.domain.model', full ? 'User' : 'UserRoleAssignment',
      full ? '人员自行变更角色' : '计算并返回新人员快照')
    folder('rule', 3, 4, prefix + (full ? '.domain.collaboration' : '.domain.model.policy'),
      full ? 'RoleCatalog' : 'RoleAssignmentPolicy', full ? '按需取得角色和继承信息' : '判断角色授予资格')
    uses('service2', 'model')
    uses('model', 'rule')
    if (full) uses('repo2', 'model')
  } else {
    folder('rule', 2, 3, prefix + (functional ? '.core' : '.security'),
      functional ? 'RoleAssignments' : 'StructuredPersonnelAuthority',
      functional ? '按角色和部门事实计算授撤差量' : '核对操作者资格')
    uses('service2', 'rule')
  }
  const suffix = { structured: 'structured-current', ddd: 'ddd-design' }[key] || key
  await diagram('package-' + suffix, 20 + (last + 1) * 430, height, strategy + ' 后端包图',
    '按层展示人员、角色和应用接入的代表类型。开放箭头指向被依赖的包，空心三角指向代表类实现的接口。', boxes, edges, backdrop)
}
