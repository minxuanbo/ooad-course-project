import { expect } from '@playwright/test'

const password = process.env.UI_FIXTURE_PASSWORD

const run = Date.now().toString(36)

/** 通过登录页建立真实会话，口令由验收环境提供。 */
async function login(page, account = 'ui-admin') {
  if (!password) throw Error('请设置 UI_FIXTURE_PASSWORD')
  await page.goto('/login')
  await page.getByLabel('工号或手机号', { exact: true }).fill(account)
  await page.getByLabel('登录密码', { exact: true }).fill(password)
  await page.getByLabel('登录密码', { exact: true }).press('Enter')
  await expect(page.getByRole('navigation')).toBeVisible()
}

/** 回读真实后端；令牌只在内存使用，不写入测试输出。 */
async function api(page, path, method = 'GET', body) {
  return page.evaluate(
    async ({ path, method, body }) => {
      const response = await fetch('/api' + path, {
        method,
        headers: {
          'Content-Type': 'application/json',
          Authorization: 'Bearer ' + sessionStorage.getItem('rbacToken'),
        },
        body: body === undefined ? undefined : JSON.stringify(body),
      })
      if (response.status === 204) return null
      const result = await response.json()
      if (!response.ok) throw Error(result.code + ': ' + result.message)
      return result.data
    },
    { path, method, body },
  )
}

/** 使用实际导航入口，等待页面查询完成。 */
async function nav(page, name) {
  await page.getByRole('navigation').getByRole('link', { name, exact: true }).click()
  await expect(page.getByRole('heading', { name, level: 1 })).toBeVisible()
  if (['部门管理', '资源与API'].includes(name))
    await expect(page.getByRole('button', { name: '刷新' })).toBeEnabled()
  else await expect(page.getByRole('button', { name: '查询', exact: true })).toBeEnabled()
}

/** 权限树按编码筛选后选中目标，右侧详情仍读取真实完整映射。 */
async function selectPermission(page, code) {
  await page.getByLabel('搜索权限名称或编码').fill(code)
  await page.locator('.permission-tree .permission-choice').last().click()
}

/** 页内筛选通过回车提交，等待后端结果进入表格。 */
async function search(page, label, value) {
  await expect(page.getByRole('button', { name: '查询', exact: true })).toBeEnabled()
  await page.getByLabel(label, { exact: true }).fill(value)
  const response = page.waitForResponse(
    (response) =>
      response.request().method() === 'GET' &&
      response.url().includes('q=' + encodeURIComponent(value)),
  )
  await page.getByLabel(label, { exact: true }).press('Enter')
  await response
  await expect(page.locator('tbody tr')).toHaveCount(1)
  await expect(page.locator('tbody')).toContainText(value)
}

/** 共享集合保存必须经过两次明确确认。 */
async function saveCollection(page, empty = false) {
  const dialog = page.getByRole('dialog')
  await dialog.getByRole('button', { name: '保存完整集合', exact: true }).click()
  await expect(dialog.getByRole('alert')).toContainText(empty ? '撤销全部关联' : '请再次确认')
  await dialog
    .getByRole('button', {
      name: empty ? '确认撤销全部关联' : '确认保存完整集合',
      exact: true,
    })
    .click()
  await expect(dialog).toBeHidden()
}

export { password, run, login, api, nav, selectPermission, search, saveCollection }
