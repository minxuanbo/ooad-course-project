import { test, expect } from '@playwright/test'
import { setup } from './onboarding.fixture.mjs'

/** 只读权限不因打开向导而扩大。 */
test('TC-R30 只读向导保留无权按钮并置灰',async({page})=>{
  const state=await setup(page,'reader')
  await page.getByRole('button',{name:'配置接入',exact:true}).click()
  await expect(page.getByLabel('访问入口（可选）',{exact:true})).toBeDisabled()
  await page.getByRole('button',{name:'下一步',exact:true}).click()
  await expect(page.getByRole('button',{name:'预览导入',exact:true})).toBeDisabled()
  expect(state.writes).toEqual([]);expect(state.checks).toEqual([])
})
