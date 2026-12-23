import { test, expect } from '@playwright/test'
import { fixture, submitLogin } from './login-render.fixture.mjs'

/** 使用模拟 HTTP 走正式登录页面后检查菜单键盘交互，错误与成功均经过正式请求封装。 */
test('TC-R04-C 账号菜单修改密码，确认不符不发请求，改密成功清理会话', async ({ page }) => {
  await fixture(page)
  const attempts = []
  await page.route('**/api/me/password', async route => {
    const req = route.request()
    expect(req.method()).toBe('PUT')
    expect(req.headers().authorization).toContain('Bearer render-fixture-')
    attempts.push(req.postDataJSON())
    if (attempts.length === 1) {
      await route.fulfill({ status: 400, json: { code: 'OLD_PASSWORD_INCORRECT', message: '旧密码不正确' } })
    } else await route.fulfill({ json: { code: 'OK', data: null } })
  })
  await page.goto('/login')
  await submitLogin(page)
  const profile = page.getByRole('button', { name: /账号菜单/ })
  await profile.press('Enter')
  const modify = page.getByRole('button', { name: '修改密码' })
  await expect(modify).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(modify).toBeHidden()
  await expect(profile).toBeFocused()
  await profile.press('ArrowDown')
  await expect(modify).toBeFocused()
  await modify.press('Enter')
  const dialog = page.getByRole('dialog', { name: '修改密码' })
  const old = dialog.getByLabel('旧密码', { exact: true })
  const next = dialog.getByLabel('新密码', { exact: true })
  const confirm = dialog.getByLabel('确认新密码', { exact: true })
  const submit = dialog.getByRole('button', { name: '确认修改' })
  await expect(submit).toBeDisabled()
  await old.fill('incorrect')
  for (const [value, message] of [
    ['incorrect', '新密码不能与旧密码相同'],
    ['   ', '新密码不能为空'],
    ['\u00a0', '新密码不能为空'],
    ['\ufeff', '新密码不能为空'],
    ['密'.repeat(24) + 'a', '新密码不能超过 72 个 UTF-8 字节'],
  ]) {
    await next.fill(value)
    await confirm.fill(value)
    await submit.click()
    await expect(dialog.getByRole('alert')).toContainText(message)
    expect(attempts).toHaveLength(0)
  }
  await next.fill(' new-password ')
  await confirm.fill('different')
  await submit.click()
  await expect(dialog.getByRole('alert')).toContainText('两次输入的新密码不一致')
  expect(attempts).toHaveLength(0)
  await confirm.fill(' new-password ')
  await submit.click()
  await expect(dialog.getByRole('alert')).toContainText('旧密码不正确')
  await old.fill('fixture-only-password')
  await submit.click()
  await expect(page).toHaveURL(/\/login$/)
  await expect(page.locator('#notice')).toContainText('密码已修改')
  expect(attempts[1]).toEqual({ oldPassword: 'fixture-only-password', newPassword: ' new-password ', confirmPassword: ' new-password ' })
  expect(await page.evaluate(() => sessionStorage.getItem('rbacToken'))).toBeNull()
})

test('TC-R04-D 窄屏点击外部收起菜单，取消改密后清空输入', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await fixture(page)
  await page.goto('/login')
  await submitLogin(page)
  const profile = page.getByRole('button', { name: /账号菜单/ })
  await profile.click()
  const modify = page.getByRole('button', { name: '修改密码' })
  await expect(modify).toBeInViewport()
  await page.locator('.welcome').click()
  await expect(modify).toBeHidden()
  await profile.click()
  await modify.click()
  for (const name of ['旧密码', '新密码', '确认新密码']) {
    await page.getByLabel(name, { exact: true }).fill('secret')
  }
  await page.getByRole('button', { name: '取消' }).click()
  await profile.click()
  await modify.click()
  for (const name of ['旧密码', '新密码', '确认新密码']) {
    await expect(page.getByLabel(name, { exact: true })).toHaveValue('')
  }
  await expect(page.getByRole('button', { name: '确认修改' })).toBeInViewport()
})
