import { resourcePageAvailable } from './presentation.js'

export const suspendedWorkspaceKey = Symbol('suspendedWorkspace')

export const overviewWorkspace = {
  path: '/', label: '总览', group: '工作台', icon: 'overview', capability: '/overview',
}

export const applicationSetupWorkspace = {
  path: '/applications/:id/onboarding', label: '应用配置', group: '权限管理',
  capability: '/systems/{id}/onboarding', global: true, managementLevel: 5,
}

/** 工作区入口统一使用业务名称和最新的服务端读取能力。 */
export const workspaceNavigation = [
  overviewWorkspace,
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
    path: '/roles', label: '角色与权限', group: '权限管理', icon: 'shield',
    capability: '/roles',
  },
  {
    path: '/resources', label: '资源与API', group: '权限管理', icon: 'resource',
    resource: true,
  },
  {
    path: '/logs', label: '鉴权日志', group: '安全审计', icon: 'history',
    capability: '/authorization-logs', global: true,
  },
]

/** 入口依据实际路由和所需范围，人员页面仍兼容只有列表读取的角色。 */
export function canOpenWorkspace(workspace, canRoute, user) {
  if (workspace.managementLevel && user?.managementLevel !== workspace.managementLevel) return false
  return workspace.resource
    ? resourcePageAvailable(canRoute)
    : canRoute('GET', workspace.capability, workspace.global)
}
