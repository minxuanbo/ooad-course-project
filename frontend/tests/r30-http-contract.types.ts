import { api } from '../src/api.ts'
import { queryPath } from '../src/lib/http-query.ts'
import type { ApiData, PermissionNode, System, User } from '../src/types/contracts'

/** TC-R30 编译期验证正式客户端仍按路径和方法约束请求及响应。 */
export async function verifyHttpContract(userId: number, departmentId: number, next: boolean) {
  const users = await api(queryPath('/users', { page: 0, size: 20 }))
  const content: User[] = users.items
  const total: number = users.total
  const roots = await api('/permissions/tree')
  const parent: PermissionNode['parentId'] = roots[0].parentId
  const deletePath = next ? '/systems/1' : '/departments/1'
  const deletion = await api(deletePath, 'DELETE')
  const deletedSystem: System | null = deletion
  // @ts-expect-error 删除部门的 204 响应需要处理 null。
  const requiresSystem: System = deletion
  const result: ApiData<'/auth/logout', 'POST'> = await api('/auth/logout', 'POST')

  await api(`/users/${userId}/department`, 'PUT', { departmentId })
  // @ts-expect-error 人员调动要求数值部门 ID。
  await api(`/users/${userId}/department`, 'PUT', { departmentId: String(departmentId) })
  // @ts-expect-error 人员调动接口不支持 POST。
  await api(`/users/${userId}/department`, 'POST', { departmentId })
  // @ts-expect-error 人员调动接口必须提供请求体。
  await api(`/users/${userId}/department`, 'PUT')
  const readOrCreate = next ? '/me' : '/roles'
  // @ts-expect-error 动态路径中 /me 不支持创建角色。
  await api(readOrCreate, 'POST', { code: 'test', name: '测试角色', type: 'GLOBAL_CUSTOM' })
  const createPath = next ? '/auth/login' : '/roles'
  // @ts-expect-error 动态路径中的角色创建必须携带对应字段。
  await api(createPath, 'POST', { account: 'admin', password: 'fixture' })
  // @ts-expect-error 动态请求方法可能需要请求体。
  await api('/systems/1', next ? 'PATCH' : 'DELETE')
  // @ts-expect-error 分页参数必须为数值。
  queryPath('/users', { page: '0', size: 20 })
  // @ts-expect-error 部门范围仅接受契约中的枚举值。
  queryPath('/users', { departmentScope: 'ALL' })
  // @ts-expect-error 查询参数必须经类型化路径构造。
  await api('/users?page=0&size=20')
  // @ts-expect-error 角色停用标志必须是布尔值。
  await api('/roles/1', 'PATCH', { enabled: 'yes' })
  // @ts-expect-error 权限类型必须使用契约枚举。
  await api('/permissions/1', 'PATCH', { type: 'LEAF' })
  // @ts-expect-error 角色可用关系需要明确的操作布尔值。
  await api('/departments/1', 'PATCH', { roleId: 1 })
  // @ts-expect-error 部门改名和角色可用关系不能混合提交。
  await api('/departments/1', 'PATCH', { name: '部门', roleId: 1, roleAllowed: true })
  // @ts-expect-error 启停选项不能替代完整配置。
  await api('/systems/1/onboarding/complete', 'POST', { activate: true })
  // @ts-expect-error 未登记的路径不能误用为管理接口。
  await api('/not-a-route')

  return { content, total, parent, result, deletedSystem }
}
