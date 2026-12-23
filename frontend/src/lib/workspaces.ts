import { resourcePageAvailable } from './presentation.ts'
import type { InjectionKey, Ref } from 'vue'
import type { CanRoute, Identity } from '../types/contracts'

export const suspendedWorkspaceKey: InjectionKey<Readonly<Ref<boolean>>> = Symbol('suspendedWorkspace')

type WorkspaceDisplay = { path: string; label: string; group: string; icon?: string }
export type Workspace = WorkspaceDisplay & {
  global?: boolean
  managementLevel?: number
} & (
  | { capability: string; resource?: false }
  | { resource: true }
  | { sessionOnly: true }
)

declare module 'vue-router' {
  interface RouteMeta {
    title?: string
    workspace?: Workspace
  }
}

export const workbenchWorkspace = {
  path: '/', label: '工作台', group: '个人工作区', icon: 'overview', sessionOnly: true,
} as const satisfies Workspace

export const applicationConfigurationWorkspace = {
  path: '/applications/:id/configuration', label: '应用配置', group: '权限管理',
  capability: '/systems/{id}/configuration', global: true, managementLevel: 5,
} as const satisfies Workspace

/** 工作区入口统一使用业务名称和最新的服务端读取能力。 */
export const workspaceNavigation = [
  workbenchWorkspace,
  {
    path: '/applications', label: '应用管理', group: '权限管理', icon: 'resource',
    capability: '/systems/page', global: true,
  },
  {
    path: '/departments', label: '部门管理', group: '组织管理', icon: 'building',
    capability: '/departments',
  },
  {
    path: '/users', label: '人员管理', group: '组织管理', icon: 'users',
    capability: '/users',
  },
  {
    path: '/my-permissions', label: '我的权限', group: '个人中心', icon: 'user',
    sessionOnly: true,
  },
  {
    path: '/roles', label: '角色与权限', group: '权限管理', icon: 'shield',
    capability: '/roles',
  },
  {
    path: '/role-constraints', label: '授权约束', group: '权限管理', icon: 'rules',
    capability: '/role-constraints', global: true, managementLevel: 5,
  },
  {
    path: '/resources', label: '资源与API', group: '权限管理', icon: 'resource',
    resource: true,
  },
  {
    path: '/logs', label: '鉴权日志', group: '安全审计', icon: 'history',
    capability: '/authorization-logs', global: true,
  },
] as const satisfies readonly (Workspace & { icon: string })[]

/** 本人页面只要求已确认的登录身份，业务工作区按路由权限和所需范围开放。 */
export function canOpenWorkspace(workspace: Workspace, canRoute: CanRoute, user?: Pick<Identity, 'managementLevel'>) {
  if (workspace.managementLevel && user?.managementLevel !== workspace.managementLevel) return false
  if ('sessionOnly' in workspace) return !!user
  return workspace.resource
    ? resourcePageAvailable(canRoute)
    : canRoute('GET', workspace.capability, workspace.global)
}
