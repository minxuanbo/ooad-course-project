import { test, expect } from '@playwright/test'
import { setup } from './applications.fixture.mjs'

/** 第三个系统不需改源码，移除只停用接入且恢复原来编号。 */
test('TC-R17 应用管理可新增第三系统、编辑、移除和恢复', async ({ page }, testInfo) => {
  const state = await setup(page)
  await page.getByRole('navigation').getByRole('link', { name: '应用管理', exact: true }).click()
  await page.getByRole('button', { name: '新增应用', exact: true }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('系统编码', { exact: true }).fill('third-system')
  await dialog.getByLabel('系统名称', { exact: true }).fill('第三个系统')
  await dialog.getByRole('button', { name: '保存', exact: true }).click()
  await expect(dialog).toHaveCount(0)
  const row = page.getByRole('row').filter({ hasText: 'third-system' })
  await expect(row).toContainText('登录未开放')
  await page.screenshot({ path: testInfo.outputPath('applications.png'), fullPage: true })
  await row.getByRole('button', { name: '编辑', exact: true }).click()
  await expect(dialog.getByRole('combobox')).toHaveCount(0)
  await dialog.getByLabel('系统名称', { exact: true }).fill('第三系统改名')
  await dialog.getByRole('button', { name: '保存', exact: true }).click()
  await expect(dialog).toHaveCount(0)
  await expect(row).toContainText('第三系统改名')
  await row.getByRole('button', { name: '移除', exact: true }).click()
  await expect(dialog).toContainText('保留')
  await dialog.getByRole('button', { name: '确认移除', exact: true }).click()
  await expect(dialog).toHaveCount(0)
  await expect(row).toContainText('已移除')
  await row.getByRole('button', { name: '恢复', exact: true }).click()
  await dialog.getByRole('button', { name: '确认恢复', exact: true }).click()
  await expect(dialog).toHaveCount(0)
  expect(state.writes.map((item) => item.method)).toEqual(['POST', 'PATCH', 'DELETE', 'PATCH'])
  expect(state.writes[1].body).toEqual({ name: '第三系统改名' })
  expect(state.rows.filter((item) => item.code === 'third-system')).toHaveLength(1)
  expect(state.errors).toEqual([])
})

/** 登记完成后，使用已获配置读取能力进入刚新增的应用。 */
test('TC-R17 登记后直接进入新应用的配置页', async ({ page }) => {
  const state = await setup(page, 'direct')
  await page.getByRole('navigation').getByRole('link', { name: '应用管理', exact: true }).click()
  await page.getByRole('button', { name: '新增应用', exact: true }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('系统编码', { exact: true }).fill('third-system')
  await dialog.getByLabel('系统名称', { exact: true }).fill('第三个系统')
  await dialog.getByRole('button', { name: '保存', exact: true }).click()

  await expect(page.getByRole('heading', { name: '应用配置', exact: true })).toBeVisible()
  await expect(page.getByRole('heading', { name: '第三个系统', exact: true })).toBeVisible()
  await expect(page.getByText('应用登录未开放', { exact: true })).toBeVisible()
  expect(state.writes).toEqual([
    { method: 'POST', path: '/api/systems', body: { code: 'third-system', name: '第三个系统' } },
  ])
  expect(state.calls).toContain('GET /api/systems/2/onboarding')
  expect(state.errors).toEqual([])
})
