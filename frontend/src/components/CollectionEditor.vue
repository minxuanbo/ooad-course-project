<script setup lang="ts">
import { queryPath } from '../lib/http-query.ts'
import ActionError from './ActionError.vue'
import { errorField, errorStatus, isConflict } from '../lib/http-error.ts'
import { ref, computed, onMounted, onUnmounted } from 'vue'
import Modal from './Modal.vue'
import Pagination from './Pagination.vue'
import PermissionTree from './PermissionTree.vue'
import { api, notify, canRoute } from '../api.ts'
import { errorText, RequestGeneration } from '../lib/presentation.ts'
import { directorySystemCode, menuReadParents, permissionDirectory, permissionKind, permissionRows } from '../lib/permission-tree.ts'
import type { ApiResource, PermissionNode, Role, Schema, System } from '../types/contracts'

type Candidate = ApiResource | PermissionNode | Role
type SavedPermission = Schema<'RolePermissionsVO'>['items'][number]
const props = defineProps<{
  title: string
  targetId: number
  kind: 'permissions' | 'roles' | 'apis'
  readonly?: boolean
  browseReadonly?: boolean
  cancelLabel?: string
  checkRoleSnapshot?: boolean
  systemId?: number
}>()
const emit = defineEmits(['close', 'saved', 'invalidated'])
const collectionPath = computed(() => {
  if (props.kind === 'roles') return `/users/${props.targetId}/roles` as const
  if (props.kind === 'apis') return `/permissions/${props.targetId}/apis` as const
  return `/roles/${props.targetId}/permissions` as const
})
const selected = ref(new Set<number>()),
  locked = ref(new Set<number>()),
  savedPermissions = ref(new Map<number, SavedPermission>()),
  labels = ref(new Map<number, string>()),
  ready = ref(false),
  loading = ref(false),
  saving = ref(false),
  error = ref<unknown>('')
const systems = ref<(Partial<System> & { name: string })[]>([]),
  systemId = ref(''),
  q = ref(''),
  candidates = ref<Candidate[]>([]),
  candidateError = ref(''),
  candidateBusy = ref(false),
  page = ref(0),
  total = ref(0)
const savedRoleIds = ref<number[]>([])
const rolesChanged = ref(false)
const confirmEmpty = ref(false)
const confirmSave = ref(false),
  accessDenied = ref(false)
const initialGeneration = new RequestGeneration(),
  candidateGeneration = new RequestGeneration()
const canBrowseCandidates = computed(() =>
  props.kind === 'permissions'
    ? !props.readonly && canRoute('GET', '/permissions/tree', true)
    : !props.readonly || props.browseReadonly,
)
const summarizeCurrentSystem = computed(() =>
  props.kind === 'permissions' && canBrowseCandidates.value,
)
const permissionCandidates = computed(() => candidates.value.filter(item => 'parentId' in item))
const candidateRows = computed(() => permissionRows(permissionCandidates.value))
const currentSystemCode = computed(() => directorySystemCode(systemId.value, systems.value))
/** 仍可撤销历史直接授权，菜单覆盖的基础读取不提供重复的新增入口。 */
const hiddenCandidateIds = computed(() => {
  const reads = menuReadParents(permissionCandidates.value, currentSystemCode.value)
  return new Set([...reads.keys()].filter(id => !selected.value.has(id)))
})
/** 有目录时按树序展示当前应用已选项，只读摘要按已有权限信息展示。 */
const displayedSelected = computed(() => {
  if (!summarizeCurrentSystem.value) {
    return [...selected.value].sort((left, right) =>
      Number(savedPermissions.value.get(right)?.login === true) -
      Number(savedPermissions.value.get(left)?.login === true),
    )
  }
  return candidateRows.value.map(({ node }) => node.id).filter(id => selected.value.has(id))
})
/** 只有 RBAC 目录按兼容短码识别旧读取项。 */
function collectionPermissionKind(item: PermissionNode | SavedPermission) {
  const systemCode = systems.value.find(system => system.id === item.systemId)?.code
  return permissionKind({
    ...item,
    systemCode: systemCode ?? (summarizeCurrentSystem.value ? currentSystemCode.value : undefined),
  })
}
const displayedKinds = computed(() => {
  const items = summarizeCurrentSystem.value ? permissionCandidates.value : savedPermissions.value.values()
  const kinds = new Map<number, string>()
  for (const item of items) {
    const kind = collectionPermissionKind(item)
    if (!item.name.endsWith(kind)) kinds.set(item.id, kind)
  }
  return kinds
})
/** 完整已保存集合读取成功前，不展示可覆盖保存的空白编辑器。 */
async function loadInitial() {
  const version = initialGeneration.next()
  loading.value = true
  error.value = ''
  ready.value = false
  rolesChanged.value = false
  confirmSave.value = false
  confirmEmpty.value = false
  try {
    const value = await api(collectionPath.value)
    if (!initialGeneration.current(version)) return
    if ('roles' in value) {
      savedRoleIds.value = value.roles.map(item => item.id)
      selected.value = new Set(savedRoleIds.value)
      locked.value = new Set(value.lockedRoleIds)
      savedPermissions.value = new Map()
      for (const role of value.roles) labels.value.set(role.id, role.name)
    } else {
      selected.value = new Set(value.ids)
      locked.value = new Set()
      const items: (SavedPermission | ApiResource)[] = value.items || []
      savedPermissions.value = new Map(items.filter(item => 'login' in item).map(item => [item.id, item]))
      for (const item of items) labels.value.set(item.id, candidateName(item))
    }
    ready.value = true
    if (canBrowseCandidates.value) {
      await loadCandidates(0)
    }
  } catch (e) {
    if (initialGeneration.current(version)) {
      if (ready.value) candidateError.value = errorText(e)
      else error.value = errorText(e)
    }
  } finally {
    if (initialGeneration.current(version)) loading.value = false
  }
}
/** 候选分页与已选集合独立，切换系统、搜索和重试均不清空已保存或已选ID。 */
async function loadCandidates(next = 0) {
  if (!ready.value || !canBrowseCandidates.value || accessDenied.value) return
  const version = candidateGeneration.next()
  candidateBusy.value = true
  candidateError.value = ''
  page.value = next
  try {
    if (props.kind !== 'roles' && !systems.value.length) {
      const registered = canRoute('GET', '/systems', true)
        ? await api('/systems')
        : [{ id: props.systemId, name: props.systemId ? '当前权限所属系统' : '当前RBAC系统' }]
      if (!candidateGeneration.current(version) || !canBrowseCandidates.value) return
      systems.value = registered
      systemId.value = String(props.systemId || registered[0]?.id || '')
      if (!systemId.value && canRoute('GET', '/systems', true))
        throw Error('尚未初始化RBAC资源目录。')
    }
    let items: Candidate[], count: number
    if (props.kind === 'roles') {
      const result = await api(
        queryPath(`/users/${props.targetId}/assignable-roles`, {
          page: next, size: 30, q: q.value.trim(),
        }),
      )
      items = result.items
      count = result.total
    } else if (props.kind === 'apis') {
      const result = await api(
        queryPath('/api-resources', {
          systemId: systemId.value ? Number(systemId.value) : undefined,
          page: next,
          size: 30,
          q: q.value.trim(),
        }),
      )
      items = result.items
      count = result.total
    } else {
      const roots = await api(
        queryPath('/permissions/tree', { systemId: systemId.value ? Number(systemId.value) : undefined }),
      )
      items = permissionDirectory(roots, currentSystemCode.value)
      count = items.length
    }
    if (!candidateGeneration.current(version) || !canBrowseCandidates.value) return
    candidates.value = items
    total.value = count
    for (const item of items) labels.value.set(item.id, candidateName(item))
  } catch (e) {
    if (candidateGeneration.current(version)) {
      candidates.value = []
      candidateError.value = errorText(e)
    }
  } finally {
    if (candidateGeneration.current(version)) candidateBusy.value = false
  }
}
function candidateName(item: Candidate | SavedPermission) {
  return 'name' in item ? item.name : `${item.method} ${item.path}`
}

function marked(id: number) {
  return props.kind !== 'apis' && isConflict(error.value, props.kind === 'roles' ? 'USER_ROLE' : 'ROLE_PERMISSION', id)
}

function toggle(id: number, checked: boolean) {
  if (props.readonly || accessDenied.value || saving.value || locked.value.has(id)) return
  error.value = ''
  confirmEmpty.value = false
  confirmSave.value = false
  const value = new Set(selected.value)
  checked ? value.add(id) : value.delete(id)
  selected.value = value
}
/** 整组提交所有页与系统的已选ID，空选需确认，不从当前候选推导提交集合。 */
async function save() {
  if (!ready.value || saving.value || props.readonly || accessDenied.value || rolesChanged.value) return
  if (!confirmSave.value) {
    confirmSave.value = true
    confirmEmpty.value = !selected.value.size
    return
  }
  saving.value = true
  error.value = ''
  try {
    const ids = [...selected.value]
    if (props.kind === 'roles' && props.checkRoleSnapshot) {
      await api(`/users/${props.targetId}/roles`, 'PUT', { ids, expectedIds: savedRoleIds.value })
    } else {
      await api(collectionPath.value, 'PUT', { ids })
    }
    notify('已保存，后续请求按最新授权生效。')
    emit('saved')
  } catch (e) {
    error.value = e
    if (errorField(e, 'code') === 'RBAC_CONSTRAINT_VIOLATION') confirmSave.value = false
    if (errorField(e, 'code') === 'USER_ROLES_CHANGED') {
      rolesChanged.value = true
      confirmSave.value = false
    }
    if (errorStatus(e) === 403) {
      accessDenied.value = true
      emit('invalidated')
    }
  } finally {
    saving.value = false
  }
}
onMounted(loadInitial)
onUnmounted(() => {
  initialGeneration.cancel()
  candidateGeneration.cancel()
})
</script>
<template>
  <Modal :title="title" :busy="saving" :wide="kind !== 'roles'" @close="emit('close')">
    <p class="muted">账号、角色与资源状态独立。停用关联仍保留，且不贡献有效权限。</p>
    <p v-if="loading && !ready" role="status">正在读取完整已保存集合…</p>
    <ActionError :error="error" :title="!ready ? '读取失败' : kind === 'roles' ? '角色分配失败' : kind === 'permissions' ? '权限分配失败' : '保存映射失败'" />
    <button v-if="rolesChanged" class="secondary" @click="loadInitial">重新读取角色</button>
    <button v-if="!ready && !loading" class="secondary" @click="loadInitial">完整重试</button>
    <template v-if="ready">
      <div class="selected-summary">
        <p v-if="summarizeCurrentSystem && candidateBusy" role="status">正在读取当前系统已选权限…</p>
        <p v-else-if="summarizeCurrentSystem && candidateError" class="muted">当前系统已选权限暂不可用；完整选择草稿已保留。</p>
        <template v-else>
          <strong>{{ summarizeCurrentSystem ? '当前系统已选' : '已选' }} {{ displayedSelected.length }} 项</strong>
          <p v-if="!displayedSelected.length" class="muted">{{ summarizeCurrentSystem ? '当前系统未选择权限' : '当前未授予任何项' }}</p>
          <div class="selected-chips">
            <span v-for="id in displayedSelected" :key="id" class="selection-chip" :class="{ 'conflict-item': marked(id) }">
              {{ labels.get(id) || (canBrowseCandidates ? `ID ${id}（不在当前候选）` : `ID ${id}`) }}
              <small v-if="displayedKinds.has(id)"> · {{ displayedKinds.get(id) }}</small>
              <small v-if="locked.has(id)">（锁定，保留现有授权）</small>
              <button v-if="!readonly && !accessDenied && !locked.has(id)"
                :disabled="saving"
                :title="locked.has(id) ? '锁定项必须保留现有授权' : readonly ? '当前仅可查看，不能移除' : ''"
                :aria-label="'移除ID ' + id"
                @click="toggle(id, false)"
              >
                ×
              </button>
            </span>
          </div>
        </template>
        <p v-if="summarizeCurrentSystem" class="muted">仅展示当前系统，其他系统的选择会保留；保存时提交所有系统的完整集合。</p>
      </div>
      <p v-if="readonly" class="muted">
        {{ canBrowseCandidates && kind === 'roles' ? '已保存角色与候选角色仅供查看。' : '当前仅可查看已保存集合。' }}
      </p>
      <p v-else-if="kind === 'permissions' && !canBrowseCandidates" class="muted">
        当前可移除已选权限。新增权限需要读取权限树。
      </p>
      <div class="candidate-workspace">
        <form class="toolbar chooser-filters" @submit.prevent="kind !== 'permissions' && loadCandidates(0)">
          <label v-if="kind !== 'roles'">
            所属系统
            <select
              v-model="systemId"
              :disabled="!canBrowseCandidates || accessDenied || saving || loading"
              @change="loadCandidates(0)"
            >
              <option v-for="system in systems" :key="system.id" :value="String(system.id ?? '')">
                {{ system.name }}{{ system.enabled ? '' : '（已停用）' }}
              </option>
            </select>
          </label>
          <label>
            搜索候选
            <input v-model="q" :disabled="!canBrowseCandidates || accessDenied || saving" maxlength="100" placeholder="名称或编码" />
          </label>
          <button v-if="(kind !== 'permissions') && (canBrowseCandidates && !accessDenied)" class="secondary" :disabled="saving || loading || candidateBusy">查询</button>
        </form>
        <p v-if="candidateError" class="error" role="alert">
          {{ candidateError }}
          <button v-if="canBrowseCandidates && !accessDenied" class="secondary" :disabled="saving || candidateBusy" @click="loadCandidates(page)">重试候选</button>
        </p>
        <p v-if="candidateBusy" role="status">正在读取候选…</p>
        <div v-else-if="canBrowseCandidates" class="candidate-list">
          <PermissionTree
            v-if="kind === 'permissions' && !candidateError"
            :key="systemId"
            :rows="candidateRows"
            :hidden-ids="hiddenCandidateIds"
            :query="q"
            label="候选权限树"
          >
            <template #default="{ node }">
              <label class="permission-candidate" :class="{ 'conflict-item': marked(node.id) }">
                <input
                  type="checkbox"
                  :checked="selected.has(node.id)"
                  :disabled="readonly || accessDenied || saving || locked.has(node.id) || (!node.enabled && !selected.has(node.id))"
                  @change="toggle(node.id, ($event.target as HTMLInputElement).checked)"
                />
                <span>
                  {{ node.name }}
                  <small>{{ collectionPermissionKind(node) }}{{ node.enabled ? '' : ' · 停用' }}</small>
                </span>
              </label>
            </template>
          </PermissionTree>
          <label v-for="item in kind === 'permissions' ? [] : candidates" :key="item.id"
            :class="{ 'conflict-item': marked(item.id) }">
            <input
              type="checkbox"
              :checked="selected.has(item.id)"
              :disabled="readonly || accessDenied || saving || locked.has(item.id) || (!item.enabled && !selected.has(item.id))"
              @change="toggle(item.id, ($event.target as HTMLInputElement).checked)"
            />
            <span>
              {{ candidateName(item) }}
              <small>{{ 'code' in item ? item.code : item.id }} · {{ item.enabled ? '启用' : '停用' }}</small>
            </span>
          </label>
          <p v-if="kind !== 'permissions' && !candidates.length && !candidateError" class="empty">没有符合条件的候选</p>
        </div>
        <Pagination
          v-if="canBrowseCandidates && kind !== 'permissions'"
          :page="page"
          :size="30"
          :total="total"
          :busy="accessDenied || candidateBusy || saving"
          @change="loadCandidates"
        />
        <p v-if="!readonly" class="muted">跨页已选项会完整保留；角色授予还受级别、人员范围和有效权限子集限制。</p>
      </div>
    </template>
    <template #actions>
      <p v-if="accessDenied" class="error" role="alert">
        权限或人员范围已变化，已禁用本次保存。请关闭弹窗并刷新列表后重新进入；草稿未提交。
      </p>
      <p v-if="confirmSave && !accessDenied" class="pending-query" role="alert">
        {{ title }}：{{
          kind === 'permissions'
            ? '此为共享角色配置，将影响该角色全部持有者。'
            : kind === 'apis'
              ? '此为共享权限资源，将影响所有引用它的角色和用户。'
              : '将整体替换该人员当前全部角色关联。'
        }}{{
          confirmEmpty ? '将撤销全部关联。' : `将保存完整的 ${selected.size} 项关联。`
        }}请再次确认，提交后立即生效。
      </p>
      <footer class="dialog-actions">
        <button class="secondary" :disabled="saving" @click="emit('close')">
          {{ readonly ? '关闭' : (cancelLabel || '取消') }}
        </button>
        <button v-if="!readonly && !accessDenied && !rolesChanged"
          class="primary"
          :disabled="!ready || loading || saving"
          :title="readonly ? '当前仅可查看，没有保存权限' : ''"
          @click="save"
        >
          {{
            saving
              ? '保存中…'
              : confirmEmpty
                ? '确认撤销全部关联'
                : confirmSave
                  ? '确认保存完整集合'
                  : '保存完整集合'
          }}
        </button>
      </footer>
    </template>
  </Modal>
</template>

<style scoped>
.permission-candidate {
  flex: 1;
  min-width: 0;
  overflow-wrap: anywhere;
}
</style>
