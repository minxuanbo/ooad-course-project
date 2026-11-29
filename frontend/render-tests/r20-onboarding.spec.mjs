import { test, expect } from '@playwright/test'
import { prepareCompletion } from './onboarding.fixture.mjs'

/** 启用后自动复检，口令不进入发布请求和浏览器存储。 */
test('TC-R20 六步向导完成后自动复检且测试口令不持久化',async({page},testInfo)=>{
  const state=await prepareCompletion(page)
  await expect(page.getByText('撤回：DOC_MENU',{exact:true})).toBeVisible()
  await page.getByRole('button',{name:'完成接入',exact:true}).click()
  await expect(page.getByRole('heading',{name:'已完成接入',exact:true})).toBeVisible()
  await expect(page.getByText('真实应用登录成功',{exact:false})).toBeVisible()
  expect(state.writes).toHaveLength(1);expect(state.checks).toHaveLength(2)
  expect(state.writes[0].businessConfirmed).toBe(true)
  expect(JSON.stringify(state.writes)).not.toContain('fixture-probe-secret')
  expect(await page.evaluate(()=>JSON.stringify({...localStorage}))).not.toContain('fixture-probe-secret')
  expect(state.errors).toEqual([])
  await page.screenshot({path:testInfo.outputPath('onboarding-completed.png'),fullPage:true})
})

/** 409保留尚未发布的草稿，不显示完成。 */
test('TC-R20 旧草稿409保留内容并提示重新打开',async({page})=>{
  const state=await prepareCompletion(page,'stale')
  await page.getByRole('button',{name:'完成接入',exact:true}).click()
  await expect(page.getByRole('alert')).toContainText('配置已变化')
  await expect(page.getByRole('heading',{name:'已完成接入',exact:true})).toHaveCount(0)
  expect(state.system.connectionStatus).toBe('PENDING');expect(state.errors).toEqual([])
})

/** 已发布后的身份刷新失败不能跳过复检或保留口令。 */
test('TC-R20 发布后身份刷新失败仍复检并清空凭据',async({page})=>{
  const state=await prepareCompletion(page,'refresh-failure')
  await page.getByRole('button',{name:'完成接入',exact:true}).click()
  await expect(page.getByRole('heading',{name:'已完成接入',exact:true})).toBeVisible()
  await expect(page.getByText('真实应用登录成功',{exact:false})).toBeVisible()
  expect(state.checks).toHaveLength(2)
  await expect(page.getByText('本次测试凭据已清空。',{exact:true})).toBeVisible()
  expect(state.errors).toEqual([])
})
