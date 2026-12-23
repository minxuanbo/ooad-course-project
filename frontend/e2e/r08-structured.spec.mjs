import { test, expect } from '@playwright/test'
import { login, api, nav, search } from './structured.fixture.mjs'

test.skip(process.env.UI_ACCEPTANCE !== '1', '仅在独立的虚构验收库显式执行')

test('TC-R08 窄屏所有管理页无文档横向溢出，日志快照总数可见', async ({ page }, testInfo) => {
  await login(page)
  for (const width of [390, 540, 768, 1280]) {
    await page.setViewportSize({ width, height: 844 })
    for (const name of ['工作台', '部门管理', '人员管理', '角色与权限', '授权约束', '资源与API', '应用管理', '鉴权日志']) {
      await page.getByRole('navigation').getByRole('link', { name, exact: true }).click()
      await expect(page.getByRole('heading', { name, level: 1 })).toBeVisible()
      const layout = await page.evaluate(() => ({
        viewport: document.documentElement.clientWidth,
        width: document.documentElement.scrollWidth,
      }))
      expect(layout.width, `${width}px ${name}`).toBeLessThanOrEqual(layout.viewport)
      if (name === '鉴权日志') await expect(page.locator('.audit-summary')).toBeVisible()
      if (width === 390 || width === 1280)
        await page.screenshot({
          path: testInfo.outputPath(`${width}-${name}.png`),
          fullPage: true,
        })
    }
  }
})

test('TC-R08 完整集合读取和写入失败可重试，候选失败不丢已选项', async ({ page }) => {
  await login(page)
  await api(page, '/users/8/roles', 'PUT', { ids: [4] })
  await nav(page, '人员管理')
  await search(page, '搜索人员', 'ui-user-08')
  const failure = {
    status: 503,
    contentType: 'application/json',
    body: JSON.stringify({
      code: 'UI_TEST_UNAVAILABLE',
      message: '验收模拟服务暂不可用',
      requestId: 'ui-test-retry',
    }),
  }
  let failRead = true,
    failWrite = true,
    failCandidates = true
  await page.route('**/api/users/8/roles', async (route) => {
    if (route.request().method() === 'GET' && failRead) {
      failRead = false
      await route.fulfill(failure)
    } else if (route.request().method() === 'PUT' && failWrite) {
      failWrite = false
      await route.fulfill(failure)
    } else await route.continue()
  })
  await page.route('**/api/users/8/assignable-roles?*', async (route) => {
    if (failCandidates) {
      failCandidates = false
      await route.fulfill(failure)
    } else await route.continue()
  })
  await page.getByRole('button', { name: '调整角色' }).click()
  const dialog = page.getByRole('dialog')
  await expect(dialog.getByRole('button', { name: '保存完整集合', exact: true })).toBeDisabled()
  await dialog.getByRole('button', { name: '完整重试' }).click()
  await expect(dialog.getByText('已选 1 项')).toBeVisible()
  await dialog.getByRole('button', { name: '重试候选' }).click()
  await dialog.getByRole('checkbox', { name: /验收空角色08/ }).check()
  await dialog.getByRole('button', { name: '保存完整集合', exact: true }).click()
  await dialog.getByRole('button', { name: '确认保存完整集合' }).click()
  await expect(dialog.locator('.error').first()).toContainText('ui-test-retry')
  await expect(dialog.getByText('已选 2 项')).toBeVisible()
  expect((await api(page, '/users/8/roles')).roles.map((item) => item.id)).toEqual([4])
  await dialog.getByRole('button', { name: '确认保存完整集合' }).click()
  await expect(dialog).toBeHidden()
  expect((await api(page, '/users/8/roles')).roles.map((item) => item.id)).toEqual([4, 8])
})
