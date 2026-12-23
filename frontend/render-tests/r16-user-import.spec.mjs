import { test, expect } from '@playwright/test'
import { readFile } from 'node:fs/promises'
import { fixture } from './permission-actions.fixture.mjs'

const endpoint = '/api/users/import/'
const grants = ['GET ' + endpoint + 'template', 'POST ' + endpoint + 'preview', 'POST ' + endpoint + 'confirm']
const mime = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
const workbook = { name: '员工模板.xlsx', mimeType: mime, buffer: Buffer.from('xlsx-data') }

/** 仅授批量导入和人员读取，不依赖新增员工或全局管理权限。 */
async function open(page, routes = grants) {
  const state = await fixture(page, ['GET /api/users', ...routes], { localScope: true })
  await page.getByRole('navigation').getByRole('link', { name: '人员管理' }).click()
  await expect(page.getByRole('row').filter({ hasText: 'fixture-member' })).toBeVisible()
  return state
}

test('TC-R16 单建权限和部分导入接口都不能打开导入弹窗', async ({ page }) => {
  await open(page, ['POST /api/users', 'GET /api/departments/tree', ...grants.slice(0, 2)])
  await expect(page.getByRole('button', { name: '新增员工' })).toBeVisible()
  await expect(page.getByRole('button', { name: '批量导入' })).toHaveCount(0)
})

/** 文件限制在浏览器先校验，超过上限及空文件不上传。 */
test('TC-R16 文件类型、空文件和 2 MiB 上限，换文件后取消原有确认资格', async ({ page }) => {
  await open(page)
  const previews = []
  await page.route('**' + endpoint + 'preview', route => {
    previews.push(route.request().postDataBuffer().length)
    return route.fulfill({ json: { code: 'OK', data: { total: 1, valid: 1, errors: [] } } })
  })
  await page.getByRole('button', { name: '批量导入' }).click()
  const dialog = page.getByRole('dialog', { name: '批量导入员工' })
  const input = dialog.locator('input[type=file]')
  const preview = dialog.getByRole('button', { name: '开始预检' })
  await expect(preview).toBeDisabled()
  await input.setInputFiles({ ...workbook, name: 'bad.xls' })
  await expect(dialog.getByRole('alert')).toContainText('.xlsx')
  await input.setInputFiles({ ...workbook, buffer: Buffer.alloc(0) })
  await expect(dialog.getByRole('alert')).toContainText('空文件')
  await input.setInputFiles({ ...workbook, buffer: Buffer.alloc(2097152) })
  await preview.click()
  await expect(dialog.getByLabel('统一初始口令')).toBeVisible()
  await input.setInputFiles({ ...workbook, buffer: Buffer.alloc(2097153) })
  await expect(dialog.getByRole('alert')).toContainText('2 MiB')
  await expect(dialog.getByLabel('统一初始口令')).toHaveCount(0)
  await expect(preview).toBeDisabled()
  expect(previews).toHaveLength(1)
})

/** 下载模板、错误明细和两次提交均通过真实页面，验证口令仅在最终确认上传。 */
test('TC-R16 整批预检失败可下载明细，修改后确认并刷新人员列表', async ({ page }, info) => {
  const state = await open(page)
  const calls = []
  const errors = [{ row: 3, username: '=1+2', message: '工号已存在' }]
  await page.route('**' + endpoint + '*', async route => {
    const request = route.request()
    expect(request.headers().authorization).toMatch(/^Bearer /)
    const action = new URL(request.url()).pathname.split('/').at(-1)
    calls.push(action)
    if (action === 'template') return route.fulfill({ contentType: mime, body: workbook.buffer })
    expect(request.headers()['content-type']).toMatch(/^multipart\/form-data; boundary=/)
    const body = request.postDataBuffer().toString()
    expect(body).toContain('name="file"')
    if (action === 'preview') {
      expect(body).not.toContain('initialPassword')
      const data = body.includes('corrected') ? { total: 500, valid: 500, errors: [] } : { total: 2, valid: 1, errors }
      return route.fulfill({ json: { code: 'OK', data } })
    }
    expect(body).toContain('corrected')
    expect(body).toContain('name="initialPassword"')
    expect(body).toContain('测'.repeat(24))
    return route.fulfill({ status: 201, json: { code: 'OK', data: { created: 500 } } })
  })
  await page.getByRole('button', { name: '批量导入' }).click()
  const dialog = page.getByRole('dialog')
  const download = async name => {
    const start = page.waitForEvent('download')
    await dialog.getByRole('button', { name }).click()
    return readFile(await (await start).path(), 'utf8')
  }
  expect(await download('下载模板')).toEqual('xlsx-data')
  const input = dialog.locator('input[type=file]')
  await input.setInputFiles(workbook)
  await dialog.getByRole('button', { name: '开始预检' }).click()
  await expect(dialog.getByRole('row').filter({ hasText: '工号已存在' })).toContainText('=1+2')
  await expect(dialog.getByRole('button', { name: '确认导入' })).toHaveCount(0)
  const report = await download('下载错误明细')
  expect(report).toContain('工号已存在')
  expect(report).toContain("'=1+2")
  await page.screenshot({ path: info.outputPath('import-errors.png') })
  await input.setInputFiles({ ...workbook, buffer: Buffer.from('corrected') })
  await dialog.getByRole('button', { name: '开始预检' }).click()
  const confirm = dialog.getByRole('button', { name: '确认导入' })
  const password = dialog.getByLabel('统一初始口令')
  await expect(confirm).toBeDisabled()
  await password.fill('   ')
  await expect(confirm).toBeDisabled()
  await password.fill('测'.repeat(24) + 'x')
  await expect(confirm).toBeDisabled()
  await expect(dialog.getByRole('alert')).toContainText('72')
  await password.fill('测'.repeat(24))
  await confirm.click()
  await expect(dialog).toHaveCount(0)
  await expect(page.locator('#notice')).toContainText('500')
  expect(calls).toEqual(['template', 'preview', 'preview', 'confirm'])
  await expect.poll(() => state.calls.filter(item => item.path === '/api/users').length).toBe(2)
  expect(state.errors).toEqual([])
})

test('TC-R16 确认遇到数据冲突时提示重新预检，不能重复提交旧结果', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await open(page)
  await page.route('**' + endpoint + 'preview', route => route.fulfill({
    json: { code: 'OK', data: { total: 1, valid: 1, errors: [] } },
  }))
  await page.route('**' + endpoint + 'confirm', route => route.fulfill({
    status: 409, json: { code: 'CONFLICT', message: '该工号已存在。' },
  }))
  await page.getByRole('button', { name: '批量导入' }).click()
  const dialog = page.getByRole('dialog')
  await dialog.locator('input[type=file]').setInputFiles(workbook)
  await dialog.getByRole('button', { name: '开始预检' }).click()
  await dialog.getByLabel('统一初始口令').fill('fixture-only')
  await dialog.getByRole('button', { name: '确认导入' }).click()
  await expect(dialog.getByRole('alert')).toContainText('工号已存在')
  await expect(dialog).toContainText('重新预检')
  await expect(dialog.getByRole('button', { name: '确认导入' })).toHaveCount(0)
  await expect(dialog.getByRole('button', { name: '开始预检' })).toBeEnabled()
  expect(await dialog.locator('.modal-body').evaluate(el => el.scrollWidth <= el.clientWidth)).toBe(true)
})
