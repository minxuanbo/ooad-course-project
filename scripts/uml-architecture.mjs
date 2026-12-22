import { readFileSync } from 'node:fs'
import { diagram, javaName, path, rect, save, source, text } from './uml-svg.mjs'

const colors = ['#2364ad', '#6546ac', '#9c5913', '#107366', '#35557e', '#495b70']

// 层间箭头概括请求路径。编译依赖单独由包图表示。
export async function architecture(functional = false) {
  const layers = [
    ['访问入口', '#eaf4ff', [
      ['Vue 3 管理端', 'Bearer JWT · /api/*'],
      ['受管应用与课程接入服务', '独立受众 · /auth/*'],
      ['离线命令', '资料导入和首次授权'],
    ]],
    ['共享契约', '#f1edff', [
      ['Spring MVC', 'Controller · 输入校验与错误响应'],
      ['service.port', '用例接口 · 命令 · 查询 · 结果'],
      ['bootstrap', 'ImportCommand · BootstrapAuthorizationCommand'],
    ]],
    functional ? ['函数式业务', '#fff4da', [
      ['事务与鉴权', '锁定可信根 · 重新读取身份和目标'],
      ['core 纯函数', '不可变输入 → 变更计划或冲突'],
      ['写回与复核', '应用计划 · 维护者检查 · 约束校验'],
    ]] : ['业务实现', '#fff4da', [
      ['Structured', '事务脚本 → JPA 仓储与托管实体'],
      ['DDD', '领域行为 → 新状态 → 领域仓储'],
      ['FullPower', '聚合按需取数并改变自身 → 领域仓储'],
    ]],
    ['基础设施', '#e2f7ef', [
      [functional ? 'JPA 仓储与实体' : 'JPA 与两套领域仓储适配器', 'MySQL · 业务事实和授权版本'],
      ['Spring Cache', 'Redis · 可选的加密身份投影'],
      ['Spring Data MongoDB', '审计事件和提交序号'],
    ]],
  ]
  let body = ''
  layers.forEach(([name, fill, cells], i) => {
    const y = 110 + 202 * i, color = colors[i]
    body += rect(32, y, 1736, 158, fill, '#c5d2df', 12) +
      text(132, y + 87, name, 23, 'middle', color, 700)
    cells.forEach(([title, detail], j) => {
      const x = 474 + j * 514
      body += rect(x - 240, y + 24, 480, 110, 'white', '#a9bacb', 7) +
        text(x, y + 69, title, 21, 'middle', color, 700, 448) +
        text(x, y + 107, detail, 18, 'middle', '#30465c', 400, 448)
    })
    if (i < 3) body += path([[988, y + 158], [988, y + 202]], 'filled')
  })
  await save('overall-architecture', 1800, 915,
    functional ? '独立函数式后端 · 总体结构' : '统一权限管理系统 · 主工程总体结构',
    functional ? '独立启动 MVC 服务。事务服务负责读写，核心函数只处理传入的值。' :
      '启动时选择一种业务实现。FullPower 的两条 WebFlux 身份查询另见分流图。', body)
}

// 一个包可按业务行多次出现，每条边由对应类的实际导入和类型引用验证。
export async function packages(strategy) {
  const label = javaName(strategy), key = strategy.toLowerCase()
  const rich = ['DDD', 'FullPower'].includes(strategy), functional = key === 'functional'
  const prefix = 'service.' + key, persistence = 'infrastructure.persistence.'
  const headings = ['HTTP 入口', '用例契约', rich ? '应用服务' : '事务服务与规则',
    ...(rich ? ['领域接口与模型', '持久化适配器'] : []), 'JPA 持久化']
  const boxes = [], edges = []
  let backdrop = ''
  headings.forEach((heading, i) => {
    const x = 20 + i * 430
    backdrop += rect(x, 105, 410, 895, '#f5f7fa', '#dce3eb', 9) +
      rect(x + 8, 114, 394, 55, colors[i], 'none', 6) +
      text(x + 205, 150, heading, 21, 'middle', 'white', 700)
  })
  function folder(name, column, row, pkg, type, purpose) {
    const x = 225 + column * 430, y = 283 + row * 200
    const full = pkg + '.' + type
    const java = pkg.startsWith('service.functional.')
      ? readFileSync('functional/backend/src/main/java/com/municipal/rbaccore/' +
        full.replaceAll('.', '/') + '.java', 'utf8') : source(full)
    if (!java.includes('package com.municipal.rbaccore.' + pkg + ';')) throw Error(pkg)
    const color = colors[column]
    const body = rect(x - 180, y - 84, 132, 30, '#edf2f9', '#96a8bd') +
      text(x - 167, y - 63, '«package»', 15, 'start', color) +
      rect(x - 180, y - 54, 360, 128, 'white', '#96a8bd') +
      text(x, y - 19, pkg, 17, 'middle', '#172c45', 700, 338) +
      text(x, y + 18, type, 17, 'middle', color, 500, 334) +
      text(x, y + 52, purpose, 16, 'middle')
    boxes.push({ name, x, y: y + 10, w: 360, h: 128, body, java, type, pkg })
  }
  function uses(from, to) {
    const a = boxes.find(b => b.name === from), b = boxes.find(b => b.name === to)
    const imported = 'import com.municipal.rbaccore.' + b.pkg + '.'
    if (![b.type, '*'].some(t => a.java.includes(imported + t + ';')) || !a.java.includes(b.type))
      throw Error(a.type + ' 未使用 ' + b.type)
    edges.push([from, to])
  }
  const rows = [
    ['user', 'User', 'UserManagement', '人员授角', 'User'],
    ['role', 'Role', 'Role', '角色选权', 'Role'],
    ['onboarding', 'Onboarding', 'Onboarding', '应用接入', 'ApplicationSystem'],
  ]
  rows.forEach(([pkg, type, service, title, entity], i) => {
    folder('api' + i, 0, i, 'api.' + pkg, type + 'Controller', title)
    folder('port' + i, 1, i, 'service.port.' + pkg, service + 'UseCase', '定义输入与结果')
    folder('service' + i, 2, i, prefix + (rich ? '.application.' : '.') + pkg,
      label + service + 'Service', '执行' + title + '用例')
    folder('jpa' + i, headings.length - 1, i, persistence + 'repository', entity + 'JpaRepository', '读写' + entity + 'Entity')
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
  folder('entity', headings.length - 1, 3, persistence + 'entity', 'ApplicationSystemEntity', '应用登记与接入状态')
  uses('jpa2', 'entity')
  if (rich) {
    folder('model', 3, 3, prefix + '.domain.model', 'ApplicationSystem', '维护应用状态')
    uses('repo2', 'model')
  } else {
    folder('rule', 2, 3, prefix + (functional ? '.core' : '.security'),
      functional ? 'OnboardingDecision' : 'StructuredPersonnelAuthority',
      functional ? '校验接入计划' : '核对操作者资格')
    uses('service2', 'rule')
  }
  // 横向补充同一授角用例的差异，避免仅凭类名前缀区分包结构。
  const width = 20 + headings.length * 430
  backdrop += rect(20, 1024, width - 40, 300, '#eef4fb', '#c2d2e6', 9) +
    text(48, 1066, '人员授角 · 业务判断依赖哪些类型', 21, 'start', colors[0], 700)
  function detail(id, column, pkg, type, purpose) {
    folder(id, column, 4.6, pkg, type, purpose)
  }
  if (rich) {
    const full = key === 'fullpower'
    detail('use', 0.25, prefix + '.application.user', label + 'UserManagementService', '准备当前人员和委派事实')
    detail('behavior', 1.95, prefix + '.domain.model', full ? 'User' : 'UserRoleAssignment',
      full ? '人员自行变更角色' : '校验差量并生成新的人员快照')
    detail('decision', 3.65, prefix + (full ? '.domain.collaboration' : '.domain.model.policy'),
      full ? 'RoleCatalog' : 'RoleAssignmentPolicy', full ? '按需提供角色和继承信息' : '判断角色授予资格')
    uses('use', 'behavior')
    uses('behavior', 'decision')
    if (full) {
      detail('catalogRole', 4.85, prefix + '.domain.model', 'Role', '目录返回的领域对象')
      uses('decision', 'catalogRole')
    }
  } else {
    detail('use', 0.25, prefix + '.user', label + 'UserManagementService', '在锁内核对实际增删')
    detail('decision', 1.55, prefix + (functional ? '.core' : '.security'),
      functional ? 'RoleAssignments' : 'StructuredPersonnelAuthority',
      functional ? '返回不可变的授撤计划' : '判断操作者能否管理目标人员')
    detail('person', 2.8, persistence + 'entity', 'UserEntity', '维护人员角色关联')
    uses('use', 'decision')
    // 规则不依赖持久化类型。实体由事务服务写入。
    const left = boxes.find(b => b.name === 'use'), right = boxes.find(b => b.name === 'person')
    if (!left.java.includes('import com.municipal.rbaccore.' + right.pkg + '.' + right.type + ';'))
      throw Error(left.type + ' 未导入 ' + right.type)
    backdrop += path([[left.x, left.y + 64], [left.x, 1304], [right.x, 1304], [right.x, right.y + 64]], 'open', true)
  }
  const suffix = { structured: 'structured-current', ddd: 'ddd-design' }[key] || key
  await diagram('package-' + suffix, width, 1344, strategy + ' · 包依赖',
    '虚线指向被导入的包。每行选取一组代表类型，末行展开应用接入涉及的模型或规则。', boxes, edges, backdrop)
}
