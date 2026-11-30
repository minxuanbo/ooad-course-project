import { test, expect } from '@playwright/test'
import { openConfiguration } from './onboarding.fixture.mjs'

test('TC-R25-I 应用配置说明登录资格、角色编码与本地身份的区别', async ({ page }) => {
  const state = await openConfiguration(page)
  await page.getByRole('button', { name: '菜单与权限', exact: true }).click()
  await expect(page.getByRole('combobox', { name: '独立登录资格', exact: true })).toHaveAccessibleDescription(
    '登录资格是一项独立的菜单或按钮权限。请在「角色授权」中将它授给角色。员工凭有效账号和该权限，可通过 RBAC 对已启用应用的准入校验。',
  )

  await page.getByRole('button', { name: '角色授权', exact: true }).click()
  await expect(page.getByRole('combobox', { name: '当前配置角色', exact: true })).toHaveAccessibleDescription(
    '应用若要求指定角色编码，请核对编码。角色名称用于显示。',
  )
  await expect(page.getByText('在「人员管理」中向员工分配角色。应用自行维护本地人员档案、账号绑定和业务访问范围。', { exact: true })).toBeVisible()
  expect(state.writes).toEqual([])
})
