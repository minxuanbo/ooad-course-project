import { test, expect } from '@playwright/test'
import { execFileSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'
import { api, login, nav, password, run, search } from './structured.fixture.mjs'

test.skip(process.env.UI_ACCEPTANCE !== '1', '仅在本机隔离的虚构验收库执行')

/** 填写服务端生成的模板，预检只读，确认创建，重复预检提示冲突。 */
test('TC-R13 批量导入从模板到回读，保留前导零与部门归属', async ({ page }, info) => {
  await login(page)
  await nav(page, '人员管理')
  const username = '00-ui-import-' + run
  const start = page.getByRole('button', { name: '批量导入' })
  await start.click()
  const dialog = page.getByRole('dialog', { name: '批量导入员工' })
  const download = page.waitForEvent('download')
  await dialog.getByRole('button', { name: '下载模板' }).click()
  const source = await (await download).path()
  const target = info.outputPath('employees.xlsx')
  const helper = fileURLToPath(new URL('./employee-workbook.fixture.py', import.meta.url))
  execFileSync(process.env.PYTHON || 'python', [helper, source, target, username], { windowsHide: true })
  const preview = async () => {
    await dialog.locator('input[type=file]').setInputFiles(target)
    await dialog.getByRole('button', { name: '开始预检' }).click()
  }
  await preview()
  await expect(dialog.getByRole('status')).toContainText('全部通过')
  const employees = () => api(page, '/users?q=' + username)
  expect((await employees()).total).toBe(0)
  await dialog.getByLabel('统一初始口令').fill(password)
  await dialog.getByRole('button', { name: '确认导入' }).click()
  await expect(dialog).toBeHidden()
  await search(page, '搜索人员', username)
  expect((await employees()).items).toMatchObject([{ username, name: '批量导入验收', departmentId: 2, roles: [] }])
  await start.click()
  await preview()
  await expect(dialog.getByRole('row').filter({ hasText: username })).toBeVisible()
  await expect(dialog.getByRole('button', { name: '确认导入' })).toHaveCount(0)
  expect((await employees()).total).toBe(1)
})
