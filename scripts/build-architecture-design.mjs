import { path, rect, save, strategies, text } from './uml-svg.mjs'
import { architecture, packages } from './uml-architecture.mjs'

const accents = ['#296dc6', '#7550b6', '#137c72', '#b76a21']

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
  step(300, 300, 'Spring WebFlux 路由', 'GET /api/me  与  GET /auth/me', accents[2])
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
