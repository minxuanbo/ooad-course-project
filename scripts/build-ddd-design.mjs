import { readFileSync, readdirSync, mkdirSync, writeFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { svg, text, box, edge, assertGeometry, output, contactSheet } from './uml-svg.mjs'

// 单一设计注册表驱动包图、模块类图和只含差异的顺序图；不生成任何生产Java。
const root = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const directory = resolve(root, 'docs/design')
const design = JSON.parse(readFileSync(resolve(directory, 'ddd-diagrams.json'), 'utf8'))
if (design.coverage.scenarioCount !== design.scenarios.length ||
    design.coverage.classDiagramPairs !== design.entries.length + 1) {
  throw Error('图集计数与场景或模块不一致')
}
if (design.status !== 'IMPLEMENTED') throw Error('图件必须与当前双策略源码同步')
const javaRoot = resolve(root, 'backend/src/main/java/com/municipal/rbaccore')
// 仅核对本脚本绘制的两套实现，避免同名满血模型或函数式类型掩盖缺失的源码。
const javaFiles = readdirSync(javaRoot, { recursive: true })
  .filter(name => !name.split(/[\\/]/).some(part => ['functional', 'fullpower'].includes(part)))
function requireJava(type) {
  const simple = type.includes('.') ? type.slice(0, type.indexOf('.')) : type
  const file = javaFiles.find((name) => name.split(/[\\/]/).at(-1) === `${simple}.java`)
  if (!file) throw Error(`缺少图件对应的Java类型：${type}`)
  return readFileSync(resolve(javaRoot, file), 'utf8')
}
const generated = []
// 全部HTTP用例的覆盖说明和图片使用同一注册表，防止删接口后留下虚假覆盖。
const contract=JSON.parse(readFileSync(resolve(root,'api/openapi.json'),'utf8'))
const actualOperations=Object.entries(contract.paths).flatMap(([path,item])=>
  Object.entries(item).filter(([,op])=>op.operationId).map(([method,op])=>({path,method:method.toUpperCase(),operationId:op.operationId})))
if(design.coverage.http.length!==actualOperations.length)throw Error('HTTP覆盖数量与OpenAPI不一致')
for(const actual of actualOperations) {
  const row=design.coverage.http.find(x=>x.operationId===actual.operationId)
  if(!row||row.path!==actual.path||row.method!==actual.method)throw Error('HTTP覆盖遗漏：'+actual.operationId)
  const [port,method]=row.useCase.split('.')
  if(!requireJava(port).includes(method+'('))throw Error('覆盖表用例方法不存在：'+row.useCase)
}
const backendPath=resolve(root,'docs/backend-design.md')
const backend=readFileSync(backendPath,'utf8')
const start='<!-- GENERATED: backend-coverage -->',end='<!-- END: backend-coverage -->'
if(!backend.includes(start)||!backend.includes(end))throw Error('缺少覆盖表生成边界')
// 同一标识可在类图和差异图中出现，索引优先跳转到后面的具体调用片段。
const headings = new Map(
  [...backend.matchAll(/^#{4,5} (.+)（([a-z-]+)）$/gm)].map(([, title, id]) => [id, title]),
)
function fragmentLinks(fragments) {
  return fragments.split(' / ').map(fragment => {
    const id = fragment.replace('（类图）', '')
    if (!/^[a-z-]+$/.test(id)) return fragment
    const title = headings.get(id)
    if (!title) throw Error('覆盖表缺少对应图件标题：' + id)
    const anchor = title.toLowerCase().replaceAll(' ', '-') + id
    return '[' + title + '](#' + anchor + ')'
  }).join(' / ')
}
const rows=['| HTTP操作 | 用例方法 | 差异图或省略理由 | 核对结论 |','| --- | --- | --- | --- |',
  ...design.coverage.http.map(x=>`| \`${x.method} ${x.path}\` | \`${x.useCase}\` | ${fragmentLinks(x.fragments)} | ${x.reason} |`)]
writeFileSync(backendPath,backend.slice(0,backend.indexOf(start))+start+'\n'+rows.join('\n')+'\n'+backend.slice(backend.indexOf(end)))
async function emit(name, document) {
  await output(directory, name, document)
  generated.push(name)
}
mkdirSync(directory, { recursive: true })

// 包图是UML包依赖图；类图/顺序图skill不替代包图语义。框内列包职责而非伪造Java类。
async function packageDiagram(ddd) {
  const boxes = ddd
    ? [
        {
          id: 'api',
          x: 30,
          y: 110,
          w: 440,
          h: 170,
          title: '«package» api',
          fields: ['auth/identity/user/role/resource', 'department/audit/onboarding/shared'],
          methods: [],
        },
        {
          id: 'port',
          x: 600,
          y: 110,
          w: 600,
          h: 170,
          title: '«package» service.port',
          fields: ['UseCase / Command / Query / Result'],
          methods: [],
        },
        {
          id: 'config',
          x: 1340,
          y: 110,
          w: 460,
          h: 170,
          title: '«package» config/bootstrap',
          fields: ['互斥策略装配 / 三种启动入口'],
          methods: [],
        },
        {
          id: 'app',
          x: 600,
          y: 470,
          w: 600,
          h: 230,
          title: '«package» ddd.application',
          fields: ['auth/identity/user/role/resource', 'department/audit/importing/bootstrap/security/onboarding'],
          methods: ['同层support：结果装配/错误翻译'],
          center: true,
        },
        {
          id: 'repo',
          x: 1340,
          y: 470,
          w: 460,
          h: 230,
          title: '«package» ddd.domain.repository',
          fields: ['仅领域模型输入输出'],
          methods: [
            'User/Role/Permission/ApiResource/System',
            'Organization/Authorization/Initialization',
          ],
        },
        {
          id: 'model',
          x: 1340,
          y: 900,
          w: 460,
          h: 190,
          title: '«package» ddd.domain.model',
          fields: ['聚合 / 值 / DomainPage / 事实', 'policy：纯领域判断'],
          methods: [],
        },
        {
          id: 'adapter',
          x: 600,
          y: 900,
          w: 600,
          h: 190,
          title: '«package» infrastructure.persistence.ddd',
          fields: ['领域仓储适配器及JpaDomainMapper'],
          methods: [],
        },
        {
          id: 'jpa',
          x: 30,
          y: 900,
          w: 440,
          h: 190,
          title: '«package» infrastructure',
          fields: ['persistence.entity/repository', 'security/web/logging/excel'],
          methods: [],
        },
      ]
    : [
        {
          id: 'config',
          x: 30,
          y: 110,
          w: 440,
          h: 170,
          title: '«package» config/bootstrap',
          fields: ['RuntimeConfiguration / 启动命令'],
          methods: [],
        },
        {
          id: 'api',
          x: 600,
          y: 110,
          w: 600,
          h: 170,
          title: '«package» api',
          fields: ['Controller / dto / vo / shared'],
          methods: [],
        },
        {
          id: 'port',
          x: 600,
          y: 410,
          w: 600,
          h: 190,
          title: '«package» service.port',
          fields: ['用例、支撑接口与输入输出'],
          methods: [],
        },
        {
          id: 'structured',
          x: 600,
          y: 820,
          w: 600,
          h: 220,
          title: '«package» service.structured',
          fields: [
            '事务脚本 / 授权与范围 / 根锁和K',
            'auth/identity/user/role/resource/department',
            'audit/importing/bootstrap/security/onboarding',
          ],
          methods: [],
          center: true,
        },
        {
          id: 'infra',
          x: 1340,
          y: 410,
          w: 460,
          h: 270,
          title: '«package» infrastructure',
          fields: ['persistence.entity/repository', 'security/web/logging/excel'],
          methods: ['不调用具体业务实现'],
        },
      ]
  const edges = ddd
    ? [
        {
          from: 'api',
          to: 'port',
          points: [
            [470, 200],
            [600, 200],
          ],
        },
        {
          from: 'app',
          to: 'port',
          points: [
            [900, 470],
            [900, 280],
          ],
        },
        {
          from: 'config',
          to: 'app',
          points: [
            [1340, 200],
            [1270, 200],
            [1270, 560],
            [1200, 560],
          ],
        },
        {
          from: 'app',
          to: 'repo',
          points: [
            [1200, 540],
            [1340, 540],
          ],
        },
        {
          from: 'app',
          to: 'model',
          points: [
            [1200, 650],
            [1240, 650],
            [1240, 1030],
            [1340, 1030],
          ],
        },
        {
          from: 'repo',
          to: 'model',
          points: [
            [1570, 700],
            [1570, 900],
          ],
        },
        {
          from: 'adapter',
          to: 'repo',
          points: [
            [1200, 970],
            [1290, 970],
            [1290, 630],
            [1340, 630],
          ],
        },
        {
          from: 'adapter',
          to: 'model',
          points: [
            [1200, 1065],
            [1340, 1065],
          ],
        },
        {
          from: 'adapter',
          to: 'jpa',
          points: [
            [600, 990],
            [470, 990],
          ],
        },
        {
          from: 'jpa',
          to: 'port',
          points: [
            [470, 1020],
            [520, 1020],
            [520, 230],
            [600, 230],
          ],
        },
      ]
    : [
        {
          from: 'config',
          to: 'api',
          points: [
            [470, 195],
            [600, 195],
          ],
        },
        {
          from: 'api',
          to: 'port',
          points: [
            [900, 280],
            [900, 410],
          ],
        },
        {
          from: 'structured',
          to: 'port',
          points: [
            [900, 820],
            [900, 600],
          ],
        },
        {
          from: 'structured',
          to: 'infra',
          points: [
            [1200, 920],
            [1270, 920],
            [1270, 580],
            [1340, 580],
          ],
        },
        {
          from: 'infra',
          to: 'port',
          points: [
            [1340, 480],
            [1200, 480],
          ],
        },
        {
          from: 'config',
          to: 'structured',
          points: [
            [250, 280],
            [250, 920],
            [600, 920],
          ],
        },
      ]
  assertGeometry(boxes, edges)
  await emit(
    ddd ? 'package-ddd-design' : 'package-structured-current',
    svg(
      1840,
      1160,
      ddd ? 'DDD · 包图' : '结构化 · 包图',
      '文件夹形框表示包，虚线空心箭头表示包依赖；具体类型的接口实现关系见类图。',
      edges.map(edge).join('') + boxes.map((b) => {
        const tabWidth = Math.min(b.w - 20, Math.max(b.w * 0.6, 250, b.title.length * 11))
        return `<path d="M${b.x},${b.y + 42}V${b.y}h${tabWidth}v42h${b.w - tabWidth}v${b.h - 42}H${b.x}Z" fill="${b.center ? '#eef5ff' : 'white'}" stroke="#223046" stroke-width="1.5"/>` +
          text(b.x + 12, b.y + 28, b.title, 21, 'start', tabWidth - 24) +
          [...b.fields, ...b.methods].map((line, i) => text(b.x + 14, b.y + 80 + i * 30, line, 19, 'start', b.w - 28)).join('')
      }).join(''),
    ),
  )
}
await packageDiagram(false)
await packageDiagram(true)

function identityOperations(source, names) {
  return names.map((name) => {
    const declaration = source.match(
      new RegExp(`^ +(?:public +)?(?:default +)?(static +)?([\\w.<>?, ]+) +${name}\\(([^)]*)\\)\\s*[;{]`, 'm'),
    )
    if (!declaration) throw Error(`身份类图缺少方法声明：${name}`)
    const [, staticModifier, result, parameters] = declaration
    const args = parameters.trim() ? parameters.split(',').map((value) => value.trim().split(/\s+/).at(-1)) : []
    const shownArgs = args.length > 3 ? [...args.slice(0, 2), '…'] : args
    const resultType = result.replace(/\b(?:[a-z]\w*\.)+(?=[A-Z])/g, '')
    return `+ ${name}(${shownArgs.join(', ')}): ${resultType}${staticModifier ? ' {static}' : ''}`
  })
}

async function applicationIdentityDiagram(ddd) {
  const strategy = ddd ? 'DDD' : 'structured'
  const service = (ddd ? 'Ddd' : 'Structured') + 'ApplicationIdentityService'
  const port = 'ApplicationIdentityUseCase'
  const serviceSource = requireJava(service)
  const portSource = requireJava(port)
  if (!serviceSource.includes(`implements ${port}`)) throw Error(`身份类图实现关系失效：${service}`)
  const names = ['login', 'current', 'allowed', 'user', 'logout', 'departments', 'departmentUsers', 'apiPermissions', 'apiAllowed']

  const collaborators = [
    { id: 'authentication', role: 'authentication', type: 'AuthenticationUseCase', operations: ['verify', 'requireForSystem'], x: 20, y: 105 },
    { id: 'tokens', role: 'tokens', type: 'IdentityTokenStore', operations: ['issueForSystem', 'requireForSystem', 'revoke'], x: 1470, y: 105 },
    { id: 'views', role: 'views',
      type: ddd ? 'DddApplicationViewReader' : 'StructuredApplicationViewReader',
      operations: ['requireAccess', 'view'], x: 20, y: 415 },
    { id: 'scope', role: ddd ? 'organizations' : 'scope',
      type: ddd ? 'OrganizationRepository' : 'StructuredDepartmentScopeService',
      operations: ddd ? ['trustedRoot'] : ['trustedRootId'], x: 20, y: 670 },
    { id: 'catalog', role: 'operations', type: 'ApiOperationCatalog', operations: ['find', 'loginPermission', 'apiCodes'], x: 1470, y: 415 },
    { id: 'versions', role: 'versions', type: 'AuthorizationVersion',
      operations: ['current'], x: 1470, y: 670 },
    { id: 'directory', role: 'directory', type: 'IdentityDirectoryGateway', operations: ['department', 'departments', 'users'], x: 645, y: 1030 },
  ]
  const fields = collaborators.filter(({ role }) => role).map(({ role, type }) => {
    if (!new RegExp(`\\b${type} ${role};`).test(serviceSource))
      throw Error(`身份类图字段失效：${service}.${role}`)
    return `- ${role}: ${type}`
  })
  if (ddd && !requireJava('DddApplicationViewReader').includes('ApplicationAuthorizationPolicy.exported('))
    throw Error(`身份类图策略调用失效：${service}`)
  const resultSource = requireJava('ApplicationIdentityResult')
  if (!resultSource.includes('Map<String, List<RbacCatalog.Route>> permissionApis') ||
      !serviceSource.includes('identity.allowsRoute('))
    throw Error(`身份类图路由投影失效：${service}`)

  const boxes = [
    { id: 'service', x: 645, y: 385, w: 700, h: 556, title: service, fields, methods: identityOperations(serviceSource, names), center: true },
    { id: 'port', x: 645, y: 105, w: 700, h: 185, title: `«interface» ${port}`, methods: identityOperations(portSource, names.slice(0, 2)) },
    { id: 'result', x: 20, y: 920, w: 500, h: 155, title: 'ApplicationIdentityResult',
      fields: ['- permissionApis: Map<String, List<RbacCatalog.Route>>'],
      methods: identityOperations(resultSource, ['allowsRoute']) },
    ...(ddd ? [{ id: 'codes', x: 1470, y: 920, w: 500, h: 192,
      title: 'ApplicationAuthorities', fields: ['- granted: List<String>'],
      methods: identityOperations(requireJava('ApplicationAuthorities'), ['recognizes', 'allows']) }] : []),
    ...collaborators.map(({ id, type, operations, x, y }) => {
      const source = requireJava(type)
      const title = (new RegExp(`\\binterface ${type}\\b`).test(source) ? '«interface» ' : '') + type
      return { id, x, y, w: id === 'directory' ? 700 : 500, h: 128 + operations.length * 28,
        title, methods: identityOperations(source, operations) }
    }),
  ]
  const edges = [
    { from: 'service', to: 'port', kind: 'realization', points: [[995, 385], [995, 290]] },
    { from: 'service', to: 'result', points: [[645, 859], [580, 859], [580, 995], [520, 995]] },
    ...(ddd ? [{ from: 'service', to: 'codes', kind: 'dependency',
      points: [[1345, 859], [1400, 859], [1400, 995], [1470, 995]] }] : []),
    ...collaborators.map(({ id: to, role, x, y }) => {
      if (to === 'directory') return { from: 'service', to, kind: 'association',
        points: [[995, 941], [995, y]], role: [979, 985, role, 16, 'end'] }
      const left = x === 20
      const serviceEdge = left ? 645 : 1345
      const collaboratorEdge = left ? 520 : 1470
      const mid = (serviceEdge + collaboratorEdge) / 2
      if (y === 105) return { from: 'service', to, kind: 'association',
        points: [[serviceEdge, 435], [mid, 435], [mid, 235], [collaboratorEdge, 235]],
        role: [mid - 12, 340, role, 16, 'end'] }
      return { from: 'service', to, kind: role ? 'association' : 'dependency',
        points: [[serviceEdge, y + 100], [collaboratorEdge, y + 100]],
        ...(role ? { role: [mid, y + 82, role, 16, 'middle', 105] } : {}) }
    }),
  ]
  assertGeometry(boxes, edges)
  await emit(`class-${strategy.toLowerCase()}-application-identity`, svg(1990, 1280,
    `${strategy} · 通用应用身份类图`,
    'Service实现九项身份用例。投影读取器负责准入和装配，授权版本走共享端口。',
    edges.map(edge).join('') + boxes.map(box).join('')))
}
await applicationIdentityDiagram(false)
await applicationIdentityDiagram(true)

for (const item of design.entries) {
  const serviceSource = requireJava(item.service)
  const repositorySource = requireJava(item.repository)
  const supportSource = requireJava(item.policy)
  const administrator = item.administratorRepository
  if (administrator &&
      (!serviceSource.includes(`${administrator.type} ${administrator.role};`) ||
       !requireJava(administrator.type).includes('find(')))
    throw Error(`应用配置类图的管理员事实来源失效：${item.service}`)
  if (item.loginCatalog &&
      (!serviceSource.includes('ApiOperationCatalog operations;') ||
       !requireJava('ApiOperationCatalog').includes('loginCodeFor(')))
    throw Error(`图件登录配置来源失效：${item.service}`)
  requireJava(item.model)
  const adapterSource = requireJava(item.adapter)
  const adapterFields = [...adapterSource.matchAll(/private\s+final\s+([\w.<>?, ]+)\s+(\w+)\s*;/g)]
    .map((match) => `- ${match[2]}: ${match[1]}`)
  if (!adapterFields.length) throw Error(`适配器缺少真实字段：${item.adapter}`)
  const adapterHeight = Math.max(215, 84 + (adapterFields.length + item.repoMethods.length) * 28)
  const portRoot = resolve(root, 'backend/src/main/java/com/municipal/rbaccore/service/port')
  const portFile = readdirSync(portRoot, { recursive: true }).find((value) =>
    value.split(/[\\/]/).at(-1) === item.port + '.java',
  )
  if (!portFile) throw Error(`共用契约不存在：${item.port}`)
  const portSource = readFileSync(resolve(portRoot, portFile), 'utf8')
  for (const operation of item.serviceMethods) {
    const method = operation.match(/^\+ (\w+)\(/)?.[1]
    if (!method || !portSource.includes(method + '(') || !serviceSource.includes(method + '('))
      throw Error(`图件方法不符合共用接口或实际用例：${item.service}/${operation}`)
  }
  for (const [type, source, methods] of [
    [item.repository, repositorySource, item.repoMethods],
    [item.policy, supportSource, item.policyMethods],
  ]) {
    for (const operation of methods) {
      const method = operation.match(/^[+~] (\w+)\(/)?.[1]
      if (!method || !source.includes(method + '(')) throw Error(`图件方法已失效：${type}/${operation}`)
    }
  }
  const storageType = {
    UserRepository: 'UserJpaRepository',
    RoleRepository: 'RoleJpaRepository',
    ConstraintRuleRepository: 'RoleConstraintJpaRepository',
    PermissionRepository: 'PermissionJpaRepository',
    ApiResourceRepository: 'ApiResourceJpaRepository',
    ApplicationSystemRepository: 'ApplicationSystemJpaRepository',
    OnboardingRepository: 'ApplicationSystemJpaRepository',
    OrganizationRepository: 'DepartmentJpaRepository',
    AuthorizationRepository: 'UserJpaRepository',
    InitializationRepository: 'ImportSourceJpaRepository',
    AuditQueryGateway: 'MongoAuditStore',
    DddScope: 'DepartmentJpaRepository',
  }[item.repository]
  if (!storageType) throw Error(`缺少适配器的技术存储来源：${item.repository}`)
  requireJava(storageType)
  const boxes = [
    {
      id: 'service',
      x: 580,
      y: 400,
      w: 640,
      h: 320,
      title: item.service,
      fields: [
        `- ${item.repoRole || 'repository'}: ${item.repository}`,
        ...(item.supportRole ? [`- ${item.supportRole}: ${item.policy}`] : []),
        ...(administrator ? [`- ${administrator.role}: ${administrator.type}`] : []),
        ...(item.loginCatalog ? ['- operations: ApiOperationCatalog'] : []),
      ],
      methods: item.serviceMethods,
      center: true,
    },
    {
      id: 'port',
      x: 580,
      y: 105,
      w: 640,
      h: 190,
      title: '«interface» ' + item.port,
      fields: [],
      methods: item.serviceMethods.slice(0, 2),
    },
    {
      id: 'repo',
      x: 20,
      y: 405,
      w: 450,
      h: 285,
      title: (item.repositoryInterface === false ? '' : '«interface» ') + item.repository,
      fields: [],
      methods: item.repoMethods,
    },
    {
      id: 'model',
      x: 1330,
      y: 405,
      w: 450,
      h: Math.max(345, 110 + (item.fields.length + item.methods.length) * 28),
      title: item.model,
      fields: item.fields,
      methods: item.methods,
    },
    {
      id: 'policy',
      x: 580,
      y: 850,
      w: 640,
      h: Math.max(item.id === 'department' ? 270 : 195, 112 + item.policyMethods.length * 28),
      title: (item.supportRole && item.supportInterface !== false ? '«interface» ' : '') + item.policy,
      fields: [],
      methods: item.policyMethods,
    },
    {
      id: 'adapter',
      x: 20,
      y: 850,
      w: 450,
      h: adapterHeight,
      title: item.adapter,
      fields: adapterFields,
      methods: item.repoMethods,
    },
  ]
  const edges = [
    {
      from: 'service',
      to: 'port',
      kind: 'realization',
      points: [
        [900, 400],
        [900, 295],
      ],
    },
    {
      from: 'service',
      to: 'repo',
      kind: 'association',
      points: [
        [580, 550],
        [470, 550],
      ],
      role: [482, 531, item.repoRole || 'repository', 16, 'start', 94],
    },
    {
      from: 'service',
      to: 'model',
      points: [
        [1220, 550],
        [1330, 550],
      ],
    },
    {
      from: 'service',
      to: 'policy',
      kind: item.supportRole ? 'association' : 'dependency',
      points: [
        [900, 720],
        [900, 850],
      ],
      ...(item.supportRole ? { role: [750, 788, item.supportRole] } : {}),
    },
    {
      from: 'adapter',
      to: 'repo',
      kind: 'realization',
      points: [
        [245, 850],
        [245, 690],
      ],
    },
  ]
  if (item.repositoryInterface === false) {
    boxes.pop()
    edges.pop()
  }
  if (administrator) {
    boxes.push({ id: 'administrator', x: 1330, y: 850, w: 450, h: 170,
      title: `«interface» ${administrator.type}`, methods: [administrator.method] })
    edges.push({ from: 'service', to: 'administrator', kind: 'association',
      points: [[1220, 680], [1275, 680], [1275, 930], [1330, 930]],
      role: [1260, 800, administrator.role, 16, 'end'] })
  }
  if (item.loginCatalog) {
    boxes.push({ id: 'loginCatalog', x: 1330, y: 105, w: 450, h: 170,
      title: '«interface» ApiOperationCatalog', methods: ['+ loginCodeFor(system): Optional<String>'] })
    edges.push({ from: 'service', to: 'loginCatalog', kind: 'association',
      points: [[1220, 447], [1275, 447], [1275, 190], [1330, 190]],
      role: [1260, 325, 'operations', 16, 'end'] })
  }
  assertGeometry(boxes, edges)
  await emit(
    'class-ddd-' + item.id,
    svg(
      1820,
      Math.max(item.id === 'department' ? 1175 : 1120, 850 + 132 + item.policyMethods.length * 28, 890 + adapterHeight),
      'DDD · ' + item.title + '类图',
      'Service居中。只展示当前实现的关键成员；字段为关联，局部/返回类型为依赖。',
      edges.map(edge).join('') + boxes.map(box).join(''),
    ),
  )
}

// 每次调用有独立接收执行条；只画成功差异片段，共同前置/后置与异常翻译不重复。
// 执行条宽 14，递归调用叠放半条宽度。消息只在执行条边缘落笔。
const halfBar = 7
function messageMethod(label) {
  return label.match(/(?:^|=\s*)([A-Za-z_]\w*)\(/)?.[1]
}

function decisionMethods(view) {
  return view.calls.slice(1).map(([, , label]) => messageMethod(label))
}

// 忽略类型名、变量名和参数拼写，比较调用方向、参与者复用、创建和分支范围。
function interactionShape(view) {
  const order = new Map([[1, 0]])
  function index(id) {
    if (!order.has(id)) order.set(id, order.size)
    return order.get(id)
  }
  const calls = view.calls.slice(1).map(([from, to, , kind]) => [index(from), index(to), kind])
  const frames = ['loops', 'opts', 'alts'].map(key =>
    (view[key] ?? []).map(({first, last, elseFirst, elseLast}) => [first, last, elseFirst, elseLast]))
  return JSON.stringify([calls, frames])
}

for (const scenario of design.scenarios) {
  if (interactionShape(scenario.structured) === interactionShape(scenario.ddd))
    throw Error('协作次序相同，应改用文字比较：' + scenario.id)
  const source = readFileSync(
    resolve(root, 'backend/src/main/java/com/municipal/rbaccore', scenario.source),
    'utf8',
  )
  if (!source.includes(scenario.anchor)) throw Error(`结构化图源锚点已失效：${scenario.id}`)
  if (!requireJava(scenario.dddSource).includes(scenario.dddAnchor + '('))
    throw Error(`DDD图源锚点已失效：${scenario.id}`)
  for (const variant of ['structured', 'ddd']) {
    const data = scenario[variant]
    const names = ['obj: 调用者', ...data.lifelines]
    if (names.some((value) => design.sharedSequenceExcluded.some((word) => value.includes(word))))
      throw Error(`差异图含共同技术参与者：${scenario.id}`)
    for (let i = 1; i < names.length; i++) {
      const format = data.meta?.includes(i) ? /^\w+$/ : /^\w+: \w+(?:\.\w+)?$/
      if (!format.test(names[i]) || !data.calls.some(([from, to]) => i === from || i === to))
        throw Error(`生命线命名错误或没有消息：${scenario.id}/${names[i]}`)
    }
    const createdAt = new Map()
    for (let i = 0; i < data.calls.length; i++) {
      const [, receiver, label, kind] = data.calls[i]
      const type=names[receiver].split(':').at(-1).trim()
      const java=requireJava(type)
      const method = messageMethod(label)
      if(!method)throw Error('消息缺少真实方法：'+scenario.id+'/'+label)
      if (kind === 'create') {
        if (method !== type.split('.').at(-1) || !java.includes(method + '(') ||
            data.meta?.includes(receiver) || data.calls.slice(0, i).some(([from, to]) => from === receiver || to === receiver))
          throw Error(`创建消息与类型或生命线起点不一致：${scenario.id}/${label}`)
        createdAt.set(receiver, i)
        continue
      }
      const inherited=/extends\s+(?:JpaRepository|JpaSpecificationExecutor)/.test(java)&&
        ['findById','findAll','findAllById','save','saveAndFlush','count'].includes(method)
      const lombokSetter=method.startsWith('set')&&/@(?:lombok\.)?Setter\b/.test(java)&&
        new RegExp('\\b'+method[3].toLowerCase()+method.slice(4)+'\\s*[;=]').test(java)
      const loginLookup=type==='UserJpaRepository' && java.includes('UserLoginLookup') &&
        requireJava('UserLoginLookup').includes(method+'(')
      if(!java.includes(method+'(')&&!inherited&&!lombokSetter&&!loginLookup)
        throw Error('消息方法不属于接收对象：'+type+'/'+method)
      const isStatic = new RegExp(`\\bstatic\\s+[^;={}]*\\b${method}\\(`).test(java)
      if (isStatic !== Boolean(data.meta?.includes(receiver)))
        throw Error(`静态调用与MetaClass不一致：${scenario.id}/${type}.${method}`)
    }
    const other = scenario[variant === 'ddd' ? 'structured' : 'ddd']
    if (!data.focus || data.focus === other.focus || !decisionMethods(data).includes(data.decision)
        || decisionMethods(other).includes(data.decision)) {
      throw Error('缺少可定位的独有决策或协作：' + scenario.id + '/' + variant)
    }
    const centers = names.map((_, i) => 110 + i * 480)
    const width = Math.max(centers.at(-1) + 210, data.notes?.length ? centers[1] + 760 : 0)
    const y = (i) => 245 + i * 170
    const finalMessage = y(data.calls.length - 1)
    const loops = data.loops ?? []
    const loopBottom = loop => {
      const nestedOpt = data.opts?.some(opt => opt.first >= loop.first && opt.last === loop.last)
      const inner = loops.filter(other => other.first > loop.first && other.last === loop.last)
      return Math.max(y(loop.last) + (nestedOpt ? 100 : 85), ...inner.map(child => loopBottom(child) + 12))
    }
    const notesTop = Math.max(finalMessage + 90,
      ...(data.loops || []).map((loop) => loopBottom(loop) + 20),
      ...(data.opts || []).map((opt) => y(opt.last) + 100),
      ...(data.alts || []).map((alt) => y(alt.elseLast) + 120))
    const end = data.notes?.length ? notesTop + 140 : finalMessage + 155
    const bars = [
      { who: 0, x: centers[0], top: 210, bottom: end },
      { who: 1, x: centers[1], top: y(0), bottom: end - 25 },
    ]
    for (let i = 1; i < data.calls.length; i++) {
      const [from, to, , kind] = data.calls[i]
      if (kind === 'create') continue
      const next = data.calls[i + 1]
      const createsObject = next?.[0] === to && next?.[3] === 'create'
      bars.push({
        who: to,
        x: centers[to] + (from === to ? halfBar : 0),
        top: y(i),
        bottom: y(createsObject ? i + 1 : i) + 60,
        nested: from === to,
      })
    }
    let body = ''
    for (const loop of loops) {
      const parents = loops.filter(other => other.first < loop.first && other.last >= loop.last)
      const left = 25 + 10 * parents.length
      const nestedOpt = (data.opts || []).some((opt) => opt.first === loop.first && opt.last <= loop.last)
      const top = y(loop.first) - (nestedOpt ? 105 : 65),
        bottom = loopBottom(loop)
      for (const b of bars.filter(
        (b) =>
          b.who !== 0 &&
          !(b.who === 1 && !b.nested) &&
          b.top >= y(loop.first) &&
          b.top <= y(loop.last),
      )) {
        if (b.top <= top || b.bottom >= bottom) throw Error('loop未完整包含接收执行条')
      }
      body += `<rect x="${left}" y="${top}" width="${width - 2 * left}" height="${bottom - top}" fill="#f8fafc" stroke="#91a2b7"/><path d="M${left},${top + 30}h70v-30" fill="none" stroke="#91a2b7"/>${text(left + 10, top + 22, 'loop', 16)}${text(centers[1] + 26, top + 22, loop.text, 16)}`
    }
    for (const opt of data.opts || []) {
      const top=y(opt.first)-70,bottom=y(opt.last)+80
      if(opt.first<1||opt.last>=data.calls.length)throw Error('opt索引失效：'+scenario.id)
      body += `<rect x="45" y="${top}" width="${width-90}" height="${bottom-top}" fill="none" stroke="#91a2b7"/><path d="M45,${top+28}h60v-28" fill="none" stroke="#91a2b7"/>${text(55,top+20,'opt',15)}${text(centers[1]+26,top+20,opt.text,16)}`
    }
    for(const alt of data.alts || []) {
      const top=y(alt.first)-65,divider=y(alt.elseFirst)-75,bottom=y(alt.elseLast)+100
      if(alt.first<1||alt.last>=alt.elseFirst||alt.elseLast>=data.calls.length)throw Error('alt索引失效：'+scenario.id)
      if(y(alt.last)+60>=divider)throw Error('alt分界切入接收执行条：'+scenario.id)
      body += `<rect x="25" y="${top}" width="${width-50}" height="${bottom-top}" fill="none" stroke="#91a2b7"/><path d="M25,${top+30}h65v-30 M25,${divider}H${width-25}" fill="none" stroke="#91a2b7"/>${text(35,top+22,'alt',16)}${text(centers[1]+26,top+22,alt.text,16)}${text(centers[1]+26,divider+22,alt.elseText,16)}`
    }
    body += centers
      .map((x, i) => {
        const meta = (data.meta || []).includes(i)
        const top = createdAt.has(i) ? y(createdAt.get(i)) - 32 : 100
        return `<path d="M${x},${top + 65}V${end + 20}" stroke="#9aa7b7" stroke-dasharray="7 6"/><rect x="${x - (i ? 170 : 90)}" y="${top}" width="${i ? 340 : 180}" height="65" fill="white" stroke="#223046"/>${meta ? text(x, top + 26, '«MetaClass»', 17, 'middle') + text(x, top + 51, ': ' + names[i], 20, 'middle', 318) : text(x, top + 39, names[i], 19, 'middle', i ? 318 : 160)}`
      })
      .join('')
    body += bars
      .map(
        (b) =>
          `<rect x="${b.x - halfBar}" y="${b.top}" width="${2 * halfBar}" height="${b.bottom - b.top}" fill="white" stroke="#223046"/>`,
      )
      .join('')
    for(const note of data.notes || []) {
      const left=centers[note.who]+30, top=notesTop
      const height=30+note.lines.length*25
      const noteWidth=note.width ?? 660
      if(top+height>=end-25)throw Error('说明压到执行条结尾：'+scenario.id)
      body += `<rect x="${left}" y="${top}" width="${noteWidth}" height="${height}" fill="#fffbea" stroke="#b6a56d"/>${note.lines.map((line,i)=>text(left+12,top+25+i*25,line,16,'start',noteWidth-24)).join('')}`
    }
    let callNumber = 0
    for (let i = 0; i < data.calls.length; i++) {
      const [from, to, label, kind] = data.calls[i]
      // 维护者图仅以真实入口开始，不在其他用例重画共同的最终保护调用。
      const guardEntry = scenario.id === 'maintenance' && i === 0 && label === 'retainOne()'
      if (!guardEntry && design.sharedSequenceExcluded.some((word) => label.includes(word)))
        throw Error(`差异图含共同流程：${label}`)
      const receiver = bars.find((b) => b.who === to && b.top === y(i))
      const sender = bars.find(
        (b) => b.who === from && b.top <= y(i) && b.bottom >= y(i) && !b.nested,
      )
      if (kind === 'create' && sender) {
        const right = to > from
        const x1 = sender.x + (right ? halfBar : -halfBar), x2 = centers[to] + (right ? -170 : 170)
        body += `<path d="M${x1},${y(i)}H${x2}" stroke="#223046" stroke-dasharray="8 5" marker-end="url(#open)"/>${text(Math.min(x1, x2) + 12, y(i) - 14, '«create» ' + label, 18, 'start', Math.abs(x2 - x1) - 24)}`
        continue
      }
      if (!receiver || !sender) throw Error(`调用未吸附执行条：${scenario.id}/${label}`)
      callNumber++
      if (from === to) {
        const start = sender.x + halfBar
        const tip = receiver.x + halfBar
        if (receiver.x - halfBar !== sender.x || receiver.top - 22 <= sender.top ||
            receiver.bottom >= sender.bottom || !receiver.nested)
          throw Error('自调用须叠放在主执行条上，且完全位于调用期间：' + scenario.id)
        body += `<path d="M${start},${y(i) - 22}h65V${receiver.top}H${tip}" fill="none" stroke="#223046" marker-end="url(#filled)"/>${text(start + 78, y(i) - 8, callNumber + ' ' + label, 17, 'start', width - start - 110)}`
      } else {
        const right = to > from
        const x1 = sender.x + (right ? halfBar : -halfBar),
          x2 = receiver.x + (right ? -halfBar : halfBar)
        body += `<path d="M${x1},${y(i)}H${x2}" stroke="#223046" marker-end="url(#filled)"/>${text(Math.min(x1, x2) + 12, y(i) - 14, callNumber + ' ' + label, 18, 'start', Math.abs(x2 - x1) - 24)}`
      }
    }
    await emit(
      'sequence-' + scenario.id + '-' + variant,
      svg(
        width,
        end + 70,
        scenario.title + ' · ' + (variant === 'ddd' ? 'DDD差异' : 'Structured差异'),
        data.focus + '。',
        body,
      ),
    )
  }
}
writeFileSync(
  resolve(directory, 'ddd-generated-manifest.json'),
  JSON.stringify({ status: design.status, generated }, null, 2) + '\n',
)
if (process.env.UML_CONTACT_SHEET)
  await contactSheet(directory, generated, process.env.UML_CONTACT_SHEET)
process.stdout.write(
  `Generated ${generated.length} SVG + PNG pairs; package/class geometry, source anchors, sequence scope and activations checked. Open PNGs before delivery.\n`,
)
