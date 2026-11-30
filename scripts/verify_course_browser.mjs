/** 使用产品构建与本机隔离后端验证统一登录、工作台和课程权限。 */
import { createRequire } from 'node:module'
import fs from 'node:fs/promises'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const require = createRequire(path.join(root, 'frontend/package.json'))
const { chromium, expect } = require('@playwright/test')
const r25Only = process.argv.includes('--r25-only')
const rbacWeb = fixtureOrigin('RBAC_WEB_URL', 'http://127.0.0.1:5173')
const rbacApi = fixtureOrigin('RBAC_API_URL', 'http://127.0.0.1:8081')
const courseWeb = fixtureOrigin('COURSE_WEB_URL', 'http://127.0.0.1:5174')
const courseApi = fixtureOrigin('COURSE_API_URL', 'http://127.0.0.1:8080', true)
const courseIdentity = fixtureOrigin('COURSE_IDENTITY_URL', 'http://127.0.0.1:8085', true)
const output = path.resolve(root, process.env.COURSE_BROWSER_OUTPUT ||
  `.local/course-integration/${r25Only ? 'r25' : 'full'}/browser`)
const password = process.env.UI_FIXTURE_PASSWORD
if (!password) throw Error('请通过环境提供虚构夹具口令')
await fs.mkdir(output, { recursive: true })
const browser = await chromium.launch({ channel: 'chrome', headless: true })
const viewport = { width: 1440, height: 1000 }
const evidence = []
let originalIds, adminToken

/** 真实联调只接受本机服务地址。 */
function fixtureOrigin(name, fallback, allowPrefix = false) {
  const url = new URL(process.env[name] || fallback)
  if (url.protocol !== 'http:' || !['127.0.0.1', 'localhost'].includes(url.hostname) ||
      url.username || url.password || (!allowPrefix && url.pathname !== '/') || url.search || url.hash) {
    throw Error(`${name} 必须为本机 HTTP 地址`)
  }
  return `${url.origin}${url.pathname.replace(/\/+$/, '')}`
}

/** 恢复夹具和定位权限使用真实RBAC接口；演示撤权写入使用RBAC页面。 */
async function rbac(apiPath, method = 'GET', body) {
  const response = await fetch(`${rbacApi}/api${apiPath}`, {
    method, headers: { Authorization: 'Bearer ' + adminToken, 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  if (!response.ok) throw Error(`RBAC夹具操作失败：HTTP${response.status}`)
  return (await response.json()).data
}

/** 从当前完整角色集合中切换指定课程权限，再显式确认整体保存。 */
async function revokeInUi(adminPage, code) {
  await adminPage.getByRole('row').filter({ hasText: 'course-admin' }).getByRole('button', { name: '配置权限' }).click()
  const dialog = adminPage.getByRole('dialog')
  await dialog.getByLabel('所属系统').selectOption('2')
  const label = dialog.locator('.candidate-list label').filter({ hasText: new RegExp(`${code} ·`) })
  await label.getByRole('checkbox').uncheck()
  await dialog.getByRole('button', { name: '保存完整集合', exact: true }).click()
  await dialog.getByRole('button', { name: '确认保存完整集合', exact: true }).click()
  await expect(dialog).not.toBeVisible()
}

/** 提交统一表单并核对真实 HTTP 请求只发送账号与口令字段。 */
async function loginCourse(page, account) {
  await page.goto(`${courseWeb}/`)
  const form = page.locator('form')
  await form.getByLabel('工号或手机号', { exact: true }).fill(account)
  await form.locator('input[name="password"]').fill(password)
  const reply = page.waitForResponse((response) => response.request().method() === 'POST' &&
    response.url() === `${courseApi}/login`)
  await form.getByRole('button', { name: '登录', exact: true }).click()
  const response = await reply
  expect(response.status()).toBe(200)
  expect(Object.keys(response.request().postDataJSON()).sort()).toEqual(['account', 'password'])
}

/** 读取真实登录后的网页，检查课程工作台、绑定提示及会话切换。 */
async function verifyUnifiedLogin() {
  for (const [account, workspace] of [['13900000018', 'teacher'], ['ui-user-19', 'student']]) {
    const page = await browser.newPage({ viewport })
    await loginCourse(page, account)
    await page.waitForURL(`${courseWeb}/${workspace}/courses`)
    evidence.push(`TC-R25-I 单一 ${workspace} 档案直接进入工作台`)
    await page.close()
  }

  const unassigned = await browser.newPage({ viewport })
  await loginCourse(unassigned, 'ui-user-12')
  await expect(unassigned.getByRole('heading', { name: '已登录', exact: true })).toBeVisible()
  const unassignedNotice = unassigned.getByText('当前账号尚未绑定教师或学生身份。', { exact: false })
  await expect(unassignedNotice).toBeVisible()
  await expect(unassigned.getByRole('link', { name: /教师工作台|学生工作台/ })).toHaveCount(0)
  await unassigned.reload()
  await expect(unassignedNotice).toBeVisible()
  await unassigned.screenshot({ path: path.join(output, 'r25-unassigned.png'), fullPage: true })
  for (const workspace of ['teacher', 'student']) {
    await unassigned.goto(`${courseWeb}/${workspace}/courses`)
    await expect(unassigned.getByRole('heading', { name: '无法访问' })).toBeVisible()
  }
  await unassigned.goto(`${courseWeb}/`)
  await expect(unassignedNotice).toBeVisible()
  await unassigned.getByRole('button', { name: '退出登录', exact: true }).click()
  await expect(unassigned.getByRole('heading', { name: '登录工作台' })).toBeVisible()
  evidence.push('TC-R25-I 无档案账号保持登录，教学路由拒绝访问并可退出')
  await unassigned.close()

  const dual = await browser.newPage({ viewport })
  await loginCourse(dual, 'ui-user-31')
  const chooser = dual.getByRole('heading', { name: '选择工作台' })
  await expect(chooser).toBeVisible()
  await dual.screenshot({ path: path.join(output, 'r25-choose-workspace.png'), fullPage: true })
  const originalToken = await dual.evaluate(() => localStorage.getItem('cpm.accessToken'))
  expect(Boolean(originalToken)).toBe(true)
  for (const [label, workspace] of [['教师工作台', 'teacher'], ['学生工作台', 'student']]) {
    await dual.getByRole('link', { name: label, exact: true }).click()
    await dual.waitForURL(`${courseWeb}/${workspace}/courses`)
    await dual.getByRole('link', { name: '课程项目', exact: true }).filter({ visible: true }).click()
    await expect(chooser).toBeVisible()
  }
  const sameSession = await dual.evaluate((token) => localStorage.getItem('cpm.accessToken') === token, originalToken)
  expect(sameSession).toBe(true)
  evidence.push('TC-R25-I 双档案账号可用同一会话选择任一工作台')
  await dual.close()
}

/** 使用统一表单重跑现有课程业务和 RBAC 菜单授权场景。 */
async function verifyBaseline() {
  const adminPage = await browser.newPage({ viewport })
  const coursePage = await browser.newPage({ viewport })
  await adminPage.goto(`${rbacWeb}/login`)
  await adminPage.getByLabel('账号', { exact: true }).fill('ui-admin')
  await adminPage.getByLabel('密码', { exact: true }).fill(password)
  await adminPage.getByRole('button', { name: '登录 →' }).click()
  await adminPage.waitForURL(`${rbacWeb}/`)
  adminToken = await adminPage.evaluate(() => sessionStorage.getItem('rbacToken'))
  originalIds = (await rbac('/roles/51/permissions')).ids
  await adminPage.goto(`${rbacWeb}/roles`)
  await adminPage.getByLabel('搜索角色').fill('course-admin')
  await adminPage.getByRole('button', { name: '查询', exact: true }).click()
  await expect(adminPage.getByRole('row').filter({ hasText: 'course-admin' })).toBeVisible()
  evidence.push('RBAC生产前端真实登录并读取课程角色')

  await loginCourse(coursePage, 'ui-user-08')
  await coursePage.waitForURL('**/teacher/courses')
  await expect(coursePage.getByRole('link', { name: '日志', exact: true })).toBeVisible()
  const courseToken = await coursePage.evaluate(() => localStorage.getItem('cpm.accessToken'))
  evidence.push('课程管理员通过统一登录进入教师工作台并显示数据库课程')
  await coursePage.goto(`${courseWeb}/admin/terms`)
  await expect(coursePage.getByText('联调基准学期', { exact: true })).toBeVisible()
  await expect(coursePage.getByRole('button', { name: '新建学期', exact: true })).toBeEnabled()
  await coursePage.screenshot({ path: path.join(output, '01-authorized.png'), fullPage: true })
  evidence.push('MTR菜单与MTRC按钮授权有效')

  await revokeInUi(adminPage, 'MTRC')
  await coursePage.reload()
  await expect(coursePage.getByText('联调基准学期', { exact: true })).toBeVisible()
  await expect(coursePage.getByRole('button', { name: '取消当前', exact: true })).toBeEnabled()
  await expect(coursePage.getByRole('button', { name: '新建学期', exact: true })).toBeDisabled()
  expect((await coursePage.evaluate(() => localStorage.getItem('cpm.accessToken'))) === courseToken).toBe(true)
  await coursePage.screenshot({ path: path.join(output, '02-button-revoked.png'), fullPage: true })
  evidence.push('RBAC页面撤回MTRC，课程重读页面禁用按钮，令牌未替换')
  await rbac('/roles/51/permissions', 'PUT', { ids: originalIds })
  await adminPage.reload()
  await adminPage.getByLabel('搜索角色').fill('course-admin')
  await adminPage.getByRole('button', { name: '查询', exact: true }).click()
  await expect(adminPage.getByRole('row').filter({ hasText: 'course-admin' })).toBeVisible()
  await revokeInUi(adminPage, 'MTR')
  await coursePage.goto(`${courseWeb}/admin/terms`)
  await expect(coursePage.getByRole('heading', { name: '无法访问' })).toBeVisible()
  await coursePage.screenshot({ path: path.join(output, '03-menu-revoked.png'), fullPage: true })
  evidence.push('RBAC页面撤回MTR，课程直达菜单被实时守卫拒绝')
  await rbac('/roles/51/permissions', 'PUT', { ids: originalIds })
  await coursePage.goto(`${courseWeb}/admin/terms`)
  await expect(coursePage.getByRole('button', { name: '新建学期', exact: true })).toBeEnabled()
  evidence.push('恢复授权后原登录可再次访问')

  /** 新会话使用统一登录，逐页检查对应的学生或教师工作区。 */
  async function loginAs(account, role) {
    const page = await browser.newPage({ viewport })
    await loginCourse(page, account)
    await page.waitForURL(`${courseWeb}/${role}/courses`)
    return page
  }
  async function inspect(page, target, name) {
    const failures = []
    const response = (reply) => {
      const url = new URL(reply.url())
      if (reply.status() >= 400 && [courseApi, courseIdentity].some((base) => url.href.startsWith(`${base}/`)))
        failures.push(`${reply.status()} ${url.pathname}`)
    }
    page.on('response', response)
    await page.goto(`${courseWeb}${target}`)
    await page.waitForLoadState('networkidle')
    expect(failures, name).toEqual([])
    await expect(page.getByRole('heading', { name: '无法访问' })).not.toBeVisible()
    await page.screenshot({ path: path.join(output, name + '.png'), fullPage: true })
    page.off('response', response)
    evidence.push(name + '：真实业务请求无错误')
  }
  for (const [target,name] of [
    ['/admin/courses','04-admin-courses'], ['/admin/teachers','05-admin-teachers'],
    ['/admin/audit','06-admin-audit'], ['/admin/courses/2/team','07-admin-team'],
  ]) await inspect(coursePage,target,name)
  const studentPage = await loginAs('ui-user-09','student')
  for (const [target,name] of [
    ['/student/courses','08-student-courses'],
    ['/student/courses/1/milestones','09-student-individual-milestones'],
    ['/student/courses/1/milestones/1','10-student-individual-submission'],
    ['/student/courses/1/milestones/2','11-student-individual-booking'],
    ['/student/courses/2/groups','12-student-groups'],
    ['/student/courses/2/milestones/3','13-student-group-submission'],
    ['/student/courses/2/milestones/4','14-student-group-booking'],
    ['/student/courses/2/grades','15-student-grades'],
  ]) await inspect(studentPage,target,name)
  const teacherPage = await loginAs('ui-user-05','teacher')
  for (const [target,name] of [
    ['/teacher/courses','16-teacher-courses'],
    ['/teacher/courses/2/classes','17-teacher-classes'],
    ['/teacher/courses/2/milestones','18-teacher-milestones'],
    ['/teacher/classes/2/roster?courseId=2','19-teacher-roster'],
    ['/teacher/classes/2/groups?courseId=2','20-teacher-groups'],
    ['/teacher/classes/2/milestones?courseId=2','21-teacher-review'],
  ]) await inspect(teacherPage,target,name)
  await adminPage.goto(`${rbacWeb}/resources`)
  await adminPage.getByLabel('所属系统').selectOption('1')
  await expect(adminPage.getByRole('row').filter({ hasText:'rbac.users.roles.write' })).toContainText('分配人员角色')
  await expect(adminPage.getByText('rbac.users.roles.write', { exact: true })).toBeVisible()
  await adminPage.screenshot({ path: path.join(output,'22-rbac-chinese-permissions.png'), fullPage:true })
  await adminPage.getByLabel('所属系统').selectOption('2')
  await expect(adminPage.getByRole('row').filter({ hasText:'审核课程接口' })).toContainText('CR')
  await adminPage.screenshot({ path: path.join(output,'23-course-chinese-permissions.png'), fullPage:true })
  evidence.push('RBAC及课程目录显示通俗中文名称，稳定编码独立保留')
  const localPage = await browser.newPage({ viewport })
  await localPage.goto(`${rbacWeb}/login`)
  await localPage.getByLabel('账号',{exact:true}).fill('ui-manager')
  await localPage.getByLabel('密码',{exact:true}).fill(password)
  await localPage.getByRole('button',{name:'登录 →'}).click()
  await localPage.waitForURL(`${rbacWeb}/`)
  await localPage.goto(`${rbacWeb}/users`)
  await localPage.getByLabel('搜索人员').fill('ui-user-09')
  await localPage.getByRole('button',{name:'查询',exact:true}).click()
  await localPage.getByRole('row').filter({hasText:'ui-user-09'}).getByRole('button',{name:'调整角色'}).click()
  const localDialog = localPage.getByRole('dialog')
  const lockedChip = localDialog.locator('.selection-chip').filter({hasText:'课程学生资格'})
  await expect(lockedChip).toContainText('锁定，保留现有授权')
  await expect(lockedChip.getByRole('button')).toHaveCount(0)
  const ordinaryChip = localDialog.locator('.selection-chip').filter({hasText:'普通员工'})
  await ordinaryChip.getByRole('button').click()
  await expect(lockedChip).toBeVisible()
  await localPage.screenshot({path:path.join(output,'24-locked-role-editor.png'),fullPage:true})
  await localDialog.getByRole('button',{name:'取消',exact:true}).click()
  evidence.push('局部管理员可调整普通角色草稿，业务自定义角色锁定且无法移除')
  // 管理人员含业务角色时仍可编辑，服务端锁定的自定义项不得被页面删除。
  await adminPage.goto(`${rbacWeb}/users`)
  await adminPage.getByLabel('搜索人员').fill('ui-user-09')
  await adminPage.getByRole('button',{ name:'查询', exact:true }).click()
  await adminPage.getByRole('row').filter({hasText:'ui-user-09'}).getByRole('button',{name:'调整角色'}).click()
  await expect(adminPage.getByRole('dialog')).toBeVisible()
  evidence.push('RBAC人员含业务角色仍可读取和调整，未整体冻结')
}

try {
  if (r25Only) await verifyUnifiedLogin()
  else await verifyBaseline()
} finally {
  try {
    if (originalIds && adminToken) await rbac('/roles/51/permissions', 'PUT', { ids: originalIds })
  } finally {
    await Promise.all([
      fs.writeFile(path.join(output, 'result.json'), JSON.stringify(evidence, null, 2) + '\n'),
      browser.close(),
    ])
  }
}
console.log(`真实浏览器交互通过 ${evidence.length} 项，结果位于 ${path.relative(root, output)}。`)
