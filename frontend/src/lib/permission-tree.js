/** 平铺目录响应供详情和授权复用，嵌套旧夹具可从所属分支取得父级。 */
export function flattenPermissions(roots) {
  const nodes = []
  function append(items, parentId) {
    for (const item of items) {
      nodes.push({ ...item, parentId: item.parentId === undefined ? parentId : item.parentId })
      append(item.children || [], item.id)
    }
  }
  append(roots, null)
  return nodes
}

/** 登录身份来自实际登记。旧管理目录可按固定短码识别。 */
export function isLoginPermission(node) {
  return node.login === true || (node.login === undefined && node.code === 'rbac.login')
}

/** API 型短码在业务选权中属于操作，技术目录仍可展示其实际类型。 */
export function permissionKind(node, technical = false) {
  if (isLoginPermission(node)) return '登录资格'
  if (node.type === 'MENU') return '菜单'
  return technical && node.type === 'API' ? 'API权限' : '按钮'
}

/** 根下分组只用于显示。保留原父级字段、编号和选择状态。 */
export function permissionRows(nodes) {
  const login = nodes.find(isLoginPermission)
  const ids = new Set(nodes.map(node => node.id))
  const children = new Map()
  for (const node of nodes) {
    const parent = node === login
      ? null
      : ids.has(node.parentId) ? node.parentId : login?.id ?? null
    if (!children.has(parent)) children.set(parent, [])
    children.get(parent).push(node)
  }
  const result = []
  const visited = new Set()
  const branches = new Set()
  function append(node, ancestors) {
    if (visited.has(node.id)) return
    visited.add(node.id)
    result.push({ node, ancestors })
    if (ancestors.length) branches.add(ancestors.at(-1))
    for (const child of children.get(node.id) || []) {
      append(child, [...ancestors, node.id])
    }
  }
  for (const root of children.get(null) || []) append(root, [])
  // 未保存的环仍可定位和改正，展示分支不写回草稿。
  for (const node of nodes) append(node, login ? [login.id] : [])
  return result.map(row => ({ ...row, hasChildren: branches.has(row.node.id) }))
}

/** 隐藏项仍可用其名称搜索到祖先；折叠只使用当前展示的层级。 */
export function visiblePermissionRows(rows, search, collapsed, hiddenIds) {
  const displayed = hiddenIds?.size ? withoutHiddenRows(rows, hiddenIds) : rows
  const query = search.trim().toLowerCase()
  if (!query) return displayed.filter(row => row.ancestors.every(id => !collapsed.has(id)))
  const matching = new Set()
  for (const { node, ancestors } of rows) {
    if (!`${node.name} ${node.code}`.toLowerCase().includes(query)) continue
    matching.add(node.id)
    for (const id of ancestors) matching.add(id)
  }
  return displayed.filter(({ node }) => matching.has(node.id))
}

/** 隐藏祖先时保留下级路径，只有仍有可见子项的节点才可折叠。 */
function withoutHiddenRows(rows, hiddenIds) {
  const visible = rows.filter(({ node }) => !hiddenIds.has(node.id))
    .map(({ node, ancestors }) => ({ node, ancestors: ancestors.filter(id => !hiddenIds.has(id)) }))
  const parents = new Set(visible.flatMap(({ ancestors }) => ancestors.slice(-1)))
  return visible.map(row => ({ ...row, hasChildren: parents.has(row.node.id) }))
}
