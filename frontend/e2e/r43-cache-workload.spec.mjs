import { expect, test } from '@playwright/test'
import { login, nav, password } from './structured.fixture.mjs'

const courseUrl = process.env.R43_COURSE_BASE_URL

test.skip(process.env.UI_ACCEPTANCE !== '1' || !courseUrl, '仅在独立双系统虚构验收库中抽样')

/** 将验收账号限制在进程本机启动的服务上。 */
function loopbackOrigin(value) {
  const url = new URL(value)
  expect(url.protocol).toBe('http:')
  expect(url.hostname).toBe('127.0.0.1')
  expect(value).toBe(url.origin)
  return url.origin
}

for (const account of ['ui-admin', 'ui-manager']) {
  test(`TC-R43 抽样管理端工作流 ${account}`, async ({ page, baseURL }) => {
    loopbackOrigin(baseURL)

    await login(page, account)
    await expect(page.getByRole('heading', { name: '工作台', level: 1 })).toBeVisible()
    await nav(page, '人员管理')
    await expect(page.locator('tbody tr').first()).toBeVisible()
    await nav(page, '部门管理')
    await expect(page.getByText('验收总公司', { exact: true }).first()).toBeVisible()
    await page.getByRole('navigation').getByRole('link', { name: '我的权限', exact: true }).click()
    await expect(page.getByRole('heading', { name: '已授角色', exact: true })).toBeVisible()
  })
}

for (const [account, profile, profileId, reads] of [
  ['ui-user-05', 'teacherId', 5, ['/teacher/courses', '/courses/1', '/courses/1/classes']],
  ['ui-user-09', 'studentId', 9, ['/me/courses', '/me/courses?termId=1', '/me/courses/1/grades']],
  ['ui-user-08', 'teacherId', 8, ['/admin/courses', '/terms', '/audit-logs?page=1&pageSize=20']],
]) {
  test(`TC-R43 抽样课程工作流 ${account}`, async ({ request }) => {
    const origin = loopbackOrigin(courseUrl)
    const loginResponse = await request.post(origin + '/login', {
      data: { account, password, role: profile === 'teacherId' ? 'teacher' : 'student' },
      maxRedirects: 0,
    })
    expect(loginResponse.status(), '课程统一登录').toBe(200)
    const identity = await loginResponse.json()
    expect(identity.user[profile]).toBe(profileId)
    expect(typeof identity.accessToken).toBe('string')

    for (const path of ['/me', ...reads]) {
      const response = await request.get(origin + path, {
        headers: { Authorization: 'Bearer ' + identity.accessToken },
        maxRedirects: 0,
      })
      expect(response.status(), path).toBe(200)
    }
  })
}
