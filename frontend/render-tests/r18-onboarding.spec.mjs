import { test, expect } from '@playwright/test'
import { setup } from './onboarding.fixture.mjs'

/** 原版本没有配置接入入口，先确认行为失败。 */
test('TC-R18 管理员打开应用接入向导',async({page})=>{
  await setup(page)
  await page.getByRole('button',{name:'配置接入',exact:true}).click()
  await expect(page.getByRole('heading',{name:'应用接入向导',exact:true})).toBeVisible()
  await expect(page.getByLabel('系统编码',{exact:true})).toHaveValue('documents')
})
