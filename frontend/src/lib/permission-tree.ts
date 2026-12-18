import type { PermissionNode } from '../types/contracts'

type MenuDisplay = { pageMenu?: boolean; legacyReadName?: string; displayParentId?: number }
export type DirectoryNode = PermissionNode & MenuDisplay
type PermissionLabel = MenuDisplay & Pick<PermissionNode, 'type'> & Partial<Pick<PermissionNode, 'code' | 'login' | 'includedInMenu'>>
  & { systemCode?: string }
export type PermissionKey = PermissionNode['id'] | PermissionNode['code']
export type PermissionTreeItem = MenuDisplay & Pick<PermissionNode, 'type' | 'code' | 'name' | 'enabled'>
  & { id: PermissionKey; parentId: PermissionKey | null }
  & Partial<Pick<PermissionNode, 'login' | 'includedInMenu'>>
export type PermissionRow<Node extends PermissionTreeItem> = {
  node: Node
  ancestors: PermissionKey[]
  hasChildren: boolean
}

/** 平铺目录响应供详情和授权复用，嵌套旧夹具可从所属分支取得父级。 */
export function flattenPermissions(roots: PermissionNode[]) {
  const nodes: PermissionNode[] = []
  function append(items: PermissionNode[], parentId: number | null) {
    for (const item of items) {
      nodes.push({ ...item, parentId: item.parentId === undefined ? parentId : item.parentId })
      append(item.children || [], item.id)
    }
  }
  append(roots, null)
  return nodes
}

/** 登录身份来自实际登记。旧管理目录可按固定短码识别。 */
export function isLoginPermission(node: { login?: boolean; code?: string }) {
  return node.login === true || (node.login === undefined && node.code === 'rbac.login')
}

const rbacMenus = [
  { code: 'rbac.departments.menu', name: '部门管理菜单', reads: ['rbac.departments.read'] },
  { code: 'rbac.workspace', name: '人员管理菜单', reads: ['rbac.users.read', 'rbac.departments.tree.read'], entryRead: 'rbac.users.read' },
  { code: 'rbac.roles.menu', name: '角色与权限菜单', reads: ['rbac.roles.read', 'rbac.roles.permissions.read'], detail: 'rbac.roles.permissions.read' },
  { code: 'rbac.resources.menu', name: '资源与API菜单', reads: ['rbac.resources.read', 'rbac.apis.read', 'rbac.resources.apis.read'], detail: 'rbac.resources.apis.read' },
  { code: 'rbac.systems.menu', name: '应用管理菜单', reads: ['rbac.systems.read', 'rbac.systems.page.read'], entryRead: 'rbac.systems.page.read' },
  { code: 'rbac.logs.menu', name: '鉴权日志菜单', reads: ['rbac.logs.read', 'rbac.logs.detail.read'], detail: 'rbac.logs.detail.read' },
]

/** 兼容单独保存的旧读取权限，供权限明细汇总对应的页面入口。 */
export function rbacMenuForPermission(code: string) {
  return rbacMenus.find(menu => menu.code === code || menu.reads.includes(code))
}

/**
 * 省略系统参数时，后端默认返回 RBAC。若显式选择的系统未知，保留原目录。
 */
export function directorySystemCode(id: string | number, systems: { id?: number; code?: string }[]) {
  if (id === '') return 'rbac'
  return systems.find(system => String(system.id) === String(id))?.code ?? ''
}

/** 目录图标和类型标签使用同一套菜单识别规则。 */
export function isMenuPermission(node: PermissionLabel) {
  return !isLoginPermission(node) && (node.pageMenu || node.type === 'MENU')
}

/** 旧平铺目录沿用 RbacCatalog 的业务分组。部门树供人员筛选，API 与权限同页。 */
function legacyMenuCode(code: string) {
  if (code === 'rbac.departments.tree.read' || code.startsWith('rbac.users.')) return 'rbac.workspace'
  if (code.startsWith('rbac.apis.')) return 'rbac.resources.menu'
  const [system, area] = code.split('.')
  return system === 'rbac' ? `rbac.${area}.menu` : ''
}

/** 仅规范 RBAC 内置菜单的名称、顺序和旧目录的展示分组。 */
export function permissionDirectory(roots: PermissionNode[], systemCode: string) {
  const nodes: DirectoryNode[] = flattenPermissions(roots)
  if (systemCode !== 'rbac') return nodes
  const byCode = new Map(nodes.map(node => [node.code, node]))
  const ordered: DirectoryNode[] = []
  const legacy = new Map<string, DirectoryNode>()
  for (const menu of rbacMenus) {
    const registered = byCode.get(menu.code)
    // 旧平铺目录只有读取项。只标识打开页面的那一项，不能合并授权或改写真实类型。
    const entry = registered ?? byCode.get(menu.entryRead ?? menu.reads[0])
    if (!entry || isLoginPermission(entry)) continue
    if (registered) {
      if (entry.type !== 'MENU') continue
    } else {
      if (entry.type !== 'BUTTON' || entry.parentId !== null) continue
      entry.legacyReadName = entry.name
      legacy.set(menu.code, entry)
    }
    entry.name = menu.name
    entry.pageMenu = true
    ordered.push(entry)
  }
  // 只补缺少正式菜单的旧页面。展示关系不参与属性编辑、API 映射或角色授权。
  if (legacy.size) {
    for (const node of nodes) {
      if (node.pageMenu || node.parentId !== null || node.type === 'MENU' || isLoginPermission(node)) continue
      const entry = legacy.get(legacyMenuCode(node.code))
      if (entry && entry.systemId === node.systemId) node.displayParentId = entry.id
    }
  }
  return [...ordered, ...nodes.filter(node => !node.pageMenu)]
}

/** 只收起后端确认由菜单覆盖的基础查看项。缺父级、登录项与未覆盖读取仍可单独管理。 */
export function menuReadParents(nodes: PermissionNode[], systemCode: string) {
  const result = new Map<number, PermissionNode>()
  if (systemCode !== 'rbac') return result
  const byId = new Map(nodes.map(node => [node.id, node]))
  for (const node of nodes) {
    if (!node.includedInMenu || node.parentId === null || isLoginPermission(node)) continue
    const parent = byId.get(node.parentId)
    if (parent?.type === 'MENU' && parent.enabled && !isLoginPermission(parent) &&
        parent.systemId === node.systemId) result.set(node.id, parent)
  }
  return result
}

/** 旧目录曾将打开流程时的辅助读请求保存为按钮。 */
const rbacSupportRoutes = new Set(['rbac.users.roles.candidates.read', 'rbac.overview.read'])

/** 登录、菜单、实际按钮和接口使用各自的展示名称。 */
export function permissionKind(node: PermissionLabel) {
  if (isLoginPermission(node)) return '登录资格'
  if (isMenuPermission(node)) return '菜单'
  if (node.type === 'API') return '接口'
  if (node.systemCode === 'rbac') {
    if (node.includedInMenu) return '菜单查看项'
    if (node.code && rbacMenuForPermission(node.code)?.reads.includes(node.code)) return '独立查看项'
    if (node.code && rbacSupportRoutes.has(node.code)) return '接口'
  }
  return '按钮'
}

/** 所有应用的登录资格与业务菜单同级。旧登录子项只调整展示，不改写已存关系和选择状态。 */
export function permissionRows<Node extends PermissionTreeItem>(nodes: Node[]): PermissionRow<Node>[] {
  const login = nodes.find(isLoginPermission)
  const ids = new Set(nodes.map(node => node.id))
  const children = new Map<PermissionKey | null, Node[]>()
  for (const node of nodes) {
    const parentId = node.parentId ?? node.displayParentId
    const parent = node !== login && parentId !== undefined &&
      parentId !== login?.id && ids.has(parentId) ? parentId : null
    const siblings = children.get(parent)
    if (siblings) siblings.push(node)
    else children.set(parent, [node])
  }
  const result: Omit<PermissionRow<Node>, 'hasChildren'>[] = []
  const visited = new Set<PermissionKey>()
  const branches = new Set<PermissionKey>()
  function append(node: Node, ancestors: PermissionKey[]) {
    if (visited.has(node.id)) return
    visited.add(node.id)
    result.push({ node, ancestors })
    const parent = ancestors.at(-1)
    if (parent !== undefined) branches.add(parent)
    for (const child of children.get(node.id) || []) {
      append(child, [...ancestors, node.id])
    }
  }
  if (login) append(login, [])
  for (const root of children.get(null) || []) append(root, [])
  // 未保存的环仍可定位和改正，展示分支不写回草稿。
  for (const node of nodes) append(node, [])
  return result.map(row => ({ ...row, hasChildren: branches.has(row.node.id) }))
}

/** 隐藏项仍可用其名称搜索到祖先；折叠只使用当前展示的层级。 */
export function visiblePermissionRows<Node extends PermissionTreeItem>(
  rows: PermissionRow<Node>[], search: string, collapsed: ReadonlySet<PermissionKey>, hiddenIds?: ReadonlySet<PermissionKey>,
) {
  const displayed = hiddenIds?.size ? withoutHiddenRows(rows, hiddenIds) : rows
  const query = search.trim().toLowerCase()
  if (!query) return displayed.filter(row => row.ancestors.every(id => !collapsed.has(id)))
  const matching = new Set<PermissionKey>()
  for (const { node, ancestors } of rows) {
    if (!`${node.name} ${node.code} ${node.legacyReadName ?? ''}`.toLowerCase().includes(query)) continue
    matching.add(node.id)
    for (const id of ancestors) matching.add(id)
  }
  return displayed.filter(({ node }) => matching.has(node.id))
}

/** 隐藏祖先时保留下级路径，只有仍有可见子项的节点才可折叠。 */
function withoutHiddenRows<Node extends PermissionTreeItem>(
  rows: PermissionRow<Node>[], hiddenIds: ReadonlySet<PermissionKey>,
) {
  const visible = rows.filter(({ node }) => !hiddenIds.has(node.id))
    .map(({ node, ancestors }) => ({ node, ancestors: ancestors.filter(id => !hiddenIds.has(id)) }))
  const parents = new Set(visible.flatMap(({ ancestors }) => ancestors.slice(-1)))
  return visible.map(row => ({ ...row, hasChildren: parents.has(row.node.id) }))
}
