<script setup lang="ts" generic="Node extends PermissionTreeItem">
import { computed, ref } from 'vue'
import AppIcon from './AppIcon.vue'
import { visiblePermissionRows } from '../lib/permission-tree.ts'
import type { PermissionKey, PermissionRow, PermissionTreeItem } from '../lib/permission-tree.ts'

const props = defineProps<{
  rows: PermissionRow<Node>[]
  hiddenIds?: ReadonlySet<PermissionKey>
  query?: string
  label: string
  emptyText?: string
}>()
defineSlots<{ default(props: { node: Node }): unknown }>()
/** RBAC 页面菜单默认收起操作，外部目录保留原展开方式。搜索期间不改动用户的选择。 */
const toggled = ref(new Set<PermissionKey>())
const collapsed = computed(() => new Set(
  props.rows.filter(({ node }) => Boolean(node.pageMenu) !== toggled.value.has(node.id))
    .map(({ node }) => node.id),
))
const query = computed(() => props.query ?? '')
const searching = computed(() => !!query.value.trim())
const visible = computed(() => visiblePermissionRows(props.rows, query.value, collapsed.value, props.hiddenIds))

/** 展开只影响当前目录的显示，不触发任何授权。 */
function toggle(id: PermissionKey) {
  if (toggled.value.has(id)) toggled.value.delete(id)
  else toggled.value.add(id)
}
</script>

<template>
  <div class="permission-tree">
    <ul v-if="visible.length" :aria-label="label">
      <li
        v-for="{ node, ancestors, hasChildren } in visible"
        :key="node.id"
        class="permission-tree-row"
        :style="{ paddingInlineStart: Math.min(ancestors.length, 5) * 14 + 'px' }"
      >
        <button
          v-if="hasChildren"
          type="button"
          class="permission-disclosure"
          :aria-expanded="searching || !collapsed.has(node.id)"
          :aria-label="(searching || !collapsed.has(node.id) ? '折叠' : '展开') + node.name"
          :disabled="searching"
          @click="toggle(node.id)"
        >
          <AppIcon name="chevron" />
        </button>
        <span v-else class="permission-disclosure-space"></span>
        <slot :node="node"></slot>
      </li>
    </ul>
    <p v-else class="empty">{{ emptyText ?? '没有匹配权限' }}</p>
  </div>
</template>

<style scoped>
ul {
  margin: 0;
  padding: 0;
  list-style: none;
}
.permission-tree-row {
  display: flex;
  align-items: center;
  min-width: 0;
}
.permission-disclosure,
.permission-disclosure-space {
  flex: 0 0 28px;
}
.permission-disclosure {
  display: grid;
  place-items: center;
  width: 28px;
  height: 28px;
  padding: 0;
  color: #496487;
  background: none;
  border: 0;
  border-radius: 4px;
}
.permission-disclosure:hover:not(:disabled) {
  background: #edf3fc;
}
.permission-disclosure .ui-icon {
  width: 14px;
  height: 14px;
}
.permission-disclosure[aria-expanded='true'] .ui-icon {
  transform: rotate(90deg);
}
</style>
