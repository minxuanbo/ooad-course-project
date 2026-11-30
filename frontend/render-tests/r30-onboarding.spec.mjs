import { test, expect } from '@playwright/test'
import { openConfiguration } from './onboarding.fixture.mjs'

/** 有权查看应用详情时仍逐次检查配置、角色和登录写入权限。 */
test('TC-R30 只读应用配置保留操作入口并禁用写入', async ({ page }) => {
  const state = await openConfiguration(page, 'reader')
  for (const name of ['添加 API', '保存配置']) {
    await expect(page.getByRole('button', { name, exact: true })).toBeDisabled()
  }
  await page.getByText('从 OpenAPI 导入', { exact: true }).click()
  await expect(page.getByRole('button', { name: '预览导入', exact: true })).toBeDisabled()
  await page.getByRole('button', { name: '登录设置', exact: true }).click()
  await expect(page.getByLabel('应用地址（可选）', { exact: true })).toBeDisabled()
  await expect(page.getByRole('button', { name: '允许登录', exact: true })).toBeDisabled()
  expect(state.writes).toEqual([])
  expect(state.checks).toEqual([])
  expect(state.unexpected).toEqual([])
})
