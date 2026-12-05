import { api } from '../src/api.ts'
import type { ApiData, PermissionNode, User } from '../src/types/contracts'

/** 编译期验证正式客户端仍按路径和方法约束请求及响应。 */
export async function verifyHttpContract(userId: number, departmentId: number) {
  const users = await api('/users?page=0&size=20')
  const content: User[] = users.items
  const total: number = users.total
  const roots = await api('/permissions/tree')
  const parent: PermissionNode['parentId'] = roots[0].parentId
  const result: ApiData<'/auth/logout', 'POST'> = await api('/auth/logout', 'POST')

  await api(`/users/${userId}/department`, 'PUT', { departmentId })
  // @ts-expect-error 人员调动要求数值部门 ID。
  await api(`/users/${userId}/department`, 'PUT', { departmentId: String(departmentId) })
  // @ts-expect-error 人员调动接口不支持 POST。
  await api(`/users/${userId}/department`, 'POST', { departmentId })
  // @ts-expect-error 人员调动接口必须提供请求体。
  await api(`/users/${userId}/department`, 'PUT')
  // @ts-expect-error 未登记的路径不能误用为管理接口。
  await api('/not-a-route')

  return { content, total, parent, result }
}
