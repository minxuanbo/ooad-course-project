import { test, expect } from '@playwright/test'
import { expectCenteredDialog, preview } from './prototype-alignment.fixture.mjs'

test('TC-R14 角色启停有独立确认，日志详情展示真实字段及来源IP', async ({ page }) => {
  await preview(page)
  await page.goto('/roles')
  const row = page.getByRole('row').filter({ hasText: 'DEMO_01' })
  await row.getByRole('button', { name: '停用', exact: true }).click()
  await page.getByRole('button', { name: '确认停用', exact: true }).click()
  await expect(row).toContainText('已停用')
  await page.goto('/logs')
  await page.getByRole('button', { name: '查看详情', exact: true }).first().click()
  const dialog = page.getByRole('dialog')
  await expectCenteredDialog(page, dialog)
  await expect(dialog).toContainText('请求来源 IP')
  await expect(dialog).toContainText('192.0.2.24')
  await expect(dialog).toContainText('时间（北京时间）')
})

test('TC-R14 大目录保留停用应用，管理员可新建独立共享角色定义', async ({ page }) => {
  await preview(page)
  const writes = []
  const systems = [{id:1,code:'rbac',name:'权限管理系统',enabled:true,connectionStatus:'CONNECTED'},
    {id:2,code:'course-project-management',name:'课程管理系统',enabled:true,connectionStatus:'CONNECTED'},
    ...Array.from({length:18},(_,i)=>({id:i+3,code:'APP_'+String(i+1).padStart(2,'0'),name:'业务系统'+(i+1),enabled:false,connectionStatus:'PENDING'}))]
  await page.route('**/api/systems', route => route.fulfill({contentType:'application/json',body:JSON.stringify({code:'OK',data:systems})}))
  await page.route('**/api/roles', async route => {
    const body = route.request().postDataJSON()
    writes.push(body)
    await route.fulfill({status:201,contentType:'application/json',body:JSON.stringify({code:'OK',data:{id:99,...body,enabled:true,managementLevel:null}})})
  })
  await page.goto('/resources')
  await expect(page.getByLabel('所属系统').locator('option')).toHaveCount(20)
  await expect(page.getByLabel('所属系统').locator('option').filter({hasText:'已停用'})).toHaveCount(18)
  await page.goto('/roles')
  await page.getByRole('button', { name: '新建角色', exact: true }).click()
  await page.getByLabel('角色编码',{exact:true}).fill('engineering-view')
  await page.getByLabel('角色名称',{exact:true}).fill('工程资料查看')
  await page.getByRole('button',{name:'保存',exact:true}).click()
  await expect.poll(()=>writes.length).toBe(1)
  expect(writes[0].type).toBe('DEPARTMENT_CUSTOM')
  expect(writes[0]).not.toHaveProperty('ownerDepartmentId')
})
