import { test, expect } from '@playwright/test'
import { setup } from './applications.fixture.mjs'

/** 读取应用不默认授写入；新按钮与其他工作区遵守同一灰显约定。 */
test('TC-R30 应用只读账号保留灰色维护按钮且不发送写入', async ({ page }) => {
  const state = await setup(page, 'reader')
  await page.getByRole('navigation').getByRole('link', { name: '应用管理', exact: true }).click()
  for (const name of ['新增应用', '编辑', '停用']) {
    const button = page.getByRole('button', { name, exact: true })
    await expect(button).toBeVisible(); await expect(button).toBeDisabled()
    await button.evaluate((element) => element.click())
  }
  await expect(page.getByRole('dialog')).toHaveCount(0)
  expect(state.writes).toEqual([])
  expect(state.errors).toEqual([])
})
