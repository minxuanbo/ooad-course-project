<script setup lang="ts">
import { queryPath } from '../lib/http-query.ts'
import type { GetQuery, HttpMethod, System } from '../types/contracts'
import { errorStatus, errorField } from '../lib/http-error.ts'
import { ref, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { api, canRoute, notify, refreshSession, session } from '../api.ts'
import { applicationActivationError, applicationEnabled, errorText, RequestGeneration, resourcePageAvailable } from '../lib/presentation.ts'
import PageActions from '../components/PageActions.vue'
import Pagination from '../components/Pagination.vue'
import Modal from '../components/Modal.vue'
import AppIcon from '../components/AppIcon.vue'

const router = useRouter()
const rows = ref<System[]>([]), page = ref(0), total = ref(0), q = ref(''), enabled = ref<'' | NonNullable<GetQuery<'/systems/page'>['enabled']>>('')
const busy = ref(false), saving = ref(false), error = ref(''), actionError = ref('')
const editing = ref<(System & { create?: false }) | { create: true } | null>(null), changing = ref<System | null>(null), actionDenied = ref(false)
const configurationNeeded = ref(false)
const form = ref({ code: '', name: '' })
const generation = new RequestGeneration()
const may = (method: HttpMethod, path: string) => canRoute(method, path, true)
const canReadConfiguration = () =>
  session.me?.user.managementLevel === 5 && may('GET', '/systems/{id}/onboarding')
let active = true

/** 本系统直接进入原有资源维护，外部应用进入当前应用的配置。 */
function canConfigure(system: System) {
  return system.code === 'rbac' ? resourcePageAvailable(canRoute) : canReadConfiguration()
}

function configure(system: System) {
  if (canConfigure(system)) {
    return router.push(system.code === 'rbac' ? '/resources' : '/applications/' + system.id + '/onboarding')
  }
}

function canChange(system: System) {
  if (applicationEnabled(system)) return may('DELETE', '/systems/{id}')
  return may('PATCH', '/systems/{id}') &&
    (system.code === 'rbac' || session.me?.user.managementLevel === 5)
}

/** 登记目录由数据库筛选计数并分页；晚响应不能覆盖已关闭页面。 */
async function load(next = 0) {
  const version = generation.next()
  busy.value = true
  error.value = ''
  rows.value = []
  try {
    const result = await api(queryPath('/systems/page', {
      page: next, size: 20, q: q.value.trim(), enabled: enabled.value || undefined,
    }))
    if (!generation.current(version)) return
    rows.value = result.items
    total.value = result.total
    page.value = next
  } catch (e) {
    if (generation.current(version)) error.value = errorText(e)
  } finally {
    if (generation.current(version)) busy.value = false
  }
}

/** 应用的名称和启停由相应操作分别维护。 */
function edit(system: System | null = null) {
  if (saving.value || !may(system ? 'PATCH' : 'POST', system ? '/systems/{id}' : '/systems')) return
  editing.value = system || { create: true }
  form.value = { code: system?.code || '', name: system?.name || '' }
  actionError.value = ''
  actionDenied.value = false
}

function maySaveApplication() {
  return editing.value?.create
    ? may('POST', '/systems')
    : may('PATCH', '/systems/{id}')
}

/** 新应用停用期间即可配置资源。 */
async function save() {
  if (!editing.value || saving.value || actionDenied.value || !maySaveApplication()) return
  saving.value = true
  actionError.value = ''
  try {
    const target = editing.value
    const creating = target.create === true
    const name = form.value.name.trim()
    const system = creating
      ? await api('/systems', 'POST', { code: form.value.code.trim(), name })
      : await api(`/systems/${target.id}`, 'PATCH', { name })
    if (!active) return
    editing.value = null
    notify(creating ? '应用已登记，可配置 API 和权限。' : '应用资料已保存。')
    if (creating && canReadConfiguration()) {
      await configure(system)
    } else {
      await load(page.value)
    }
  } catch (e) {
    actionError.value = errorText(e)
    if (errorStatus(e) === 403) actionDenied.value = true
  } finally {
    saving.value = false
  }
}

/** 启用和停用前先显示对登录及权限请求的影响。 */
function change(system: System) {
  if (saving.value || !canChange(system)) return
  changing.value = system
  actionError.value = ''
  actionDenied.value = false
  configurationNeeded.value = false
}

function configureFromChange() {
  const system = changing.value
  changing.value = null
  if (system) return configure(system)
}

/** 停用影响下一请求，重新启用使用原编号及现有授权。 */
async function confirmChange() {
  const system = changing.value
  if (!system || saving.value || actionDenied.value || !canChange(system)) return
  const stopping = applicationEnabled(system)
  let statusSaved = false
  saving.value = true
  actionError.value = ''
  configurationNeeded.value = false
  try {
    if (stopping) await api(`/systems/${system.id}`, 'DELETE')
    else await api(`/systems/${system.id}`, 'PATCH', { enabled: true })
    statusSaved = true
    changing.value = null
    notify('应用启用状态已更新。')
    await refreshSession()
    await load(page.value)
  } catch (e) {
    if (statusSaved) {
      notify('应用状态已更新。会话刷新失败，请重新读取应用列表。')
      return
    }
    actionError.value = stopping ? errorText(e) : applicationActivationError(e)
    if (errorStatus(e) === 403) actionDenied.value = true
    if (!stopping && errorField(e, 'code') === 'ONBOARDING_INVALID') configurationNeeded.value = canConfigure(system)
  } finally {
    saving.value = false
  }
}

onMounted(() => load())
onUnmounted(() => {
  active = false
  generation.cancel()
})
</script>
<template>
  <PageActions :busy="busy || saving" @refresh="load(page)">
    <button v-if="may('POST', '/systems')" class="primary icon-label" :disabled="busy || saving"
      :title="!may('POST', '/systems') ? '没有新增应用的权限' : ''" @click="edit()">
      <AppIcon name="plus" />新增应用
    </button>
  </PageActions>
  <section class="card panel">
    <form class="toolbar" @submit.prevent="load(0)">
      <label>搜索应用<input v-model="q" maxlength="100" placeholder="系统名称或编码" /></label>
      <label>启用状态<select v-model="enabled"><option value="">全部</option><option value="true">已启用</option><option value="false">已停用</option></select></label>
      <button class="primary" :disabled="busy || saving">查询</button>
    </form>
    <p class="muted">应用停用期间仍可配置 API 和权限。启用后，获授权的员工可以登录。</p>
    <p v-if="error" class="error" role="alert">{{ error }}<button class="secondary" :disabled="busy" @click="load(page)">重试</button></p>
    <div class="table-scroll"><table>
      <thead><tr><th>系统名称</th><th>稳定编码</th><th>启用状态</th><th>操作</th></tr></thead>
      <tbody><tr v-for="system in rows" :key="system.id">
        <td>{{ system.name }}</td><td class="mono">{{ system.code }}</td>
        <td><span class="badge" :class="{ green: applicationEnabled(system) }">{{ applicationEnabled(system) ? '已启用' : '已停用' }}</span></td>
        <td class="row-actions">
          <button v-if="canConfigure(system)" class="text-button" :disabled="busy || saving" @click="configure(system)">
            {{ system.code === 'rbac' ? '资源与API' : '配置应用' }}
          </button>
          <button v-if="may('PATCH', '/systems/{id}')" class="text-button" :disabled="saving" title="需具备应用资料维护权限" @click="edit(system)">编辑</button>
          <button v-if="canChange(system)" class="text-button" :class="{ danger: applicationEnabled(system) }" :disabled="saving" title="需具备对应启用或停用权限" @click="change(system)">{{ applicationEnabled(system) ? '停用' : '启用' }}</button>
        </td>
      </tr><tr v-if="!rows.length"><td colspan="4" class="empty">{{ busy ? '正在读取应用…' : error ? '应用读取失败' : '暂无匹配应用' }}</td></tr></tbody>
    </table></div>
    <Pagination :page="page" :size="20" :total="total" :busy="busy || saving" @change="load" />
  </section>
  <Modal v-if="editing" :title="editing.create ? '新增应用' : '编辑应用资料'" :busy="saving" @close="editing = null">
    <form @submit.prevent="save">
      <label>系统编码<input v-model="form.code" required maxlength="100" pattern="[a-z0-9][a-z0-9_-]*" :disabled="!editing.create || saving" /></label>
      <label>系统名称<input v-model="form.name" required maxlength="191" :disabled="saving" /></label>
      <p v-if="editing.create" class="muted">应用登记后处于停用状态，可以先配置 API 和权限。</p>
      <p v-if="actionError" class="error" role="alert">{{ actionError }}</p>
      <footer class="dialog-actions"><button type="button" class="secondary" :disabled="saving" @click="editing = null">取消</button><button v-if="!actionDenied && maySaveApplication()" class="primary" :disabled="saving || !form.name.trim()">保存</button></footer>
    </form>
  </Modal>
  <Modal v-if="changing" :title="applicationEnabled(changing) ? '停用应用' : '启用应用'" :busy="saving" @close="changing = null">
    <p>{{ changing.name }}</p>
    <p>{{ applicationEnabled(changing)
      ? '停用后，后续身份和权限请求立即被拒绝。应用编号、原有授权和历史日志保留，可以重新启用。'
      : '启用时将检查已保存的配置。启用后，持有登录资格的员工可以登录。' }}</p>
    <p v-if="actionError" class="error application-change-error" role="alert">{{ actionError }}</p>
    <footer class="dialog-actions">
      <button class="secondary" :disabled="saving" @click="changing = null">取消</button>
      <button v-if="configurationNeeded" class="primary" :disabled="saving" @click="configureFromChange">配置应用</button>
      <button v-else-if="!actionDenied && canChange(changing)" class="primary" :disabled="saving" @click="confirmChange">{{ applicationEnabled(changing) ? '确认停用' : '确认启用' }}</button>
    </footer>
  </Modal>
</template>
<style scoped>
.application-change-error { white-space: pre-line; }
</style>
