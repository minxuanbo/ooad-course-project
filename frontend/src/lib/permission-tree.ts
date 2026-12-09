import type { PermissionNode } from '../types/contracts'

type PermissionLabel = Pick<PermissionNode, 'type'> & Partial<Pick<PermissionNode, 'code' | 'login' | 'includedInMenu'>>
export type PermissionKey = PermissionNode['id'] | PermissionNode['code']
export type PermissionTreeItem = Pick<PermissionNode, 'type' | 'code' | 'name' | 'enabled'>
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

/** API 型短码在业务选权中属于操作，技术目录仍可展示其实际类型。 */
export function permissionKind(node: PermissionLabel, technical = false) {
  if (isLoginPermission(node)) return '登录资格'
  if (node.type === 'MENU') return '菜单'
  if (!technical && node.includedInMenu) return '基础读取'
  return technical && node.type === 'API' ? 'API权限' : '按钮'
}

/** 登录资格优先显示。旧 RBAC 登录根下的节点移到显示顶层，保留原父级和选择状态。 */
export function permissionRows<Node extends PermissionTreeItem>(nodes: Node[]): PermissionRow<Node>[] {
  const login = nodes.find(isLoginPermission)
  const managementLogin = login?.code === 'rbac.login'
  const fallbackParent = managementLogin ? null : login?.id ?? null
  const ids = new Set(nodes.map(node => node.id))
  const children = new Map<PermissionKey | null, Node[]>()
  for (const node of nodes) {
    const independent = node === login || (managementLogin && node.parentId === login?.id)
    const parent = independent
      ? null
      : node.parentId !== null && ids.has(node.parentId) ? node.parentId : fallbackParent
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
  for (const node of nodes) append(node, fallbackParent === null ? [] : [fallbackParent])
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
    if (!`${node.name} ${node.code}`.toLowerCase().includes(query)) continue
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
